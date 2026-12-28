// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.sensors

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.util.Range
import android.util.Size
import io.github.oneandonlybaka.kiolauncher.data.Settings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Optional, off by default: watches the front camera for movement in front of the panel.
 *
 * Pictures are looked at on the tablet only, a few times a second and in the smallest size the
 * camera offers. They are neither stored nor sent anywhere; what leaves this class is "movement:
 * yes or no".
 */
class MotionWatch(
    context: Context,
    private val settings: Settings,
    private val scope: CoroutineScope,
) {
    private val context = context.applicationContext
    private val cameras = this.context.getSystemService(CameraManager::class.java)

    private val frontCamera: String? = runCatching {
        cameras.cameraIdList.firstOrNull {
            cameras.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
        }
    }.getOrNull()

    /** Whether this tablet has a front camera at all. */
    val available: Boolean get() = frontCamera != null

    val hasPermission: Boolean
        get() = context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private val debuggable get() = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    private val _motion = MutableStateFlow(false)

    /** True from the first movement until a few seconds after the last. */
    val motion: StateFlow<Boolean> = _motion

    private val _moves = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Every single detection, a few a second while something moves. */
    val moves: SharedFlow<Unit> = _moves

    private val _watching = MutableStateFlow(false)

    /** Whether the camera is in use for this right now. */
    val watching: StateFlow<Boolean> = _watching

    fun start() {
        if (frontCamera == null) return
        scope.launch {
            settings.config.map { it.motionEnabled to it.motionSensitivity }.distinctUntilChanged()
                .collectLatest { (enabled, sensitivity) -> if (enabled) watch(sensitivity) }
        }
    }

    private suspend fun watch(sensitivity: Int) {
        // The panel has to notice someone while its display is off, so the processor stays awake.
        // That costs power; the feature is meant for tablets on a charger.
        val wakeLock = context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "kiolauncher:motion")
        wakeLock.acquire()
        try {
            coroutineScope {
                var lastMotion = 0L
                launch {
                    while (isActive) {
                        delay(HOLD_CHECK_MS)
                        if (_motion.value && SystemClock.elapsedRealtime() - lastMotion >= HOLD_MS) _motion.value = false
                    }
                }
                while (isActive) {
                    if (!hasPermission) {
                        delay(PERMISSION_POLL_MS)
                        continue
                    }
                    watchUntilCameraEnds(sensitivity) {
                        lastMotion = SystemClock.elapsedRealtime()
                        _motion.value = true
                        _moves.tryEmit(Unit)
                    }
                    // Another app took the camera, or it failed: try again later.
                    delay(RETRY_MS)
                }
            }
        } finally {
            _motion.value = false
            wakeLock.release()
        }
    }

    /** Looks through the camera for as long as it can be had; [onMotion] is called for every detection. */
    private suspend fun watchUntilCameraEnds(sensitivity: Int, onMotion: () -> Unit) {
        val detector = MotionDetector(sensitivity)
        val ended = CompletableDeferred<Unit>()
        var frames = 0
        var most = 0
        val session = open(ended) { grid ->
            if (debuggable) {
                most = maxOf(most, detector.lastChanged)
                if (++frames % TUNING_LOG_FRAMES == 0) {
                    Log.d(TAG, "brightness ${grid.average().toInt()}, most cells changed $most")
                    most = 0
                }
            }
            if (detector.feed(grid)) onMotion()
        }
        try {
            ended.await()
        } finally {
            session.close()
            _watching.value = false
        }
    }

    private class Session(val thread: HandlerThread, val reader: ImageReader) {
        val handler = Handler(thread.looper)
        @Volatile var device: CameraDevice? = null
        @Volatile var closed = false

        fun close() {
            closed = true
            runCatching { device?.close() }
            runCatching { reader.close() }
            thread.quitSafely()
        }
    }

    /** Opens the camera and has [onGrid] called with every picture looked at; [ended] completes once it is lost. */
    @SuppressLint("MissingPermission")
    private fun open(ended: CompletableDeferred<Unit>, onGrid: (IntArray) -> Unit): Session {
        val id = frontCamera!!
        val thread = HandlerThread("kio-motion").apply { start() }
        val characteristics = cameras.getCameraCharacteristics(id)
        val size = pictureSize(characteristics)
        val reader = ImageReader.newInstance(
            size?.width ?: FALLBACK_WIDTH, size?.height ?: FALLBACK_HEIGHT, ImageFormat.YUV_420_888, READER_IMAGES,
        )
        val session = Session(thread, reader)
        if (size == null) {
            ended.complete(Unit)
            return session
        }
        listenForPictures(session, onGrid)

        // The slowest picture rate the camera offers: less work, and longer exposure in dim rooms.
        val slowest = characteristics.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            ?.minWithOrNull(compareBy({ it.upper }, { it.lower }))
        val capture = Capture(session, size, slowest, ended)
        try {
            cameras.openCamera(id, capture.deviceCallback, session.handler)
        } catch (e: Exception) {
            // No permission after all, camera in use or switched off by a policy.
            capture.fail("open: $e")
        }
        return session
    }

    /** The smallest size that is still wide enough, or failing that the largest there is. */
    private fun pictureSize(characteristics: CameraCharacteristics): Size? {
        val sizes = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            ?.getOutputSizes(ImageFormat.YUV_420_888).orEmpty()
        return sizes.filter { it.width >= MIN_WIDTH }.minByOrNull { it.width * it.height }
            ?: sizes.maxByOrNull { it.width * it.height }
    }

    /** Reduces a few pictures a second to their grid of brightness and lets every other one go. */
    private fun listenForPictures(session: Session, onGrid: (IntArray) -> Unit) {
        var lastFrame = 0L
        session.reader.setOnImageAvailableListener({ source ->
            val image = runCatching { source.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
            try {
                val now = SystemClock.elapsedRealtime()
                if (now - lastFrame >= FRAME_INTERVAL_MS) {
                    lastFrame = now
                    val plane = image.planes[0]
                    onGrid(MotionDetector.grid(plane.buffer, plane.rowStride, image.width, image.height))
                }
            } finally {
                image.close()
            }
        }, session.handler)
    }

    /** The steps from the opened camera to pictures arriving at the session's reader. */
    private inner class Capture(
        private val session: Session,
        private val size: Size,
        private val frameRate: Range<Int>?,
        private val ended: CompletableDeferred<Unit>,
    ) {
        fun fail(what: String) {
            if (debuggable) Log.d(TAG, "camera: $what")
            ended.complete(Unit)
        }

        val deviceCallback = object : CameraDevice.StateCallback() {
            override fun onOpened(device: CameraDevice) {
                if (session.closed) return device.close()
                session.device = device
                try {
                    @Suppress("DEPRECATION")
                    device.createCaptureSession(listOf(session.reader.surface), captureCallback(device), session.handler)
                } catch (e: Exception) {
                    fail("session: $e")
                }
            }

            override fun onDisconnected(device: CameraDevice) {
                device.close()
                fail("disconnected")
            }

            override fun onError(device: CameraDevice, error: Int) {
                device.close()
                fail("error $error")
            }
        }

        private fun captureCallback(device: CameraDevice) = object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(capture: CameraCaptureSession) {
                try {
                    val request = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
                    request.addTarget(session.reader.surface)
                    if (frameRate != null) request.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, frameRate)
                    capture.setRepeatingRequest(request.build(), null, session.handler)
                    _watching.value = true
                    if (debuggable) Log.d(TAG, "camera: watching at ${size.width}x${size.height}, $frameRate fps")
                } catch (e: Exception) {
                    fail("request: $e")
                }
            }

            override fun onConfigureFailed(capture: CameraCaptureSession) = fail("configure failed")
        }
    }

    private companion object {
        const val TAG = "KioMotion"
        const val MIN_WIDTH = 160
        const val FRAME_INTERVAL_MS = 400L
        const val HOLD_MS = 10_000L
        const val RETRY_MS = 30_000L
        const val PERMISSION_POLL_MS = 3_000L
        const val HOLD_CHECK_MS = 1_000L

        /** Debug builds only: after how many pictures the detector's figures are logged. */
        const val TUNING_LOG_FRAMES = 25

        /** The reader's size if the camera names none; it is not opened then. */
        const val FALLBACK_WIDTH = 320
        const val FALLBACK_HEIGHT = 240
        const val READER_IMAGES = 2
    }
}
