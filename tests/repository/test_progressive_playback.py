"""Live playback must not bypass translation persistence or job ownership."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class ProgressivePlaybackContract(unittest.TestCase):
    def test_first_window_and_batched_translation_before_stream_finishes(self):
        src = (ROOT / "processing/ProcessingOrchestrator.kt").read_text()
        self.assertIn("ProgressivePlayback.windowSamples(existing == null, false, maxWindowSamples)", src)
        self.assertIn("existing == null, _progressivePlayback.value?.hasCues == true, maxWindowSamples", src)
        self.assertIn("ProgressiveWindowItem.WindowEnd", src)
        self.assertIn("batch = entities, session = progressiveSession", src)
        self.assertLess(src.index("transcriptDao.commitAsrSegment("), src.index("batch = entities"))
        self.assertLess(src.index("batch = entities"), src.index("producer.join()"))
        self.assertIn("if (translated.isSuccess)", src)
        self.assertIn("progressiveAvailable = false", src)
        self.assertIn("if (existing == null) ProgressivePlayback(jobId) else recoveredLive", src)
        self.assertIn("releaseProgressiveSession(progressiveSession)", src)

    def test_live_route_and_read_only_job_scoped_preview(self):
        screen = (ROOT / "presentation/screens/ProcessingScreen.kt").read_text()
        nav = (ROOT / "presentation/navigation/TransVibeNavGraph.kt").read_text()
        player = (ROOT / "presentation/screens/PlayerPreviewScreen.kt").read_text()
        self.assertIn("متابعة الفيديو", screen)
        self.assertIn("it.jobId == jobId && it.running && it.canPlay(0L)", screen)
        self.assertIn('navController.navigate("watch/$jobId")', nav)
        self.assertIn("liveMode = true", nav)
        self.assertIn("live?.takeIf { it.jobId == jobId }", player)
        self.assertIn("viewModel.readProgressivePreview(jobId, requestedRange)", player)
        self.assertIn("loadedCoverage = matchingLive.copy(", player)
        self.assertIn("matchingLive, loadedCoverage, loadedRange, player.currentPosition", player)
        self.assertIn("player.pause()", player)
        self.assertIn("canEdit = !liveMode", player)
        self.assertGreaterEqual(player.count("enabled = canEdit"), 2)
        self.assertIn("onEdit = { if (!liveMode && viewModel.activeJobId.value == jobId &&", player)
        self.assertIn("viewModel.activeJobEntity.value?.jobId == jobId) editingCue = it }", player)
        self.assertIn("if (!liveMode && viewModel.activeJobId.value == jobId &&\n"
                      "                    viewModel.activeJobEntity.value?.jobId == jobId) {\n"
                      "                    viewModel.editCue(cue.cueId, orig, trans)", player)

if __name__ == "__main__":
    unittest.main()
