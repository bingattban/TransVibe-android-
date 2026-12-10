"""Owner final ZIP: direct Home picker and merged setup card; source checks only."""
from pathlib import Path
import unittest

UI = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app/presentation"

class FinalReferenceHomeSetup(unittest.TestCase):
    def test_home_native_picker_carries_selected_uri(self):
        home = (UI / "screens/HomeScreen.kt").read_text(encoding="utf-8")
        nav = (UI / "navigation/TransVibeNavGraph.kt").read_text(encoding="utf-8")
        self.assertIn('ActivityResultContracts.OpenDocument()', home)
        self.assertIn('if (uri != null && !isBusy) onNewVideo(uri.toString())', home)
        self.assertIn('pickerLauncher.launch(arrayOf("video/*", "audio/*"))', home)
        self.assertIn('android.net.Uri.encode(uri)', nav)
        self.assertIn('initialMediaUri = mediaUri', nav)
        self.assertIn('composable(Routes.PICKER)', nav)

    def test_new_uri_is_guarded_and_reference_dropzone_is_present(self):
        setup = (UI / "screens/ProcessingSetupScreen.kt").read_text(encoding="utf-8")
        for token in ('mutableStateOf(initialMediaUri)', 'LaunchedEffect(initialMediaUri)',
                      'viewModel.inspectSelectedVideo(app, Uri.parse(initialMediaUri))',
                      'requestedMediaUri == media.uriString',
                      'inspected?.takeUnless { awaitingInspection }',
                      'PathEffect.dashPathEffect(floatArrayOf(14f, 10f))',
                      'media.audioTracks.size == 1', 'media.audioTracks.size > 1',
                      'media.audioTracks.isEmpty()', 'viewModel.selectAudioTrack(track.trackIndex)',
                      'enabled = mediaReady && selectedReady && languageReady',
                      'mediaReady && selectedReady && languageReady && viewModel.startProcessing(app, sourceLang, targetLang)'):
            self.assertIn(token, setup)

if __name__ == "__main__":
    unittest.main()
