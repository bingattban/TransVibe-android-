package com.transvibe.app.presentation.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.transvibe.app.domain.SubtitleCue
import com.transvibe.app.processing.ProgressiveSeekPolicy
import com.transvibe.app.processing.LiveSubtitleRange
import com.transvibe.app.processing.findLiveCue
import com.transvibe.app.presentation.TransVibeViewModel
import com.transvibe.app.presentation.components.GlassCard
import com.transvibe.app.presentation.components.ScrollablePillTabs
import com.transvibe.app.presentation.components.SecondaryActionButton
import com.transvibe.app.presentation.components.SegmentedPillSelector
import com.transvibe.app.subtitles.SrtVttExporter
import com.transvibe.app.subtitles.SavedCueIndex
import com.transvibe.app.subtitles.SubtitleExportFileName
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

@Composable
fun PlayerPreviewScreen(
    jobId: String,
    viewModel: TransVibeViewModel,
    isArabic: Boolean,
    onBack: () -> Unit,
    liveMode: Boolean = false,
    onOpenResultsEditor: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = context as? LifecycleOwner
    val savedJobMeta by viewModel.activeJobEntity.collectAsState()
    val cues by viewModel.activeCues.collectAsState()
    val live by viewModel.progressivePlayback.collectAsState()
    val matchingLive = live?.takeIf { it.jobId == jobId }
    var liveJobMeta by remember(jobId) { mutableStateOf<com.transvibe.app.persistence.JobEntity?>(null) }
    var liveCues by remember(jobId) { mutableStateOf(emptyList<SubtitleCue>()) }
    var loadedCoverage by remember(jobId) { mutableStateOf<com.transvibe.app.processing.ProgressivePlayback?>(null) }
    var loadedRange by remember(jobId) { mutableStateOf<LiveSubtitleRange?>(null) }
    var liveReadError by remember(jobId) { mutableStateOf(false) }
    var unreachableSeek by remember(jobId) { mutableStateOf(false) }
    var retryPage by remember(jobId) { mutableIntStateOf(0) }
    var waitingForSubtitles by remember(jobId) { mutableStateOf(false) }
    var wantsPlayback by remember(jobId) { mutableStateOf(true) }
    var pendingSeekMs by remember(jobId) { mutableStateOf<Long?>(null) }
    var sliderPositionMs by remember(jobId) { mutableStateOf<Float?>(null) }
    val jobMeta = if (liveMode) liveJobMeta else savedJobMeta
    val mediaUriString = previewMediaUriForJob(jobId, jobMeta?.jobId, jobMeta?.mediaUriString)
    val currentCues = if (mediaUriString == null) emptyList() else if (liveMode) liveCues else cues
    var currentPosMs by remember { mutableLongStateOf(0L) }
    var activeTab by rememberSaveable(jobId, liveMode) { mutableIntStateOf(0) }
    var editingCue by remember { mutableStateOf<SubtitleCue?>(null) }

    // Studio Subtitle Display Controls
    var displayMode by rememberSaveable { mutableStateOf("translated") }
    var fontSizeSp by rememberSaveable { mutableFloatStateOf(17f) }
    var backgroundStyle by rememberSaveable { mutableStateOf("compact") }
    var backgroundOpacity by rememberSaveable { mutableFloatStateOf(0.72f) }
    var textColorKey by rememberSaveable { mutableStateOf("white") }
    var verticalPosition by rememberSaveable { mutableFloatStateOf(0.86f) }
    var alignmentKey by rememberSaveable { mutableStateOf("center") }

    // Restore saved style before enabling persistence; never overwrite it with defaults on launch.
    val userPrefs by viewModel.preferences.collectAsState(initial = null)
    var prefsHydrated by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(userPrefs) {
        val p = userPrefs ?: return@LaunchedEffect
        if (!prefsHydrated) {
            displayMode = p.subtitleDisplayMode
            fontSizeSp = p.subtitleFontSizeSp
            backgroundStyle = p.subtitleBackgroundStyle
            backgroundOpacity = p.subtitleBackgroundOpacity
            textColorKey = p.subtitleTextColor
            alignmentKey = p.subtitleAlignment
            verticalPosition = p.subtitleVerticalPosition
            prefsHydrated = true
        }
    }
    LaunchedEffect(prefsHydrated, userPrefs, displayMode, fontSizeSp, backgroundStyle,
        backgroundOpacity, textColorKey, alignmentKey, verticalPosition) {
        val p = userPrefs ?: return@LaunchedEffect
        if (!prefsHydrated) return@LaunchedEffect
        if (p.subtitleDisplayMode == displayMode &&
            p.subtitleFontSizeSp == fontSizeSp &&
            p.subtitleBackgroundStyle == backgroundStyle &&
            p.subtitleBackgroundOpacity == backgroundOpacity &&
            p.subtitleTextColor == textColorKey &&
            p.subtitleAlignment == alignmentKey &&
            p.subtitleVerticalPosition == verticalPosition) return@LaunchedEffect
        delay(250L)
        viewModel.saveSubtitleStyle(
            displayMode = displayMode,
            fontSizeSp = fontSizeSp,
            backgroundStyle = backgroundStyle,
            backgroundOpacity = backgroundOpacity,
            textColor = textColorKey,
            alignment = alignmentKey,
            verticalPosition = verticalPosition
        )
    }

    val scheme = MaterialTheme.colorScheme

    LaunchedEffect(jobId) { if (!liveMode) viewModel.loadJobCues(jobId) }
    // Update demand at coarse position buckets rather than every player tick.
    val demandPosition = if (liveMode && matchingLive?.running == true && (wantsPlayback || pendingSeekMs != null))
        com.transvibe.app.processing.PlaybackDemandPolicy.bucket(pendingSeekMs ?: currentPosMs) else null
    LaunchedEffect(jobId, liveMode, demandPosition) {
        if (liveMode) viewModel.updatePlaybackDemand(jobId, demandPosition)
    }
    val pagePosition = pendingSeekMs?.takeIf { matchingLive?.canPlay(it) == true } ?: currentPosMs
    val requestedRange = if (liveMode && matchingLive?.hasCues == true)
        com.transvibe.app.processing.LivePageRetentionPolicy.select(pagePosition, matchingLive,
            loadedCoverage, loadedRange) else null
    // Keep the valid local page until it needs forward coverage or becomes invalid.
    LaunchedEffect(jobId, requestedRange, matchingLive?.complete, matchingLive?.running, retryPage) {
        if (liveMode && matchingLive != null && requestedRange != null) {
            try {
                val snapshot = viewModel.readProgressivePreview(jobId, requestedRange)
                currentCoroutineContext().ensureActive()
                check(snapshot.first?.jobId == jobId) { "LIVE_JOB_UNAVAILABLE" }
                if (snapshot.first?.jobId == jobId) {
                    liveJobMeta = snapshot.first
                    liveCues = snapshot.second
                    loadedRange = requestedRange
                    loadedCoverage = matchingLive.copy(
                        readyThroughUs = requestedRange.endUs,
                        verifiedIntervals = emptyList(),
                        complete = matchingLive.complete && requestedRange.endUs >= matchingLive.readyThroughUs
                    )
                    liveReadError = false
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: Exception) {
                liveReadError = true
                // Retain the previous valid page; never promote failed coverage.
            }
        }
    }

    val player = remember(context) { ExoPlayer.Builder(context).build() }
    var isFullscreen by rememberSaveable(jobId, liveMode) { mutableStateOf(false) }
    var isMuted by remember(player) { mutableStateOf(false) }
    var previousVolume by remember(player) { mutableFloatStateOf(1f) }
    var playbackSpeed by remember(player, liveMode) { mutableFloatStateOf(1f) }
    var isPlaying by remember(player) { mutableStateOf(false) }
    var showControls by remember(jobId, liveMode) { mutableStateOf(true) }
    var controlsInteraction by remember(jobId, liveMode) { mutableLongStateOf(0L) }
    var seekFeedbackText by remember(jobId, liveMode) { mutableStateOf<String?>(null) }
    var seekFeedbackInteraction by remember(jobId, liveMode) { mutableLongStateOf(0L) }

    fun revealControls() {
        showControls = true
        controlsInteraction++
    }

    LaunchedEffect(showControls, isPlaying, controlsInteraction, sliderPositionMs != null, pendingSeekMs, waitingForSubtitles) {
        if (showControls && isPlaying && sliderPositionMs == null && pendingSeekMs == null && !waitingForSubtitles) {
            delay(3000L)
            showControls = false
        }
    }
    LaunchedEffect(seekFeedbackInteraction) {
        if (seekFeedbackText != null) {
            delay(650L)
            seekFeedbackText = null
        }
    }
    val activity = remember(context) { context.findStudioActivity() }
    BackHandler(enabled = isFullscreen) { isFullscreen = false }
    DisposableEffect(activity, isFullscreen) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        val insets = window?.decorView?.let { ViewCompat.getRootWindowInsets(it) }
        val statusWasVisible = insets?.isVisible(WindowInsetsCompat.Type.statusBars()) ?: true
        val navigationWasVisible = insets?.isVisible(WindowInsetsCompat.Type.navigationBars()) ?: true
        val oldBehavior = controller?.systemBarsBehavior
        if (isFullscreen) {
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (isFullscreen && controller != null) {
                if (statusWasVisible) controller.show(WindowInsetsCompat.Type.statusBars())
                else controller.hide(WindowInsetsCompat.Type.statusBars())
                if (navigationWasVisible) controller.show(WindowInsetsCompat.Type.navigationBars())
                else controller.hide(WindowInsetsCompat.Type.navigationBars())
                if (oldBehavior != null) controller.systemBarsBehavior = oldBehavior
            }
        }
    }
    // Live playback remains at normal speed to preserve coverage-aware timing.
    LaunchedEffect(player, liveMode, playbackSpeed) {
        player.setPlaybackSpeed(if (liveMode) 1f else playbackSpeed)
    }
    val durationMs = (jobMeta?.durationUs ?: 0L) / 1000L
    fun requestLiveSeek(positionMs: Long) {
        val requested = ProgressiveSeekPolicy.clamp(positionMs, durationMs)
        unreachableSeek = false
        if (ProgressiveSeekPolicy.canUsePage(matchingLive, loadedCoverage, loadedRange, requested)) {
            pendingSeekMs = null
            player.seekTo(requested)
            currentPosMs = requested
            waitingForSubtitles = false
        } else if (ProgressiveSeekPolicy.cannotReach(matchingLive, requested)) {
            pendingSeekMs = null
            unreachableSeek = true
            wantsPlayback = false
            waitingForSubtitles = false
            player.pause()
        } else {
            player.pause()
            pendingSeekMs = requested
            waitingForSubtitles = true
        }
    }
    LaunchedEffect(player, mediaUriString) {
        player.stop()
        player.clearMediaItems()
        currentPosMs = 0L
        if (mediaUriString != null) {
            player.setMediaItem(MediaItem.fromUri(Uri.parse(mediaUriString)))
            player.prepare()
            // Live playback starts only through the coverage-aware controller.
            if (liveMode) player.playWhenReady = false
        }
    }

    LaunchedEffect(player) {
        while (true) {
            currentPosMs = player.currentPosition
            isPlaying = player.isPlaying
            delay(100L)
        }
    }

    LaunchedEffect(player, liveMode, matchingLive, loadedCoverage, loadedRange, wantsPlayback, pendingSeekMs, mediaUriString, durationMs) {
        if (!liveMode) return@LaunchedEffect
        while (true) {
            val requested = pendingSeekMs
            if (requested != null) {
                player.pause()
                if (ProgressiveSeekPolicy.canUsePage(matchingLive, loadedCoverage, loadedRange, requested)) {
                    player.seekTo(requested)
                    currentPosMs = requested
                    pendingSeekMs = null
                    // Re-evaluate the new position on the next controller pass.
                    break
                } else if (ProgressiveSeekPolicy.cannotReach(matchingLive, requested)) {
                    pendingSeekMs = null
                    unreachableSeek = true
                    wantsPlayback = false
                    waitingForSubtitles = false
                    break
                }
            } else if (mediaUriString != null && player.mediaItemCount > 0) {
                val playable = ProgressiveSeekPolicy.canUsePage(
                    matchingLive, loadedCoverage, loadedRange, player.currentPosition
                )
                if (player.playbackState == androidx.media3.common.Player.STATE_ENDED) {
                    wantsPlayback = false
                    waitingForSubtitles = false
                    player.pause()
                } else if (!wantsPlayback) {
                    player.pause()
                    waitingForSubtitles = false
                } else if (!playable) {
                    player.pause()
                    if (ProgressiveSeekPolicy.cannotReach(matchingLive, player.currentPosition)) {
                        wantsPlayback = false
                        waitingForSubtitles = false
                    } else {
                        waitingForSubtitles = true
                    }
                } else if (!waitingForSubtitles ||
                    ProgressiveSeekPolicy.canResume(loadedCoverage, player.currentPosition, durationMs)) {
                    waitingForSubtitles = false
                    if (player.playbackState != androidx.media3.common.Player.STATE_ENDED) player.play()
                } else {
                    player.pause()
                }
            }
            delay(100L)
        }
    }

    DisposableEffect(player, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                wantsPlayback = false
                pendingSeekMs = null
                waitingForSubtitles = false
                if (liveMode) viewModel.updatePlaybackDemand(jobId, null)
                player.pause()
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose {
            lifecycleOwner?.lifecycle?.removeObserver(observer)
            if (liveMode) viewModel.updatePlaybackDemand(jobId, null)
            player.stop()
            player.release()
        }
    }

    // All custom transport actions use the existing live coverage controller.
    fun seekToAbsolute(positionMs: Long) {
        if (mediaUriString == null || durationMs <= 0L) return
        if (liveMode) {
            requestLiveSeek(positionMs)
        } else {
            val clamped = positionMs.coerceIn(0L, durationMs)
            player.seekTo(clamped)
            currentPosMs = clamped
        }
        revealControls()
    }

    fun seekByDelta(deltaMs: Long) {
        if (mediaUriString == null || durationMs <= 0L) return
        seekToAbsolute((pendingSeekMs ?: currentPosMs) + deltaMs)
    }

    fun togglePlayPause() {
        if (mediaUriString == null) return
        if (liveMode) {
            if (wantsPlayback) {
                wantsPlayback = false
                player.pause()
            } else {
                unreachableSeek = false
                wantsPlayback = true
                waitingForSubtitles = false
                if (player.playbackState == androidx.media3.common.Player.STATE_ENDED) requestLiveSeek(0L)
            }
        } else {
            if (player.playWhenReady) {
                player.pause()
            } else {
                if (player.playbackState == androidx.media3.common.Player.STATE_ENDED) player.seekTo(0L)
                player.play()
            }
        }
        revealControls()
    }

    // Long-lived pointer handlers must read the latest composition's coverage and position.
    val onStudioTap by rememberUpdatedState<() -> Unit>({
        if (showControls) showControls = false else revealControls()
    })
    val onStudioDoubleTap by rememberUpdatedState<(Boolean) -> Unit>({ forward ->
        if (mediaUriString != null && durationMs > 0L) {
            seekByDelta(if (forward) 10_000L else -10_000L)
            seekFeedbackText = if (forward) "+10s" else "-10s"
            seekFeedbackInteraction++
        }
    })

    val savedCueIndex = remember(currentCues, liveMode) {
        if (liveMode) null else SavedCueIndex(currentCues)
    }
    val activeCue = if (liveMode) {
        if (ProgressiveSeekPolicy.canUsePage(matchingLive, loadedCoverage, loadedRange, currentPosMs))
            findLiveCue(currentCues, currentPosMs * 1000L) else null
    } else savedCueIndex?.find(currentPosMs * 1000L)
    val activeText = activeCue?.let { cue ->
        if (liveMode && displayMode != "original" && jobMeta?.targetLanguageSetting == "ar" &&
            cue.effectiveTranslation.isNullOrBlank()) "" else cueDisplayText(cue, displayMode)
    }.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = if (isFullscreen) 0.dp else 16.dp, vertical = if (isFullscreen) 0.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(if (isFullscreen) 4.dp else 10.dp)
    ) {
        // Final reference: compact single-line studio header.
        if (!isFullscreen) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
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
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = jobMeta?.mediaTitle ?: (if (isArabic) "استوديو المعاينة" else "Video Studio"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = jobMeta?.let { "${it.actualModelId} • ${it.targetLanguageSetting.uppercase()}" }
                            ?: (if (isArabic) "عرض الفيديو مع الترجمة المتزامنة" else "Video with timed subtitles"),
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = { isFullscreen = true; revealControls() },
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(scheme.primaryContainer.copy(alpha = 0.65f))
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Fullscreen,
                        contentDescription = if (isArabic) "ملء الشاشة" else "Fullscreen",
                        tint = scheme.primary
                    )
                }
            }
        }

        // One player and one subtitle overlay, including during immersive transitions.
        Card(
            modifier = if (isFullscreen) Modifier.fillMaxWidth().weight(1f) else Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(if (isFullscreen) 0.dp else 22.dp),
            colors = CardDefaults.cardColors(containerColor = Color.Black),
            border = BorderStroke(1.dp, scheme.primary.copy(alpha = 0.28f))
        ) {
            Box(
                modifier = Modifier
                    .then(if (isFullscreen) Modifier.fillMaxSize() else Modifier.fillMaxWidth().height(250.dp))
                    .clip(RoundedCornerShape(if (isFullscreen) 0.dp else 22.dp))
            ) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            this.player = player
                            useController = false
                            keepScreenOn = true
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
                AnimatedContent(
                    targetState = activeText,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "subtitle-fade"
                ) { subtitleText ->
                    if (subtitleText.isNotBlank()) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(start = 12.dp, end = 12.dp, bottom = if (showControls) 56.dp else 10.dp)
                        ) {
                            Spacer(modifier = Modifier.weight(verticalPosition.coerceIn(0.10f, 0.95f)))
                            StudioSubtitleOverlay(
                                text = subtitleText,
                                fontSizeSp = fontSizeSp,
                                alignment = studioSubtitleAlignment(alignmentKey),
                                backgroundStyle = backgroundStyle,
                                backgroundOpacity = backgroundOpacity,
                                textColor = studioSubtitleColor(textColorKey)
                            )
                            Spacer(modifier = Modifier.weight((1f - verticalPosition).coerceAtLeast(0.05f)))
                        }
                    }
                }
                // Transparent gesture surface above AndroidView; controls drawn last remain clickable.
                Box(
                    modifier = Modifier.fillMaxSize().pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { onStudioTap() },
                            onDoubleTap = { offset -> onStudioDoubleTap(offset.x >= size.width / 2f) }
                        )
                    }
                )

                StudioControlsVisibility(
                    visible = seekFeedbackText != null,
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Surface(
                        shape = RoundedCornerShape(100.dp),
                        color = Color.Black.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, scheme.primary.copy(alpha = 0.65f))
                    ) {
                        Text(
                            text = seekFeedbackText.orEmpty(),
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                        )
                    }
                }

                StudioControlsVisibility(
                    visible = showControls,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter)
                                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isFullscreen) {
                                Text(
                                    text = jobMeta?.mediaTitle.orEmpty(),
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                )
                            } else {
                                Surface(
                                    shape = RoundedCornerShape(100.dp),
                                    color = Color.Black.copy(alpha = 0.48f),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f))
                                ) {
                                    Text(
                                        text = if (liveMode) {
                                            if (isArabic) "بث مباشر للترجمة" else "LIVE SUBTITLES"
                                        } else {
                                            if (isArabic) "وضع الاستوديو" else "STUDIO"
                                        },
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (!liveMode) {
                                    Surface(
                                        onClick = {
                                            val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
                                            playbackSpeed = speeds[(speeds.indexOf(playbackSpeed) + 1) % speeds.size]
                                            revealControls()
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        color = Color.Black.copy(alpha = 0.55f),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
                                    ) {
                                        Text(
                                            text = if (playbackSpeed == 1f) "1x" else "${playbackSpeed}x",
                                            color = Color.White,
                                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        if (!isMuted) {
                                            previousVolume = player.volume
                                            player.volume = 0f
                                        } else {
                                            player.volume = previousVolume
                                        }
                                        isMuted = !isMuted
                                        revealControls()
                                    },
                                    modifier = Modifier.size(34.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f))
                                ) {
                                    Icon(
                                        imageVector = if (isMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                                        contentDescription = if (isMuted) (if (isArabic) "استعادة الصوت" else "Unmute") else (if (isArabic) "كتم الصوت" else "Mute"),
                                        tint = Color.White, modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { isFullscreen = !isFullscreen; revealControls() },
                                    modifier = Modifier.size(34.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f))
                                ) {
                                    Icon(
                                        imageVector = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                        contentDescription = if (isFullscreen) (if (isArabic) "خروج من ملء الشاشة" else "Exit fullscreen") else (if (isArabic) "ملء الشاشة" else "Fullscreen"),
                                        tint = Color.White, modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Row(
                                modifier = Modifier.align(Alignment.Center),
                                horizontalArrangement = Arrangement.spacedBy(22.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { seekByDelta(-10_000L) },
                                    enabled = mediaUriString != null && durationMs > 0L,
                                    modifier = Modifier.size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.58f))
                                ) {
                                    Icon(Icons.Rounded.Replay10, if (isArabic) "رجوع 10ث" else "Back 10s", tint = Color.White, modifier = Modifier.size(24.dp))
                                }
                                IconButton(
                                    onClick = { togglePlayPause() },
                                    enabled = mediaUriString != null,
                                    modifier = Modifier.size(56.dp).clip(CircleShape).background(scheme.primary)
                                ) {
                                    val playingNow = if (liveMode) wantsPlayback else player.playWhenReady && isPlaying
                                    Icon(
                                        imageVector = if (playingNow) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (playingNow) (if (isArabic) "إيقاف مؤقت" else "Pause") else (if (isArabic) "تشغيل" else "Play"),
                                        tint = scheme.onPrimary, modifier = Modifier.size(32.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { seekByDelta(10_000L) },
                                    enabled = mediaUriString != null && durationMs > 0L,
                                    modifier = Modifier.size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.58f))
                                ) {
                                    Icon(Icons.Rounded.Forward10, if (isArabic) "تقديم 10ث" else "Forward 10s", tint = Color.White, modifier = Modifier.size(24.dp))
                                }
                            }
                        }
                        if (durationMs > 0L) {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter)
                                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f))))
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val displayedMs = (sliderPositionMs?.toLong() ?: (pendingSeekMs ?: currentPosMs))
                                        .coerceIn(0L, durationMs)
                                    Text(
                                        text = formatCompactPlayerTime(displayedMs),
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.Bold
                                    )
                                    Slider(
                                        value = displayedMs.toFloat(),
                                        onValueChange = { sliderPositionMs = it; revealControls() },
                                        onValueChangeFinished = {
                                            sliderPositionMs?.let { seekToAbsolute(it.toLong()) }
                                            sliderPositionMs = null
                                        },
                                        enabled = mediaUriString != null,
                                        valueRange = 0f..durationMs.toFloat(),
                                        colors = SliderDefaults.colors(
                                            thumbColor = scheme.primary,
                                            activeTrackColor = scheme.primary,
                                            inactiveTrackColor = Color.White.copy(alpha = 0.32f)
                                        ),
                                        modifier = Modifier.weight(1f).height(26.dp)
                                    )
                                    Text(
                                        text = formatCompactPlayerTime(durationMs),
                                        color = Color.White.copy(alpha = 0.85f),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Reference compact live status card; keep critical actions available in fullscreen.
        if (liveMode && (!isFullscreen || unreachableSeek || liveReadError ||
                pendingSeekMs != null || waitingForSubtitles)) {
            GlassCard {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = when {
                            matchingLive?.complete == true -> if (isArabic) "اكتملت الترجمة" else "Translation complete"
                            matchingLive?.running != true -> if (isArabic) "توقفت المعالجة؛ المقاطع الجاهزة محفوظة" else "Processing stopped; ready subtitles saved"
                            waitingForSubtitles -> if (isArabic) "انتظار تجهيز الترجمة التالية..." else "Waiting for the next subtitles..."
                            else -> if (isArabic) "الترجمة مستمرة في الخلفية" else "Translation continues in background"
                        },
                        color = scheme.primary,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = (if (isArabic) "الجاهز من البداية: " else "Ready from start: ") +
                            SrtVttExporter.formatTimestamp(matchingLive?.readyThroughUs ?: 0L, '.') +
                            " • " + (if (isArabic) "المتقدم: " else "Lead: ") +
                            ProgressiveSeekPolicy.aheadMs(matchingLive, currentPosMs) / 1000L + (if (isArabic) "ث" else "s"),
                        color = scheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")
                    )
                    if (!isFullscreen) matchingLive?.verifiedIntervals?.takeIf { it.isNotEmpty() }?.let { intervals ->
                        Text(
                            text = (if (isArabic) "نطاقات جاهزة منفصلة: " else "Separate ready ranges: ") + intervals.size,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                    if (unreachableSeek) {
                        Text(
                            text = if (isArabic) "الموضع المطلوب خارج الترجمة المحفوظة؛ المعالجة متوقفة." else
                                "Requested position is outside saved subtitles; processing has stopped.",
                            color = scheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (liveReadError) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isArabic) "تعذر تحميل نافذة الترجمة؛ لن يتم تجاوز الجزء المحفوظ." else
                                    "Subtitle window could not load; playback remains limited to the valid page.",
                                modifier = Modifier.weight(1f),
                                color = scheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                            TextButton(onClick = { retryPage++ }) {
                                Text(if (isArabic) "إعادة المحاولة" else "Retry", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    pendingSeekMs?.let { requested ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = (if (isArabic) "انتظار عند: " else "Waiting at: ") +
                                    SrtVttExporter.formatTimestamp(requested * 1000L, '.'),
                                modifier = Modifier.weight(1f),
                                color = scheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")
                            )
                            TextButton(onClick = {
                                pendingSeekMs = null
                                wantsPlayback = false
                                waitingForSubtitles = false
                                player.pause()
                            }) {
                                Text(if (isArabic) "إلغاء الانتقال" else "Cancel seek", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    if (waitingForSubtitles && pendingSeekMs == null && wantsPlayback) {
                        TextButton(onClick = {
                            wantsPlayback = false
                            waitingForSubtitles = false
                            player.pause()
                        }) {
                            Text(if (isArabic) "إلغاء الاستئناف التلقائي" else "Cancel automatic resume", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // Equal-width workspace tabs from the final reference.
        if (!isFullscreen) {
        SegmentedPillSelector(
            options = if (liveMode) {
                listOf(
                    "0" to (if (isArabic) "المقطع الحالي" else "Nearby"),
                    "1" to (if (isArabic) "المظهر" else "Style")
                )
            } else {
                listOf(
                    "0" to (if (isArabic) "الترجمة" else "Subtitles"),
                    "1" to (if (isArabic) "المظهر" else "Style"),
                    "2" to (if (isArabic) "التصدير" else "Export")
                )
            },
            selected = activeTab.toString(),
            onSelected = { activeTab = it.toIntOrNull() ?: 0 }
        )

        Box(modifier = Modifier.weight(1f)) {
            if (activeTab == 0) {
                StudioSubtitleTimeline(
                    cues = currentCues,
                    active = activeCue,
                    displayMode = displayMode,
                    isArabic = isArabic,
                    canEdit = !liveMode,
                    onSeek = {
                        if (liveMode) requestLiveSeek(it.startUs / 1000L)
                        else player.seekTo(it.startUs / 1000L)
                    },
                    onEdit = { if (!liveMode && viewModel.activeJobId.value == jobId &&
                        viewModel.activeJobEntity.value?.jobId == jobId) editingCue = it }
                )
            } else if (activeTab == 2 && !liveMode) {
                StudioExportAndDetailsTab(
                    jobId = jobId,
                    cuesCount = currentCues.size,
                    jobMeta = jobMeta,
                    viewModel = viewModel,
                    isArabic = isArabic,
                    onOpenResultsEditor = onOpenResultsEditor?.let { openEditor ->
                        { player.pause(); openEditor() }
                    }
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        GlassCard {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp)
                                    .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessLow)),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = if (isArabic) "إعدادات عرض الترجمة" else "Subtitle Display Settings",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = scheme.onSurface
                                )

                                Text(
                                    text = if (isArabic) "وضع العرض" else "Display Mode",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = scheme.onSurfaceVariant,
                                    fontWeight = FontWeight.SemiBold
                                )
                                SegmentedPillSelector(
                                    options = listOf(
                                        "original" to (if (isArabic) "الأصلي" else "Original"),
                                        "translated" to (if (isArabic) "المترجم" else "Translated"),
                                        "both" to (if (isArabic) "كلاهما" else "Both")
                                    ),
                                    selected = displayMode,
                                    onSelected = { displayMode = it }
                                )

                                StudioLabeledSlider(
                                    label = if (isArabic) "حجم الخط" else "Font Size",
                                    valueText = "${fontSizeSp.toInt()}sp",
                                    value = fontSizeSp,
                                    range = 12f..28f,
                                    onValue = { fontSizeSp = it }
                                )

                                Text(
                                    text = if (isArabic) "نمط الخلفية" else "Background Style",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = scheme.onSurfaceVariant,
                                    fontWeight = FontWeight.SemiBold
                                )
                                ScrollablePillTabs(
                                    tabs = listOf(
                                        "compact" to (if (isArabic) "مدمج" else "Compact"),
                                        "band" to (if (isArabic) "شريط" else "Band"),
                                        "shadow" to (if (isArabic) "ظل فقط" else "Shadow"),
                                        "none" to (if (isArabic) "بدون" else "None")
                                    ),
                                    selected = backgroundStyle,
                                    onSelected = { backgroundStyle = it }
                                )

                                if (backgroundStyle == "compact" || backgroundStyle == "band") {
                                    StudioLabeledSlider(
                                        label = if (isArabic) "شفافية الخلفية" else "Background Opacity",
                                        valueText = "${(backgroundOpacity * 100).toInt()}%",
                                        value = backgroundOpacity,
                                        range = 0f..1f,
                                        onValue = { backgroundOpacity = it }
                                    )
                                }

                                Text(
                                    text = if (isArabic) "لون النص" else "Text Color",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = scheme.onSurfaceVariant,
                                    fontWeight = FontWeight.SemiBold
                                )
                                SegmentedPillSelector(
                                    options = listOf(
                                        "white" to (if (isArabic) "أبيض" else "White"),
                                        "yellow" to (if (isArabic) "أصفر" else "Yellow"),
                                        "cyan" to (if (isArabic) "سماوي" else "Cyan"),
                                        "green" to (if (isArabic) "أخضر" else "Green")
                                    ),
                                    selected = textColorKey,
                                    onSelected = { textColorKey = it }
                                )

                                StudioLabeledSlider(
                                    label = if (isArabic) "الموضع الرأسي" else "Vertical Position",
                                    valueText = "${(verticalPosition * 100).toInt()}%",
                                    value = verticalPosition,
                                    range = 0.10f..0.95f,
                                    onValue = { verticalPosition = it }
                                )

                                Text(
                                    text = if (isArabic) "المحاذاة" else "Alignment",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = scheme.onSurfaceVariant,
                                    fontWeight = FontWeight.SemiBold
                                )
                                SegmentedPillSelector(
                                    options = listOf(
                                        "start" to (if (isArabic) "بداية" else "Start"),
                                        "center" to (if (isArabic) "وسط" else "Center"),
                                        "end" to (if (isArabic) "نهاية" else "End")
                                    ),
                                    selected = alignmentKey,
                                    onSelected = { alignmentKey = it }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    }

    editingCue?.let { cue ->
        StudioEditCueDialog(
            cue = cue,
            isArabic = isArabic,
            onDismiss = { editingCue = null },
            onSave = { orig, trans ->
                if (!liveMode && viewModel.activeJobId.value == jobId &&
                    viewModel.activeJobEntity.value?.jobId == jobId) {
                    viewModel.editCue(cue.cueId, orig, trans)
                }
                editingCue = null
            }
        )
    }
}

@Composable
private fun StudioSubtitleTimeline(
    cues: List<SubtitleCue>,
    active: SubtitleCue?,
    displayMode: String,
    isArabic: Boolean,
    canEdit: Boolean,
    onSeek: (SubtitleCue) -> Unit,
    onEdit: (SubtitleCue) -> Unit
) {
    val listState = rememberLazyListState()
    val scheme = MaterialTheme.colorScheme
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var followPlayback by rememberSaveable { mutableStateOf(true) }
    val visibleCues = remember(cues, searchQuery) {
        val q = searchQuery.trim()
        if (q.isBlank()) cues else cues.filter {
            it.effectiveOriginal.contains(q, ignoreCase = true) ||
                it.effectiveTranslation.orEmpty().contains(q, ignoreCase = true)
        }
    }
    val activeIndex = remember(visibleCues, active?.cueId) {
        visibleCues.indexOfFirst { it.cueId == active?.cueId }
    }
    LaunchedEffect(active?.cueId, activeIndex, searchQuery, followPlayback) {
        if (followPlayback && searchQuery.isBlank() && activeIndex >= 0 &&
            listState.layoutInfo.visibleItemsInfo.none { it.index == activeIndex }) {
            listState.animateScrollToItem(activeIndex)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            singleLine = true,
            placeholder = { Text(if (isArabic) "بحث في الترجمة..." else "Search subtitles...") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Rounded.Close, contentDescription = if (isArabic) "مسح البحث" else "Clear search")
                    }
                }
            },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isArabic) "${visibleCues.size} من ${cues.size} مقطع" else "${visibleCues.size} of ${cues.size} cues",
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant
            )
            TextButton(onClick = { followPlayback = !followPlayback }) {
                Text(
                    if (followPlayback) (if (isArabic) "إيقاف التتبع" else "Pause follow")
                    else (if (isArabic) "متابعة الترجمة الحالية" else "Follow playback")
                )
            }
        }
        if (active != null) {
            GlassCard(highlighted = true) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = "${if (isArabic) "الترجمة الحالية" else "Current"} • ${SrtVttExporter.formatTimestamp(active.startUs, ',')}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = scheme.primary
                        )
                        Text(
                            text = cueDisplayText(active, displayMode),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSurface
                        )
                    }
                    OutlinedButton(
                        enabled = canEdit,
                        onClick = { onEdit(active) },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                        Text(
                            text = if (isArabic) "تعديل" else "Edit",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    }
                }
            }
        }

        GlassCard(modifier = Modifier.weight(1f)) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (visibleCues.isEmpty()) {
                    item { Text(if (isArabic) "لا توجد مقاطع مطابقة" else "No matching subtitles", color = scheme.onSurfaceVariant) }
                }
                items(visibleCues, key = { it.cueId }) { cue ->
                    val isActive = cue.cueId == active?.cueId
                    Surface(
                        onClick = { onSeek(cue) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isActive) scheme.primaryContainer else scheme.surfaceContainer,
                        border = BorderStroke(
                            1.dp,
                            if (isActive) scheme.primary else scheme.outlineVariant.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${SrtVttExporter.formatTimestamp(cue.startUs, ',')} → ${SrtVttExporter.formatTimestamp(cue.endUs, ',')}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isActive) scheme.primary else scheme.onSurfaceVariant
                                )
                                IconButton(
                                    enabled = canEdit,
                                    onClick = { onEdit(cue) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = if (isArabic) "تعديل" else "Edit",
                                        tint = if (isActive) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.7f),
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                            Text(
                                text = cueDisplayText(cue, displayMode),
                                color = if (isActive) scheme.onPrimaryContainer else scheme.onSurface,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioLabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValue: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
        }
        Slider(
            value = value,
            onValueChange = onValue,
            valueRange = range,
            modifier = Modifier
                .fillMaxWidth()
                .sizeIn(minHeight = 44.dp)
        )
    }
}

@Composable
private fun StudioEditCueDialog(
    cue: SubtitleCue,
    isArabic: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String?) -> Unit
) {
    var original by remember(cue.cueId) { mutableStateOf(cue.effectiveOriginal) }
    var translated by remember(cue.cueId) { mutableStateOf(cue.effectiveTranslation.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isArabic) "تعديل الترجمة" else "Edit Subtitle",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = original,
                    onValueChange = { original = it },
                    label = { Text(if (isArabic) "النص الأصلي" else "Original Text") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    minLines = 2,
                    maxLines = 4
                )
                OutlinedTextField(
                    value = translated,
                    onValueChange = { translated = it },
                    label = { Text(if (isArabic) "النص المترجم" else "Translated Text") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    minLines = 2,
                    maxLines = 4
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(original, translated.ifBlank { null }) },
                enabled = original.isNotBlank()
            ) {
                Text(if (isArabic) "حفظ" else "Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isArabic) "إلغاء" else "Cancel")
            }
        },
        shape = RoundedCornerShape(24.dp)
    )
}

private fun cueDisplayText(cue: SubtitleCue, mode: String): String {
    val original = cue.effectiveOriginal.trim()
    val translated = (cue.effectiveTranslation ?: cue.effectiveOriginal).trim()
    return when (mode) {
        "original" -> original
        "both" -> if (translated.isBlank() || translated == original) original else "$original\n$translated"
        else -> translated
    }
}

@Composable
private fun StudioSubtitleOverlay(
    text: String,
    fontSizeSp: Float,
    alignment: TextAlign,
    backgroundStyle: String,
    backgroundOpacity: Float,
    textColor: Color
) {
    val shadowOnly = backgroundStyle == "shadow"
    val lines = text.split('\n', limit = 2)
    val content: @Composable () -> Unit = {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (lines.size > 1) {
                StudioDirectedText(
                    text = lines.first(),
                    modifier = Modifier.fillMaxWidth(),
                    fontSizeSp = fontSizeSp * 0.78f,
                    alignment = alignment,
                    color = Color.White.copy(alpha = 0.74f),
                    shadow = Shadow(Color.Black.copy(alpha = 0.5f), Offset(1f, 1f), 2f)
                )
            }
            StudioDirectedText(
                text = lines.last(),
                modifier = Modifier.fillMaxWidth(),
                fontSizeSp = fontSizeSp,
                alignment = alignment,
                color = textColor,
                shadow = if (shadowOnly) Shadow(Color.Black, Offset(2f, 2f), 5f)
                else Shadow(Color.Black.copy(alpha = 0.65f), Offset(1f, 1f), 2f)
            )
        }
    }
    when (backgroundStyle) {
        "band" -> Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFF0F172A).copy(alpha = (backgroundOpacity.coerceIn(0f, 1f) * 0.88f).coerceAtLeast(0.30f))
        ) { content() }
        "compact" -> Surface(
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentWidth(Alignment.CenterHorizontally),
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFF0F172A).copy(alpha = (backgroundOpacity.coerceIn(0f, 1f) * 0.88f).coerceAtLeast(0.30f))
        ) { content() }
        else -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { content() }
    }
}

@Composable
private fun StudioDirectedText(
    text: String,
    modifier: Modifier,
    fontSizeSp: Float,
    alignment: TextAlign,
    color: Color,
    shadow: Shadow
) {
    CompositionLocalProvider(LocalLayoutDirection provides studioContentDirection(text)) {
        Text(
            text = text,
            modifier = modifier,
            color = color,
            textAlign = alignment,
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp * 1.25f).sp,
            style = TextStyle(shadow = shadow)
        )
    }
}

private fun studioSubtitleColor(value: String): Color = when (value) {
    "yellow" -> Color(0xFFFFEB3B)
    "cyan" -> Color(0xFF80DEEA)
    "green" -> Color(0xFFA5D6A7)
    else -> Color.White
}

private fun studioSubtitleAlignment(value: String): TextAlign = when (value) {
    "start" -> TextAlign.Start
    "end" -> TextAlign.End
    else -> TextAlign.Center
}

private fun studioContentDirection(text: String): LayoutDirection {
    text.forEach { ch ->
        when (Character.getDirectionality(ch)) {
            Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return LayoutDirection.Ltr
            Character.DIRECTIONALITY_RIGHT_TO_LEFT,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> return LayoutDirection.Rtl
        }
    }
    return LayoutDirection.Ltr
}


@Composable
private fun StudioExportAndDetailsTab(
    jobId: String,
    cuesCount: Int,
    jobMeta: com.transvibe.app.persistence.JobEntity?,
    viewModel: TransVibeViewModel,
    isArabic: Boolean,
    onOpenResultsEditor: (() -> Unit)?
) {
    val scheme = MaterialTheme.colorScheme
    var bilingualExport by rememberSaveable(jobId) { mutableStateOf(false) }
    val activeJobId by viewModel.activeJobId.collectAsState()
    val exportMedia = jobMeta?.takeIf { it.jobId == jobId }
    val canExport = exportMedia != null && activeJobId == jobId && cuesCount > 0

    val srtLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/x-subrip")) { uri ->
        if (uri != null && viewModel.activeJobId.value == jobId &&
            viewModel.activeJobEntity.value?.jobId == jobId && viewModel.activeCues.value.isNotEmpty()) {
            viewModel.exportSubtitles(uri, asVtt = false, bilingual = bilingualExport)
        }
    }
    val vttLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/vtt")) { uri ->
        if (uri != null && viewModel.activeJobId.value == jobId &&
            viewModel.activeJobEntity.value?.jobId == jobId && viewModel.activeCues.value.isNotEmpty()) {
            viewModel.exportSubtitles(uri, asVtt = true, bilingual = bilingualExport)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GlassCard {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = if (isArabic) "تصدير ملفات الترجمة" else "Export Subtitles",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSurface
                        )
                    }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(enabled = canExport) { bilingualExport = !bilingualExport },
                        shape = RoundedCornerShape(14.dp),
                        color = scheme.surfaceContainer.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.55f))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = bilingualExport,
                                onCheckedChange = { bilingualExport = it },
                                enabled = canExport,
                                colors = CheckboxDefaults.colors(checkedColor = scheme.primary)
                            )
                            Text(
                                text = if (isArabic) "تصدير ثنائي اللغة (عربي + أصلي)" else "Bilingual export (Original + Translated)",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = scheme.onSurface
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SecondaryActionButton(
                            text = "SRT",
                            onClick = {
                                exportMedia?.takeIf { canExport }?.let {
                                    srtLauncher.launch(SubtitleExportFileName.fromMediaTitle(it.mediaTitle, asVtt = false))
                                }
                            },
                            enabled = canExport,
                            icon = Icons.Rounded.SaveAlt,
                            modifier = Modifier.weight(1f)
                        )
                        SecondaryActionButton(
                            text = "VTT",
                            onClick = {
                                exportMedia?.takeIf { canExport }?.let {
                                    vttLauncher.launch(SubtitleExportFileName.fromMediaTitle(it.mediaTitle, asVtt = true))
                                }
                            },
                            enabled = canExport,
                            icon = Icons.Rounded.SaveAlt,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    SecondaryActionButton(
                        text = if (isArabic) "التحقق من جاهزية MP4" else "Check MP4 readiness",
                        onClick = { viewModel.requestVideoBurnInCheck(jobId) },
                        enabled = canExport,
                        icon = Icons.Rounded.SaveAlt,
                        modifier = Modifier.fillMaxWidth()
                    )
                    PreviewMp4ExportPanel(jobId, viewModel, isArabic, canExport && exportMedia?.state == "COMPLETED")
                    onOpenResultsEditor?.let { openEditor ->
                        SecondaryActionButton(
                            text = if (isArabic) "إعادة الترجمة والتحرير المتقدم" else "Re-translate & advanced editor",
                            onClick = {
                                if (viewModel.activeJobId.value == jobId &&
                                    viewModel.activeJobEntity.value?.jobId == jobId) openEditor()
                            },
                            enabled = canExport,
                            icon = Icons.Rounded.Edit,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Text(
                        text = if (isArabic) "تصدير MP4 النهائي غير معتمد بعد؛ ملفات SRT وVTT متاحة."
                        else "Production MP4 burn-in is not yet approved; SRT and VTT export are available.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                }
            }
        }
        exportMedia?.let { meta ->
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        StudioBentoMetricCard(
                            icon = Icons.Rounded.Subtitles,
                            label = if (isArabic) "عدد المقاطع" else "Cues",
                            value = cuesCount.toString(),
                            highlighted = true,
                            modifier = Modifier.weight(1f)
                        )
                        StudioBentoMetricCard(
                            icon = Icons.Rounded.Memory,
                            label = if (isArabic) "المحرك" else "Engine",
                            value = meta.actualEngineId,
                            highlighted = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        StudioBentoMetricCard(
                            icon = Icons.Rounded.Psychology,
                            label = if (isArabic) "النموذج" else "Model",
                            value = meta.actualModelId,
                            modifier = Modifier.weight(1f)
                        )
                        StudioBentoMetricCard(
                            icon = Icons.Rounded.VerifiedUser,
                            label = "SHA-256",
                            value = meta.modelSha256?.take(12) ?: (if (isArabic) "غير متاح" else "Unavailable"),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}


@Composable
private fun StudioBentoMetricCard(
    icon: ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false
) {
    val scheme = MaterialTheme.colorScheme
    GlassCard(modifier = modifier, highlighted = highlighted) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier.size(30.dp).clip(CircleShape).background(scheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// Resolve the receiver-free animation outside the nested ColumnScope/BoxScope.
@Composable
private fun StudioControlsVisibility(
    visible: Boolean,
    modifier: Modifier,
    content: @Composable () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        content()
    }
}

private fun formatCompactPlayerTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val hrs = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hrs > 0L) {
        String.format(java.util.Locale.US, "%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format(java.util.Locale.US, "%02d:%02d", mins, secs)
    }
}

private tailrec fun Context.findStudioActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> if (baseContext === this) null else baseContext.findStudioActivity()
    else -> null
}
