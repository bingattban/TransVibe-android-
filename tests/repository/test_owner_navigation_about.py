"""Owner navigation UI: preserve working routes and the final reference direct picker."""
from pathlib import Path
import unittest

UI = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app/presentation"

class OwnerNavigationAbout(unittest.TestCase):
    def test_shared_snackbar_and_theme_aware_bottom_bar(self):
        s = (UI / "navigation/TransVibeNavGraph.kt").read_text(encoding="utf-8")
        for token in ("LocalAppSnackbar provides { message ->", "remember { SnackbarHostState() }",
                      "snackbarHostState.currentSnackbarData?.dismiss()", "snackbarHostState.showSnackbar(message)",
                      "snackbarHost = { SnackbarHost(hostState = snackbarHostState) }",
                      ".navigationBarsPadding()", "scheme.background.luminance() < 0.5f",
                      "contentColor = MaterialTheme.colorScheme.onBackground"):
            self.assertIn(token, s)

    def test_staged_migration_preserves_existing_entry_points(self):
        s = (UI / "navigation/TransVibeNavGraph.kt").read_text(encoding="utf-8")
        for token in ("composable(Routes.PICKER)", "composable(Routes.TRANSLATION_PACKS)",
                      "Routes.MODEL_DETAILS,", "Routes.RESULTS,", "Routes.PLAYER,", "Routes.LIVE_PLAYER,",
                      "onNewVideo = { uri ->", "Routes.SETUP_SELECTED,",
                      'navController.navigate("setup_selected/${android.net.Uri.encode(uri)}")',
                      'navArgument("mediaUri") { type = NavType.StringType }',
                      "initialMediaUri = mediaUri",
                      "onPreviewPlayer = {", 'previous?.destination?.route == Routes.PLAYER',
                      'previous.arguments?.getString("jobId") == jobId',
                      'navController.navigate("player/$jobId")',
                      'navController.navigate("watch/$jobId")', "liveMode = true",
                      '"player/$initialNotificationJobId"', "saveState = true", "restoreState = true"):
            self.assertIn(token, s)

    def test_about_keeps_build_identity_and_diagnostic_notice(self):
        s = (UI / "screens/AboutScreen.kt").read_text(encoding="utf-8")
        for token in ("leading = {", "onClick = onBack", "color = scheme.onPrimaryContainer",
                      "BuildConfig.VERSION_NAME", "BuildConfig.VERSION_CODE", "BuildConfig.APPLICATION_ID",
                      "BuildConfig.DIAGNOSTIC_NATIVE_ALLOWED", "AboutSpecTable"):
            self.assertIn(token, s)

if __name__ == "__main__":
    unittest.main()
