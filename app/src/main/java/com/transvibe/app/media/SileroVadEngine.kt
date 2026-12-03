package com.transvibe.app.media

import android.content.Context
import android.content.res.AssetManager
import android.net.Uri
import android.util.Log
import com.transvibe.app.asr.ModelProfiles
import com.transvibe.app.domain.ModelProfile
import com.transvibe.app.domain.SpeechRegion
import com.transvibe.app.domain.VadEngine
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlin.math.sqrt

/** Verified optional Silero model, with the original RMS fallback when unavailable.
 * A pinned Sherpa recognizer is reused across independent PCM windows in a job. */
class SileroVadEngine(private val context: Context? = null) : VadEngine {
    private val store = context?.let { SileroVadModelStore(it) }
    private val _installed = MutableStateFlow(false)
    val installed = _installed.asStateFlow()
    private var session: Any? = null
    private var activeProfile: ModelProfile? = null
    private var activeModified = -1L
    private var failedThisJob = false

    suspend fun refreshModel() = withContext(Dispatchers.IO) {
        _installed.value = store?.isVerified() == true
    }

    suspend fun installModel(uri: Uri?, onProgress: (Long) -> Unit): Result<Unit> {
        val modelStore = store ?: return Result.failure(IllegalStateException("No Android context"))
        return modelStore.install(uri, onProgress) { staged ->
            // Native smoke test before replacement. Use the baseline profile only for validation.
            val vad = createVad(staged, ModelProfiles.WHISPER_TINY)
            vad.javaClass.getMethod("release").invoke(vad)
        }.also { refreshModel() }
    }

    fun isSileroOnnxAvailable(): Boolean = store?.isVerified() == true

    override suspend fun detectSpeechRegions(
        samples16k: FloatArray,
        baseOffsetUs: Long,
        profile: ModelProfile
    ): List<SpeechRegion> = detectWithSource(samples16k, baseOffsetUs, profile).regions

    /** Provenance belongs to this exact window, not an installed-model flag. */
    suspend fun detectWithSource(
        samples16k: FloatArray,
        baseOffsetUs: Long,
        profile: ModelProfile
    ): VadWindowResult {
        if (samples16k.isEmpty()) return VadWindowResult(emptyList(), false)
        val coroutine = currentCoroutineContext()
        val detected = withContext(Dispatchers.Default) {
            synchronized(this@SileroVadEngine) {
                if (failedThisJob) null else try {
                    val file = store?.modelFile
                    if (file == null || !file.isFile) {
                        releaseSession()
                        null
                    } else {
                        if (session == null || activeProfile != profile || activeModified != file.lastModified()) {
                            releaseSession()
                            require(store?.isVerified() == true) { "Silero model SHA-256 mismatch" }
                            session = createVad(file, profile)
                            activeProfile = profile
                            activeModified = file.lastModified()
                            Log.i("TransVibeVAD", "Verified Silero ONNX active")
                        }
                        runSherpaSileroReflection(checkNotNull(session), samples16k, baseOffsetUs, profile) {
                            coroutine.ensureActive()
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    failedThisJob = true
                    releaseSession()
                    Log.w("TransVibeVAD", "Silero unavailable; using RMS fallback", error)
                    null
                } catch (error: LinkageError) {
                    failedThisJob = true
                    releaseSession()
                    Log.w("TransVibeVAD", "Sherpa JNI unavailable; using RMS fallback", error)
                    null
                }
            }
        }
        return if (detected != null) VadWindowResult(detected, true)
        else VadWindowResult(detectEnergyRegions(samples16k, baseOffsetUs, profile), false)
    }

    private fun createVad(file: File, profile: ModelProfile): Any {
        val sileroCfgCls = Class.forName("com.k2fsa.sherpa.onnx.SileroVadModelConfig")
        val vadCfgCls = Class.forName("com.k2fsa.sherpa.onnx.VadModelConfig")
        val vadCls = Class.forName("com.k2fsa.sherpa.onnx.Vad")
        val silero = sileroCfgCls.getDeclaredConstructor().newInstance()
        sileroCfgCls.getMethod("setModel", String::class.java).invoke(silero, file.absolutePath)
        sileroCfgCls.getMethod("setThreshold", Float::class.javaPrimitiveType).invoke(silero, profile.vadThreshold)
        sileroCfgCls.getMethod("setMinSilenceDuration", Float::class.javaPrimitiveType).invoke(silero, profile.vadSilenceMs / 1000f)
        sileroCfgCls.getMethod("setMinSpeechDuration", Float::class.javaPrimitiveType).invoke(silero, profile.vadMinSpeechMs / 1000f)
        sileroCfgCls.getMethod("setWindowSize", Int::class.javaPrimitiveType).invoke(silero, 512)
        sileroCfgCls.getMethod("setMaxSpeechDuration", Float::class.javaPrimitiveType).invoke(silero, profile.maxChunkDurationMs / 1000f)
        val cfg = vadCfgCls.getDeclaredConstructor().newInstance()
        vadCfgCls.getMethod("setSileroVadModelConfig", sileroCfgCls).invoke(cfg, silero)
        vadCfgCls.getMethod("setSampleRate", Int::class.javaPrimitiveType).invoke(cfg, 16000)
        vadCfgCls.getMethod("setNumThreads", Int::class.javaPrimitiveType).invoke(cfg, 1)
        vadCfgCls.getMethod("setProvider", String::class.java).invoke(cfg, "cpu")
        return vadCls.getDeclaredConstructor(AssetManager::class.java, vadCfgCls).newInstance(null, cfg)
    }

    private fun runSherpaSileroReflection(
        vad: Any, samples: FloatArray, baseUs: Long, profile: ModelProfile, checkCancelled: () -> Unit
    ): List<SpeechRegion> {
        val cls = vad.javaClass
        cls.getMethod("reset").invoke(vad)
        val accept = cls.getMethod("acceptWaveform", FloatArray::class.java)
        val empty = cls.getMethod("empty")
        val front = cls.getMethod("front")
        val pop = cls.getMethod("pop")
        val spans = mutableListOf<Pair<Long, Long>>()
        fun drain() {
            while (!(empty.invoke(vad) as Boolean)) {
                checkCancelled()
                val segment = checkNotNull(front.invoke(vad))
                val start = (segment.javaClass.getMethod("getStart").invoke(segment) as Int).toLong()
                val data = segment.javaClass.getMethod("getSamples").invoke(segment) as FloatArray
                spans.add(start to (start + data.size))
                pop.invoke(vad)
            }
        }
        // Sherpa Silero accepts exactly 512 samples at 16 kHz. Zero-pad only the
        // final incomplete window; timestamps are clipped to the real input.
        var offset = 0
        while (offset < samples.size) {
            checkCancelled()
            val end = minOf(offset + 512, samples.size)
            val frame = FloatArray(512)
            samples.copyInto(frame, 0, offset, end)
            accept.invoke(vad, frame)
            drain()
            offset = end
        }
        cls.getMethod("flush").invoke(vad)
        drain()
        return SileroSpeechRegions.plan(spans, samples.size, baseUs, profile.vadPaddingMs, profile.maxChunkDurationMs)
    }

    private fun releaseSession() {
        val old = session
        session = null
        activeProfile = null
        activeModified = -1
        if (old != null) {
            try { old.javaClass.getMethod("release").invoke(old) }
            catch (e: Exception) { Log.w("TransVibeVAD", "VAD release failed", e) }
        }
    }

    private fun detectEnergyRegions(
        samples16k: FloatArray,
        baseOffsetUs: Long,
        profile: ModelProfile
    ): List<SpeechRegion> {
        val frameSamples = 480
        val frameDurationUs = Timebase.samplesToMicros(frameSamples.toLong())
        val silenceFramesNeeded = (profile.vadSilenceMs * 1000L / frameDurationUs).toInt().coerceAtLeast(1)
        val minSpeechUs = profile.vadMinSpeechMs * 1000L
        val maxChunkUs = profile.maxChunkDurationMs * 1000L
        val paddingUs = profile.vadPaddingMs * 1000L

        val regions = mutableListOf<SpeechRegion>()
        var inSpeech = false
        var speechStartUs = baseOffsetUs
        var lastSpeechUs = baseOffsetUs
        var silentFrames = 0
        val energyThreshold = 0.012f * (profile.vadThreshold / 0.5f).coerceIn(0.4f, 1.8f)

        var offset = 0
        while (offset < samples16k.size) {
            val end = (offset + frameSamples).coerceAtMost(samples16k.size)
            var sumSq = 0.0
            for (i in offset until end) {
                val s = samples16k[i]
                sumSq += s * s
            }
            val rms = sqrt(sumSq / (end - offset).coerceAtLeast(1)).toFloat()
            val frameStartUs = baseOffsetUs + Timebase.samplesToMicros(offset.toLong())
            val frameEndUs = baseOffsetUs + Timebase.samplesToMicros(end.toLong())

            if (rms >= energyThreshold) {
                if (!inSpeech) {
                    inSpeech = true
                    speechStartUs = (frameStartUs - paddingUs).coerceAtLeast(baseOffsetUs)
                }
                lastSpeechUs = frameEndUs
                silentFrames = 0
                if (frameEndUs - speechStartUs >= maxChunkUs) {
                    regions.add(SpeechRegion(speechStartUs, frameEndUs, 0.85f))
                    speechStartUs = (frameEndUs - paddingUs).coerceAtLeast(baseOffsetUs)
                }
            } else if (inSpeech) {
                silentFrames++
                if (silentFrames >= silenceFramesNeeded) {
                    val regionEnd = lastSpeechUs + paddingUs
                    if (regionEnd - speechStartUs >= minSpeechUs) {
                        regions.add(SpeechRegion(speechStartUs, regionEnd, 0.80f))
                    }
                    inSpeech = false
                    silentFrames = 0
                }
            }
            offset = end
        }
        if (inSpeech) {
            val endTotalUs = baseOffsetUs + Timebase.samplesToMicros(samples16k.size.toLong())
            if (endTotalUs - speechStartUs >= minSpeechUs) {
                regions.add(SpeechRegion(speechStartUs, endTotalUs, 0.80f))
            }
        }
        return regions
    }

    @Synchronized
    override fun close() {
        releaseSession()
        failedThisJob = false
    }
}
