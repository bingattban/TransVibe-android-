package com.transvibe.app.processing

import android.net.Uri
import android.util.Log
import com.transvibe.app.asr.AsrRouter
import com.transvibe.app.asr.ModelProfiles
import com.transvibe.app.diagnostics.ProcessingPerformance
import com.transvibe.app.diagnostics.PerformanceStage
import com.transvibe.app.diagnostics.PerformanceOutcome
import com.transvibe.app.diagnostics.RuntimeDiagnostics
import com.transvibe.app.diagnostics.RuntimeEvent
import com.transvibe.app.domain.AudioDecoder
import com.transvibe.app.domain.AudioSegment
import com.transvibe.app.domain.CacheInvalidationPolicy
import com.transvibe.app.domain.JobState
import com.transvibe.app.domain.ModelDefinition
import com.transvibe.app.domain.ProcessingProgress
import com.transvibe.app.domain.Resampler
import com.transvibe.app.domain.RoutingPolicy
import com.transvibe.app.domain.SessionSnapshot
import com.transvibe.app.domain.SubtitleCue
import com.transvibe.app.domain.TranscriptSegment
import com.transvibe.app.domain.TranslationEngine
import com.transvibe.app.domain.VadEngine
import com.transvibe.app.media.AudioResampler
import com.transvibe.app.media.MediaCodecAudioDecoder
import com.transvibe.app.media.PcmSignalMetrics
import com.transvibe.app.media.BoundaryReconciler
import com.transvibe.app.media.Timebase
import com.transvibe.app.media.SileroVadEngine
import com.transvibe.app.media.VadWindowResult
import com.transvibe.app.models.ModelLifecycleManager
import com.transvibe.app.persistence.JobDao
import com.transvibe.app.persistence.JobEntity
import com.transvibe.app.persistence.TranscriptDao
import com.transvibe.app.persistence.TranscriptSegmentEntity
import com.transvibe.app.persistence.TranslationEntity
import com.transvibe.app.subtitles.HallucinationDetector
import com.transvibe.app.subtitles.SubtitleCueValidator
import com.transvibe.app.translation.TranslationPackManager
import com.transvibe.app.translation.TranslationPipeline
import com.transvibe.app.translation.TranslationPackPreflight
import com.transvibe.app.translation.TranslationReusePolicy
import com.transvibe.app.translation.TranslationRoutingPolicy
import com.transvibe.app.translation.TranslationSourceSelection
import com.transvibe.app.translation.TranslationFailureDiagnostic
import com.transvibe.app.translation.MlKitTranslationEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Shared memory-bounded streaming pipeline.
 * - Enforces MAX_QUEUED_PCM_BYTES backpressure and fixed FloatArray windowing.
 * - Slices audio using VAD speech regions before sending to ASR.
 * - Validates resume eligibility via CacheInvalidationPolicy.
 * - Uses 2-stage TranslationPipeline and refuses COMPLETED if translation fails.
 */
class ProcessingOrchestrator(
    private val decoder: AudioDecoder,
    private val resampler: Resampler,
    private val vadEngine: VadEngine,
    private val asrRouter: AsrRouter,
    private val translationEngine: TranslationEngine,
    private val translationPackManager: TranslationPackManager,
    private val modelLifecycle: ModelLifecycleManager,
    private val jobDao: JobDao,
    private val transcriptDao: TranscriptDao,
    private val resourceSnapshot: () -> ProcessingResourceSnapshot = {
        ProcessingResourceSnapshot(Runtime.getRuntime().availableProcessors())
    },
    private val thermalStatus: () -> Int = { 0 }
) {
    private val operationGate = ProcessingOperationGate()
    private val _progress = MutableStateFlow<ProcessingProgress?>(null)
    val progress: StateFlow<ProcessingProgress?> = _progress.asStateFlow()
    private val _progressivePlayback = MutableStateFlow<ProgressivePlayback?>(null)
    val progressivePlayback: StateFlow<ProgressivePlayback?> = _progressivePlayback.asStateFlow()
    private val playbackDemand = AtomicReference<PlaybackDemand?>(null)

    fun updatePlaybackDemand(jobId: String, positionMs: Long?) {
        if (positionMs == null) {
            playbackDemand.updateAndGet { if (it?.jobId == jobId) null else it }
        } else if (_progressivePlayback.value?.let { it.jobId == jobId && it.running } == true) {
            playbackDemand.set(PlaybackDemand(jobId, PlaybackDemandPolicy.bucket(positionMs)))
        }
    }

    suspend fun runJob(
        mediaUri: Uri,
        mediaTitle: String,
        trackIndex: Int,
        model: ModelDefinition,
        sourceLang: String,
        targetLang: String,
        existingJobId: String? = null
    ): Result<String> = operationGate.run {
        runJobLocked(mediaUri, mediaTitle, trackIndex, model, sourceLang, targetLang, existingJobId)
    }

    private suspend fun runJobLocked(
        mediaUri: Uri,
        mediaTitle: String,
        trackIndex: Int,
        model: ModelDefinition,
        sourceLang: String,
        targetLang: String,
        existingJobId: String?
    ): Result<String> {
        val jobId = existingJobId ?: UUID.randomUUID().toString()
        val startedMs = System.currentTimeMillis()
        _progressivePlayback.value = null
        playbackDemand.set(null)

        RoutingPolicy.resolveLanguageCompatibility(model, sourceLang, targetLang).getOrElse {
            return Result.failure(it)
        }

        val installed = modelLifecycle.records.value[model.modelId]
        val installedPath = installed?.installedPath
            ?: return Result.failure(IllegalStateException("MODEL_NOT_INSTALLED: ${model.physicalFileName}"))

        val configuredProfile = ModelProfiles.forModel(model.modelId)
        val device = resourceSnapshot()
        val resourcePlan = ProcessingResourcePolicy.plan(configuredProfile, model.highMemoryPolicy, device)
        // Keep model quality, version and stored baseline unchanged; cap only job-local threads.
        val profile = configuredProfile.copy(defaultThreads = resourcePlan.threads)
        val thermalPacer = AdaptiveThermalPacer()
        Log.i("TransVibeResources", "model=" + model.modelId +
            " cores=" + device.availableProcessors + " threads=" + resourcePlan.threads +
            " availableRamMb=" + device.availableRamMb + " thermal=" + device.thermalStatus +
            " queueCapacity=" + resourcePlan.queueCapacity)
        RuntimeDiagnostics.record(RuntimeEvent.RESOURCES,
            "job=${RuntimeDiagnostics.job(jobId)} model=${model.modelId} cores=${device.availableProcessors} threads=${resourcePlan.threads}" +
                " availableRamMb=${device.availableRamMb ?: "NA"} thermal=${device.thermalStatus ?: "NA"} queueCapacity=${resourcePlan.queueCapacity}")
        RuntimeDiagnostics.record(RuntimeEvent.JOB_CONFIG,
            "job=${RuntimeDiagnostics.job(jobId)} model=${model.modelId}" +
                " profileVersion=${profile.profileVersion} preprocessingVersion=${WhisperSpeechBatching.preprocessingVersion(profile.modelId)}" +
                " maxChunkMs=${profile.maxChunkDurationMs} vadThreshold=${profile.vadThreshold}" +
                " vadSilenceMs=${profile.vadSilenceMs} vadMinSpeechMs=${profile.vadMinSpeechMs}" +
                " vadPaddingMs=${profile.vadPaddingMs} beamSize=${profile.beamSize} greedy=${profile.greedyOnly}")
        val asrEngine = asrRouter.createEngineFor(model)
        modelLifecycle.acquireLease(model.modelId)

        val telemetry = ProcessingPerformance(
            clockMs = { android.os.SystemClock.elapsedRealtime() },
            pssKb = { android.os.Debug.getPss() },
            thermal = { thermalStatus() }
        )
        var outcome = PerformanceOutcome.FAILED
        try {
            telemetry.sample(force = true)
            val inspection = telemetry.measure(PerformanceStage.INSPECT) {
                decoder.inspect(mediaUri)
            }.getOrElse { return Result.failure(it) }

            val existing = jobDao.getJob(jobId)
            telemetry.setInput(inspection.durationUs / 1000L, existing != null)
            if (existing == null) {
                RoutingPolicy.resolveNewJobLanguageCompatibility(model, sourceLang, targetLang).getOrElse { error ->
                    _progress.value = ProcessingProgress(jobId, JobState.FAILED, "Language selection", 0L,
                        inspection.durationUs / 1000L, System.currentTimeMillis() - startedMs,
                        asrEngine.engineId, model.modelId, warningMessage = error.message)
                    return Result.failure(error)
                }
            }
            var rangeRecovery: RangeRecoverySnapshot? = null
            val resumeFromUs = if (existing != null) {
                val snap = SessionSnapshot(
                    jobId = existing.jobId,
                    mediaUriString = existing.mediaUriString,
                    mediaTitle = existing.mediaTitle,
                    mediaContentFingerprint = existing.mediaFingerprint,
                    selectedAudioTrackIndex = existing.selectedAudioTrackIndex,
                    selectedModelId = existing.selectedModelId,
                    actualEngineId = existing.actualEngineId,
                    actualModelId = existing.actualModelId,
                    modelSha256 = existing.modelSha256,
                    sourceLanguageSetting = existing.sourceLanguageSetting,
                    targetLanguageSetting = existing.targetLanguageSetting,
                    preprocessingVersion = existing.preprocessingVersion,
                    profileVersion = existing.profileVersion
                )
                val validResume = CacheInvalidationPolicy.isTranscriptCacheValid(
                    cached = snap,
                    currentMediaFingerprint = inspection.contentFingerprint,
                    currentTrackIndex = trackIndex,
                    currentModelId = model.modelId,
                    currentModelSha256 = installed.localSha256,
                    currentSourceLang = sourceLang,
                    currentPreprocessingVersion = WhisperSpeechBatching.preprocessingVersion(model.modelId),
                    currentProfileVersion = profile.profileVersion
                )
                // Do not combine an old job's transcript with a different media/model/profile.
                // Leave old data intact; a new job is required to reprocess incompatible input.
                if (!validResume) {
                    val message = "RESUME_INPUT_CHANGED: Start a new job; previous results were kept."
                    _progress.value = ProcessingProgress(
                        jobId, JobState.FAILED, "Recovery incompatible", 0L,
                        inspection.durationUs / 1000L, System.currentTimeMillis() - startedMs,
                        asrEngine.engineId, model.modelId, warningMessage = message
                    )
                    return Result.failure(IllegalStateException(message))
                }
                // Never REPLACE a job with independent receipts. Require the same input and target.
                if (transcriptDao.getVerifiedRanges(jobId).isNotEmpty()) {
                    check(decoder is MediaCodecAudioDecoder && existing.targetLanguageSetting == targetLang &&
                        existing.durationUs == inspection.durationUs && existing.actualEngineId == asrEngine.engineId) {
                        "RANGE_RESUME_REQUIRED: Saved independent ranges were kept."
                    }
                    val snapshot = transcriptDao.readRangeRecoverySnapshot(jobId)
                    VerifiedRangeRecovery.restore(existing, snapshot)
                    rangeRecovery = snapshot
                }
                // A persisted time checkpoint alone cannot prove that any ASR
                // words survived; otherwise a retry jumps to the end again.
                val hasSavedTranscript = validResume && transcriptDao.getSegmentsForJob(jobId)
                    .any { it.originalText.isNotBlank() }
                if (rangeRecovery != null) existing.lastCheckpointUs
                else if (hasSavedTranscript) AsrRecoveryPolicy.resumeCheckpoint(existing.lastCheckpointUs, inspection.durationUs) else 0L
            } else 0L

            // Compatibility was checked above. Only the independently saved watermark
            // and exact translation provenance can restore an early playback prefix.
            val recoveredLive = if (existing != null && existing.liveReadyThroughUs != null) {
                LiveRecoveryPolicy.restore(existing, targetLang, inspection.durationUs,
                    transcriptDao.getSegmentsForJob(jobId),
                    if (targetLang == "ar") transcriptDao.getTranslationsForJob(jobId, targetLang) else emptyList())
            } else null
            val firstSourceIndex = AsrRecoveryPolicy.nextSourceIndex(transcriptDao.maxSavedSourceIndex(jobId))
            val now = System.currentTimeMillis()
            if (rangeRecovery == null) jobDao.upsertJob(
                JobEntity(
                    jobId = jobId,
                    mediaUriString = mediaUri.toString(),
                    mediaTitle = mediaTitle,
                    mediaFingerprint = inspection.contentFingerprint,
                    durationUs = inspection.durationUs,
                    selectedAudioTrackIndex = trackIndex,
                    selectedModelId = model.modelId,
                    actualEngineId = asrEngine.engineId,
                    actualModelId = model.modelId,
                    modelSha256 = installed.localSha256,
                    sourceLanguageSetting = sourceLang,
                    targetLanguageSetting = targetLang,
                    preprocessingVersion = WhisperSpeechBatching.preprocessingVersion(model.modelId),
                    profileVersion = profile.profileVersion,
                    state = JobState.DECODING.name,
                    lastCheckpointUs = resumeFromUs,
                    errorCode = null,
                    errorMessage = null,
                    createdAtMs = existing?.createdAtMs ?: now,
                    updatedAtMs = now,
                    liveReadyThroughUs = recoveredLive?.readyThroughUs
                )
            ) else {
                val old = checkNotNull(existing)
                check(jobDao.updateRangeJob(old.copy(mediaUriString = mediaUri.toString(),
                    mediaTitle = mediaTitle, state = JobState.DECODING.name,
                    updatedAtMs = now, errorCode = null, errorMessage = null)) == 1)
                rangeRecovery = transcriptDao.readRangeRecoverySnapshot(jobId)
            }

            // Fresh, explicitly selected language only. Do not guess an auto-language
            // or prevent recovery/retranslation of saved transcripts.
            if (existing == null) {
                val preflight = telemetry.measure(PerformanceStage.PACK_PREFLIGHT) {
                    TranslationPackPreflight.check(sourceLang, targetLang,
                        translationEngine::isPackInstalled)
                }
                preflight.exceptionOrNull()?.let { error ->
                    jobDao.updateProgress(jobId, JobState.FAILED.name, 0L, System.currentTimeMillis())
                    _progress.value = ProcessingProgress(jobId, JobState.FAILED,
                        TranslationPackPreflight.FAILED_STAGE, 0L, inspection.durationUs / 1000L,
                        System.currentTimeMillis() - startedMs, asrEngine.engineId, model.modelId,
                        warningMessage = error.message)
                    return Result.failure(error)
                }
            }

            telemetry.measure(PerformanceStage.MODEL_OPEN) {
                asrEngine.open(model, installedPath, profile)
            }.getOrElse { err ->
                jobDao.updateProgress(jobId, JobState.FAILED.name, resumeFromUs, System.currentTimeMillis())
                return Result.failure(err)
            }

            if (resampler is AudioResampler) resampler.reset()

            // Restore only the verified saved prefix. The resumed decoder may seek
            // before or after the old ASR checkpoint, so do not extend its live
            // watermark until the ordinary final translation validation succeeds.
            _progressivePlayback.value = if (existing == null) ProgressivePlayback(jobId) else recoveredLive
            var rangeHandoff = rangeRecovery
            rangeRecovery?.let { snapshot ->
                val restored = VerifiedRangeRecovery.restore(snapshot.job, snapshot)
                _progressivePlayback.value = checkNotNull(recoveredLive)
                    .withVerifiedCoverage(restored, snapshot.segments.isNotEmpty())
            }
            var progressiveAvailable = existing == null
            val progressiveSession = TranslationBatchSession(jobId, "progressive")
            val totalAudioMs = inspection.durationUs / 1000L
            val pcmBudget = PcmQueueBudget(resourcePlan.queueCapacity)
            val channel = Channel<ProgressiveWindowItem>(
                capacity = resourcePlan.queueCapacity,
                onUndeliveredElement = { it.close() }
            )
            val decodedFrames = AtomicInteger(0)
            val candidateSegments = AtomicInteger(0)
            val asrCalls = AtomicInteger(0)
            val recognizedSegments = AtomicInteger(0)
            val vadFallbackWindows = AtomicInteger(0)
            val admissionStats = SpeechAdmissionStats()
            val streamingStarted = telemetry.now()

            if (rangeRecovery == null) {
            try {
                coroutineScope {
                val producer = launch(Dispatchers.IO) {
                    val producerStarted = telemetry.now()
                    try {
                    val maxWindowSamples = ProcessingResourcePolicy.MAX_WINDOW_SAMPLES
                    var windowLimit = ProgressivePlayback.windowSamples(existing == null, false, maxWindowSamples)
                    val windowBuf = FloatArray(maxWindowSamples)
                    var windowCount = 0
                    var windowStartUs = resumeFromUs
                    var chunkIdx = firstSourceIndex
                    var lastPriorityPlan: RangeWork? = null

                    val frames = if (decoder is MediaCodecAudioDecoder) {
                        decoder.streamDecodedRange(mediaUri, trackIndex, resumeFromUs, null) { ms ->
                            telemetry.recordElapsed(PerformanceStage.DECODE, ms)
                        }
                    } else decoder.streamDecodedPcm(mediaUri, trackIndex, resumeFromUs)
                    frames.collect { frame ->
                        if (frame.pcm16.isNotEmpty()) decodedFrames.incrementAndGet()
                        val resampled = telemetry.measure(PerformanceStage.RESAMPLE) {
                            resampler.resampleToMono16kFloat(
                                frame.pcm16,
                                frame.sampleRateHz,
                                frame.channelCount
                            )
                        }
                        var offset = 0
                        while (offset < resampled.size) {
                            if (windowCount == 0) {
                                windowStartUs = frame.ptsUs + Timebase.samplesToMicros(offset.toLong())
                            }
                            val copyCount = (windowLimit - windowCount).coerceAtMost(resampled.size - offset)
                            System.arraycopy(resampled, offset, windowBuf, windowCount, copyCount)
                            windowCount += copyCount
                            offset += copyCount

                            if (windowCount >= windowLimit) {
                                dispatchVadSlicedSegments(
                                    pcm = windowBuf.copyOf(windowCount),
                                    baseStartUs = windowStartUs,
                                    profile = profile,
                                    sourceLang = sourceLang,
                                    channel = channel,
                                    pcmBudget = pcmBudget,
                                    candidateSegments = candidateSegments,
                                    vadFallbackWindows = vadFallbackWindows,
                                    admissionStats = admissionStats,
                                    telemetry = telemetry,
                                    jobId = jobId,
                                    nextIndex = {
                                        check(chunkIdx < Int.MAX_VALUE) { "ASR_SOURCE_INDEX_EXHAUSTED" }
                                        chunkIdx++
                                    }
                                )
                                windowCount = 0
                                val baseLimit = ProgressivePlayback.windowSamples(
                                    existing == null, _progressivePlayback.value?.hasCues == true, maxWindowSamples
                                )
                                // A viewer near the publication frontier benefits from
                                // smaller next windows, without reordering ASR or widening PCM.
                                windowLimit = PlaybackDemandPolicy.windowSamples(
                                    baseLimit, _progressivePlayback.value, playbackDemand.get()
                                )
                                // Shadow planning: do not reorder decoding or commit a coverage
                                // interval before the separate range-persistence gate exists.
                                val candidate = PriorityRangeScheduler.previewPriority(
                                    inspection.durationUs, _progressivePlayback.value, playbackDemand.get()
                                )
                                if (candidate != lastPriorityPlan) {
                                    if (candidate != null) Log.d("TransVibePriority",
                                        "rangePlanOnly=true durationUs=" +
                                            (candidate.range.endUs - candidate.range.startUs))
                                    lastPriorityPlan = candidate
                                }
                            }
                        }
                    }

                    if (windowCount > 0) {
                        dispatchVadSlicedSegments(
                            pcm = windowBuf.copyOf(windowCount),
                            baseStartUs = windowStartUs,
                            profile = profile,
                            sourceLang = sourceLang,
                            channel = channel,
                            pcmBudget = pcmBudget,
                            candidateSegments = candidateSegments,
                            vadFallbackWindows = vadFallbackWindows,
                            admissionStats = admissionStats,
                            telemetry = telemetry,
                            jobId = jobId,
                            nextIndex = {
                                        check(chunkIdx < Int.MAX_VALUE) { "ASR_SOURCE_INDEX_EXHAUSTED" }
                                        chunkIdx++
                                    }
                        )
                    }
                    channel.close()
                    } finally {
                        telemetry.record(PerformanceStage.PRODUCER, producerStarted)
                    }
                }

                val consumer = launch(Dispatchers.Default) {
                    var windowHasCues = false
                    for (item in channel) {
                        if (item is ProgressiveWindowItem.WindowEnd) {
                            if (progressiveAvailable) {
                                val previous = _progressivePlayback.value
                                val next = previous?.advance(
                                    item.endUs.coerceAtMost(inspection.durationUs), windowHasCues
                                )
                                if (previous?.hasCues == false && next?.canPlay(0L) == true) {
                                    telemetry.recordFirstPlayable()
                                }
                                if (next != null) {
                                    check(jobDao.saveLiveCoverage(jobId, next.readyThroughUs) == 1) {
                                        "LIVE_JOB_NOT_FOUND"
                                    }
                                }
                                _progressivePlayback.value = next
                            }
                            windowHasCues = false
                            // The consumer owns the last committed window; producer may only
                            // hold uncommitted PCM. Validate the complete snapshot before handoff.
                            val candidate = if (progressiveAvailable && decoder is MediaCodecAudioDecoder)
                                PriorityRangeScheduler.previewPriority(inspection.durationUs,
                                    _progressivePlayback.value, playbackDemand.get()) else null
                            if (candidate != null) {
                                val snapshot = transcriptDao.readRangeRecoverySnapshot(jobId)
                                val valid = try {
                                    VerifiedRangeRecovery.restore(snapshot.job, snapshot)
                                    snapshot.receipts.isEmpty()
                                } catch (_: IllegalArgumentException) {
                                    false
                                }
                                if (valid) {
                                    rangeHandoff = snapshot
                                    producer.cancel()
                                    break
                                }
                            }
                            continue
                        }
                        val seg = (item as ProgressiveWindowItem.Speech).segment
                        try {
                            _progress.value = ProcessingProgress(
                                jobId = jobId,
                                state = JobState.RECOGNIZING,
                                stageLabel = "ASR",
                                processedAudioMs = seg.endUs / 1000L,
                                totalAudioMs = totalAudioMs,
                                elapsedMs = System.currentTimeMillis() - startedMs,
                                actualEngineId = asrEngine.engineId,
                                actualModelId = model.modelId
                            )
                            // Native model initialization can succeed even
                            // when its incoming audio is silent or corrupted.
                            // Record numeric signal levels only; no private PCM
                            // or recognized words ever enter Android logs.
                            val levels = PcmSignalMetrics.analyze(seg.pcmSamples)
                            Log.i(
                                "TransVibeASR",
                                "input segment=${seg.index} samples=${levels.samples} " +
                                    "rmsDbfs=${levels.rmsDbfs} peak=${levels.peak} " +
                                    "finite=${levels.valid} sourceLang=$sourceLang"
                            )
                            RuntimeDiagnostics.record(RuntimeEvent.ASR_INPUT,
                                "job=${RuntimeDiagnostics.job(jobId)} segment=${seg.index} samples=${levels.samples}" +
                                    " rmsDbfs=${if (levels.rmsDbfs.isFinite()) levels.rmsDbfs else "NA"} peak=${levels.peak}" +
                                    " finite=${levels.valid} source=${RuntimeDiagnostics.language(sourceLang)}", detailedOnly = true)
                            check(levels.valid) { "ASR_INVALID_PCM: decoded audio contains non-finite samples" }
                            val cooling = thermalPacer.nextDelayMillis(resourceSnapshot().copy(thermalStatus = thermalStatus()))
                            if (cooling > 0L) delay(cooling)
                            asrCalls.incrementAndGet()
                            telemetry.sample()
                            val res = telemetry.measure(PerformanceStage.ASR) {
                                telemetry.recordAsrInput(seg.pcmSamples.size, seg.sampleRateHz)
                                asrEngine.transcribe(seg, sourceLang).getOrThrow()
                            }
                            telemetry.sample()
                            val recognized = res.segments.filter { it.text.isNotBlank() }
                            recognizedSegments.addAndGet(recognized.size)
                            // Only counts and timings in Android logs: never private transcript text.
                            Log.i("TransVibeASR", "candidate=${seg.index} audioMs=${seg.durationUs / 1000L} results=${recognized.size} inferenceMs=${res.inferenceDurationMs}")
                            RuntimeDiagnostics.record(RuntimeEvent.ASR_RESULT,
                                "job=${RuntimeDiagnostics.job(jobId)} segment=${seg.index} audioMs=${seg.durationUs / 1000L}" +
                                    " results=${recognized.size} inferenceMs=${res.inferenceDurationMs}" +
                                    " detected=${RuntimeDiagnostics.language(res.detectedLanguage)}", detailedOnly = true)
                            val entities = recognized.mapIndexed { order, ts ->
                                TranscriptSegmentEntity(
                                    segmentId = "${jobId}_${seg.index}_$order",
                                    jobId = jobId,
                                    sourceIndex = seg.index,
                                    segmentOrder = order,
                                    startUs = ts.startUs,
                                    endUs = ts.endUs,
                                    originalText = ts.text,
                                    detectedLanguage = ts.language,
                                    engineId = ts.engineId,
                                    modelId = ts.modelId
                                )
                            }
                            telemetry.measure(PerformanceStage.ASR_PERSIST) {
                                transcriptDao.commitAsrSegment(
                                    jobId, JobState.RECOGNIZING.name,
                                    AsrRecoveryPolicy.resumeCheckpoint(seg.endUs, inspection.durationUs),
                                    System.currentTimeMillis(), entities
                                )
                            }
                            // Translate only newly saved rows, using one bounded translator session.
                            // An early translation failure must not discard the remaining ASR.
                            if (progressiveAvailable) {
                                val translated = if (targetLang == "ar" && entities.isNotEmpty()) {
                                    telemetry.measure(PerformanceStage.TRANSLATE) {
                                        translateCachedTranscriptLocked(
                                            jobId, sourceLang, targetLang, reuseSaved = false,
                                            batch = entities, session = progressiveSession,
                                            onSegmentDone = null
                                        )
                                    }
                                } else Result.success(entities.size)
                                if (translated.isSuccess) {
                                    windowHasCues = windowHasCues || entities.any { ent ->
                                        ent.startUs >= 0L && ent.endUs > ent.startUs &&
                                            ent.startUs < inspection.durationUs
                                    }
                                } else {
                                    // Do not expose a prefix containing a failed translation.
                                    // The final pass will retry using the normal validated cache.
                                    progressiveAvailable = false
                                }
                            }
                        } finally {
                            seg.close()
                        }
                    }
                }

                producer.join()
                consumer.join()
                }
            } finally {
                // Releases all queued but undelivered segments, including cancelled sends.
                channel.cancel()
                releaseProgressiveSession(progressiveSession)
                telemetry.record(PerformanceStage.STREAM, streamingStarted)
                telemetry.recordPcm(pcmBudget.peakBytes, pcmBudget.activeBytes)
                telemetry.sample()
                Log.i("TransVibeResources", "peakPcmBytes=" + pcmBudget.peakBytes +
                    " remainingPcmBytes=" + pcmBudget.activeBytes)
            }
            } else {
                channel.cancel()
            }

            // All producer/consumer work has joined and queued PCM is released.
            // Borrow the existing engines exclusively; the saved prefix stays fixed
            // in Room while the independently committed receipts grow.
            val handoff = rangeHandoff
            if (handoff != null) {
                check(pcmBudget.activeBytes == 0) { "RANGE_HANDOFF_PCM_LEAK" }
                val rangeDecoder = decoder as? MediaCodecAudioDecoder
                    ?: error("RANGE_DECODER_UNSUPPORTED")
                val rangeSession = TranslationBatchSession(jobId, "verified_ranges")
                try {
                    val executor = VerifiedRangeExecutor.withDao(asrEngine, vadEngine, rangeSession.pipeline,
                        { language -> if (rangeSession.leasedPacks.add(language)) {
                            translationPackManager.acquirePackLease(language)
                        } }, { System.currentTimeMillis() }, transcriptDao, telemetry)
                    val loop = VerifiedRangeWorkLoop.withExecutor(handoff.job, profile, mediaUri,
                        rangeDecoder, executor, transcriptDao, telemetry)
                    val full = telemetry.measure(PerformanceStage.VERIFIED_RANGES) {
                        withContext(Dispatchers.Default) {
                        loop.run(handoff.job, { playbackDemand.get() }, handoff) { work, coverage ->
                            telemetry.recordCommittedRange(work.kind == RangeWorkKind.PRIORITY,
                                work.range.endUs - work.range.startUs)
                            val previous = checkNotNull(_progressivePlayback.value)
                            _progressivePlayback.value = previous.withVerifiedCoverage(coverage, false)
                            _progress.value = ProcessingProgress(jobId, JobState.RECOGNIZING,
                                if (work.kind == RangeWorkKind.PRIORITY) "Priority range" else "Fill gaps",
                                coverage.ranges.sumOf { it.endUs - it.startUs } / 1000L,
                                totalAudioMs, System.currentTimeMillis() - startedMs,
                                asrEngine.engineId, model.modelId)
                            telemetry.sample()
                            val cooling = thermalPacer.nextDelayMillis(resourceSnapshot().copy(thermalStatus = thermalStatus()))
                            if (cooling > 0L) delay(cooling)
                        }
                    }
                    }
                    check(full.isComplete(inspection.durationUs)) { "RANGE_COVERAGE_INCOMPLETE" }
                } finally {
                    releaseProgressiveSession(rangeSession)
                }
            }

            // Do not enter TRANSLATING or mark COMPLETED without an actual
            // transcript. 41/41s measures processed audio, NOT recognized words.
            val savedTextSegments = transcriptDao.getSegmentsForJob(jobId).count { it.originalText.isNotBlank() }
            val absenceCode = EmptyTranscriptRecovery.classify(
                decodedFrames.get(), candidateSegments.get(), asrCalls.get(), savedTextSegments
            )
            Log.i("TransVibeVAD", admissionStats.summary())
            Log.i("TransVibeASR", "job=${jobId.take(8)} decodedFrames=${decodedFrames.get()} candidates=${candidateSegments.get()} fallbackWindows=${vadFallbackWindows.get()} asrCalls=${asrCalls.get()} recognized=${recognizedSegments.get()} saved=$savedTextSegments result=$absenceCode")
            RuntimeDiagnostics.record(RuntimeEvent.ASR_SUMMARY,
                "job=${RuntimeDiagnostics.job(jobId)} decodedFrames=${decodedFrames.get()} candidates=${candidateSegments.get()}" +
                    " asrCalls=${asrCalls.get()} recognized=${recognizedSegments.get()} saved=$savedTextSegments result=$absenceCode")
            RuntimeDiagnostics.record(RuntimeEvent.VAD_SUMMARY, "job=${RuntimeDiagnostics.job(jobId)} " + admissionStats.summary())
            if (absenceCode != "TRANSCRIPT_AVAILABLE") {
                val message = when (absenceCode) {
                    "AUDIO_NO_PCM" -> "AUDIO_NO_PCM: Audio decoder returned no PCM frames"
                    "VAD_NO_SPEECH" -> "VAD_NO_SPEECH: No speech was detected; check video audio and volume"
                    else -> "ASR_NO_TRANSCRIPT: Whisper did not produce readable words; check model and audio"
                }
                jobDao.updateProgress(jobId, JobState.FAILED.name, resumeFromUs, System.currentTimeMillis())
                _progress.value = ProcessingProgress(
                    jobId, JobState.FAILED, "Audio transcription failed",
                    if (decodedFrames.get() > 0) totalAudioMs else 0L, totalAudioMs, System.currentTimeMillis() - startedMs,
                    asrEngine.engineId, model.modelId, warningMessage = message
                )
                return Result.failure(IllegalStateException(message))
            }

            // E05: Enforce translation success before marking COMPLETED
            if (targetLang == "ar") {
                _progress.value = ProcessingProgress(
                    jobId, JobState.TRANSLATING, "Translation",
                    totalAudioMs, totalAudioMs, System.currentTimeMillis() - startedMs,
                    asrEngine.engineId, model.modelId
                )
                val translationStart = telemetry.now()
                val trRes = try {
                    translateCachedTranscriptLocked(jobId, sourceLang, targetLang, reuseSaved = true) { completed, total ->
                    telemetry.sample()
                    _progress.value = ProcessingProgress(
                        jobId, JobState.TRANSLATING, "Translation $completed/$total",
                        totalAudioMs, totalAudioMs, System.currentTimeMillis() - startedMs,
                        asrEngine.engineId, model.modelId
                    )
                }
                } finally {
                    telemetry.record(PerformanceStage.TRANSLATE, translationStart)
                }
                if (trRes.isFailure) {
                    val error = trRes.exceptionOrNull() ?: IllegalStateException("Translation stage failed")
                    jobDao.updateProgress(jobId, JobState.FAILED.name,
                        handoff?.job?.lastCheckpointUs ?: inspection.durationUs, System.currentTimeMillis())
                    _progress.value = ProcessingProgress(
                        jobId, JobState.FAILED, "Translation failed",
                        totalAudioMs, totalAudioMs, System.currentTimeMillis() - startedMs,
                        asrEngine.engineId, model.modelId,
                        warningMessage = error.message ?: "Translation failed"
                    )
                    return Result.failure(error)
                }
            }

            telemetry.measure(PerformanceStage.FINALIZE) {
            if (handoff != null) {
                transcriptDao.finishVerifiedRangeJob(jobId, System.currentTimeMillis())
            } else {
                if (_progressivePlayback.value != null) {
                    check(jobDao.saveLiveCoverage(jobId, inspection.durationUs) == 1) { "LIVE_JOB_NOT_FOUND" }
                }
                jobDao.updateProgress(jobId, JobState.COMPLETED.name, inspection.durationUs, System.currentTimeMillis())
            }
            }
            _progress.value = ProcessingProgress(
                jobId, JobState.COMPLETED, "Completed",
                totalAudioMs, totalAudioMs, System.currentTimeMillis() - startedMs,
                asrEngine.engineId, model.modelId
            )
            outcome = PerformanceOutcome.COMPLETED
            if (_progressivePlayback.value?.hasCues == true) telemetry.recordFirstPlayable()
            _progressivePlayback.value = _progressivePlayback.value?.finish(inspection.durationUs)
            return Result.success(jobId)
        } catch (ce: CancellationException) {
            outcome = PerformanceOutcome.CANCELLED
            preserveCancellation(ce, { Log.e("TransVibeRecovery", "Cancellation state persistence failed") }) {
                try {
                    asrEngine.cancelActive()
                } finally {
                    val cur = jobDao.getJob(jobId)
                    jobDao.updateProgress(jobId, JobState.INTERRUPTED_RECOVERABLE.name, cur?.lastCheckpointUs ?: 0L, System.currentTimeMillis())
                    _progress.value = ProcessingProgress(
                        jobId, JobState.INTERRUPTED_RECOVERABLE, "Interrupted",
                        (cur?.lastCheckpointUs ?: 0L) / 1000L, (cur?.durationUs ?: 0L) / 1000L,
                        System.currentTimeMillis() - startedMs, asrEngine.engineId, model.modelId,
                        warningMessage = "Processing cancelled. Recognized text is kept for recovery."
                    )
                }
            }
        } catch (t: Throwable) {
            val cur = jobDao.getJob(jobId)
            jobDao.updateProgress(jobId, JobState.FAILED.name, cur?.lastCheckpointUs ?: 0L, System.currentTimeMillis())
            _progress.value = ProcessingProgress(
                jobId, JobState.FAILED, "Processing failed",
                (cur?.lastCheckpointUs ?: 0L) / 1000L, (cur?.durationUs ?: 0L) / 1000L,
                System.currentTimeMillis() - startedMs, asrEngine.engineId, model.modelId,
                warningMessage = t.message ?: "Unexpected processing failure"
            )
            return Result.failure(t)
        } finally {
            _progressivePlayback.value = _progressivePlayback.value?.stop()
            playbackDemand.set(null)
            val cleanupStarted = telemetry.now()
            try {
                try {
                    asrEngine.close()
                } finally {
                    try { vadEngine.close() } finally { modelLifecycle.releaseLease(model.modelId) }
                }
            } catch (t: Throwable) {
                if (outcome == PerformanceOutcome.COMPLETED) outcome = PerformanceOutcome.FAILED
                throw t
            } finally {
                telemetry.record(PerformanceStage.CLEANUP, cleanupStarted)
                telemetry.sample(force = true)
                Log.i("TransVibePerf", "job=${jobId.take(8)} model=${model.modelId} threads=${resourcePlan.threads} " +
                    telemetry.summary(outcome))
                telemetry.stageDetails().forEach { fields ->
                    RuntimeDiagnostics.record(RuntimeEvent.STAGE_SUMMARY,
                        "job=${RuntimeDiagnostics.job(jobId)} " + fields)
                }
                RuntimeDiagnostics.record(RuntimeEvent.PROCESS_END,
                    "job=${RuntimeDiagnostics.job(jobId)} model=${model.modelId} threads=${resourcePlan.threads} " +
                        telemetry.summary(outcome))
            }
        }
    }

    private suspend fun dispatchVadSlicedSegments(
        pcm: FloatArray,
        baseStartUs: Long,
        profile: com.transvibe.app.domain.ModelProfile,
        sourceLang: String,
        channel: Channel<ProgressiveWindowItem>,
        pcmBudget: PcmQueueBudget,
        candidateSegments: AtomicInteger,
        vadFallbackWindows: AtomicInteger,
        admissionStats: SpeechAdmissionStats,
        telemetry: ProcessingPerformance,
        jobId: String,
        nextIndex: () -> Int
    ) {
        val (result, decision) = telemetry.measure(PerformanceStage.VAD) {
            val result = if (vadEngine is SileroVadEngine) {
                vadEngine.detectWithSource(pcm, baseStartUs, profile)
            } else {
                VadWindowResult(vadEngine.detectSpeechRegions(pcm, baseStartUs, profile), false)
            }
            result to SpeechWindowAdmission.plan(pcm, baseStartUs, profile.maxChunkDurationMs, result)
        }
        admissionStats.recordWindow(pcm.size, result.verifiedNative, decision.reason)
        if (decision.reason == SpeechAdmissionReason.RMS_RESCUE ||
            decision.reason == SpeechAdmissionReason.QUIET_NATIVE_RESCUE) {
            vadFallbackWindows.incrementAndGet()
            Log.w("TransVibeASR", "VAD bounded audio rescue: " + decision.reason.name)
        }
        val grouped = WhisperSpeechBatching.group(profile.modelId, decision.regions, profile.maxChunkDurationMs, sourceLang)
        admissionStats.recordGrouping(decision.regions.size, grouped.size)
        RuntimeDiagnostics.record(RuntimeEvent.VAD_WINDOW,
            "job=${RuntimeDiagnostics.job(jobId)} startUs=$baseStartUs samples=${pcm.size}" +
                " native=${result.verifiedNative} reason=${decision.reason.name}" +
                " regions=${decision.regions.size} grouped=${grouped.size}", detailedOnly = true)
        for (region in grouped) {
            val startSample = Timebase.microsToSamples(region.startUs - baseStartUs).toInt().coerceIn(0, pcm.size)
            val endSample = Timebase.microsToSamples(region.endUs - baseStartUs).toInt().coerceIn(startSample, pcm.size)
            if (endSample - startSample < 1600) continue
            val byteSize = (endSample - startSample) * 4
            val lease = pcmBudget.reserve(byteSize)
            try {
                val slice = pcm.copyOfRange(startSample, endSample)
                val seg = AudioSegment(
                    index = nextIndex(),
                    startUs = region.startUs,
                    endUs = region.endUs,
                    pcmSamples = slice,
                    vadConfidence = region.confidence,
                    onRelease = { lease.close() }
                )
                channel.send(ProgressiveWindowItem.Speech(seg))
                candidateSegments.incrementAndGet()
                admissionStats.recordDispatched(slice.size)
            } catch (t: Throwable) {
                // Idempotent lease handles both a failed send and onUndeliveredElement.
                lease.close()
                throw t
            }
        }
        // Include silent windows and trailing silence in the proven prefix.
        // Never advance merely because a later overlapping segment ended.
        channel.send(ProgressiveWindowItem.WindowEnd(baseStartUs + Timebase.samplesToMicros(pcm.size.toLong())))
    }

    /**
     * E04 & E18: Explicit 2-stage translation (src -> en -> ar) reusing Stage 1 English intermediate
     * and never guessing 'en' when source language is unknown.
     */
    suspend fun retranslateCachedTranscript(
        jobId: String,
        sourceLangHint: String,
        targetLang: String = "ar",
        reuseSaved: Boolean = false,
        onSegmentDone: ((Int, Int) -> Unit)? = null
    ): Result<Int> = operationGate.run {
        translateCachedTranscriptLocked(jobId, sourceLangHint, targetLang, reuseSaved, onSegmentDone = onSegmentDone)
    }

    // Called directly from runJobLocked: the outer gate is already held.
    private suspend fun translateCachedTranscriptLocked(
        jobId: String,
        sourceLangHint: String,
        targetLang: String,
        reuseSaved: Boolean,
        batch: List<TranscriptSegmentEntity>? = null,
        session: TranslationBatchSession? = null,
        onSegmentDone: ((Int, Int) -> Unit)?
    ): Result<Int> {
        val entities = batch ?: transcriptDao.getSegmentsForJob(jobId)
        if (entities.isEmpty()) {
            return Result.failure(IllegalStateException("No cached transcript segments for job $jobId"))
        }
        val job = jobDao.getJob(jobId)
        val existingMap = if (reuseSaved) {
            transcriptDao.getTranslationsForJob(jobId, targetLang).associateBy { it.segmentId }
        } else emptyMap()
        var reusedCount = 0
        val pipeline = session?.pipeline ?: TranslationPipeline(translationEngine).also {
            it.attachDiagnostics(jobId, "stored_pass")
        }
        val translationStartedMs = android.os.SystemClock.elapsedRealtime()
        var persistMs = 0L
        val checkpoint = RecoverableCheckpoint<TranslationEntity>(16) { rows ->
            val started = android.os.SystemClock.elapsedRealtime()
            try { transcriptDao.upsertTranslations(rows) } finally {
                persistMs += (android.os.SystemClock.elapsedRealtime() - started).coerceAtLeast(0L)
            }
        }
        val leasedPacks = session?.leasedPacks ?: mutableSetOf<String>()

        try {
            val translatableCount = entities.count { it.originalText.isNotBlank() }
            var translatedCount = 0
            onSegmentDone?.invoke(0, translatableCount)
            for (ent in entities) {
                if (ent.originalText.isBlank()) continue
                val resolvedSrc = TranslationSourceSelection.resolve(sourceLangHint, ent.detectedLanguage)

                val route = TranslationRoutingPolicy.planRoute(resolvedSrc, targetLang)
                val fingerprint = TranslationReusePolicy.fingerprint(job, ent, route)
                val existing = existingMap[ent.segmentId]
                if (TranslationReusePolicy.completed(existing, ent, route, fingerprint)) {
                    reusedCount++
                    translatedCount++
                    onSegmentDone?.invoke(translatedCount, translatableCount)
                    continue
                }
                // Hold leases BEFORE translation: user cannot remove a pack
                // while its ML Kit task is running on another dispatcher.
                val requiredPacks = route.requiredPacks
                for (pack in requiredPacks) {
                    if (leasedPacks.add(pack)) translationPackManager.acquirePackLease(pack)
                }
                val outcome = pipeline.translateSegment(
                    segmentId = ent.segmentId,
                    originalText = ent.originalText,
                    sourceLang = resolvedSrc,
                    targetLang = targetLang,
                    existingEnglishIntermediate = TranslationReusePolicy.intermediate(existing, ent, route, fingerprint)
                )


                checkpoint.append(
                    TranslationEntity(
                        segmentId = ent.segmentId,
                        jobId = jobId,
                        sourceLanguage = outcome.sourceLang,
                        targetLanguage = targetLang,
                        englishIntermediateText = outcome.englishIntermediate,
                        translatedText = outcome.finalArabic,
                        stage1Status = outcome.stage1Status.name,
                        stage2Status = outcome.stage2Status.name,
                        updatedAtMs = System.currentTimeMillis(),
                        inputFingerprint = fingerprint
                    )
                )

                if (!outcome.isFullyComplete) {
                    checkpoint.flush()
                    Log.w("TransVibeTranslation", TranslationFailureDiagnostic.describe(outcome, route))
                    RuntimeDiagnostics.record(RuntimeEvent.TRANSLATION_FAILURE,
                        "job=${RuntimeDiagnostics.job(jobId)} " + TranslationFailureDiagnostic.describe(outcome, route))
                    return Result.failure(IllegalStateException(outcome.errorMessage ?: "Translation failed"))
                }
                translatedCount++
                onSegmentDone?.invoke(translatedCount, translatableCount)
            }
            checkpoint.flush()
            return Result.success(translatedCount)
        } catch (ce: CancellationException) {
            preserveCancellation(ce, { Log.e("TransVibeRecovery", "Translation checkpoint persistence failed") }) {
                checkpoint.flush()
            }
        } finally {
            session?.let {
                it.batchMs += (android.os.SystemClock.elapsedRealtime() - translationStartedMs).coerceAtLeast(0L)
                it.persistMs += persistMs
            }
            if (session == null) {
                try {
                    withContext(NonCancellable) {
                        (translationEngine as? MlKitTranslationEngine)?.releaseIdleTranslators()
                    }
                } finally {
                    leasedPacks.forEach { translationPackManager.releasePackLease(it) }
                    Log.i("TransVibeTranslation", "engineCalls=" + pipeline.engineCalls +
                        " cacheHits=" + pipeline.cacheHits + " persistedReused=" + reusedCount +
                        " elapsedMs=" + (android.os.SystemClock.elapsedRealtime() - translationStartedMs))
                    RuntimeDiagnostics.record(RuntimeEvent.TRANSLATION_SUMMARY,
                        "job=${RuntimeDiagnostics.job(jobId)} phase=stored_pass engineCalls=${pipeline.engineCalls}" +
                            " cacheHits=${pipeline.cacheHits} persistedReused=$reusedCount" +
                            " elapsedMs=${android.os.SystemClock.elapsedRealtime() - translationStartedMs}" +
                            " translationPersistMs=$persistMs " + pipeline.timingFields() + " " + pipeline.qualityFields())
                }
            }
        }
    }

    private inner class TranslationBatchSession(val jobId: String, val phase: String) {
        val pipeline = TranslationPipeline(translationEngine).also { it.attachDiagnostics(jobId, phase) }
        val leasedPacks = mutableSetOf<String>()
        val startedMs = android.os.SystemClock.elapsedRealtime()
        var batchMs = 0L
        var persistMs = 0L
    }

    private suspend fun releaseProgressiveSession(session: TranslationBatchSession) {
        try {
            withContext(NonCancellable) {
                (translationEngine as? MlKitTranslationEngine)?.releaseIdleTranslators()
            }
        } finally {
            session.leasedPacks.forEach { translationPackManager.releasePackLease(it) }
            RuntimeDiagnostics.record(RuntimeEvent.TRANSLATION_SUMMARY,
                "job=${RuntimeDiagnostics.job(session.jobId)} phase=${session.phase} engineCalls=${session.pipeline.engineCalls}" +
                    " cacheHits=${session.pipeline.cacheHits} sessionWallMs=${android.os.SystemClock.elapsedRealtime() - session.startedMs}" +
                    " batchMs=${if (session.phase == "progressive") session.batchMs.toString() else "NA"}" +
                    " translationPersistMs=${if (session.phase == "progressive") session.persistMs.toString() else "NA"} " + session.pipeline.timingFields() + " " + session.pipeline.qualityFields())
        }
    }

    suspend fun loadLiveCues(job: JobEntity, range: LiveSubtitleRange): List<SubtitleCue> {
        val rows = transcriptDao.getLiveRows(job.jobId, job.targetLanguageSetting,
            range.readStartUs, range.readEndUs, LiveSubtitleRange.MAX_ROWS + 1)
        check(rows.size <= LiveSubtitleRange.MAX_ROWS) { "LIVE_SUBTITLE_PAGE_LIMIT" }
        return withContext(Dispatchers.Default) {
            val translationById = rows.associate { it.segment.segmentId to it.liveTranslation }
            val mapped = rows.map { row ->
                val ent = row.segment
                TranscriptSegment(
                    segmentId = ent.segmentId, sourceIndex = ent.sourceIndex,
                    startUs = ent.startUs, endUs = ent.endUs, text = ent.originalText,
                    language = ent.detectedLanguage, engineId = ent.engineId, modelId = ent.modelId
                )
            }
            val reconciled = BoundaryReconciler.reconcile(mapped, job.durationUs)
                .filter { it.endUs > range.startUs && it.startUs < range.endUs }
                .map { cue ->
                    cue.copy(translatedText = translationById[cue.sourceSegmentIds.firstOrNull()])
                }
            // Fail closed rather than unlock a page with untranslated spoken rows.
            check(job.targetLanguageSetting != "ar" || reconciled.all { !it.translatedText.isNullOrBlank() }) {
                "LIVE_SUBTITLE_PAGE_INCOMPLETE"
            }
            SubtitleCueValidator.validate(HallucinationDetector.flagSuspicious(reconciled),
                requireTranslation = job.targetLanguageSetting == "ar")
        }
    }

    suspend fun loadCuesForJob(jobId: String, targetLang: String = "ar"): List<SubtitleCue> {
        val job = jobDao.getJob(jobId) ?: return emptyList()
        val segs = transcriptDao.getSegmentsForJob(jobId)
        val trMap = transcriptDao.getTranslationsForJob(jobId, targetLang).associateBy { it.segmentId }
        val editMap = transcriptDao.getCueEditsForJob(jobId).associateBy { it.cueId }

        val mapped = segs.map { ent ->
            TranscriptSegment(
                segmentId = ent.segmentId,
                sourceIndex = ent.sourceIndex,
                startUs = ent.startUs,
                endUs = ent.endUs,
                text = ent.originalText,
                language = ent.detectedLanguage,
                engineId = ent.engineId,
                modelId = ent.modelId
            )
        }
        val reconciled = BoundaryReconciler.reconcile(mapped, job.durationUs).map { cue ->
            val segId = cue.sourceSegmentIds.firstOrNull()
            val trText = segId?.let { trMap[it]?.translatedText }
            val edit = editMap[cue.cueId]
            cue.copy(
                translatedText = trText,
                userEditedOriginal = edit?.editedOriginal,
                userEditedTranslation = edit?.editedTranslation,
                revision = edit?.revision ?: 1
            )
        }
        val flagged = HallucinationDetector.flagSuspicious(reconciled)
        return SubtitleCueValidator.validate(flagged, requireTranslation = targetLang == "ar")
    }
}
