// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.setup

import io.github.oneandonlybaka.kiolauncher.sip.DoorStation
import io.github.oneandonlybaka.kiolauncher.backup.kept
import android.content.Context
import android.os.SystemClock
import android.util.Log
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.backup.Backup
import io.github.oneandonlybaka.kiolauncher.backup.BackupFiles
import io.github.oneandonlybaka.kiolauncher.backup.Forgotten
import io.github.oneandonlybaka.kiolauncher.backup.SealedBackup
import io.github.oneandonlybaka.kiolauncher.backup.forget
import io.github.oneandonlybaka.kiolauncher.data.BackgroundSpec
import io.github.oneandonlybaka.kiolauncher.data.BackgroundStore
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.Secrets
import io.github.oneandonlybaka.kiolauncher.data.Settings
import io.github.oneandonlybaka.kiolauncher.mqtt.MqttStatus
import io.github.oneandonlybaka.kiolauncher.mqtt.SignatureCheck
import io.github.oneandonlybaka.kiolauncher.mqtt.SignatureFile
import io.github.oneandonlybaka.kiolauncher.mqtt.SignatureSetup
import io.github.oneandonlybaka.kiolauncher.photos.PhotoAlbum
import io.github.oneandonlybaka.kiolauncher.photos.PhotoUploads
import io.github.oneandonlybaka.kiolauncher.sip.PhoneStatus
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.time.LocalDate
import java.util.Locale
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocketFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * A small web page for the settings of a tablet, so that nobody needs ADB or the on-screen
 * keyboard, and for taking a backup away or putting one back.
 *
 * It is off until somebody switches it on at the tablet, and off again after a restart, after ten
 * minutes without use, after too many wrong codes or by the button on the page. Whoever opens the
 * page needs the code the tablet shows. The connection is encrypted with a certificate the tablet
 * made itself. Browsers do not know it and warn, so the tablet shows its fingerprint to compare.
 * Whoever comes without encryption gets no answer at all, not even the way to the right address.
 */
class SetupServer(
    private val context: Context,
    private val settings: Settings,
    private val secrets: Secrets,
    private val backup: BackupFiles,
    private val background: BackgroundStore,
    private val album: PhotoAlbum,
    uploads: PhotoUploads,
    private val mqttStatus: () -> MqttStatus,
    private val phoneStatus: () -> PhoneStatus,
    private val phoneInstalled: () -> Boolean,
    private val signature: SignatureSetup,
    private val signatureCheck: () -> SignatureCheck?,
    private val offer: () -> SetupOffer,
) {
    /** What the tablet shows while the page can be reached. */
    data class State(val port: Int, val code: String, val addresses: List<String>, val certificate: Shown, val pairingCode: String, val paired: Boolean = false) {
        /** Without the codes, should it ever get into a log. */
        override fun toString() = "State(port=$port)"
    }

    /** How switching the page on ended. */
    enum class Start { On, NoCertificate, PortTaken }

    /** What the tablet and the page tell about the certificate. [own]: somebody uploaded it. */
    data class Shown(val fingerprint: String, val own: Boolean, val until: Instant)

    /** The settings the page stored last; [count] tells two equal saves apart. */
    data class Saved(val count: Int, val config: Config)

    val state = MutableStateFlow<State?>(null)
    val saved = MutableStateFlow<Saved?>(null)

    private val random = SecureRandom()
    private val lock = Any()
    private var socket: ServerSocket? = null
    private var workers: ThreadPoolExecutor? = null

    /** The open connections and when each has to be done; what takes longer is cut off. */
    private val connections = ConcurrentHashMap<Socket, Long>()
    private val certificate = SetupCertificate(context, secrets)
    @Volatile private var identity: Pair<Identity, SSLSocketFactory>? = null
    private var session: String? = null
    private val tries = CodeTries(MAX_FAILURES)

    private val api = SetupApi(ApiTablet(), ::now)

    private val beacon = SetupBeacon(context)

    /** Counts how often the page was switched off, so that one being switched on notices it. */
    private var stops = 0

    /** Held while the certificate is stored, loaded and put to use; taken before [lock]. */
    private val certificateLock = Any()

    /** The save after which the tablet has asked for a missing permission; once is enough. */
    @Volatile var askedAfter = 0

    /** A backup that was sent and waits for the answer whether it may replace everything, with an id of its own. */
    private var waiting: Pair<String, Backup.Content>? = null
    @Volatile private var lastUse = 0L
    private val pages = SetupPages(context, secrets, mqttStatus, phoneStatus, phoneInstalled, signature, signatureCheck)
    private val photos = PhotoPage(context, settings, album, uploads, ::tellTheTablet)

    suspend fun start(): Start {
        val before = synchronized(lock) { stops }
        return withContext(Dispatchers.IO) {
            synchronized(certificateLock) { loadIdentity()?.let { open(it, before) } ?: Start.NoCertificate }
        }
    }

    private fun loadIdentity(): Pair<Identity, SSLSocketFactory>? = runCatching {
        certificate.identity(addresses().map { InetAddress.getByName(it).address }).let { it to it.sslContext().socketFactory }
    }.onFailure { Log.w(TAG, "no certificate for the setup page", it) }.getOrNull()

    /** Uses [uploaded] from the next connection on, or the tablet's own certificate if it is null. */
    private fun useCertificate(uploaded: Identity?) = synchronized(certificateLock) {
        secrets.setSetupIdentity(uploaded?.encode().orEmpty())
        val now = if (state.value == null) null else loadIdentity()
        synchronized(lock) {
            when {
                socket == null -> Unit
                now == null -> stop()
                else -> {
                    identity = now
                    state.value = state.value?.copy(certificate = shown(now.first))
                }
            }
        }
    }

    /** Back to the certificate the tablet made, also while the page is off. */
    suspend fun useTabletCertificate() = withContext(Dispatchers.IO) { useCertificate(null) }

    private fun shown(identity: Identity) = Shown(identity.fingerprint, identity.own, identity.certificate.notAfter.toInstant())

    private fun open(own: Pair<Identity, SSLSocketFactory>, before: Int): Start = synchronized(lock) {
        // Already on, or switched off again while the certificate was being made.
        if (socket != null || stops != before) return Start.On
        val server = ServerSocket()
        runCatching { server.apply { reuseAddress = true; bind(InetSocketAddress(PORT), BACKLOG) } }.onFailure {
            runCatching { server.close() }
            return Start.PortTaken
        }
        socket = server
        identity = own
        session = null
        waiting = null
        val pairing = Pairing({ runBlocking { settings.config.first() }.deviceId }, clock = ::now)
        api.open(pairing)
        tries.reset()
        lastUse = now()
        val waiting = ArrayBlockingQueue<Runnable>(WAITING_REQUESTS)
        val pool = ThreadPoolExecutor(WORKERS, WORKERS, 30, TimeUnit.SECONDS, waiting, ThreadPoolExecutor.AbortPolicy())
        workers = pool
        state.value = State(server.localPort, newCode(), addresses(), shown(own.first), pairing.code)
        Thread({ accept(server, pool) }, "setup-http").apply { isDaemon = true }.start()
        Thread({ watch(server) }, "setup-idle").apply { isDaemon = true }.start()
        // The slow part of the code, before anybody waits for it.
        Thread({ pairing.prepare() }, "setup-pairing").apply { isDaemon = true }.start()
        beacon.start(runBlocking { settings.config.first() }.deviceId, server.localPort)
        Start.On
    }

    fun stop() = synchronized(lock) {
        stops++
        runCatching { socket?.close() }
        // The one that asked for it has been answered by now.
        connections.keys.forEach { runCatching { it.close() } }
        socket = null
        workers?.shutdown()
        workers = null
        session = null
        api.close()
        waiting = null
        if (state.value != null) beacon.stop()
        state.value = null
    }

    private fun fromAnotherDevice(at: InetAddress?, from: InetAddress?, shown: List<String>) =
        // Any address of the tablet's own counts, shown or not: an app can send from the one of another network.
        arrivesFromAnotherDevice(
            at?.hostAddress,
            from?.hostAddress,
            fromHere = from == null || from.isLoopbackAddress || runCatching { NetworkInterface.getByInetAddress(from) }.getOrNull() != null,
            shown,
        )

    private fun accept(server: ServerSocket, pool: ThreadPoolExecutor) {
        while (!server.isClosed) {
            val client = runCatching { server.accept() }.getOrNull() ?: continue
            // The tablet may have slept since, and the one who watches with it.
            if (idle()) {
                runCatching { client.close() }
                synchronized(lock) { if (socket === server) stop() }
                continue
            }
            // The page is for the addresses the tablet shows. Whoever arrives another way (another app on the tablet
            // over localhost, an address reachable from outside) gets no answer, and so no tries at the code either.
            // An app on the tablet can also come by the tablet's address in the network: then it is the sender too.
            if (!fromAnotherDevice(client.localAddress, client.inetAddress, state.value?.addresses.orEmpty())) {
                runCatching { client.close() }
                continue
            }
            // More at once than a person with a browser causes is turned away.
            runCatching { pool.execute { serve(client) } }.onFailure { runCatching { client.close() } }
        }
    }

    /** Goes on while the tablet sleeps, or a page left on in the evening would still be there in the morning. */
    private fun now() = SystemClock.elapsedRealtimeNanos()

    private fun idle() = now() - lastUse > IDLE_NANOS

    /** Switches the page off once nobody has used it for a while. */
    private fun watch(server: ServerSocket) {
        while (!server.isClosed) {
            Thread.sleep(IDLE_CHECK_MS)
            // One that dawdles, be it with the encryption or the answer, would keep others from the page.
            for ((client, until) in connections) if (now() - until > 0) runCatching { client.close() }
            if (idle()) synchronized(lock) { if (socket === server) stop() }
        }
    }

    private fun serve(client: Socket) {
        var after: (() -> Unit)? = null
        runCatching {
            connections[client] = now() + CONNECTION_NANOS
            client.soTimeout = REQUEST_TIMEOUT_MS
            if (!Tls.begins(client, REQUEST_TIMEOUT_MS)) return@runCatching
            val (shown, factory) = identity ?: return@runCatching
            Tls.answer(factory, client).use {
                val request = SetupHttp.read(it.getInputStream(), { head -> streamed(head, client) }) { head -> longest(head, client) }
                val bytes = if (request == null) {
                    SetupHttp.response(HTTP_BAD_REQUEST)
                } else {
                    val (response, then) = if (request.path.startsWith("${SetupApi.BASE}/")) api(request, shown) else answer(request)
                    after = then
                    response
                }
                it.getOutputStream().apply { write(bytes); flush() }
            }
        }
        connections.remove(client)
        runCatching { client.close() }
        after?.invoke()
    }

    /** Only somebody who has entered the code may send whole files. */
    private fun longest(head: HttpRequest, client: Socket): Int {
        val most = if (head.path == SetupApi.RESTORE && api.isPaired(head)) SealedBackup.MAX_FILE else UPLOADS[head.path]?.takeIf { signedIn(head) } ?: return 0
        connections[client] = now() + SetupHttp.MAX_FILE_NANOS + CONNECTION_NANOS
        return most
    }

    /** Many photos at once are too much for the memory, so they are taken over while they arrive. */
    private fun streamed(head: HttpRequest, client: Socket): Long {
        if (head.method != "POST" || head.path != PhotoPage.UPLOAD || !signedIn(head)) return 0
        connections[client] = now() + PhotoPage.MAX_UPLOAD_NANOS
        return PhotoPage.MAX_UPLOAD_BYTES
    }

    private fun signedIn(request: HttpRequest): Boolean =
        synchronized(lock) { session }?.let { same(it, SetupHttp.cookie(request, COOKIE).orEmpty()) } == true

    private fun api(request: HttpRequest, identity: Identity): Pair<ByteArray, (() -> Unit)?> {
        if (api.isPaired(request)) lastUse = now()
        val reply = api.answer(request, identity.fingerprint, identity.own)
        return SetupHttp.response(reply.status, reply.body.toString(), type = "application/json") to (if (reply.off) ::stop else null)
    }

    /** The response, and what is to happen once it has been sent. */
    private fun answer(request: HttpRequest): Pair<ByteArray, (() -> Unit)?> {
        val current = state.value ?: return SetupHttp.response(HTTP_NOT_FOUND) to null
        val signedIn = signedIn(request)
        val section = SetupSection.shown(phoneInstalled()).firstOrNull { it.path == request.path }
        return when {
            request.method == "GET" -> show(request.path, section, signedIn, current) to null
            request.method != "POST" -> SetupHttp.response(HTTP_NOT_FOUND) to null
            !sameOrigin(request) -> SetupHttp.response(HTTP_FORBIDDEN) to null
            request.path == "/login" -> logIn(request, current.code)
            !signedIn -> toStart() to null
            section != null -> save(section, request)
            request.path == "/background" -> takePicture(request) to null
            request.path in PhotoPage.TARGETS -> photos(request) to null
            request.path == "/backup" -> download(request) to null
            request.path == "/restore" -> askToRestore(request) to null
            request.path == "/restore/confirm" -> restore(request) to null
            request.path == SetupPages.SIGNATURE_FILE -> signatureFile() to null
            request.path == SetupPages.SIGNATURE_NEW -> newSignatureKey() to null
            request.path == "/certificate" -> takeCertificate(request) to null
            request.path == "/certificate/reset" -> resetCertificate() to null
            else -> SetupHttp.response(HTTP_NOT_FOUND) to null
        }
    }

    private fun show(path: String, section: SetupSection?, signedIn: Boolean, current: State): ByteArray {
        if (!signedIn) return if (path == "/") SetupHttp.response(HTTP_OK, pages.login(wrong = false)) else toStart()
        lastUse = now()
        return when {
            path == "/" -> page(SetupSection.Connection)
            section != null -> page(section)
            path == "/certificate" -> SetupHttp.response(HTTP_OK, pages.certificate(current.certificate))
            path == PhotoPage.PATH -> SetupHttp.response(HTTP_OK, pages.photos(photos.show()))
            // Where the forms go stays in the address bar; reloading or typing it leads back to the page.
            path in FORM_TARGETS || path in PhotoPage.TARGETS -> toStart()
            else -> SetupHttp.response(HTTP_NOT_FOUND)
        }
    }

    /** A page of the settings with what is stored now, and [notice] or [problem] above it, both already escaped. */
    private fun page(section: SetupSection, notice: String? = null, problem: String? = null): ByteArray {
        val config = runBlocking { settings.config.first() }
        val offer = offer()
        val values = SetupForm.rows(section, config, offer).filterIsInstance<SetupField>().associate { it.name to it.read(config) }
        val missing = if (offer.lacksPermission(config)) pages.text(R.string.setup_web_permission) else null
        return SetupHttp.response(HTTP_OK, pages.form(section, config, offer, values, notice = notice, problem = problem ?: missing))
    }

    private fun takePicture(request: HttpRequest): ByteArray {
        lastUse = now()
        val picture = SetupHttp.file(request, SetupPages.PICTURE_FILE)?.takeIf { it.isNotEmpty() }
        val taken = picture != null && runBlocking {
            background.importLocal(picture).also { ok ->
                if (ok) {
                    settings.update { it.copy(background = BackgroundSpec.LOCAL) }
                    tellTheTablet()
                }
            }
        }
        return if (taken) page(SetupSection.Home, notice = pages.text(R.string.setup_web_saved))
        else page(SetupSection.Home, problem = pages.text(R.string.background_import_failed))
    }

    private fun photos(request: HttpRequest): ByteArray {
        lastUse = now()
        val body = when (request.path) {
            "/photos/album" -> photos.album(request) { signedIn(request) }
            "/photos/source" -> photos.source(request)
            "/photos/delete" -> photos.delete(request)
            else -> photos.upload(request) { signedIn(request) }
        }
        return if (signedIn(request)) SetupHttp.response(HTTP_OK, pages.photos(body)) else toStart()
    }

    private fun takeCertificate(request: HttpRequest): ByteArray {
        lastUse = now()
        // Browsers send a file that was not chosen as an empty one.
        val files = listOf(SetupPages.CERTIFICATE_FILE, SetupPages.KEY_FILE).mapNotNull { SetupHttp.file(request, it) }.filter { it.isNotEmpty() }
        val password = SetupHttp.file(request, SetupPages.CERTIFICATE_PASSWORD)?.let { String(it, Charsets.UTF_8) }.orEmpty()
        val result = CertificateUpload.parse(files, password, Instant.now())
        if (result.identity != null) synchronized(certificateLock) {
            // The page may have been switched off meanwhile; then nothing is changed any more.
            if (!signedIn(request)) return toStart()
            useCertificate(result.identity)
        }
        return certificatePage(SetupPages.reason(result.problem), good = result.identity != null)
    }

    private fun resetCertificate(): ByteArray {
        lastUse = now()
        useCertificate(null)
        return certificatePage(R.string.setup_cert_changed)
    }

    /** The page about the certificate with a word on what has just happened to it. */
    private fun certificatePage(message: Int, good: Boolean = true): ByteArray {
        val now = state.value ?: return SetupHttp.response(HTTP_NOT_FOUND)
        return SetupHttp.response(HTTP_OK, pages.certificate(now.certificate, message, good))
    }

    private fun toStart(): ByteArray = SetupHttp.response(HTTP_SEE_OTHER, headers = listOf("Location: /"))

    /** The file that lets Home Assistant sign: the way the key leaves the tablet by a browser. */
    private fun signatureFile(): ByteArray {
        lastUse = now()
        val text = signature.file(runBlocking { settings.config.first() }) ?: return toStart()
        val headers = listOf("Content-Disposition: attachment; filename=\"${SignatureFile.NAME}\"")
        return SetupHttp.response(HTTP_OK, text, headers, type = "application/octet-stream")
    }

    private fun newSignatureKey(): ByteArray {
        lastUse = now()
        runBlocking { signature.newKey() }
        return page(SetupSection.Connection, notice = pages.text(R.string.setup_web_saved))
    }

    /** A backup, locked with the password that was typed on the page. */
    private fun download(request: HttpRequest): ByteArray {
        lastUse = now()
        val password = SetupHttp.form(request)[SetupPages.BACKUP_PASSWORD].orEmpty()
        if (!SealedBackup.isPassword(password)) return page(SetupSection.Device, problem = pages.text(R.string.backup_password_hint, SealedBackup.MIN_PASSWORD))
        val name = "kiolauncher-${LocalDate.now()}.json"
        val headers = listOf("Content-Disposition: attachment; filename=\"$name\"")
        return SetupHttp.response(HTTP_OK, runBlocking { backup.text(password) }, headers, type = "application/json")
    }

    /** Keeps the backup that was sent and shows what it would do. Nothing is changed yet. */
    private fun askToRestore(request: HttpRequest): ByteArray {
        lastUse = now()
        val found = SetupHttp.file(request, SetupPages.BACKUP_FILE)?.let { backup.look(String(it, Charsets.UTF_8)) }
            ?: return page(SetupSection.Device, problem = pages.text(R.string.backup_unreadable))
        val password = SetupHttp.file(request, SetupPages.BACKUP_PASSWORD)?.let { String(it, Charsets.UTF_8) }.orEmpty()
        val content = runBlocking { backup.open(found, password) }
            ?: return page(SetupSection.Device, problem = pages.text(R.string.backup_wrong_password))
        val id = token()
        // The page may have been switched off meanwhile; then nothing stays behind.
        if (!synchronized(lock) { signedIn(request).also { if (it) waiting = id to content } }) return toStart()
        val config = runBlocking { settings.config.first() }
        val page = pages.restore(id, config.deviceName, content.alarms.size, Backup.newServers(config, content), content.deviceId == config.deviceId, found.sealed)
        return SetupHttp.response(HTTP_OK, page)
    }

    private fun restore(request: HttpRequest): ByteArray {
        lastUse = now()
        val fields = SetupHttp.form(request)
        // Each is used once, and only the one whose question was answered.
        val content = synchronized(lock) {
            waiting?.takeIf { (id, _) -> same(id, fields["id"].orEmpty()) }?.second?.also { waiting = null }
        } ?: return toStart()
        val skipped = runBlocking {
            backup.restore(content, replaces = "replaces" in fields).orEmpty().also { tellTheTablet() }
        }
        val notice = if (skipped.isEmpty()) pages.text(R.string.backup_restored)
        else pages.text(R.string.backup_restored_partly, skipped.joinToString())
        return page(SetupSection.Device, notice = notice)
    }

    /** Settings that are open there start again from what is stored now. */
    private suspend fun tellTheTablet() {
        saved.value = Saved((saved.value?.count ?: 0) + 1, settings.config.first())
    }

    /** Compares the code that was typed with the one the tablet shows, and opens a session if they are the same. */
    private fun logIn(request: HttpRequest, expected: String): Pair<ByteArray, (() -> Unit)?> {
        // The tablet shows it in two groups, and some type the gap as well.
        val code = SetupHttp.form(request)["code"].orEmpty().filterNot(Char::isWhitespace)
        // Counted before it is looked at: tries that arrive together are not more than one after the other would be.
        if (tries.begin() && same(expected, code)) {
            val token = token()
            synchronized(lock) { session = token }
            tries.reset()
            lastUse = now()
            val headers = listOf("Location: /", "Set-Cookie: $COOKIE=$token; Secure; HttpOnly; SameSite=Strict; Path=/")
            return SetupHttp.response(HTTP_SEE_OTHER, headers = headers) to null
        }
        // Guessing is slow, and after a few tries it is over until somebody is at the tablet again.
        Thread.sleep(WRONG_CODE_DELAY_MS)
        return SetupHttp.response(HTTP_FORBIDDEN, pages.login(wrong = true)) to (if (tries.used) ::stop else null)
    }

    private fun save(section: SetupSection, request: HttpRequest): Pair<ByteArray, (() -> Unit)?> {
        lastUse = now()
        val sent = SetupHttp.form(request)
        val offer = offer()
        val config = runBlocking { settings.config.first() }
        // On what is stored by then: Home Assistant may be changing something at the same moment.
        val stored = store { now -> SetupForm.apply(section, now, sent, offer) }
        if (stored.errors.isNotEmpty()) {
            val secrets = SetupForm.SECRETS
            val dropped = secrets.filterTo(HashSet()) { !sent[it].isNullOrEmpty() }
            return SetupHttp.response(HTTP_OK, pages.form(section, config, offer, sent - secrets, stored.errors, dropped)) to null
        }
        val lost = stored.dropped.isNotEmpty()
        // With something still to enter the page stays on, whatever the button said.
        return if (sent["then"] == "off" && !lost) {
            SetupHttp.response(HTTP_OK, pages.message(R.string.setup_web_saved_off)) to ::stop
        } else {
            page(section, notice = pages.text(R.string.setup_web_saved), problem = if (lost) pages.text(R.string.setup_web_secret_dropped) else null) to null
        }
    }

    /** Stores what [change] makes of the settings, or nothing if it has errors; tells the secrets that had to go with their server and were not entered anew. */
    private fun store(change: (Config) -> SetupForm.Result): SetupApi.Stored = runBlocking { secrets.together.withLock { storeNow(change) } }

    private suspend fun storeNow(change: (Config) -> SetupForm.Result): SetupApi.Stored {
        var forgotten = emptySet<Forgotten>()
        var entered = emptyMap<String, String>()
        var errors = emptySet<String>()
        settings.update { now ->
            val result = change(now)
            errors = result.errors
            // Before the new addresses are stored: what was kept for one server must not reach another for a moment.
            forgotten = Forgotten.between(now, result.config).filterTo(HashSet()) { kept(it).value.isNotEmpty() }
            secrets.forget(forgotten)
            entered = result.secrets
            result.config
        }
        // And what was typed only now, or the old server would get it.
        entered[SetupForm.MQTT_PASSWORD]?.let(secrets::setMqttPassword)
        entered[SetupForm.HA_TOKEN]?.let(secrets::setHaToken)
        entered[SetupForm.SIP_PASSWORD]?.let(secrets::setSipPassword)
        for (slot in 1..DoorStation.MAX) entered[SetupForm.doorCameraPassword(slot)]?.let { secrets.setDoorCameraPassword(slot, it) }
        if (errors.isEmpty()) tellTheTablet()
        return SetupApi.Stored(errors, forgotten.filter { kept(it).value.isEmpty() }.mapTo(HashSet(), SetupApi::name))
    }

    /** The launcher as the interface for programs sees it. */
    private inner class ApiTablet : SetupApi.Tablet {
        override fun paired(code: String) = synchronized(lock) {
            lastUse = now()
            // The page may be on again already, with another code.
            state.value = state.value?.let { if (it.pairingCode == code) it.copy(paired = true) else it }
        }
        override fun config() = runBlocking { settings.config.first() }
        override fun offer() = this@SetupServer.offer()
        override fun storedSecrets() = Forgotten.entries.filter { kept(it).value.isNotEmpty() }.mapTo(HashSet(), SetupApi::name)
        override fun change(change: (Config) -> SetupForm.Result) = store(change)
        override fun signature(renew: Boolean): Pair<String, String>? {
            if (renew) runBlocking { signature.newKey() }
            return signature.shared(config())
        }
        override fun photos(source: String, stillPaired: () -> Boolean) = photos.take(source, stillPaired)
        override fun restore(content: Backup.Content, replaces: Boolean, stillPaired: () -> Boolean) = runBlocking { backup.restore(content, replaces, stillPaired).also { tellTheTablet() } }
        override fun homeAssistant() = runBlocking { album.open("") }.let { opened -> opened.failure?.let(SetupStatus::name) ?: "ok" }
        override fun status() = SetupStatus.json(System.currentTimeMillis(), mqttStatus(), phoneStatus(), signature.hasKey, config(), signatureCheck(), offer())
        override fun about() = SetupStatus.about(config(), offer(), signature.topic(config()), context)
    }

    private fun kept(secret: Forgotten) = secrets.kept(secret)

    private fun same(a: String, b: String) = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

    /** Six digits, as the tablet shows them and the login page asks for them. */
    private fun newCode() = "%06d".format(Locale.ROOT, random.nextInt(1_000_000))

    private fun token() = ByteArray(24).also(random::nextBytes).joinToString("") { "%02x".format(Locale.ROOT, it) }

    private fun addresses(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces().asSequence()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.asSequence() }
            .filterIsInstance<Inet4Address>()
            .filter { it.isSiteLocalAddress }
            .mapNotNull { it.hostAddress }
            .toList()
    }.getOrDefault(emptyList())

    companion object {
        /** Always the same, so that a firewall between two networks can let it through. */
        const val PORT = 8765
        private val FORM_TARGETS = setOf(
            "/login", "/background", "/backup", "/restore", "/restore/confirm", "/certificate/reset",
            SetupPages.SIGNATURE_FILE, SetupPages.SIGNATURE_NEW,
        )

        /** What may be sent where: the files, and what the browser writes around them. */
        private val UPLOADS = mapOf(
            "/restore" to SealedBackup.MAX_FILE + 4_096,
            "/background" to 10 * 1024 * 1024 + 4_096,
            "/certificate" to 2 * CertificateUpload.MAX_FILE + 4_096,
        )
        private const val COOKIE = "kio_setup"
        private const val MAX_FAILURES = 5
        private const val IDLE_NANOS = 10L * 60 * 1_000_000_000

        /** For a whole connection, from the first byte to the last. */
        private const val CONNECTION_NANOS = 40L * 1_000_000_000
        private const val TAG = "SetupServer"
        private const val IDLE_CHECK_MS = 10_000L
        private const val REQUEST_TIMEOUT_MS = 10_000
        private const val WRONG_CODE_DELAY_MS = 800L
        private const val WORKERS = 2

        private const val BACKLOG = 8
        private const val WAITING_REQUESTS = 8

        private const val HTTP_OK = 200
        private const val HTTP_SEE_OTHER = 303
        private const val HTTP_BAD_REQUEST = 400
        private const val HTTP_FORBIDDEN = 403
        private const val HTTP_NOT_FOUND = 404
    }
}

/**
 * Whether a connection that arrived [at] one of the tablet's addresses [from] somewhere is one the setup page answers:
 * it came to an address the tablet [shown] and from another device. An app on the tablet arrives over localhost, or
 * by the tablet's address in the network, and is then the sender too.
 */
internal fun arrivesFromAnotherDevice(at: String?, from: String?, fromHere: Boolean, shown: List<String>): Boolean =
    at != null && at in shown && from != null && !fromHere && from !in shown

/** A form post must come from the page itself, not from some other site open in the same browser. */
internal fun sameOrigin(request: HttpRequest): Boolean {
    val origin = request.headers["origin"] ?: return true
    val from = runCatching { URI(origin) }.getOrNull() ?: return false
    return from.scheme == "https" && from.authority != null && from.authority.equals(request.headers["host"], ignoreCase = true)
}

/** How often a code may be tried before somebody has to be at the tablet again. */
internal class CodeTries(private val most: Int) {
    private var count = 0

    /** Whether another code may be looked at. It counts as a wrong one until [reset] says otherwise. */
    @Synchronized
    fun begin(): Boolean = count < most && run { count++; true }

    /** After the right code, and when the page is switched on with a new one. */
    @Synchronized
    fun reset() {
        count = 0
    }

    /** No try is left. */
    val used: Boolean @Synchronized get() = count >= most
}
