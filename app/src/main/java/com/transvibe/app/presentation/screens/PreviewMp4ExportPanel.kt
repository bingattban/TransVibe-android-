package com.transvibe.app.presentation.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.transvibe.app.BuildConfig
import com.transvibe.app.TransVibeApplication
import com.transvibe.app.presentation.TransVibeViewModel
import com.transvibe.app.subtitles.Media3BurnInRenderer
import com.transvibe.app.subtitles.Mp4PublicationPolicy
import com.transvibe.app.subtitles.Mp4SafPublisher
import com.transvibe.app.subtitles.VideoBurnInPreflight
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

private val previewRenderLock = Mutex()

@Composable
internal fun PreviewMp4ExportPanel(
    jobId: String, viewModel: TransVibeViewModel, isArabic: Boolean, eligible: Boolean
) {
    // Do not expose an unaccepted renderer in production Release.
    if (BuildConfig.VARIANT_LABEL != "preview") return
    key(jobId) { PreviewMp4ExportContent(jobId, viewModel, isArabic, eligible) }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private data class ReadyMp4(val source: Uri, val title: String, val output: Media3BurnInRenderer.Output)

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun PreviewMp4ExportContent(
    jobId: String, viewModel: TransVibeViewModel, isArabic: Boolean, eligible: Boolean
) {
    val app = LocalContext.current.applicationContext as TransVibeApplication
    val scope = rememberCoroutineScope()
    val renderer = remember(app) { Media3BurnInRenderer(app) }
    var ready by remember { mutableStateOf<ReadyMp4?>(null) }
    var task by remember { mutableStateOf<Job?>(null) }
    var busy by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    fun currentJob(): Boolean = viewModel.activeJobId.value == jobId &&
        viewModel.activeJobEntity.value?.jobId == jobId

    DisposableEffect(Unit) {
        onDispose {
            task?.cancel()
            ready?.output?.file?.delete()
        }
    }
    val destination = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/mp4")) { uri ->
        picking = false
        val candidate = ready
        if (uri != null && candidate != null && !busy && currentJob()) {
            busy = true
            status = if (isArabic) "جارٍ حفظ الفيديو" else "Saving video"
            task = scope.launch {
                try {
                    Mp4SafPublisher.publish(app.contentResolver, candidate.source, uri, candidate.output.file)
                    candidate.output.file.delete()
                    ready = null
                    status = if (isArabic) "تم حفظ الفيديو التجريبي" else "Preview video saved"
                } catch (cancelled: CancellationException) {
                    status = if (isArabic) "أُلغي الحفظ؛ قد يوجد ملف ناقص" else "Save cancelled; destination may be incomplete"
                    throw cancelled
                } catch (error: Exception) {
                    status = if (isArabic) "تعذر الحفظ؛ قد يوجد ملف ناقص، اختر ملفًا جديدًا للمحاولة"
                        else "Save failed; destination may be incomplete. Choose a new file to retry."
                } finally {
                    busy = false
                }
            }
        }
    }

    Column(Modifier.fillMaxWidth()) {
        Text(if (isArabic) "تجربة MP4 (Preview فقط) — الترجمة المدمجة قيد الاعتماد"
            else "Experimental MP4 (Preview only) — burn-in awaiting device acceptance")
        Button(
            enabled = eligible && !busy && !picking && ready == null,
            onClick = {
                if (!busy && currentJob()) {
                    busy = true
                    status = if (isArabic) "جارٍ تجهيز الفيديو" else "Rendering video"
                    task = scope.launch {
                        var produced: Media3BurnInRenderer.Output? = null
                        var handedOff = false
                        var leased = false
                        try {
                            check(previewRenderLock.tryLock()) { "MP4_RENDER_BUSY" }
                            leased = true
                            // Read by requested job ID; never export a stale active cue list.
                            val job = checkNotNull(app.container.database.jobDao().getJob(jobId))
                            val cues = app.container.orchestrator.loadCuesForJob(jobId).toList()
                            check(currentJob()) { "MP4_JOB_MISMATCH" }
                            val rejection = VideoBurnInPreflight.rejection(jobId, job.jobId,
                                viewModel.activeJobId.value, job.mediaUriString, job.durationUs,
                                job.state == "COMPLETED", cues)
                            check(rejection == null) { rejection ?: "MP4_INVALID_INPUT" }
                            val source = Uri.parse(job.mediaUriString)
                            val result = renderer.render(source, job.durationUs, cues)
                            produced = result
                            ensureActive()
                            check(currentJob()) { "MP4_JOB_MISMATCH" }
                            ready = ReadyMp4(source, job.mediaTitle, result)
                            handedOff = true
                            val m = result.measurements
                            status = if (isArabic) "الفيديو جاهز للحفظ: ${m.elapsedMs} ms، ${m.outputBytes} bytes"
                                else "Ready to save: ${m.elapsedMs} ms, ${m.outputBytes} bytes"
                        } catch (cancelled: CancellationException) {
                            status = if (isArabic) "أُلغي تجهيز الفيديو" else "Render cancelled"
                            throw cancelled
                        } catch (error: Exception) {
                            status = if (isArabic) "تعذر تجهيز الفيديو التجريبي" else "Experimental render failed"
                        } finally {
                            if (!handedOff) produced?.file?.delete()
                            if (leased) previewRenderLock.unlock()
                            busy = false
                        }
                    }
                }
            }
        ) { Text(if (isArabic) "تجهيز MP4 التجريبي" else "Render experimental MP4") }
        ready?.output?.measurements?.let { m ->
            val unavailable = if (isArabic) "غير متاح" else "Unavailable"
            fun ms(value: Long?): String = value?.let { "${it / 1000.0} ms" } ?: unavailable
            fun kib(value: Long?): String = value?.let { "$it KiB" } ?: unavailable
            val rtf = String.format(java.util.Locale.ROOT, "%.3f", m.realTimeFactor)
            Text(if (isArabic) "معامل زمن التصدير: $rtf" else "Render RTF: $rtf")
            Text(if (isArabic) "PSS قبل وبعد (ليست الذروة): ${kib(m.pssBeforeKiB)} / ${kib(m.pssAfterKiB)}"
                else "PSS before/after (not peak): ${kib(m.pssBeforeKiB)} / ${kib(m.pssAfterKiB)}")
            Text(if (isArabic) "فرق مدة الفيديو: ${ms(m.timing?.videoDeltaUs)}؛ الصوت: ${ms(m.timing?.audioDeltaUs)}"
                else "Video duration delta: ${ms(m.timing?.videoDeltaUs)}; audio: ${ms(m.timing?.audioDeltaUs)}")
            Text(if (isArabic) "فرق مدة مساري الناتج: ${ms(m.timing?.outputTrackDurationGapUs)}"
                else "Output audio minus video duration: ${ms(m.timing?.outputTrackDurationGapUs)}")
            Text(if (isArabic) "فروق المدة من بيانات الملف ولا تثبت تزامن الصوت والترجمة."
                else "Metadata duration differences do not establish audio/subtitle synchronization.")
        }
        if (ready != null) {
            Button(enabled = !busy && !picking && eligible, onClick = {
                ready?.takeIf { currentJob() && !busy && !picking }?.let {
                    picking = true
                    try {
                        destination.launch(Mp4PublicationPolicy.filename(it.title))
                    } catch (error: Exception) {
                        picking = false
                        status = if (isArabic) "تعذر فتح منتقي الملفات" else "Could not open file picker"
                    }
                }
            }) { Text(if (isArabic) "حفظ الفيديو" else "Save video") }
            TextButton(enabled = !busy && !picking, onClick = {
                ready?.output?.file?.delete()
                ready = null
                status = ""
            }) { Text(if (isArabic) "حذف النسخة المؤقتة" else "Discard temporary video") }
        }
        if (busy) TextButton(onClick = { task?.cancel() }) {
            Text(if (isArabic) "إلغاء" else "Cancel")
        }
        if (status.isNotBlank()) Text(status)
    }
}
