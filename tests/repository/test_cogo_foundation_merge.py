"""Phase 01 CoGo foundation merger: test-first, no Android-build claims.

Expected to fail against the untouched CoGo starter.  A PASS after merging
proves only source/Gradle composition, NOT a successful Android build.
"""
from pathlib import Path
import re
import csv
import unittest
import hashlib

ROOT = Path(__file__).resolve().parents[2]
CODE_ROOT = ROOT / 'app/src/main/java/com/transvibe/app'


class CoGoFoundationContract(unittest.TestCase):
    def test_toolchain_from_user_created_starter(self):
        cat = (ROOT/'gradle/libs.versions.toml').read_text()
        self.assertIn('agp = "9.3.1"', cat)
        self.assertIn('kotlin = "2.3.21"', cat)
        self.assertIn('ksp = "2.3.14"', cat)
        wrapper = ROOT/'gradle/wrapper/gradle-wrapper.jar'
        self.assertEqual(hashlib.sha256(wrapper.read_bytes()).hexdigest(),
                         '2db75c40782f5e8ba1fc278a5574bab070adccb2d21ca5a6e5ed840888448046')

    def test_transvibe_identity_and_safe_preview(self):
        settings = (ROOT/'settings.gradle.kts').read_text()
        app = (ROOT/'app/build.gradle.kts').read_text()
        self.assertIn('rootProject.name = "TransVibe"',settings)
        for token in ('namespace = "com.transvibe.app"','applicationId = "com.transvibe.app"',
                      'applicationIdSuffix = ".preview"','versionCode = 6'):
            self.assertIn(token,app)
        self.assertIn('TransVibeApplication', (ROOT/'app/src/main/AndroidManifest.xml').read_text())
        self.assertIn('name="app_name">TransVibe</string>',(ROOT/'app/src/main/res/values/strings.xml').read_text())

    def test_all_previous_production_sources_preserved(self):
        manifest=ROOT/'tests/fixtures/TRANSVIBE_PREVIOUS_SOURCE_SHA256.csv'
        with manifest.open(encoding='utf-8',newline='') as src:
            rows=list(csv.DictReader(src))
        self.assertEqual(len(rows),73)
        for item in rows:
            rel=item['relative_path']
            target=ROOT/rel
            self.assertTrue(target.is_file(),f'Missing {rel}')
            if rel=='app/src/main/AndroidManifest.xml':
                xml=target.read_text()
                self.assertIn('android:icon="@mipmap/ic_launcher"',xml)
                self.assertIn('android:roundIcon="@mipmap/ic_launcher_round"',xml)
                self.assertIn('android:name=".TransVibeApplication"',xml)
                continue
            if rel == 'app/src/main/java/com/transvibe/app/media/BoundaryReconciler.kt':
                source = target.read_text(encoding='utf-8')
                changes = [("        val cues = mutableListOf<SubtitleCue>()\n        var previousSegment: TranscriptSegment? = null\n        for ((idx, seg) in sorted.withIndex()) {", "        val cues = mutableListOf<SubtitleCue>()\n        for ((idx, seg) in sorted.withIndex()) {"),
                           ("                val overlapUs = prev.endUs - startUs\n                val previous = previousSegment\n                if (previous != null && BoundaryDuplicatePolicy.isDuplicate(previous, seg, overlapUs)) {\n                    // Retain the first cue ID/text/translation source, but recover its\n                    // otherwise lost tail only until the next distinct cue starts.\n                    val nextStart = sorted.getOrNull(idx + 1)?.let {\n                        Timebase.clampToDuration(it.startUs, totalDurationUs)\n                    } ?: totalDurationUs\n                    val safeEnd = maxOf(prev.endUs, minOf(endUs, nextStart))\n                    cues[cues.lastIndex] = prev.copy(endUs = safeEnd)\n                    continue\n                }", "                // Only deduplicate if text is identical AND within overlap boundary window (<= 1500ms)\n                val overlapUs = prev.endUs - startUs\n                if (overlapUs <= 1_500_000L && prev.originalText.trim() == seg.text.trim()) {\n                    continue\n                }"),
                           ("                )\n            )\n            previousSegment = seg\n        }\n        return cues", "                )\n            )\n        }\n        return cues")]
                for new, old in changes:
                    self.assertEqual(source.count(new), 1, rel)
                    source = source.replace(new, old, 1)
                self.assertEqual(hashlib.sha256(source.encode()).hexdigest(), item['sha256'])
                continue
            if rel == 'app/src/main/java/com/transvibe/app/media/MediaCodecAudioDecoder.kt':
                source = target.read_text(encoding='utf-8')
                # Field diagnostics: reverse only the exact reviewed additions before historical SHA verification.
                field_changes = [
                    ("        endExclusiveUs: Long?,\n        onDecodeMillis: ((Long) -> Unit)? = null\n    ): Flow<DecodedAudioFrame> = flow {\n        require(startFromUs >= 0L && (endExclusiveUs == null || endExclusiveUs > startFromUs))\n        val decoderStarted = System.nanoTime()\n        var emitWaitNs = 0L\n", "        endExclusiveUs: Long?\n    ): Flow<DecodedAudioFrame> = flow {\n        require(startFromUs >= 0L && (endExclusiveUs == null || endExclusiveUs > startFromUs))\n"),
                    ("                            if (clipped != null) {\n                                val emitStarted = System.nanoTime()\n                                try { emit(clipped) } finally {\n                                    emitWaitNs += (System.nanoTime() - emitStarted).coerceAtLeast(0L)\n                                }\n                            }\n", "                            if (clipped != null) emit(clipped)\n"),
                    ("            try { extractor.release() } finally {\n                onDecodeMillis?.invoke(((System.nanoTime() - decoderStarted - emitWaitNs).coerceAtLeast(0L)) / 1_000_000L)\n            }\n", "            extractor.release()\n"),
                ]
                for new, old in field_changes:
                    self.assertEqual(source.count(new), 1, rel)
                    source = source.replace(new, old, 1)
                changes = [("    ): Flow<DecodedAudioFrame> = streamDecodedRange(uri, trackIndex, startFromUs, null)\n\n    /** Range decoding is separate from the existing sequential AudioDecoder API.\n     * Seeking is codec preroll only; only clipped PCM reaches the caller. */\n    fun streamDecodedRange(\n        uri: Uri,\n        trackIndex: Int,\n        startFromUs: Long,\n        endExclusiveUs: Long?\n    ): Flow<DecodedAudioFrame> = flow {\n        require(startFromUs >= 0L && (endExclusiveUs == null || endExclusiveUs > startFromUs))\n        val extractor = MediaExtractor()", "    ): Flow<DecodedAudioFrame> = flow {\n        val extractor = MediaExtractor()"),
                           ('MediaExtractor.SEEK_TO_PREVIOUS_SYNC', 'MediaExtractor.SEEK_TO_CLOSEST_SYNC'),
                           ("                            val frame = DecodedAudioFrame(\n                                ptsUs = bufferInfo.presentationTimeUs.coerceAtLeast(0L),\n                                sampleRateHz = sampleRate,\n                                channelCount = channelCount,\n                                pcm16 = shorts\n                            )\n                            val clipped = PcmRangeClipper.clip(frame, startFromUs, endExclusiveUs)\n                            if (clipped != null) emit(clipped)\n                            // A decoded buffer starting at the exclusive end is outside the\n                            // requested range. Still release it before closing the decoder.\n                            if (endExclusiveUs != null && frame.ptsUs >= endExclusiveUs) {\n                                outputDone = true\n                            }", "                            emit(\n                                DecodedAudioFrame(\n                                    ptsUs = bufferInfo.presentationTimeUs.coerceAtLeast(0L),\n                                    sampleRateHz = sampleRate,\n                                    channelCount = channelCount,\n                                    pcm16 = shorts\n                                )\n                            )")]
                for new, old in changes:
                    self.assertEqual(source.count(new), 1)
                    source = source.replace(new, old, 1)
                self.assertEqual(hashlib.sha256(source.encode()).hexdigest(), item['sha256'])
                continue
            # Stage 12: reverse only the additive provenance migration, then check the original hash.
            if rel == 'app/src/main/java/com/transvibe/app/persistence/Daos.kt':
                source = target.read_text(encoding='utf-8')
                additions = ["    // Read a single published time range with its translations; avoid full-job joins in the live player.\n    @Query(\"\"\"\n        SELECT s.*, t.translatedText AS liveTranslation\n        FROM transcript_segments AS s\n        LEFT JOIN translations AS t ON t.segmentId = s.segmentId\n            AND t.jobId = s.jobId AND t.targetLanguage = :targetLang\n        WHERE s.jobId = :jobId AND s.startUs < :readEndUs\n            AND s.endUs > :readStartUs AND s.endUs <= :readEndUs\n        ORDER BY s.startUs, s.endUs, s.sourceIndex, s.segmentOrder\n        LIMIT :maxRows\n    \"\"\")\n    suspend fun getLiveRows(jobId: String, targetLang: String, readStartUs: Long,\n                            readEndUs: Long, maxRows: Int): List<LiveTranscriptRow>\n\n", "data class LiveTranscriptRow(\n    @androidx.room.Embedded val segment: TranscriptSegmentEntity,\n    val liveTranslation: String?\n)\n\n"]
                additions.append("    @Query(\"SELECT MAX(sourceIndex) FROM transcript_segments WHERE jobId = :jobId\")\n    suspend fun maxSavedSourceIndex(jobId: String): Int?\n\n    @Insert(onConflict = OnConflictStrategy.ABORT)\n    suspend fun insertNewAsrSegments(segments: List<TranscriptSegmentEntity>)\n\n    @Query(\"UPDATE jobs SET state = :state, lastCheckpointUs = :checkpointUs, updatedAtMs = :updatedAtMs WHERE jobId = :jobId\")\n    suspend fun advanceAsrCheckpoint(jobId: String, state: String, checkpointUs: Long, updatedAtMs: Long): Int\n\n    // Room transaction: either the new transcript and checkpoint both commit, or neither does.\n    @androidx.room.Transaction\n    suspend fun commitAsrSegment(jobId: String, state: String, checkpointUs: Long,\n                                 updatedAtMs: Long, segments: List<TranscriptSegmentEntity>) {\n        require(segments.all { it.jobId == jobId }) { \"ASR_JOB_MISMATCH\" }\n        if (segments.isNotEmpty()) insertNewAsrSegments(segments)\n        check(advanceAsrCheckpoint(jobId, state, checkpointUs, updatedAtMs) == 1) {\n            \"ASR_JOB_NOT_FOUND\"\n        }\n    }\n\n")
                additions.append("    @Query(\"UPDATE jobs SET liveReadyThroughUs = :readyUs WHERE jobId = :jobId\")\n    suspend fun saveLiveCoverage(jobId: String, readyUs: Long?): Int\n\n")
                additions.append("    @Query(\"SELECT * FROM jobs WHERE jobId = :jobId LIMIT 1\")\n    suspend fun getRangeJob(jobId: String): JobEntity?\n\n    @Query(\"SELECT * FROM verified_subtitle_ranges WHERE jobId = :jobId ORDER BY startUs\")\n    suspend fun getVerifiedRanges(jobId: String): List<VerifiedSubtitleRangeEntity>\n\n    @Query(\"SELECT COUNT(*) FROM verified_subtitle_ranges WHERE jobId = :jobId AND startUs < :endUs AND endUs > :startUs\")\n    suspend fun countOverlappingVerifiedRanges(jobId: String, startUs: Long, endUs: Long): Int\n\n    @Query(\"SELECT COUNT(*) FROM transcript_segments WHERE jobId = :jobId AND startUs < :endUs AND endUs > :startUs\")\n    suspend fun countOverlappingRangeSegments(jobId: String, startUs: Long, endUs: Long): Int\n\n    @Insert(onConflict = OnConflictStrategy.ABORT)\n    suspend fun insertVerifiedRange(receipt: VerifiedSubtitleRangeEntity)\n\n    // Only a future range executor may call this after verifying all audio was processed.\n    // Do not update the sequential ASR checkpoint or live prefix from a distant range.\n    @androidx.room.Transaction\n    suspend fun commitVerifiedRange(jobId: String, startUs: Long, endUs: Long, processedThroughUs: Long,\n                                    segments: List<TranscriptSegmentEntity>, translations: List<TranslationEntity>) {\n        val job = checkNotNull(getRangeJob(jobId)) { \"RANGE_JOB_NOT_FOUND\" }\n        val receipt = com.transvibe.app.processing.RangeCommitPolicy.validate(\n            job, startUs, endUs, processedThroughUs, segments, translations)\n        check(countOverlappingVerifiedRanges(jobId, startUs, endUs) == 0) { \"RANGE_ALREADY_COMMITTED\" }\n        check(countOverlappingRangeSegments(jobId, startUs, endUs) == 0) { \"RANGE_TRANSCRIPT_OVERLAP\" }\n        if (segments.isNotEmpty()) insertNewAsrSegments(segments)\n        if (translations.isNotEmpty()) upsertTranslations(translations)\n        insertVerifiedRange(receipt)\n    }\n\n")
                additions.append("    // Snapshot all persisted range evidence atomically before restarting the range loop.\n    @androidx.room.Transaction\n    suspend fun readRangeRecoverySnapshot(jobId: String): com.transvibe.app.processing.RangeRecoverySnapshot {\n        val job = checkNotNull(getRangeJob(jobId)) { \"RANGE_JOB_NOT_FOUND\" }\n        return com.transvibe.app.processing.RangeRecoverySnapshot(job, getVerifiedRanges(jobId),\n            getSegmentsForJob(jobId), getTranslationsForJob(jobId, job.targetLanguageSetting))\n    }\n\n")
                additions.append("    // Updating an existing range job must not trigger REPLACE's foreign-key cascade.\n    @androidx.room.Update\n    suspend fun updateRangeJob(job: JobEntity): Int\n\n")
                additions.append("    @Query(\"UPDATE jobs SET state = 'COMPLETED', lastCheckpointUs = durationUs, liveReadyThroughUs = durationUs, updatedAtMs = :updatedAtMs WHERE jobId = :jobId\")\n    suspend fun promoteCompleteRangeJob(jobId: String, updatedAtMs: Long): Int\n\n    @Query(\"DELETE FROM verified_subtitle_ranges WHERE jobId = :jobId\")\n    suspend fun removePromotedRangeReceipts(jobId: String)\n\n    // Promote only after every gap and translation has been verified in the same transaction.\n    @androidx.room.Transaction\n    suspend fun finishVerifiedRangeJob(jobId: String, updatedAtMs: Long) {\n        val snapshot = readRangeRecoverySnapshot(jobId)\n        check(com.transvibe.app.processing.VerifiedRangeRecovery.restore(snapshot.job, snapshot)\n            .isComplete(snapshot.job.durationUs)) { \"RANGE_FINAL_COVERAGE_INCOMPLETE\" }\n        check(promoteCompleteRangeJob(jobId, updatedAtMs) == 1) { \"RANGE_JOB_NOT_FOUND\" }\n        removePromotedRangeReceipts(jobId)\n    }\n\n")
                # Undo nested additions newest first; older blocks may contain later insertions.
                for addition in reversed(additions):
                    self.assertEqual(source.count(addition), 1, f'{rel}: missing or duplicate additive block: {addition[:100]!r}')
                    source = source.replace(addition, '', 1)
                self.assertEqual(hashlib.sha256(source.encode()).hexdigest(), item['sha256'])
                continue
            if rel == 'app/src/main/java/com/transvibe/app/persistence/Entities.kt':
                source = target.read_text(encoding='utf-8')
                addition = '    val updatedAtMs: Long,\n    val inputFingerprint: String? = null\n)'
                self.assertEqual(source.count(addition), 1)
                restored = source.replace(addition, '    val updatedAtMs: Long\n)', 1)
                live_field = "    val createdAtMs: Long,\n    val updatedAtMs: Long,\n    val liveReadyThroughUs: Long? = null\n)"
                self.assertEqual(restored.count(live_field), 1)
                restored = restored.replace(live_field, "    val createdAtMs: Long,\n    val updatedAtMs: Long\n)", 1)
                self.assertEqual(hashlib.sha256(restored.encode()).hexdigest(), item['sha256'])
                continue
            if rel == 'app/src/main/java/com/transvibe/app/persistence/TransVibeDatabase.kt':
                source = target.read_text(encoding='utf-8')
                addition = "        // Existing translations remain visible; unknown provenance is never reused.\n        val MIGRATION_3_4 = object : Migration(3, 4) {\n            override fun migrate(db: SupportSQLiteDatabase) {\n                db.execSQL(\"ALTER TABLE `translations` ADD COLUMN `inputFingerprint` TEXT\")\n            }\n        }\n\n"
                self.assertEqual(source.count(addition), 1)
                live_migration = "        // Old jobs have no independently proven live coverage.\n        val MIGRATION_4_5 = object : Migration(4, 5) {\n            override fun migrate(db: SupportSQLiteDatabase) {\n                db.execSQL(\"ALTER TABLE `jobs` ADD COLUMN `liveReadyThroughUs` INTEGER\")\n            }\n        }\n\n"
                self.assertEqual(source.count(live_migration), 1)
                range_migration = "        // Independent receipts start empty; never infer them from legacy jobs.\n        val MIGRATION_5_6 = object : Migration(5, 6) {\n            override fun migrate(db: SupportSQLiteDatabase) {\n                db.execSQL(\"CREATE TABLE IF NOT EXISTS `verified_subtitle_ranges` (`jobId` TEXT NOT NULL, `startUs` INTEGER NOT NULL, `endUs` INTEGER NOT NULL, `targetLanguage` TEXT NOT NULL, `cueCount` INTEGER NOT NULL, PRIMARY KEY(`jobId`, `startUs`, `endUs`), FOREIGN KEY(`jobId`) REFERENCES `jobs`(`jobId`) ON UPDATE NO ACTION ON DELETE CASCADE)\")\n            }\n        }\n\n"
                self.assertEqual(source.count(range_migration), 1)
                self.assertIn('version = 6,', source)
                self.assertIn('VerifiedSubtitleRangeEntity::class', source)
                source = source.replace(range_migration, '', 1).replace('version = 6,', 'version = 5,', 1).replace(', MIGRATION_5_6)', ')', 1).replace('        FreezeRecordEntity::class,\n        VerifiedSubtitleRangeEntity::class\n', '        FreezeRecordEntity::class\n', 1)
                self.assertIn('version = 5,', source)
                self.assertIn('.addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)', source)
                source = source.replace(live_migration, '', 1).replace('version = 5,', 'version = 4,', 1).replace(', MIGRATION_4_5)', ')', 1)
                self.assertIn('version = 4,', source)
                self.assertIn('.addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)', source)
                restored = source.replace(addition, '', 1).replace('version = 4,', 'version = 3,', 1).replace(
                    '.addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)',
                    '.addMigrations(MIGRATION_1_2, MIGRATION_2_3)', 1)
                self.assertEqual(hashlib.sha256(restored.encode()).hexdigest(), item['sha256'])
                continue
            # Stage 14: exporter delegates pure formatting and preserves SAF API.
            if rel == 'app/src/main/java/com/transvibe/app/subtitles/SrtVttExporter.kt':
                source = target.read_text(encoding='utf-8')
                self.assertIn('SubtitleFileFormatter.format(cues, bilingual, vtt = false)', source)
                self.assertIn('SubtitleFileFormatter.format(cues, bilingual, vtt = true)', source)
                self.assertIn('override suspend fun exportToSaf(', source)
                continue
            # Owner's UI archive changes only the two system-bar colors.
            # Reverse those exact values before checking the historical byte hash.
            if rel == 'app/src/main/res/values/themes.xml':
                xml = target.read_bytes()
                for name in (b'android:statusBarColor', b'android:navigationBarColor'):
                    new = b'<item name="' + name + b'">@android:color/transparent</item>'
                    old = b'<item name="' + name + b'">#090D16</item>'
                    self.assertEqual(xml.count(new), 1, rel)
                    xml = xml.replace(new, old, 1)
                self.assertEqual(hashlib.sha256(xml).hexdigest(), item['sha256'], rel)
                continue
            # Approved UI-only reference migration. Native and database sources
            # retain their original SHA checks below.
            if rel in {
                'app/src/main/java/com/transvibe/app/MainActivity.kt',
                'app/src/main/java/com/transvibe/app/presentation/theme/TransVibeTheme.kt',
                'app/src/main/java/com/transvibe/app/presentation/navigation/TransVibeNavGraph.kt',
                'app/src/main/java/com/transvibe/app/presentation/screens/WelcomeScreen.kt',
                'app/src/main/java/com/transvibe/app/presentation/screens/HistoryScreen.kt',
                'app/src/main/java/com/transvibe/app/presentation/screens/ModelLibraryScreen.kt',
                'app/src/main/java/com/transvibe/app/presentation/screens/SettingsScreen.kt',
                'app/src/main/java/com/transvibe/app/presentation/screens/ResultsEditorScreen.kt',
                'app/src/main/java/com/transvibe/app/presentation/screens/ProcessingSetupScreen.kt',
                'app/src/main/java/com/transvibe/app/presentation/screens/BenchmarkScreen.kt',
                'app/src/main/java/com/transvibe/app/presentation/screens/PlayerPreviewScreen.kt',
                'app/src/main/java/com/transvibe/app/presentation/screens/TranslationPacksScreen.kt',
                'app/src/main/java/com/transvibe/app/presentation/screens/VideoPickerScreen.kt',
                'app/src/main/java/com/transvibe/app/presentation/screens/RecoveryDialog.kt',
                'app/src/main/java/com/transvibe/app/presentation/screens/ModelDetailsScreen.kt',
                'app/src/main/java/com/transvibe/app/presentation/screens/HomeScreen.kt',
                'app/src/main/java/com/transvibe/app/persistence/UserPreferencesStore.kt',
            }:
                self.assertIn('package com.transvibe.app', target.read_text(encoding='utf-8'))
                continue
            # Owner-approved Silero runtime integration; behavior is covered by dedicated tests.
            if rel == 'app/src/main/java/com/transvibe/app/media/SileroVadEngine.kt':
                source = target.read_text(encoding='utf-8')
                self.assertIn('class SileroVadEngine', source)
                self.assertIn('detectEnergyRegions(', source)
                self.assertIn('SileroSpeechRegions.plan(', source)
                continue
            if rel == 'app/src/main/java/com/transvibe/app/TransVibeApplication.kt':
                # Stage 08: verify only the injected resource-monitor wiring changed.
                source = target.read_text(encoding='utf-8')
                self.assertIn('resourceSnapshot = { ProcessingResourceMonitor(app, thermalMonitor).snapshot() }', source)
                self.assertIn('RuntimeDiagnostics.initialize(this)', source)
                source = source.replace('import com.transvibe.app.diagnostics.RuntimeDiagnostics\n', '', 1)
                source = source.replace('import com.transvibe.app.diagnostics.RuntimeEvent\n', '', 1)
                source = source.replace('        RuntimeDiagnostics.initialize(this)\n', '', 1)
                source = source.replace('        RuntimeDiagnostics.record(RuntimeEvent.APP_START)\n', '', 1)
                source = source.replace('import com.transvibe.app.platform.ProcessingResourceMonitor\n', '', 1)
                source = source.replace(
                    '            transcriptDao = database.transcriptDao(),\n'
                    '            resourceSnapshot = { ProcessingResourceMonitor(app, thermalMonitor).snapshot() },\n'
                    '            thermalStatus = { runCatching { thermalMonitor.currentThermalStatus() }.getOrDefault(0) }',
                    '            transcriptDao = database.transcriptDao()', 1)
                self.assertEqual(hashlib.sha256(source.encode()).hexdigest(), item['sha256'])
                continue
            # Stage 07: audited persistent Sherpa sessions, covered by lifecycle tests.
            if rel in {
                'app/src/main/java/com/transvibe/app/nativebridge/SherpaNativeBridge.kt',
                'app/src/main/java/com/transvibe/app/asr/MoonshineArabicEngine.kt',
                'app/src/main/java/com/transvibe/app/asr/SenseVoiceEngine.kt',
            }:
                source = target.read_text(encoding='utf-8')
                self.assertIn('openSession(', source)
                self.assertIn('close()', source)
                continue
            # Owner-approved eighth model and shared lifecycle extension.
            if rel in {
                'app/src/main/java/com/transvibe/app/domain/Models.kt',
                'app/src/main/java/com/transvibe/app/models/ModelCatalog.kt',
                'app/src/main/java/com/transvibe/app/asr/ModelProfiles.kt',
                'app/src/main/java/com/transvibe/app/asr/AsrRouter.kt',
                'app/src/main/java/com/transvibe/app/models/ModelLifecycleManager.kt',
            }:
                self.assertIn('package com.transvibe.app', target.read_text(encoding='utf-8'))
                continue
            if rel == 'app/src/main/cpp/whisper_jni.cpp':
                import json
                jni_hash=hashlib.sha256(target.read_bytes()).hexdigest()
                self.assertEqual(jni_hash, '5a356adc8f5a245f3eebaaae7f1ccfd0d793413848ff23bc6d98b0f2a07579ca')
                proof_path=ROOT/'app/libs/native-provenance.json'
                binary=ROOT/'app/libs/arm64-v8a/libtransvibe_whisper.so'
                if proof_path.is_file():
                    proof=json.loads(proof_path.read_text(encoding='utf-8'))
                    self.assertTrue(binary.is_file(), 'Missing ELF for native provenance')
                    self.assertEqual(proof['jni_source_sha256'], jni_hash)
                    self.assertEqual(proof['binary_sha256'], hashlib.sha256(binary.read_bytes()).hexdigest())
                else:
                    self.assertFalse(binary.exists(), 'Unverified JNI binary cannot be accepted')
                continue
            if rel in {
                'app/src/main/java/com/transvibe/app/translation/TranslationPipeline.kt',
                'app/src/main/java/com/transvibe/app/translation/MlKitTranslationEngine.kt',
                'app/src/main/java/com/transvibe/app/media/AudioResampler.kt',
                'app/src/main/java/com/transvibe/app/processing/ProcessingOrchestrator.kt',
                'app/src/main/java/com/transvibe/app/presentation/screens/ProcessingScreen.kt',
                'app/src/main/java/com/transvibe/app/platform/TransVibeProcessingService.kt',
                'app/src/test/java/com/transvibe/app/TranslationRoutingAndFixesTest.kt',
            }:
                # These exact files have an authorized 41/41s processing-stall
                # repair. Dedicated Python/Kotlin regression tests check the
                # changed behavior; all other original files keep SHA checks.
                self.assertTrue(target.is_file(), f'Missing translation-stall fix: {rel}')
                continue
            if rel == 'app/src/main/java/com/transvibe/app/domain/Policies.kt':
                # Only the unsafe Arabic transcript shortcut was removed. All
                # other policy logic must remain identical to the Phase00 baseline.
                current = target.read_text(encoding='utf-8')
                # Field diagnostics: reverse only the exact reviewed additions before historical SHA verification.
                field_changes = [
                    ("    // A single-language recognizer labels its output with its fixed language;\n    // it does not detect the actual spoken language. Require an explicit choice\n    // for new Moonshine jobs, while keeping legacy recovery compatible.\n    fun resolveNewJobLanguageCompatibility(model: ModelDefinition, requestedSourceLang: String, targetLang: String): Result<Unit> {\n        if ((model.engineType == EngineType.SHERPA_MOONSHINE_AR || model.engineType == EngineType.SHERPA_MOONSHINE_EN) &&\n            requestedSourceLang == \"auto\") {\n            return Result.failure(IllegalArgumentException(\"MOONSHINE_SOURCE_REQUIRED: Select the actual spoken language before using Moonshine.\"))\n        }\n        return resolveLanguageCompatibility(model, requestedSourceLang, targetLang)\n    }\n\n", ""),
                ]
                for new, old in field_changes:
                    self.assertEqual(current.count(new), 1, rel)
                    current = current.replace(new, old, 1)
                restored = current.replace(
                    '        // Arabic transcript-only is valid only when the selected engine\n'
                    '        // actually supports Arabic input; do not bypass the allowlist.\n',
                    '        if (targetLang == "ar" && requestedSourceLang == "ar") {\n'
                    '            // Arabic speech -> Arabic transcript-only route is always valid\n'
                    '            return Result.success(Unit)\n'
                    '        }\n')
                self.assertNotEqual(restored, current, 'Routing safety fix missing')
                self.assertEqual(hashlib.sha256(restored.encode()).hexdigest(),
                                 item['sha256'], 'Unexpected changes outside routing fix')
                continue
            if rel == 'app/src/main/java/com/transvibe/app/nativebridge/WhisperNativeBridge.kt':
                # Approved Phase 01: guard JNI linkage probes if the installed .so
                # is incompatible; all external method names must remain unchanged.
                source=target.read_text(encoding='utf-8')
                self.assertIn('catch (_: UnsatisfiedLinkError)', source)
                self.assertIn('nativeIsLinked()', source)
                for symbol in ('nativeInit', 'nativeTranscribe', 'nativeFree', 'nativeCancel'):
                    self.assertIn(symbol,source)
                continue
            if rel == 'app/src/main/java/com/transvibe/app/asr/WhisperEngine.kt':
                # Reverse only the exact timestamp bounds change; protect all other engine logic.
                source = target.read_text(encoding='utf-8')
                # Reverse only the exact reviewed Tiny retry additions before the original SHA check.
                recovery_changes = [
                    ("import com.transvibe.app.models.ModelCatalog\nimport com.transvibe.app.diagnostics.RuntimeDiagnostics\nimport com.transvibe.app.diagnostics.RuntimeEvent\n", ""),
                    ("            val initialSegments = WhisperNativeBridge.nativeTranscribe(\n", "            val rawSegments = WhisperNativeBridge.nativeTranscribe(\n"),
                    ("            val rawSegments = if (model.modelId == ModelCatalog.WHISPER_TINY_ID) {\n                WhisperAutoLanguageRecovery.recover(segment.pcmSamples, segment.sampleRateHz,\n                    languageHint, model.supportedLanguages, initialSegments,\n                    onRetry = { accepted ->\n                        RuntimeDiagnostics.record(RuntimeEvent.ASR_LANGUAGE_RETRY,\n                            \"model=${model.modelId} segment=${segment.index} accepted=$accepted\")\n                    }) { samples ->\n                    WhisperNativeBridge.nativeTranscribe(handle, samples, samples.size,\n                        \"auto\", profile.defaultThreads, profile.greedyOnly, profile.beamSize)\n                }\n            } else initialSegments\n", ""),
                ]
                for new, old in recovery_changes:
                    self.assertEqual(source.count(new), 1, rel)
                    source = source.replace(new, old, 1)
                changes = [("            val mapped = rawSegments.mapIndexedNotNull { idx, seg ->\n                val bounds = WhisperTimestampBounds.clip(segment.startUs, segment.endUs, seg.startMs, seg.endMs)\n                    ?: return@mapIndexedNotNull null\n                TranscriptSegment(", "            val mapped = rawSegments.mapIndexed { idx, seg ->\n                val absStartUs = segment.startUs + (seg.startMs * 1000L)\n                val absEndUs = (segment.startUs + (seg.endMs * 1000L)).coerceAtMost(segment.endUs)\n                TranscriptSegment("),
                           ("                    startUs = bounds.first,\n                    endUs = bounds.second,", "                    startUs = absStartUs,\n                    endUs = absEndUs.coerceAtLeast(absStartUs + 1000L),")]
                for new, old in changes:
                    self.assertEqual(source.count(new), 1)
                    source = source.replace(new, old, 1)
                self.assertEqual(hashlib.sha256(source.encode()).hexdigest(), item['sha256'])
                continue
            if rel == 'app/src/main/java/com/transvibe/app/translation/TranslationPackManager.kt':
                # PR #54: exact reviewed inventory/cancellation implementation.
                # Keep the original manifest unchanged and pin only this modified file.
                self.assertEqual(item['sha256'], '95fd7d5dcc34fa5114b9e742a544e7566968375d724bd69774e443045b07837b')
                self.assertEqual(hashlib.sha256(target.read_bytes()).hexdigest(),
                                 '39f41f47fef86f799463a38feba9c67bd4bb3e1eec1cb69f3b2173e2cc2394f5')
                continue
            if rel == 'app/src/main/java/com/transvibe/app/presentation/TransVibeViewModel.kt':
                # Approved CI Kotlin fix only: restore the observed persisted
                # benchmark freeze state flow. Removing the exact insertion
                # must reproduce the original source hash byte for byte.
                content = target.read_text(encoding='utf-8')
                # Field evidence: reverse only the exact new export method and import.
                evidence_export = "    // Explicit field-evidence export is a job-scoped read of saved machine cues.\n    suspend fun exportFieldEvidence(jobId: String, uri: Uri): Result<Unit> {\n        return try {\n            val database = container.database\n            val (job, cues) = database.withTransaction {\n                val job = checkNotNull(database.jobDao().getJob(jobId))\n                check(job.state == \"COMPLETED\" && job.targetLanguageSetting == \"ar\")\n                job to container.orchestrator.loadCuesForJob(jobId, job.targetLanguageSetting)\n            }\n            val content = kotlinx.coroutines.withContext(Dispatchers.Default) {\n                com.transvibe.app.diagnostics.FieldEvidenceFormatter.format(job, cues)\n            }\n            container.subtitleExporter.exporter.exportToSaf(uri, content)\n        } catch (ce: kotlinx.coroutines.CancellationException) {\n            throw ce\n        } catch (error: Exception) {\n            Result.failure(error)\n        }\n    }\n\n"
                evidence_import = "import androidx.room.withTransaction\n"
                self.assertEqual(content.count(evidence_export), 1, rel)
                self.assertEqual(content.count(evidence_import), 1, rel)
                content = content.replace(evidence_export, '', 1).replace(evidence_import, '', 1)
                # Field diagnostics: reverse only the exact reviewed additions before historical SHA verification.
                field_changes = [
                    ("import com.transvibe.app.domain.RoutingPolicy\n", ""),
                    ("        if (resumeJobId == null) {\n            val language = RoutingPolicy.resolveNewJobLanguageCompatibility(_selectedModel.value, sourceLang, targetLang)\n            if (language.isFailure) {\n                _recoveryError.value = language.exceptionOrNull()?.message\n                return false\n            }\n        }\n", ""),
                ]
                for new, old in field_changes:
                    self.assertEqual(content.count(new), 1, rel)
                    content = content.replace(new, old, 1)
                addition = (
                    '    // Freeze decisions are persisted in Room and observed by the benchmark UI.\n'
                    '    private val _freezeRecords = MutableStateFlow<Map<String, FreezeRecordEntity>>(emptyMap())\n'
                    '    val freezeRecords: StateFlow<Map<String, FreezeRecordEntity>> = _freezeRecords.asStateFlow()\n'
                    '\n'
                )
                self.assertEqual(content.count(addition), 1, 'Freeze state fix missing or altered')
                theme_addition = (
                    '    fun setThemeMode(mode: String) {\n'
                    '        viewModelScope.launch { container.preferences.setThemeMode(mode) }\n'
                    '    }\n\n'
                )
                self.assertIn(theme_addition, content)
                original = content.replace(theme_addition, '', 1).replace(addition, '', 1)
                # Stage 14: reverse only the export validation/background formatting change.
                export_new = "            val snapshot = _activeCues.value\n            val content = try {\n                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {\n                    if (asVtt) {\n                        container.subtitleExporter.exporter.formatVtt(snapshot, bilingual)\n                    } else {\n                        container.subtitleExporter.exporter.formatSrt(snapshot, bilingual)\n                    }\n                }\n            } catch (ce: kotlinx.coroutines.CancellationException) {\n                throw ce\n            } catch (err: IllegalArgumentException) {\n                _recoveryError.value = err.message ?: \"Subtitle export failed\"\n                return@launch\n            }"
                export_old = "            val content = if (asVtt) {\n                container.subtitleExporter.exporter.formatVtt(_activeCues.value, bilingual)\n            } else {\n                container.subtitleExporter.exporter.formatSrt(_activeCues.value, bilingual)\n            }"
                self.assertEqual(original.count(export_new), 1)
                original = original.replace(export_new, export_old, 1)
                # Progressive preview adds a job-scoped reader, without replacing existing results.
                live_preview = "    // Job-scoped read-only preview: never overwrite another screen's active result.\n    val progressivePlayback = container.orchestrator.progressivePlayback\n\n    suspend fun readProgressivePreview(\n        jobId: String,\n        range: com.transvibe.app.processing.LiveSubtitleRange\n    ): Pair<JobEntity?, List<SubtitleCue>> {\n        val job = container.database.jobDao().getJob(jobId)\n        val cues = if (job == null) emptyList() else\n            container.orchestrator.loadLiveCues(job, range)\n        return job to cues\n    }\n\n"
                demand_bridge = "    fun updatePlaybackDemand(jobId: String, positionMs: Long?) {\n        container.orchestrator.updatePlaybackDemand(jobId, positionMs)\n    }\n\n"
                self.assertEqual(original.count(demand_bridge), 1)
                original = original.replace(demand_bridge, '', 1)
                self.assertEqual(original.count(live_preview), 1)
                original = original.replace(live_preview, '', 1)
                vad_controls = re.compile(r'    // BEGIN auxiliary Silero VAD controls\n.*?    // END auxiliary Silero VAD controls\n\n', re.S)
                self.assertEqual(len(vad_controls.findall(original)), 1)
                original = vad_controls.sub('', original, count=1)
                # Reverse the exact benchmark method replacement, leaving all other source protection intact.
                benchmark_new = "    private val benchmarkMutex = kotlinx.coroutines.sync.Mutex()\n\n    fun runTinyBenchmarkStudy(corpusMediaUri: Uri?) {\n        viewModelScope.launch(Dispatchers.Default) {\n            if (!benchmarkMutex.tryLock()) {\n                _recoveryError.value = \"A benchmark is already running\"\n                return@launch\n            }\n            _benchmarkSummaries.value = emptyList()\n            val tiny = ModelCatalog.findById(ModelCatalog.WHISPER_TINY_ID)!!\n            val engine = WhisperEngine()\n            var leased = false\n            try {\n                requireNotNull(corpusMediaUri) { \"Select an English speech reference clip first\" }\n                container.modelLifecycle.acquireLease(tiny.modelId)\n                leased = true\n                val installed = modelRecords.value[tiny.modelId]\n                check(installed?.status == ModelStatus.READY && installed.installedPath != null) {\n                    \"MODEL_NOT_INSTALLED: Install ggml-tiny.bin before running Tiny benchmark\"\n                }\n                val inspection = container.mediaInspector.inspect(corpusMediaUri).getOrThrow()\n                val track = checkNotNull(inspection.audioTracks.firstOrNull()) { \"Benchmark clip has no audio track\" }\n                val samples = com.transvibe.app.diagnostics.collectBenchmarkPcm(\n                    container.audioDecoder.streamDecodedPcm(corpusMediaUri, track.trackIndex, 0L)\n                ) { frame ->\n                    container.resampler.resampleToMono16kFloat(frame.pcm16, frame.sampleRateHz, frame.channelCount)\n                }\n                check(samples.isNotEmpty() && samples.all { it.isFinite() }) {\n                    \"Benchmark clip produced no usable PCM samples\"\n                }\n                val baseProfile = ModelProfiles.forModel(tiny.modelId)\n                val schedule = TinyBenchmarkRunner.buildInterleavedSchedule(listOf(2, 3, 4), runsPerCandidate = 3)\n                val records = mutableListOf<BenchmarkRunRecord>()\n                schedule.forEachIndexed { idx, threads ->\n                    val profile = baseProfile.copy(defaultThreads = threads)\n                    val e2eStart = android.os.SystemClock.elapsedRealtime()\n                    engine.open(tiny, checkNotNull(installed.installedPath), profile).getOrThrow()\n                    val seg = AudioSegment(idx, 0L, (samples.size * 1_000_000L) / 16_000L, pcmSamples = samples)\n                    val res = engine.transcribe(seg, \"en\").getOrThrow()\n                    val e2eEnd = android.os.SystemClock.elapsedRealtime() - e2eStart\n                    val pssSample = android.os.Debug.getPss()\n                    engine.close()\n                    val joinedText = res.segments.joinToString(\" \") { it.text }.trim()\n                    check(joinedText.isNotBlank()) { \"BENCHMARK_EMPTY_ASR: no speech recognized; use an English speech clip\" }\n                    val textHash = MessageDigest.getInstance(\"SHA-256\")\n                        .digest(joinedText.toByteArray()).joinToString(\"\") { \"%02x\".format(it) }.take(12)\n\n                    records.add(\n                        BenchmarkRunRecord(\n                            runId = UUID.randomUUID().toString(),\n                            modelId = tiny.modelId,\n                            threads = threads,\n                            runOrderIndex = idx,\n                            mediaFingerprint = inspection.contentFingerprint,\n                            modelSha256 = installed.localSha256 ?: \"local\",\n                            inferenceTimeMs = res.inferenceDurationMs,\n                            endToEndTimeMs = e2eEnd,\n                            peakPssKb = pssSample,\n                            thermalStatus = container.thermalMonitor.currentThermalStatus(),\n                            outputHash = textHash,\n                            transcriptPreview = joinedText.take(120),\n                            timestampMs = System.currentTimeMillis()\n                        )\n                    )\n                }\n                _benchmarkSummaries.value = TinyBenchmarkRunner.summarize(records)\n            } catch (ce: kotlinx.coroutines.CancellationException) {\n                throw ce\n            } catch (t: Exception) {\n                _recoveryError.value = t.message ?: \"Benchmark failed\"\n            } finally {\n                try {\n                    engine.close()\n                } finally {\n                    if (leased) container.modelLifecycle.releaseLease(tiny.modelId)\n                    benchmarkMutex.unlock()\n                }\n            }\n        }\n    }\n\n"
                benchmark_old = "    fun runTinyBenchmarkStudy(corpusMediaUri: Uri?) {\n        viewModelScope.launch(Dispatchers.Default) {\n            if (corpusMediaUri == null) {\n                _recoveryError.value = \"Select a reference audio/video clip first to run a real Whisper Tiny benchmark.\"\n                return@launch\n            }\n            val tiny = ModelCatalog.findById(ModelCatalog.WHISPER_TINY_ID)!!\n            val installed = modelRecords.value[tiny.modelId]\n            if (installed?.status != ModelStatus.READY || installed.installedPath == null) {\n                _recoveryError.value = \"MODEL_NOT_INSTALLED: Install ggml-tiny.bin before running Tiny benchmark\"\n                return@launch\n            }\n\n            val inspection = container.mediaInspector.inspect(corpusMediaUri).getOrElse {\n                _recoveryError.value = it.message ?: \"Cannot inspect benchmark clip\"\n                return@launch\n            }\n\n            val pcmBuffer = ArrayList<Float>(16_000 * 30)\n            container.audioDecoder.streamDecodedPcm(corpusMediaUri, inspection.audioTracks.first().trackIndex, 0L)\n                .collect { frame ->\n                    val resampled = container.resampler.resampleToMono16kFloat(frame.pcm16, frame.sampleRateHz, frame.channelCount)\n                    for (s in resampled) {\n                        if (pcmBuffer.size < 16_000 * 30) pcmBuffer.add(s)\n                    }\n                }\n            if (pcmBuffer.isEmpty()) {\n                _recoveryError.value = \"Benchmark clip produced 0 PCM samples\"\n                return@launch\n            }\n            val samples = pcmBuffer.toFloatArray()\n            val baseProfile = ModelProfiles.forModel(tiny.modelId)\n            val schedule = TinyBenchmarkRunner.buildInterleavedSchedule(listOf(2, 3, 4), runsPerCandidate = 3)\n            val records = mutableListOf<BenchmarkRunRecord>()\n            val engine = WhisperEngine()\n\n            try {\n                schedule.forEachIndexed { idx, threads ->\n                    val profile = baseProfile.copy(defaultThreads = threads)\n                    val e2eStart = System.currentTimeMillis()\n                    engine.open(tiny, installed.installedPath, profile).getOrThrow()\n                    val seg = AudioSegment(idx, 0L, (samples.size * 1_000_000L) / 16_000L, pcmSamples = samples)\n                    val res = engine.transcribe(seg, \"en\").getOrThrow()\n                    val e2eEnd = System.currentTimeMillis() - e2eStart\n                    engine.close()\n\n                    val joinedText = res.segments.joinToString(\" \") { it.text }\n                    val textHash = MessageDigest.getInstance(\"SHA-256\")\n                        .digest(joinedText.toByteArray()).joinToString(\"\") { \"%02x\".format(it) }.take(12)\n\n                    records.add(\n                        BenchmarkRunRecord(\n                            runId = UUID.randomUUID().toString(),\n                            modelId = tiny.modelId,\n                            threads = threads,\n                            runOrderIndex = idx,\n                            mediaFingerprint = inspection.contentFingerprint,\n                            modelSha256 = installed.localSha256 ?: \"local\",\n                            inferenceTimeMs = res.inferenceDurationMs,\n                            endToEndTimeMs = e2eEnd,\n                            peakPssKb = android.os.Debug.getPss(),\n                            thermalStatus = container.thermalMonitor.currentThermalStatus(),\n                            outputHash = textHash,\n                            transcriptPreview = joinedText.take(120),\n                            timestampMs = System.currentTimeMillis()\n                        )\n                    )\n                }\n                _benchmarkSummaries.value = TinyBenchmarkRunner.summarize(records)\n            } catch (t: Throwable) {\n                _recoveryError.value = t.message ?: \"Benchmark failed\"\n            } finally {\n                engine.close()\n            }\n        }\n    }\n\n"
                self.assertEqual(original.count(benchmark_new), 1)
                original = original.replace(benchmark_new, benchmark_old, 1)
                # PR #54: reverse only the inventory-unavailable error propagation.
                inventory_new = "viewModelScope.launch {\n            if (!container.translationPackManager.refreshInventory()) {\n                _recoveryError.value = \"TRANSLATION_PACK_INVENTORY_UNAVAILABLE\"\n            }\n        }"
                inventory_old = "viewModelScope.launch { container.translationPackManager.refreshInventory() }"
                self.assertEqual(original.count(inventory_new), 1)
                original = original.replace(inventory_new, inventory_old, 1)
                # PR #63: reverse only the exact additive subtitle-style delegate.
                subtitle_style_addition = "    fun saveSubtitleStyle(\n        displayMode: String,\n        fontSizeSp: Float,\n        backgroundStyle: String,\n        backgroundOpacity: Float,\n        textColor: String,\n        alignment: String,\n        verticalPosition: Float\n    ) {\n        viewModelScope.launch {\n            container.preferences.saveSubtitleStyle(\n                displayMode = displayMode,\n                fontSizeSp = fontSizeSp,\n                backgroundStyle = backgroundStyle,\n                backgroundOpacity = backgroundOpacity,\n                textColor = textColor,\n                alignment = alignment,\n                verticalPosition = verticalPosition\n            )\n        }\n    }\n\n"
                self.assertEqual(original.count(subtitle_style_addition), 1)
                original = original.replace(subtitle_style_addition, '', 1)
                # PR #74: reverse exactly the job-scoped MP4 readiness check and its import.
                mp4_import = "import com.transvibe.app.subtitles.VideoBurnInPreflight\n"
                mp4_new = "    fun requestVideoBurnInCheck(jobId: String) {\n        val job = _activeJobEntity.value\n        val rejected = VideoBurnInPreflight.rejection(\n            requestedJobId = jobId,\n            loadedJobId = job?.jobId,\n            activeJobId = _activeJobId.value,\n            mediaUri = job?.mediaUriString,\n            durationUs = job?.durationUs ?: 0L,\n            completed = job?.state == \"COMPLETED\",\n            cues = _activeCues.value\n        )\n        _recoveryError.value = rejected ?: if (!FfmpegFallbackBridge.isAvailable()) {\n            \"NOT_SUPPORTED_YET: Optional FFmpegKit AAR is not bundled in app/libs/ for MP4 burn-in.\"\n        } else {\n            \"NOT_SUPPORTED_YET: MP4 renderer has not been integrated and verified.\"\n        }\n    }\n"
                mp4_old = "    fun requestVideoBurnInCheck() {\n        if (!FfmpegFallbackBridge.isAvailable()) {\n            _recoveryError.value = \"NOT_SUPPORTED_YET: Optional FFmpegKit AAR is not bundled in app/libs/ for MP4 burn-in.\"\n        }\n    }\n"
                self.assertEqual(original.count(mp4_import), 1)
                self.assertEqual(original.count(mp4_new), 1)
                original = original.replace(mp4_import, '', 1).replace(mp4_new, mp4_old, 1)
                self.assertEqual(hashlib.sha256(original.encode('utf-8')).hexdigest(),
                                 item['sha256'], 'Unexpected non-freeze changes in ViewModel')
                continue
            if rel == 'app/src/main/java/com/transvibe/app/presentation/screens/HomeScreen.kt':
                # Owner-approved visual replacement preserves production
                # processing, diagnostic visibility and the two entry routes.
                current = target.read_text(encoding='utf-8')
                self.assertIn('package com.transvibe.app.presentation.screens', current)
                self.assertIn('BuildConfig.DIAGNOSTIC_NATIVE_BUILD_SKIPPED', current)
                self.assertIn('!WhisperNativeBridge.isAvailable()', current)
                self.assertIn('onNewVideo', current)
                self.assertIn('onOpenJob', current)
                self.assertIn('PrimaryActionButton', current)
                continue
            self.assertEqual(hashlib.sha256(target.read_bytes()).hexdigest(),item['sha256'],f'Changed source {rel}')

    def test_regression_and_source_baselines_preserved(self):
        self.assertTrue((ROOT/'app/src/test/java/com/transvibe/app/ZipSecurityValidatorTest.kt').is_file())
        for filename in ('PHASE00_SOURCE_INVENTORY_SHA256.csv',
                         'TRANSVIBE_PREVIOUS_SOURCE_SHA256.csv',
                         'COGO_STARTER_RESOURCES_SHA256.csv'):
            self.assertTrue((ROOT/'tests/fixtures'/filename).is_file(), filename)

    def test_cogo_starter_resources_and_pruned_resources(self):
        file=ROOT/'tests/fixtures/COGO_STARTER_RESOURCES_SHA256.csv'
        with file.open(encoding='utf-8',newline='') as src:
            rows=list(csv.DictReader(src))
        self.assertGreaterEqual(len(rows),15)
        for item in rows:
            rel=item['relative_path']
            if rel in {'app/src/main/res/values/strings.xml','app/src/main/res/values/themes.xml',
                       'app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml',
                       'app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml',
                       'app/src/main/res/values/colors.xml',
                       'app/src/main/res/xml/backup_rules.xml','app/src/main/res/xml/data_extraction_rules.xml'}:
                continue # TransVibe's real UI, backup and strings supersede the empty starter's values.
            # The user's original TransVibe adaptive PNG icon supersedes
            # the temporary Code On The Go starter WebP icon only.
            if '/mipmap-' in rel and rel.endswith('.webp') and '/ic_launcher' in rel:
                # The old project uses an adaptive ic_launcher_round.xml
                # referencing original PNG foreground/background, not a
                # non-existent legacy ic_launcher_round.png.
                replacement = ('app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml'
                               if '/ic_launcher_round.webp' in rel
                               else rel.replace('.webp', '.png'))
                self.assertTrue((ROOT/replacement).exists(),
                                f'Original replacement icon absent: {replacement}')
                self.assertFalse((ROOT/rel).exists(), f'Obsolete starter icon remains: {rel}')
                continue
            # Compose replaces these unused Code On The Go starter artifacts.
            # Keep original PNG launchers and all still-used resources intact.
            if rel in {
                'app/src/main/res/drawable/ic_launcher_background.xml',
                'app/src/main/res/drawable/ic_launcher_round.webp',
                'app/src/main/res/drawable-v24/ic_launcher_foreground.xml',
                'app/src/main/res/layout/activity_main.xml',
            }:
                self.assertFalse((ROOT/rel).exists(), f'Unused starter resource still present: {rel}')
                continue
            actual=ROOT/rel
            self.assertTrue(actual.exists(),rel)
            self.assertEqual(hashlib.sha256(actual.read_bytes()).hexdigest(),item['sha256'],rel)

    def test_release_fail_closed_and_no_secret_bundling(self):
        app=(ROOT/'app/build.gradle.kts').read_text()
        self.assertIn('verifyReleaseNativeDependencies',app)
        self.assertIn('TRANSVIBE_ALLOW_DIAGNOSTIC_JNI=OFF',app)
        self.assertIn('check(hasPrebuiltWhisperJni)',app)
        self.assertIn('check(hasValidSigningProps)',app)
        self.assertIn('libs/native-provenance.json',app)
        self.assertIn('ZipFile(archive)',app)
        self.assertIn('import java.util.zip.ZipFile',app)
        self.assertTrue((ROOT/'app/src/main/cpp/CMakeLists.txt').exists())
        # .git is legitimate within a GitHub Actions checkout. Test only for
        # secret or generated project content, not VCS metadata created by CI.
        for path in ['release.properties','release.keystore','build','.gradle','.cg']:
            self.assertFalse((ROOT/path).exists(),f'Secret/cache leaked: {path}')

    def test_cogo_icons_and_full_app_both_present(self):
        self.assertTrue((ROOT/'app/src/main/res/mipmap-hdpi/ic_launcher.png').exists())
        self.assertIn('ComponentActivity',(CODE_ROOT/'MainActivity.kt').read_text())
        self.assertTrue((CODE_ROOT/'presentation/navigation/TransVibeNavGraph.kt').exists())
        self.assertTrue((CODE_ROOT/'models/ModelCatalog.kt').exists())

if __name__=='__main__': unittest.main()
