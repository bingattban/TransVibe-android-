"""Playback demand changes only window granularity, never checkpoint/coverage authority."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class PlaybackDemandContracts(unittest.TestCase):
    def test_demand_is_job_scoped_and_does_not_seek_decoder(self):
        src = (ROOT / "processing/ProcessingOrchestrator.kt").read_text()
        policy = (ROOT / "processing/PlaybackDemandPolicy.kt").read_text()
        self.assertIn("coverage.jobId != demand.jobId", policy)
        self.assertIn("minOf(baseSamples, ProgressivePlayback.FIRST_WINDOW_SAMPLES)", policy)
        self.assertIn("windowLimit = PlaybackDemandPolicy.windowSamples(", src)
        self.assertEqual(src.count("decoder.streamDecodedPcm(mediaUri, trackIndex, resumeFromUs)"), 1)
        self.assertIn("if (it?.jobId == jobId) null else it", src)
        self.assertEqual(src.count("playbackDemand.set(null)"), 2)

    def test_player_publishes_coarse_demand_and_clears_on_exit(self):
        player = (ROOT / "presentation/screens/PlayerPreviewScreen.kt").read_text()
        self.assertIn("PlaybackDemandPolicy.bucket(pendingSeekMs ?: currentPosMs)", player)
        self.assertIn("(wantsPlayback || pendingSeekMs != null)", player)
        self.assertIn("viewModel.updatePlaybackDemand(jobId, demandPosition)", player)
        self.assertEqual(player.count("viewModel.updatePlaybackDemand(jobId, null)"), 2)

if __name__ == "__main__":
    unittest.main()
