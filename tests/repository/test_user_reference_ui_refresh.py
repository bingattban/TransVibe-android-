"""Reference visual migration contract; tests-first gate for UI-only changes."""
from pathlib import Path
import unittest

ROOT=Path(__file__).resolve().parents[2]
def read(rel): return (ROOT/rel).read_text(encoding="utf-8")

class UserReferenceUI(unittest.TestCase):
    def test_dark_and_light_theme(self):
        s=read("app/src/main/java/com/transvibe/app/presentation/theme/TransVibeTheme.kt")
        for token in ("lightColorScheme(", "darkColorScheme(", "themeMode:", "Brush.radialGradient", "RoundedCornerShape(22.dp)"):
            self.assertIn(token,s)
        # The owner's two radial accents must be drawn over a theme-aware canvas.
        self.assertEqual(s.count("brush = Brush.radialGradient("), 2)
        self.assertIn(".background(scheme.background)", s)
        self.assertIn("scheme.primary.copy(alpha =", s)
        self.assertIn("scheme.tertiary.copy(alpha =", s)
        self.assertIn("LocalContentColor provides scheme.onBackground", s)
        self.assertIn('"light" -> false', s)
        self.assertIn('"dark" -> true', s)

    def test_system_bars_follow_theme_and_cairo_weights(self):
        import xml.etree.ElementTree as ET
        xml = ET.fromstring(read("app/src/main/res/values/themes.xml"))
        items = {item.attrib["name"]: item.text for item in xml.findall("./style/item")}
        for name in ("android:statusBarColor", "android:navigationBarColor"):
            self.assertEqual(items[name], "@android:color/transparent")
        activity = read("app/src/main/java/com/transvibe/app/MainActivity.kt")
        for token in ("SystemBarStyle.dark(", "SystemBarStyle.light(",
                      "enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)",
                      '"light" -> false', '"dark" -> true', "isSystemInDarkTheme()"):
            self.assertIn(token, activity)
        fonts = ET.fromstring(read("app/src/main/res/font/cairo.xml"))
        ns = "{http://schemas.android.com/apk/res-auto}"
        weights = {font.attrib[ns + "fontWeight"]: font.attrib[ns + "font"] for font in fonts}
        self.assertEqual(weights, {
            "400": "@font/cairo_regular", "500": "@font/cairo_medium",
            "600": "@font/cairo_semibold", "700": "@font/cairo_bold",
            "800": "@font/cairo_extrabold",
        })

    def test_subtitle_style_preferences_are_additive(self):
        prefs = read("app/src/main/java/com/transvibe/app/persistence/UserPreferencesStore.kt")
        for field, key, default in (
            ("subtitleDisplayMode", "SUB_DISPLAY_MODE", '"translated"'),
            ("subtitleFontSizeSp", "SUB_FONT_SIZE", "17f"),
            ("subtitleBackgroundStyle", "SUB_BG_STYLE", '"compact"'),
            ("subtitleBackgroundOpacity", "SUB_BG_OPACITY", "0.72f"),
            ("subtitleTextColor", "SUB_TEXT_COLOR", '"white"'),
            ("subtitleAlignment", "SUB_ALIGNMENT", '"center"'),
            ("subtitleVerticalPosition", "SUB_VERTICAL_POS", "0.86f"),
        ):
            self.assertIn(f"{field} = prefs[Keys.{key}] ?: {default}", prefs)
            self.assertIn(f"it[Keys.{key}] =", prefs)
        self.assertIn("suspend fun saveSubtitleStyle(", prefs)
        vm = read("app/src/main/java/com/transvibe/app/presentation/TransVibeViewModel.kt")
        self.assertIn("container.preferences.saveSubtitleStyle(", vm)

    def test_branding_and_launcher(self):
        # Authoritative owner-provided legacy assets replace temporary vector
        # prototypes without duplicating Android resource entry names.
        self.assertTrue((ROOT/"app/src/main/res/drawable-nodpi/transvibe_welcome_logo.png").is_file())
        self.assertFalse((ROOT/"app/src/main/res/drawable/transvibe_welcome_logo.xml").exists())
        self.assertTrue((ROOT/"app/src/main/res/mipmap-hdpi/ic_launcher.png").is_file())
        self.assertFalse((ROOT/"app/src/main/res/mipmap-hdpi/ic_launcher.webp").exists())
        icon = read("app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml")
        self.assertIn("@mipmap/ic_launcher_foreground", icon)
        self.assertIn("@mipmap/ic_launcher_background", icon)
        self.assertIn("@mipmap/ic_launcher_monochrome", icon)
        welcome = read("app/src/main/java/com/transvibe/app/presentation/screens/WelcomeScreen.kt")
        self.assertIn("R.drawable.transvibe_welcome_logo", welcome)
        self.assertIn("onContinue", welcome)
    def test_bottombar_retains_processing_routes(self):
        s=read("app/src/main/java/com/transvibe/app/presentation/navigation/TransVibeNavGraph.kt")
        for token in ("TransVibeBottomNavigation","currentBackStackEntryAsState","restoreState = true","saveState = true", "Routes.PROCESSING","Routes.RESULTS"):
            self.assertIn(token,s)
    def test_saved_theme_additive(self):
        s=read("app/src/main/java/com/transvibe/app/persistence/UserPreferencesStore.kt")
        self.assertIn('val themeMode: String = "system"',s)
        self.assertIn("setThemeMode(",s)
        self.assertIn('preferencesDataStore(name = "transvibe_prefs")',s)
    def test_processing_does_not_confuse_audio_and_translation(self):
        s=read("app/src/main/java/com/transvibe/app/presentation/screens/ProcessingScreen.kt")
        for token in ("JobState.TRANSLATING","LinearProgressIndicator","viewModel.cancelProcessing(app)","onOpenResults(jobId!!)"):
            self.assertIn(token,s)
    def test_welcome_keeps_language_and_onboarding(self):
        s=read("app/src/main/java/com/transvibe/app/presentation/screens/WelcomeScreen.kt")
        for token in ("R.drawable.transvibe_welcome_logo",'options = listOf("ar" to "العربية", "en" to "English")','onSelected = onSelectLanguage',"onContinue"):
            self.assertIn(token,s)
if __name__=="__main__": unittest.main()
