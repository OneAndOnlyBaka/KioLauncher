// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.assist.wake

import android.content.Context
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/** A microWakeWord model out of the app's assets, run by LiteRT on the processor. */
class LiteRtWakeWordModel(context: Context, word: WakeWord) : WakeWordModel {
    private val interpreter: Interpreter

    init {
        val bytes = context.assets.open("wakeword/${word.id}.tflite").use { it.readBytes() }
        val model = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes)
        model.rewind()
        // One thread is plenty for these small models, and leaves the others to the screen.
        interpreter = Interpreter(model, Interpreter.Options().setNumThreads(1))
        interpreter.allocateTensors()
    }

    override val windows = interpreter.getInputTensor(0).shape()[1]
    private val input = ByteBuffer.allocateDirect(interpreter.getInputTensor(0).numBytes()).order(ByteOrder.nativeOrder())
    private val output = ByteBuffer.allocateDirect(interpreter.getOutputTensor(0).numBytes()).order(ByteOrder.nativeOrder())
    private val inputScale = interpreter.getInputTensor(0).quantizationParams().scale
    private val inputZero = interpreter.getInputTensor(0).quantizationParams().zeroPoint
    private val outputScale = interpreter.getOutputTensor(0).quantizationParams().scale
    private val outputZero = interpreter.getOutputTensor(0).quantizationParams().zeroPoint
    private val inputRange = rangeOf(interpreter.getInputTensor(0).dataType())
    private val outputSigned = interpreter.getOutputTensor(0).dataType() == DataType.INT8

    override fun probability(features: IntArray): Float {
        input.rewind()
        for (value in features) {
            val quantized = (value * FEATURE_SCALE / inputScale + inputZero).roundToInt()
            input.put(quantized.coerceIn(inputRange).toByte())
        }
        input.rewind()
        output.rewind()
        interpreter.run(input, output)
        val raw = output.get(0).toInt()
        return ((if (outputSigned) raw else raw and 0xFF) - outputZero) * outputScale
    }

    override fun close() = interpreter.close()

    private fun rangeOf(type: DataType) = if (type == DataType.INT8) -128..127 else 0..255

    private companion object {
        /** From the whole numbers of [SpeechFeatures] to the scale the models were trained with. */
        const val FEATURE_SCALE = 10f / 256f
    }
}
