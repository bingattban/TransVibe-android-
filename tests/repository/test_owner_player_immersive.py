"""Keep immersive controls independent of the verified live playback controller."""
from pathlib import Path
import unittest

PLAYER = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app/presentation/screens/PlayerPreviewScreen.kt"

class PlayerImmersiveContract(unittest.TestCase):
    def test_one_player_and_restore_system_bars(self):
        s = PLAYER.read_text(encoding="utf-8")
        self.assertEqual(s.count("ExoPlayer.Builder(context).build()"), 1)
        self.assertEqual(s.count("PlayerView(ctx)"), 1)
        for token in ("BackHandler(enabled = isFullscreen) { isFullscreen = false }",
                      "controller?.hide(WindowInsetsCompat.Type.systemBars())",
                      "statusWasVisible", "navigationWasVisible", "oldBehavior",
                      "if (statusWasVisible) controller.show", "if (navigationWasVisible) controller.show",
                      "modifier = if (isFullscreen) Modifier.fillMaxWidth().weight(1f)",
                      "StudioSubtitleOverlay(", "player.release()"):
            self.assertIn(token, s)

    def test_speed_and_mute_do_not_bypass_live_controller(self):
        s = PLAYER.read_text(encoding="utf-8")
        for token in ("player.setPlaybackSpeed(if (liveMode) 1f else playbackSpeed)",
                      "previousVolume = player.volume", "player.volume = 0f",
                      "player.volume = previousVolume",
                      "useController = false",
                      "seekByDelta(-10_000L)", "seekByDelta(10_000L)",
                      "seekToAbsolute((pendingSeekMs ?: currentPosMs) + deltaMs)",
                      "requestLiveSeek(positionMs)",
                      "ProgressiveSeekPolicy.canUsePage(",
                      "sliderPositionMs?.let { seekToAbsolute(it.toLong()) }",
                      "activeTab == 2 && !liveMode"):
            self.assertIn(token, s)

if __name__ == "__main__":
    unittest.main()
