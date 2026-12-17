package ai.universal.agent.voice

import android.app.Activity
import android.app.Instrumentation
import android.os.Build
import android.os.Bundle
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

/** SDK-emulator-only fixture runner. Samples belong to the test APK, the model to the target APK. */
class AsrProbe : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        val output = StringBuilder("\n")
        val result = try {
            val sdk = listOf("/sdk_", "/sdk/", "/sdk64_").any { it in Build.FINGERPRINT }
            check(sdk && targetContext.packageName == "ai.universal.agent" &&
                context.packageName == "ai.universal.agent.test") { "Requires the SDK emulator and agent test APK" }
            runSamples(output)
            Activity.RESULT_OK
        } catch (error: Throwable) {
            output.appendLine("FAILED " + error.javaClass.simpleName + " " + error.message.orEmpty().take(160))
            Activity.RESULT_CANCELED
        }
        finish(result, Bundle().apply { putString(REPORT_KEY_STREAMRESULT, output.toString()) })
    }

    private fun cases(path: String): List<Pair<String, String>> =
        context.assets.open(path).bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.filter { it.isNotBlank() }.map { line ->
                val name = line.removePrefix("\uFEFF").substringBefore('\t')
                require(name.matches(Regex("""[a-zA-Z0-9_-]+\.wav""")))
                name to line.substringAfter('\t', "")
            }.toList()
        }

    private fun normalize(text: String) = text.filterNot(Char::isWhitespace).lowercase(Locale.ROOT)

    private fun runSamples(out: StringBuilder) {
        val speech = cases("reference.tsv")
        val controls = cases(if ("controls.tsv" in context.assets.list("").orEmpty()) "controls.tsv" else "control.tsv")
        require(speech.size == 30 && speech.all { it.second.isNotBlank() })
        require(controls.size == 2 && controls.all { it.second.isEmpty() })
        val all = speech + controls
        require(all.distinctBy { it.first }.size == all.size)
        var exact = 0
        var normalized = 0
        var partial = 0
        var nonempty = 0
        var quiet = 0
        var quietPartial = 0
        out.appendLine("file\treference\tfinal\tpartial\tendpoint")
        for ((name, expected) in all) {
            val pcm = context.assets.open(name).use { readPcm(it.readBytes()) }
            var interim = false
            var ended = false
            val actual = LocalAsr(targetContext.assets, true).use { asr ->
                while (pcm.hasRemaining()) {
                    val samples = ShortArray(minOf(320, pcm.remaining()))
                    pcm.get(samples)
                    asr.accept(samples)
                    if (asr.partial().isNotBlank()) interim = true
                    ended = asr.ended()
                    if (ended) break
                }
                asr.finish()
            }
            val shown = actual.replace("\r", "\\r").replace("\n", "\\n").replace("\t", "\\t")
            out.appendLine("$name\t$expected\t$shown\t$interim\t$ended")
            if (expected.isEmpty()) {
                if (actual.isEmpty()) quiet++
                if (interim) quietPartial++
            } else {
                if (actual == expected) exact++
                if (normalize(actual) == normalize(expected)) normalized++
                if (actual.isNotBlank()) nonempty++
                if (interim) partial++
            }
        }
        out.appendLine("speech=30 exact=$exact normalized=$normalized nonempty=$nonempty partial=$partial")
        out.appendLine("controls=2 empty=$quiet partial=$quietPartial")
        check(quiet == controls.size) { "Nonempty transcript for silence or noise" }
        check(nonempty > 0) { "No speech decoded" }
    }

    /** RIFF sizes exclude odd-byte padding. Skip metadata, including LIST and JUNK, without decoding it. */
    private fun readPcm(bytes: ByteArray): java.nio.ShortBuffer {
        val input = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        fun tag() = String(ByteArray(4).also { input.get(it) }, Charsets.US_ASCII)
        require(tag() == "RIFF" && input.int == bytes.size - 8 && tag() == "WAVE")
        var format = false
        while (input.remaining() >= 8) {
            val chunk = tag()
            val size = input.int
            require(size in 0..input.remaining())
            val end = input.position() + size
            when (chunk) {
                "fmt " -> {
                    require(size >= 16 && input.short.toInt() == 1 && input.short.toInt() == 1)
                    require(input.int == 16_000 && input.int == 32_000)
                    require(input.short.toInt() == 2 && input.short.toInt() == 16)
                    format = true
                }
                "data" -> {
                    require(format && size > 0 && size % 2 == 0)
                    input.limit(end)
                    return input.asShortBuffer()
                }
            }
            input.position(end + (size and 1))
        }
        error("Missing WAV data")
    }
}
