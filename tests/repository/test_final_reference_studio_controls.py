"""Reference custom playback UI; structural checks, not device validation."""
from pathlib import Path
import unittest

PLAYER = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app/presentation/screens/PlayerPreviewScreen.kt"

class FinalReferenceStudioControls(unittest.TestCase):
    def test_one_player_and_reference_controls(self):
        s = PLAYER.read_text(encoding="utf-8")
        self.assertEqual(s.count("PlayerView(ctx)"), 1)
        self.assertIn("useController = false", s)
        for token in ("height(250.dp)", "detectTapGestures(", "onStudioDoubleTap(offset.x >= size.width / 2f)",
                      "rememberUpdatedState<(Boolean) -> Unit>", "Icons.Rounded.Replay10", "Icons.Rounded.Forward10",
                      "formatCompactPlayerTime(displayedMs)", "formatCompactPlayerTime(durationMs)",
                      "CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr)",
                      "bottom = if (showControls) 56.dp else 10.dp"):
            self.assertIn(token, s)

    def test_transport_uses_live_gate_and_retains_cancellation(self):
        s = PLAYER.read_text(encoding="utf-8")
        seek = s.split("fun seekToAbsolute(positionMs: Long)", 1)[1].split("fun seekByDelta", 1)[0]
        self.assertIn("if (liveMode) {\n            requestLiveSeek(positionMs)\n        } else {", seek)
        self.assertIn("positionMs.coerceIn(0L, durationMs)", seek)
        for token in ("seekToAbsolute((pendingSeekMs ?: currentPosMs) + deltaMs)",
                      "sliderPositionMs?.let { seekToAbsolute(it.toLong()) }",
                      "player.setPlaybackSpeed(if (liveMode) 1f else playbackSpeed)",
                      "pendingSeekMs?.let { requested ->",
                      "if (waitingForSubtitles && pendingSeekMs == null && wantsPlayback)",
                      "if (liveMode) requestLiveSeek(it.startUs / 1000L)"):
            self.assertIn(token, s)

    def test_control_visibility_uses_receiver_free_composable(self):
        s = PLAYER.read_text(encoding="utf-8")
        screen, helper = s.split("private fun StudioControlsVisibility(", 1)
        self.assertNotIn("AnimatedVisibility(", screen)
        self.assertEqual(screen.count("StudioControlsVisibility("), 2)
        self.assertIn("visible = seekFeedbackText != null", screen)
        self.assertIn("visible = showControls", screen)
        self.assertIn("content: @Composable () -> Unit", helper)
        self.assertIn("AnimatedVisibility(", helper)
        self.assertIn("modifier = modifier", helper)
        self.assertIn("enter = fadeIn()", helper)
        self.assertIn("exit = fadeOut()", helper)
        self.assertEqual(s.count("AnimatedVisibility("), 1)

    def test_auto_hide_does_not_interrupt_scrubbing_or_waiting(self):
        s = PLAYER.read_text(encoding="utf-8")
        self.assertIn("showControls && isPlaying && sliderPositionMs == null && pendingSeekMs == null && !waitingForSubtitles", s)
        self.assertIn("controlsInteraction++", s)
        self.assertIn("seekFeedbackInteraction++", s)
        self.assertIn("delay(3000L)", s)

if __name__ == "__main__":
    unittest.main()
