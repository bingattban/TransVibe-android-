package com.transvibe.app.presentation.screens

import android.content.ClipData
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.transvibe.app.BuildConfig
import com.transvibe.app.diagnostics.RuntimeDiagnostics
import com.transvibe.app.presentation.components.SecondaryActionButton
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun RuntimeDiagnosticsControls(isArabic: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var detailed by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    fun failure() {
        status = if (isArabic) "تعذر تنفيذ العملية. تحقق من مساحة التخزين وأعد المحاولة." else "Operation failed. Check storage and retry."
    }

    fun execute(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        status = null
        scope.launch {
            try {
                action()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                failure()
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(Unit) {
        try {
            detailed = withContext(Dispatchers.IO) { RuntimeDiagnostics.detailed() }
            ready = true
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            failure()
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) execute {
            val written = withContext(Dispatchers.IO) {
                val report = RuntimeDiagnostics.snapshot()
                if (report.isBlank()) false else {
                    val stream = context.contentResolver.openOutputStream(uri, "wt")
                        ?: throw IOException("Output unavailable")
                    stream.use { it.write(report.toByteArray(Charsets.UTF_8)) }
                    true
                }
            }
            status = if (written) {
                if (isArabic) "تم تصدير السجل بنجاح." else "Log exported."
            } else {
                if (isArabic) "السجل فارغ." else "No recorded events."
            }
        }
    }

    Text(
        if (isArabic) "تقرير محلي بسعة تصل إلى 2 ميجابايت؛ صدّره بعد كل اختبار. لا يحفظ النصوص أو الصوت أو مسارات الفيديو ولا يُرسل تلقائياً."
        else "Local report, up to 2 MiB; export after each test. No transcripts, audio or media paths; nothing is sent automatically.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(Modifier.weight(1f)) {
            Text(if (isArabic) "التسجيل التفصيلي" else "Detailed logging")
            Text(
                if (isArabic) "فعّل هذا الخيار قبل الاختبار لتسجيل كل نافذة صوتية وخطوة ترجمة. ملخصات المراحل والأخطاء تسجل دائماً."
                else "Enable before testing for audio-window and translation-step details. Stage summaries and errors are always recorded.",
                style = MaterialTheme.typography.bodySmall
            )
        }
        Switch(checked = detailed, enabled = ready && !busy, onCheckedChange = { enabled ->
            execute {
                withContext(Dispatchers.IO) { RuntimeDiagnostics.setDetailed(enabled) }
                detailed = enabled
            }
        })
    }

    SecondaryActionButton(
        text = if (isArabic) "عرض سجل التشغيل" else "View runtime log",
        onClick = { execute { preview = withContext(Dispatchers.IO) { RuntimeDiagnostics.snapshot() } } },
        icon = Icons.Rounded.BugReport, enabled = ready && !busy, modifier = Modifier.fillMaxWidth()
    )
    SecondaryActionButton(
        text = if (isArabic) "تصدير السجل TXT" else "Export log TXT",
        onClick = {
            execute {
                val present = withContext(Dispatchers.IO) { RuntimeDiagnostics.snapshot().isNotBlank() }
                if (present) exportLauncher.launch("TransVibe_logs.txt")
                else status = if (isArabic) "السجل فارغ." else "No recorded events."
            }
        },
        icon = Icons.Rounded.SaveAlt, enabled = ready && !busy, modifier = Modifier.fillMaxWidth()
    )
    SecondaryActionButton(
        text = if (isArabic) "مشاركة السجل" else "Share log",
        onClick = {
            execute {
                val file = withContext(Dispatchers.IO) {
                    val report = RuntimeDiagnostics.snapshot()
                    if (report.isBlank()) null else {
                        val directory = File(context.cacheDir, "diagnostics")
                        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Share cache unavailable")
                        clearRuntimeShareCache(context.cacheDir)
                        // A fresh URI prevents a prior recipient from reading a later snapshot.
                        File.createTempFile("TransVibe_logs_", ".txt", directory).apply {
                            writeText(report, Charsets.UTF_8)
                        }
                    }
                }
                if (file == null) {
                    status = if (isArabic) "السجل فارغ." else "No recorded events."
                } else {
                    val uri = FileProvider.getUriForFile(context, BuildConfig.APPLICATION_ID + ".fileprovider", file)
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        clipData = ClipData.newRawUri("TransVibe logs", uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(intent, if (isArabic) "مشاركة السجل" else "Share log"))
                }
            }
        },
        icon = Icons.Rounded.Share, enabled = ready && !busy, modifier = Modifier.fillMaxWidth()
    )
    SecondaryActionButton(
        text = if (isArabic) "مسح السجل" else "Clear log",
        onClick = { confirmClear = true },
        icon = Icons.Rounded.DeleteSweep, enabled = ready && !busy, modifier = Modifier.fillMaxWidth()
    )
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }

    preview?.let { report ->
        AlertDialog(
            onDismissRequest = { preview = null },
            title = { Text(if (isArabic) "سجل التشغيل" else "Runtime log") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (report.length > 32_000) Text(
                        if (isArabic) "عرض أحدث 32 ألف حرف. صدّر الملف لقراءة السجل الكامل."
                        else "Showing latest 32,000 characters. Export for the full log.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    SelectionContainer {
                        Text(
                            text = report.takeLast(32_000).ifBlank { if (isArabic) "لا توجد أحداث مسجلة." else "No recorded events." },
                            modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { preview = null }) { Text(if (isArabic) "إغلاق" else "Close") } }
        )
    }

    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text(if (isArabic) "مسح سجل التشغيل؟" else "Clear runtime log?") },
        text = { Text(if (isArabic) "لا تُحذف المشاريع أو النماذج. النسخ المصدرة خارج التطبيق لا تتأثر." else "Projects and models are not deleted. Previously exported copies are unaffected.") },
        confirmButton = {
            TextButton(onClick = {
                confirmClear = false
                execute {
                    withContext(Dispatchers.IO) {
                        RuntimeDiagnostics.clear()
                        clearRuntimeShareCache(context.cacheDir)
                    }
                    preview = null
                    status = if (isArabic) "تم مسح السجل." else "Log cleared."
                }
            }) { Text(if (isArabic) "مسح" else "Clear") }
        },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(if (isArabic) "إلغاء" else "Cancel") } }
    )
}

private fun clearRuntimeShareCache(cacheDir: File) {
    val directory = File(cacheDir, "diagnostics")
    directory.listFiles()?.filter {
        it.isFile && it.name.startsWith("TransVibe_logs_") && it.name.endsWith(".txt")
    }?.forEach {
        if (!it.delete()) throw IOException("Cannot clear share cache")
    }
}
