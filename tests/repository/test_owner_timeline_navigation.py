"""Timeline controls and setup navigation must preserve existing workflow safeguards."""
from pathlib import Path
import unittest

UI = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app/presentation"

class OwnerTimelineNavigation(unittest.TestCase):
    def test_timeline_search_and_optional_follow(self):
        s = (UI / "screens/PlayerPreviewScreen.kt").read_text(encoding="utf-8")
        for token in ('var followPlayback by rememberSaveable { mutableStateOf(true) }',
                      'if (followPlayback && searchQuery.isBlank() && activeIndex >= 0 &&',
                      'listState.layoutInfo.visibleItemsInfo.none { it.index == activeIndex }',
                      'listState.animateScrollToItem(activeIndex)',
                      'followPlayback = !followPlayback',
                      'IconButton(onClick = { searchQuery = "" })',
                      'visibleCues.size', 'cues.size',
                      'items(visibleCues, key = { it.cueId })',
                      'canEdit = !liveMode', 'if (liveMode) requestLiveSeek(it.startUs / 1000L)'):
            self.assertIn(token, s)

    def test_setup_detour_preserves_back_stack(self):
        s = (UI / "navigation/TransVibeNavGraph.kt").read_text(encoding="utf-8")
        section = s.split("composable(Routes.SETUP) {", 1)[1].split("composable(Routes.PROCESSING)", 1)[0]
        self.assertIn("onOpenModels = { navController.navigate(Routes.MODELS) { launchSingleTop = true } }", section)
        self.assertNotIn("openSection(Routes.MODELS)", section)
        self.assertNotIn("popUpTo(", section)
        self.assertIn("onBack = { navController.popBackStack() }", section)
        self.assertIn("onStartProcessing = { navController.navigate(Routes.PROCESSING) { launchSingleTop = true } }", section)

if __name__ == "__main__":
    unittest.main()
