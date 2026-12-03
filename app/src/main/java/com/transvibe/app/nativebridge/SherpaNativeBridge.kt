package com.transvibe.app.nativebridge

import android.content.res.AssetManager
import java.io.File

/** Pinned Sherpa-ONNX 1.13.5 bridge. Existing ZIP models keep their own adapters. */
object SherpaNativeBridge {
    private const val PREFIX = "com.k2fsa.sherpa.onnx."

    fun isSherpaAarPresent(): Boolean = try {
        Class.forName(PREFIX + "OfflineRecognizer", false, javaClass.classLoader)
        true
    } catch (_: ClassNotFoundException) {
        false
    } catch (_: LinkageError) {
        false
    }

    data class Decoded(val text: String, val language: String?)

    class Session internal constructor(
        private val session: ReusableRecognizerSession<Any, Any, Decoded>
    ) : AutoCloseable {
        fun transcribe(samples: FloatArray, sampleRate: Int): Result<Decoded> =
            runCatching { session.transcribe(samples, sampleRate) }
        override fun close() = session.close()
    }

    /** Locate a single nonempty candidate, refusing ambiguous model bundles. */
    private fun unique(files: List<File>, label: String, predicate: (File) -> Boolean): File {
        val matches = files.filter(predicate)
        require(matches.size == 1 && matches.single().length() > 0L) {
            "MISSING_MODEL_ASSET: Expected one nonempty $label"
        }
        return matches.single()
    }

    fun openSession(
        installedDir: String, isMoonshine: Boolean, threads: Int, languageHint: String?
    ): Result<Session> = runCatching {
        check(isSherpaAarPresent()) { "NATIVE_LIBRARY_NOT_FOUND: sherpa-onnx AAR missing" }
        val dir = File(installedDir)
        require(dir.isDirectory)
        val files = dir.walkTopDown().filter { it.isFile }.toList()
        val tokens = unique(files, "tokens") { it.name == "tokens.txt" }
        val recognizerCls = Class.forName(PREFIX + "OfflineRecognizer")
        val configCls = Class.forName(PREFIX + "OfflineRecognizerConfig")
        val modelCfgCls = Class.forName(PREFIX + "OfflineModelConfig")
        val streamCls = Class.forName(PREFIX + "OfflineStream")
        val modelConfig = modelCfgCls.getDeclaredConstructor().newInstance()
        modelCfgCls.getMethod("setTokens", String::class.java).invoke(modelConfig, tokens.absolutePath)
        modelCfgCls.getMethod("setNumThreads", Int::class.javaPrimitiveType).invoke(modelConfig, threads.coerceAtLeast(1))
        modelCfgCls.getMethod("setProvider", String::class.java).invoke(modelConfig, "cpu")

        if (isMoonshine) {
            val moonCls = Class.forName(PREFIX + "OfflineMoonshineModelConfig")
            val moonCfg = moonCls.getDeclaredConstructor().newInstance()
            val encoder = unique(files, "Moonshine encoder") {
                it.extension == "onnx" && it.name.contains("encode")
            }
            moonCls.getMethod("setEncoder", String::class.java).invoke(moonCfg, encoder.absolutePath)
            val merged = files.filter { it.extension == "onnx" && it.name.contains("merged") && it.name.contains("decode") }
            if (merged.isNotEmpty()) {
                require(merged.size == 1 && merged.single().length() > 0)
                moonCls.getMethod("setMergedDecoder", String::class.java).invoke(moonCfg, merged.single().absolutePath)
            } else {
                val pre = unique(files, "Moonshine preprocessor") { it.extension == "onnx" && it.name.contains("preprocess") }
                val uncached = unique(files, "Moonshine uncached decoder") { it.extension == "onnx" && it.name.contains("uncached") }
                val cached = unique(files, "Moonshine cached decoder") { it.extension == "onnx" && it.name.contains("cached") && !it.name.contains("uncached") }
                moonCls.getMethod("setPreprocessor", String::class.java).invoke(moonCfg, pre.absolutePath)
                moonCls.getMethod("setUncachedDecoder", String::class.java).invoke(moonCfg, uncached.absolutePath)
                moonCls.getMethod("setCachedDecoder", String::class.java).invoke(moonCfg, cached.absolutePath)
            }
            modelCfgCls.getMethod("setMoonshine", moonCls).invoke(modelConfig, moonCfg)
        } else {
            val modelFile = unique(files, "SenseVoice ONNX model") { it.extension == "onnx" || it.extension == "ort" }
            val svCls = Class.forName(PREFIX + "OfflineSenseVoiceModelConfig")
            val svCfg = svCls.getDeclaredConstructor().newInstance()
            svCls.getMethod("setModel", String::class.java).invoke(svCfg, modelFile.absolutePath)
            svCls.getMethod("setLanguage", String::class.java).invoke(svCfg, languageHint ?: "auto")
            modelCfgCls.getMethod("setSenseVoice", svCls).invoke(modelConfig, svCfg)
        }

        val config = configCls.getDeclaredConstructor().newInstance()
        configCls.getMethod("setModelConfig", modelCfgCls).invoke(config, modelConfig)
        configCls.getMethod("setDecodingMethod", String::class.java).invoke(config, "greedy_search")
        // Resolve ABI methods before allocating native resources.
        val create = recognizerCls.getMethod("createStream")
        val accept = streamCls.getMethod("acceptWaveform", FloatArray::class.java, Int::class.javaPrimitiveType)
        val decode = recognizerCls.getMethod("decode", streamCls)
        val result = recognizerCls.getMethod("getResult", streamCls)
        val releaseStream = streamCls.getMethod("release")
        val releaseRec = recognizerCls.getMethod("release")
        val backend = object : RecognizerBackend<Any, Any, Decoded> {
            override fun createStream(recognizer: Any): Any = checkNotNull(create.invoke(recognizer))
            override fun accept(stream: Any, samples: FloatArray, sampleRate: Int) {
                accept.invoke(stream, samples, sampleRate)
            }
            override fun decode(recognizer: Any, stream: Any): Decoded {
                decode.invoke(recognizer, stream)
                val value = checkNotNull(result.invoke(recognizer, stream))
                val text = (value.javaClass.getMethod("getText").invoke(value) as String).trim()
                val lang = (value.javaClass.getMethod("getLang").invoke(value) as? String)
                    ?.trim()?.removePrefix("<|")?.removeSuffix("|>")?.takeIf { it.isNotBlank() }
                return Decoded(text, lang)
            }
            override fun releaseStream(stream: Any) { releaseStream.invoke(stream) }
            override fun releaseRecognizer(recognizer: Any) { releaseRec.invoke(recognizer) }
        }
        val recognizer = recognizerCls.getDeclaredConstructor(AssetManager::class.java, configCls)
            .newInstance(null, config)
        Session(ReusableRecognizerSession(recognizer, backend))
    }

    /** Compatibility helper for any existing one-shot caller; job adapters use openSession. */
    fun transcribeWithSherpaReflection(
        installedDir: String, samples16k: FloatArray, sampleRateHz: Int,
        isMoonshine: Boolean, threads: Int, languageHint: String?
    ): Result<String> = openSession(installedDir, isMoonshine, threads, languageHint).mapCatching { session ->
        session.use { it.transcribe(samples16k, sampleRateHz).getOrThrow().text }
    }
}
