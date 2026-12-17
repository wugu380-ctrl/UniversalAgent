package ai.universal.agent.voice

import android.content.res.AssetManager
import com.k2fsa.sherpa.onnx.*
import java.io.Closeable

/** One utterance at a time. "Online" in the library name means incremental decoding on CPU. */
internal class LocalAsr(assets: AssetManager, dictate: Boolean) : Closeable {
    private val recognizer = OnlineRecognizer(assets, OnlineRecognizerConfig(
        featConfig = FeatureConfig(sampleRate = HZ, featureDim = 80),
        modelConfig = OnlineModelConfig(
            transducer = OnlineTransducerModelConfig(
                encoder = "speech/asr/encoder.int8.onnx", decoder = "speech/asr/decoder.onnx",
                joiner = "speech/asr/joiner.int8.onnx"
            ),
            tokens = "speech/asr/tokens.txt", provider = "cpu", numThreads = 2, modelType = "zipformer"
        ),
        decodingMethod = "modified_beam_search", maxActivePaths = 4,
        endpointConfig = EndpointConfig(
            rule1 = EndpointRule(false, 8f, 0f),
            rule2 = EndpointRule(true, if (dictate) 2.0f else 1.4f, 0f),
            rule3 = EndpointRule(false, 0f, 90f)
        )
    ))
    private val stream = try { recognizer.createStream() } catch (e: Throwable) {
        recognizer.release()
        throw e
    }
    private var text = ""
    private var ended = false
    fun partial() = text
    fun ended() = ended

    private fun decode() {
        var changed = false
        while (recognizer.isReady(stream)) {
            recognizer.decode(stream)
            changed = true
        }
        if (changed) text = recognizer.getResult(stream).text.trim()
    }

    fun accept(frame: ShortArray) {
        stream.acceptWaveform(FloatArray(frame.size) { frame[it] / 32768f }, HZ)
        decode()
        ended = recognizer.isEndpoint(stream)
    }

    fun finish(): String {
        stream.acceptWaveform(FloatArray(HZ * 6 / 10), HZ)
        stream.inputFinished()
        decode()
        return speechText(recognizer.getResult(stream).text)
    }

    override fun close() {
        try { stream.release() } finally { recognizer.release() }
    }
}
