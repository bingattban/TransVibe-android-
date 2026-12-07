"""Owner UI archive: keep first-launch and recovery behaviors intact."""
from pathlib import Path
import unittest

UI = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app/presentation/screens"

class OwnerWelcomeRecovery(unittest.TestCase):
    def test_welcome_retains_accessible_actions_and_logo(self):
        s = (UI / "WelcomeScreen.kt").read_text(encoding="utf-8")
        for token in (".size(124.dp)", ".safeDrawingPadding()", ".verticalScroll(rememberScrollState())",
                      ".weight(1f)", "R.drawable.transvibe_welcome_logo",
                      "onSelected = onSelectLanguage", "onClick = onContinue",
                      "color = scheme.onPrimaryContainer"):
            self.assertIn(token, s)
        self.assertNotIn("Brush.verticalGradient", s)

    def test_recovery_preserves_message_and_dismissal(self):
        s = (UI / "RecoveryDialog.kt").read_text(encoding="utf-8")
        for token in ("text = message", "onDismissRequest = onDismiss", "TextButton(onClick = onDismiss)",
                      "Icons.Rounded.WarningAmber", "statusColors.warningContainer",
                      "tint = statusColors.warning", "color = scheme.onSurfaceVariant"):
            self.assertIn(token, s)

if __name__ == "__main__":
    unittest.main()
