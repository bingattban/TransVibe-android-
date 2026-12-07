"""Shared owner UI components: preserve compatibility and safe thumbnail fallback."""
from pathlib import Path
import unittest

UI = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app/presentation/components/DesignSystem.kt"

class OwnerSharedDesignSystem(unittest.TestCase):
    def test_compatibility_and_theme_contrast(self):
        s = UI.read_text(encoding="utf-8")
        for token in ("TransVibeBackground(content = content)", "CompositionLocalProvider(LocalContentColor provides scheme.onSurface)",
                      "containerColor = scheme.surfaceContainerLow", "leading: (@Composable () -> Unit)? = null",
                      "trailing: (@Composable () -> Unit)? = null", "if (leading != null)", "if (trailing != null)",
                      "enabled = enabled", "onClick()", "HapticFeedbackType.TextHandleMove"):
            self.assertIn(token, s)

    def test_video_thumbnail_bounded_cache_and_fallback(self):
        s = UI.read_text(encoding="utf-8")
        for token in ("LruCache<String, Bitmap>(24)", "LaunchedEffect(mediaUriString)",
                      "mediaUriString.isNullOrBlank()", "withContext(Dispatchers.IO)",
                      "val maxDim = 144", "retriever.release()", "Icons.Rounded.VideoFile"):
            self.assertIn(token, s)

if __name__ == "__main__":
    unittest.main()
