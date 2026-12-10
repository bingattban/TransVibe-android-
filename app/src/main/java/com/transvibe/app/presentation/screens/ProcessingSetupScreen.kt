package com.transvibe.app.presentation.screens

import android.app.Application
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.transvibe.app.domain.ModelStatus
import com.transvibe.app.domain.RoutingPolicy
import com.transvibe.app.domain.EngineType
import com.transvibe.app.models.ModelCatalog
import com.transvibe.app.presentation.TransVibeViewModel
import com.transvibe.app.presentation.components.DropdownChoice
import com.transvibe.app.presentation.components.GlassCard
import com.transvibe.app.presentation.components.MetadataBadge
import com.transvibe.app.presentation.components.PrimaryActionButton
import com.transvibe.app.presentation.components.ScreenHeroHeader
import com.transvibe.app.presentation.components.SecondaryActionButton
import com.transvibe.app.presentation.components.SegmentedPillSelector
import com.transvibe.app.presentation.theme.LocalStatusColors
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProcessingSetupScreen(
    viewModel: TransVibeViewModel,
    isArabic: Boolean,
    onBack: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenTranslationPacks: () -> Unit,
    onStartProcessing: () -> Unit,
    initialMediaUri: String? = null
) {
    val app = LocalContext.current.applicationContext as Application
    val inspected by viewModel.inspectedMedia.collectAsState()
    val selectedTrack by viewModel.selectedTrackIndex.collectAsState()
    val selectedModel by viewModel.selectedModel.collectAsState()
    val records by viewModel.modelRecords.collectAsState()
    var sourceLang by rememberSaveable { mutableStateOf("auto") }
    var targetLang by rememberSaveable { mutableStateOf("ar") }
    var requestedMediaUri by rememberSaveable { mutableStateOf(initialMediaUri) }
    // Home's picker supplies a specific URI; never enable processing an older selection.
    LaunchedEffect(initialMediaUri) {
        if (initialMediaUri != null && requestedMediaUri == initialMediaUri &&
            inspected?.uriString != initialMediaUri) {
            viewModel.inspectSelectedVideo(app, Uri.parse(initialMediaUri))
        }
    }
    val scheme = MaterialTheme.colorScheme
    val selectedReady = records[selectedModel.modelId]?.status == ModelStatus.READY
    val isMoonshine = selectedModel.engineType == EngineType.SHERPA_MOONSHINE_AR || selectedModel.engineType == EngineType.SHERPA_MOONSHINE_EN
    val languageReady = RoutingPolicy.resolveNewJobLanguageCompatibility(selectedModel, sourceLang, targetLang).isSuccess
    val mediaReady = inspected?.let { media ->
        (requestedMediaUri == null || requestedMediaUri == media.uriString) &&
            media.audioTracks.any { it.trackIndex == selectedTrack }
    } == true
    val pickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            requestedMediaUri = uri.toString()
            viewModel.inspectSelectedVideo(app, uri)
        }
    }

    val sourceOptions = listOf(
        "auto" to (if (isArabic) "تلقائي (كشف لغة الفيديو)" else "Auto-detect"),
        "en" to (if (isArabic) "الإنجليزية (EN)" else "English (EN)"),
        "ar" to (if (isArabic) "العربية (AR)" else "Arabic (AR)"),
        "fr" to (if (isArabic) "الفرنسية (FR)" else "French (FR)"),
        "de" to (if (isArabic) "الألمانية (DE)" else "German (DE)"),
        "es" to (if (isArabic) "الإسبانية (ES)" else "Spanish (ES)"),
        "tr" to (if (isArabic) "التركية (TR)" else "Turkish (TR)"),
        "ur" to (if (isArabic) "الأردية (UR)" else "Urdu (UR)"),
        "ja" to (if (isArabic) "اليابانية (JA)" else "Japanese (JA)"),
        "ko" to (if (isArabic) "الكورية (KO)" else "Korean (KO)"),
        "zh" to (if (isArabic) "الصينية (ZH)" else "Chinese (ZH)")
    )

    val modelOptions = ModelCatalog.ALL.map { m ->
        val ready = records[m.modelId]?.status == ModelStatus.READY
        val name = if (isArabic) m.displayNameAr else m.displayNameEn
        val suffix = if (ready) " ✓" else if (isArabic) " (غير مثبت)" else " (Missing)"
        m.modelId to "$name$suffix"
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ScreenHeroHeader(
                title = if (isArabic) "إعداد التفريغ والترجمة" else "Processing Setup",
                subtitle = if (isArabic) "اختر الفيديو واللغات ونموذج الذكاء الاصطناعي ثم ابدأ" else "Select media, languages, and AI model to start",
                icon = Icons.Rounded.Tune,
                leading = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(scheme.surfaceContainer)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = if (isArabic) "رجوع" else "Back",
                            tint = scheme.onSurface
                        )
                    }
                }
            )
        }

        // Step 1: Selected Media & Audio Track (merged from VideoPickerScreen)
        item {
            val awaitingInspection = requestedMediaUri != null && requestedMediaUri != inspected?.uriString
            val media = inspected?.takeUnless { awaitingInspection }
            if (media == null) {
                val borderColor = scheme.primary.copy(alpha = 0.55f)
                GlassCard(highlighted = true) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .drawBehind {
                                drawRoundRect(
                                    color = borderColor,
                                    cornerRadius = CornerRadius(22.dp.toPx()),
                                    style = Stroke(
                                        width = 1.5.dp.toPx(),
                                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))
                                    )
                                )
                            }
                            .clickable { pickerLauncher.launch(arrayOf("video/*", "audio/*")) }
                            .padding(horizontal = 20.dp, vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .background(
                                    Brush.radialGradient(
                                        listOf(scheme.primary.copy(alpha = 0.25f), scheme.primaryContainer)
                                    ),
                                    CircleShape
                                )
                                .border(1.dp, scheme.primary.copy(alpha = 0.35f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VideoFile,
                                contentDescription = null,
                                modifier = Modifier.size(30.dp),
                                tint = scheme.primary
                            )
                        }
                        Text(
                            text = if (isArabic) "اضغط لاختيار ملف فيديو أو صوت" else "Tap to Choose Local Video or Audio",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = if (awaitingInspection) {
                                if (isArabic) "الملف الجديد غير جاهز بعد؛ اختره مجدداً إذا تعذر الفحص." else "New media is not ready yet; retry selection if inspection failed."
                            } else {
                                if (isArabic) "يدعم الفيديو والصوت المحلي بدون رفع للإنترنت" else "Supports local video & audio — stays offline"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                val totalSec = (media.durationUs / 1_000_000L).coerceAtLeast(0L)
                GlassCard(highlighted = true) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SetupWorkflowStepHeader(
                            step = "1",
                            icon = Icons.Rounded.VideoFile,
                            title = if (isArabic) "ملف الوسائط والمسار الصوتي" else "Selected Media & Audio"
                        )
                        Text(
                            text = media.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            MetadataBadge(
                                icon = Icons.Rounded.Schedule,
                                text = String.format(Locale.US, "%02d:%02d", totalSec / 60L, totalSec % 60L),
                                highlighted = true
                            )
                            if (media.audioTracks.size == 1) {
                                val track = media.audioTracks.first()
                                MetadataBadge(
                                    icon = Icons.Rounded.Audiotrack,
                                    text = "${track.sampleRateHz} Hz • ${track.channelCount}ch" +
                                        (track.language?.let { " • $it" } ?: "")
                                )
                            } else if (media.audioTracks.size > 1) {
                                MetadataBadge(
                                    icon = Icons.Rounded.Audiotrack,
                                    text = if (isArabic) "${media.audioTracks.size} مسارات صوتية" else "${media.audioTracks.size} audio tracks"
                                )
                            }
                        }
                        if (media.audioTracks.isEmpty()) {
                            Text(
                                text = if (isArabic) "لا يوجد مسار صوتي صالح للمعالجة." else "No audio track available.",
                                color = scheme.error
                            )
                        } else if (media.audioTracks.size > 1) {
                            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.4f))
                            Text(
                                text = if (isArabic) "اختر المسار الصوتي المطلوب تفريغه" else "Choose Audio Track",
                                style = MaterialTheme.typography.labelLarge,
                                color = scheme.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold
                            )
                            media.audioTracks.forEach { track ->
                                val isSelected = selectedTrack == track.trackIndex
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { viewModel.selectAudioTrack(track.trackIndex) },
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (isSelected) scheme.primaryContainer.copy(alpha = 0.55f) else scheme.surfaceContainer,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) scheme.primary else scheme.outlineVariant.copy(alpha = 0.55f)
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        RadioButton(
                                            selected = isSelected,
                                            onClick = { viewModel.selectAudioTrack(track.trackIndex) }
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "#${track.trackIndex} • ${track.mimeType}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = scheme.onSurface
                                            )
                                            Text(
                                                text = "${track.sampleRateHz} Hz • ${track.channelCount}ch" +
                                                    (track.language?.let { " • $it" } ?: ""),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = scheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        SecondaryActionButton(
                            text = if (isArabic) "تغيير الملف" else "Change File",
                            onClick = { pickerLauncher.launch(arrayOf("video/*", "audio/*")) },
                            icon = Icons.Rounded.VideoFile,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        // Step 2: Source & Target Languages
        item {
            GlassCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    SetupWorkflowStepHeader(
                        step = "2",
                        icon = Icons.Rounded.Translate,
                        title = if (isArabic) "لغة الفيديو  •  لغة الترجمة" else "Source  •  Target Language"
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (isArabic) "لغة الكلام في الفيديو" else "Video Speech Language",
                            style = MaterialTheme.typography.labelLarge,
                            color = scheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                        DropdownChoice(
                            options = sourceOptions,
                            selected = sourceLang,
                            onSelected = { sourceLang = it }
                        )
                        if (sourceLang == "auto") {
                            Text(
                                text = if (isArabic) "تحديد اللغة يدوياً يسرّع المعالجة ويحسّن الدقة." else "Selecting the spoken language manually can speed up processing.",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant
                            )
                        }
                    }

                    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.38f))

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (isArabic) "لغة الترجمة المستهدفة" else "Target Subtitle Language",
                            style = MaterialTheme.typography.labelLarge,
                            color = scheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                        SegmentedPillSelector(
                            options = listOf(
                                "ar" to (if (isArabic) "العربية" else "Arabic"),
                                "en" to (if (isArabic) "الإنجليزية" else "English")
                            ),
                            selected = targetLang,
                            onSelected = { targetLang = it }
                        )
                    }
                }
            }
        }

        // Step 3: AI Model Selection
        item {
            GlassCard(highlighted = !selectedReady) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SetupWorkflowStepHeader(
                        step = "3",
                        icon = Icons.Rounded.AutoAwesome,
                        title = if (isArabic) "اختيار نموذج الذكاء الاصطناعي" else "AI Recognition Model"
                    )

                    DropdownChoice(
                        options = modelOptions,
                        selected = selectedModel.modelId,
                        onSelected = { id ->
                            ModelCatalog.findById(id)?.let { viewModel.selectModel(it) }
                        }
                    )

                    if (isMoonshine) {
                        Text(
                            text = if (isArabic)
                                "Moonshine نموذج أحادي اللغة سريع، ودقته قيد التقييم. حدد لغة الكلام المطابقة يدوياً؛ راجع النص الأصلي قبل اعتماد الترجمة."
                            else "Moonshine is a fast single-language model with quality still under review. Select the matching spoken language manually and verify the transcript before accepting translation.",
                            style = MaterialTheme.typography.bodySmall,
                            color = LocalStatusColors.current.warning
                        )
                    }
                    if (!languageReady) {
                        Text(
                            text = if (isArabic) "اختر لغة مصدر يدعمها النموذج، أو اختر نموذجاً متعدد اللغات للكشف التلقائي."
                                else "Select a supported spoken language, or use a multilingual model for automatic detection.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.error
                        )
                    }

                    if (selectedModel.highMemoryPolicy) {
                        Text(
                            text = if (isArabic)
                                "ملاحظة: هذا النموذج يتطلب ذاكرة RAM أعلى (${selectedModel.minRamMb} MB) وقد يستغرق وقتاً أطول."
                            else
                                "Note: This model requires higher RAM (${selectedModel.minRamMb} MB) and may take longer.",
                            style = MaterialTheme.typography.bodySmall,
                            color = LocalStatusColors.current.warning,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    if (!selectedReady) {
                        FilledTonalButton(
                            onClick = onOpenModels,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(
                                text = if (isArabic) "تثبيت النموذج من مكتبة النماذج" else "Install Model from Library",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        item {
            SecondaryActionButton(
                text = if (isArabic) "إدارة حزم الترجمة المحلية (ML Kit)" else "Manage Translation Packs (ML Kit)",
                onClick = onOpenTranslationPacks,
                icon = Icons.Rounded.Translate,
                modifier = Modifier.fillMaxWidth()
            )
        }

        item {
            PrimaryActionButton(
                text = if (isArabic) "بدء المعالجة" else "Start Processing",
                enabled = mediaReady && selectedReady && languageReady,
                onClick = {
                    if (mediaReady && selectedReady && languageReady && viewModel.startProcessing(app, sourceLang, targetLang)) {
                        onStartProcessing()
                    }
                },
                icon = Icons.Rounded.PlayArrow,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun SetupWorkflowStepHeader(
    step: String,
    icon: ImageVector,
    title: String
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .background(scheme.primary, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = step,
                fontWeight = FontWeight.ExtraBold,
                color = scheme.onPrimary,
                style = MaterialTheme.typography.labelMedium
            )
        }
        Box(
            modifier = Modifier
                .size(30.dp)
                .background(scheme.primaryContainer.copy(alpha = 0.65f), RoundedCornerShape(9.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.size(18.dp)
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = scheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}
