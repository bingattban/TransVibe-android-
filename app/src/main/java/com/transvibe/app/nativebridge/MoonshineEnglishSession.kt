package com.transvibe.app.nativebridge

import android.content.res.AssetManager
import com.transvibe.app.models.MoonshineEnglishAssets
import java.io.File

/** Matches the pinned Sherpa 1.13.5 Kotlin ABI. A recognizer is reused per job. */
class MoonshineEnglishSession private constructor(private var recognizer: Any?) : AutoCloseable {
    @Synchronized
    fun transcribe(samples: FloatArray, sampleRate: Int): Result<String> = runCatching {
        require(sampleRate == 16_000 && samples.isNotEmpty())
        val rec = checkNotNull(recognizer) { "Moonshine recognizer closed" }
        val cls = rec.javaClass
        val stream = cls.getMethod("createStream").invoke(rec)
            ?: error("Cannot create Moonshine stream")
        val sc = stream.javaClass
        try {
            sc.getMethod("acceptWaveform", FloatArray::class.java, Int::class.javaPrimitiveType)
                .invoke(stream, samples, sampleRate)
            cls.getMethod("decode", sc).invoke(rec, stream)
            val result = cls.getMethod("getResult", sc).invoke(rec, stream)
                ?: error("No Moonshine result")
            (result.javaClass.getMethod("getText").invoke(result) as String).trim()
        } finally {
            sc.getMethod("release").invoke(stream)
        }
    }

    @Synchronized
    override fun close() {
        val rec = recognizer ?: return
        recognizer = null
        rec.javaClass.getMethod("release").invoke(rec)
    }

    companion object {
        private const val PREFIX = "com.k2fsa.sherpa.onnx."
        fun open(installedRoot: File, threads: Int): Result<MoonshineEnglishSession> = runCatching {
            val assets = MoonshineEnglishAssets.resolve(installedRoot).getOrThrow()
            val modelClass = Class.forName(PREFIX + "OfflineModelConfig")
            val moonClass = Class.forName(PREFIX + "OfflineMoonshineModelConfig")
            val configClass = Class.forName(PREFIX + "OfflineRecognizerConfig")
            val recognizerClass = Class.forName(PREFIX + "OfflineRecognizer")
            val model = modelClass.getDeclaredConstructor().newInstance()
            val moon = moonClass.getDeclaredConstructor().newInstance()
            val names = listOf("setPreprocessor", "setEncoder", "setUncachedDecoder", "setCachedDecoder")
            names.zip(MoonshineEnglishAssets.REQUIRED.take(4)).forEach { (setter, name) ->
                moonClass.getMethod(setter, String::class.java).invoke(moon, File(assets, name).absolutePath)
            }
            modelClass.getMethod("setMoonshine", moonClass).invoke(model, moon)
            modelClass.getMethod("setTokens", String::class.java).invoke(model, File(assets, "tokens.txt").absolutePath)
            modelClass.getMethod("setProvider", String::class.java).invoke(model, "cpu")
            modelClass.getMethod("setNumThreads", Int::class.javaPrimitiveType).invoke(model, threads.coerceIn(1, 4))
            val config = configClass.getDeclaredConstructor().newInstance()
            configClass.getMethod("setModelConfig", modelClass).invoke(config, model)
            configClass.getMethod("setDecodingMethod", String::class.java).invoke(config, "greedy_search")
            // The official constructor takes nullable Android AssetManager AND config.
            val rec = recognizerClass.getDeclaredConstructor(AssetManager::class.java, configClass)
                .newInstance(null, config)
            MoonshineEnglishSession(rec)
        }
    }
}
