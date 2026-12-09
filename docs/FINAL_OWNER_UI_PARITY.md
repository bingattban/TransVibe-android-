# Final owner UI archive reconciliation (2026-12-08)

Reference: TransVibe_شاشات_النهائي_الكامل.zip
SHA-256: 01607e62a5ed2328119ac9d9cc5bb68109d1b3513c1e3b62bec6acaea7baab6f
Baseline main: a50cff4bcca29f6891936c0412067be87cfb6384

Direct Git blob comparison of 20 presentation/entry files: 8 identical, 12 different.
This is source identity, not a visual acceptance percentage.

| File | Reference blob | Baseline status |
| --- | --- | --- |
| MainActivity.kt | 62dce52ed3ac2b366c60bc889b97075af933b1ec | identical |
| DesignSystem.kt | 6787b2cf5be5f55d56039c5f1ec825b0fa6b4319 | identical |
| DropdownChoice.kt | dc4e02012d4d1584133c4b3145bad141df077573 | identical |
| AboutScreen.kt | bb0fb209ac4249e23cbeff50325e94f6779ec5a2 | identical |
| PreviewMediaUri.kt | 9211b97bdef3df3de9b1426f93a834ccf6000b2a | identical |
| RecoveryDialog.kt | 2fa14aefdd39121ad357e04ed5e50aebadef2460 | identical |
| WelcomeScreen.kt | fa3a2763fc80d9cfa1d122a167d25af68e4a12e9 | identical |
| TransVibeTheme.kt | 631eba1a43b7abf71cd53962f702687fb23a607f | identical |
| HomeScreen.kt | eec2f111056d469e791df3795d5a4bbd275bf927 | reconcile direct picker and remove duplicate benchmark |
| ProcessingSetupScreen.kt | 9446e4951f83c4cc3b30effecf8d9199c96c748e | reconcile dropzone and audio-track card |
| TransVibeNavGraph.kt | 26340737232a9edf901ca25f4a9ddfb5c807d2cb | partial; retain working routes |
| HistoryScreen.kt | 4c3eedab2a10a2e10287312cfd7b6ab78c71a2ae | review |
| BenchmarkScreen.kt | b3bf3f32f42d1b3f857fb28d83c3c24879cc1540 | review |
| ModelDetailsScreen.kt | 154b1eed7475fc01cb8e9b49b39a3fd5d6aa8a2e | review |
| ModelLibraryScreen.kt | 2da6eff04e37c78035cba8c1e4e65ba4f204a023 | review |
| PlayerPreviewScreen.kt | 576c69b838662dc6c2945e8246e3147f45dd961c | review |
| ProcessingScreen.kt | e210b29087d55afd0a878c19146d1239124c198d | review |
| SettingsScreen.kt | a7972af2f004fd47e4361d0551770ecc607f4ead | review |
| TranslationPacksScreen.kt | 1b7eac375f61867a10853877e3ce660ea9d8f4a7 | review |
| TransVibeViewModel.kt | 69fc9df44f10e82cf56229cc00d7fe9c86cf60be | preserve current functional contracts; review only necessary UI changes |

Batch 1: native document picker from Home; selected URI passed to setup; reference dashed empty-media card and compact single-track badge; benchmark remains accessible in Settings only. Keep existing routes, media identity and valid audio-track checks, no change to ASR, Room, model profiles, APK signing, or launcher artwork. The source archive contains older core files: do not bulk replace them. Device verification of Arabic/English, light/dark, empty/selected/failed inspection, single/multi/no audio tracks, and navigation is pending. Other mismatched screens are not marked complete.

Batch 2: reopened the final ZIP's ModelLibraryScreen, ModelDetailsScreen and TranslationPacksScreen. The pack list content already uses the reference card layout; retain it and make the existing translation-packs destination display the integrated Model Manager tab 3 with a Back action to preserve setup/settings state. The details sheet now uses the reference compact title/status row and spacing rather than a full-screen hero, repeated file row and extra full-screen button. Keep a registered full-screen compatibility destination and one shared lifecycle implementation; keep ready-only activation and deletion confirmation without premature dismissal (asynchronous deletion). Existing pack callbacks, transfer cancellation, model import/export/verification, and VAD controls remain. No change to ASR, model profiles, Room, launcher artwork, or CI. Device validation of sheets, tabs, return navigation, scroll and Arabic/light/dark is pending.

Batch 3: reopened the final ZIP (SHA-256 above) and compared SettingsScreen, HistoryScreen and BenchmarkScreen. Their card layouts, headings, search/filter controls, and benchmark result rows already follow the reference. Restore reference History deletion snackbar only when the observed jobs list confirms all requested IDs absent; keep filtered selection (reference selects all jobs even when hidden). Restore Settings snackbar as a cleanup-request acknowledgement, not completion, since clearAppCache schedules asynchronous work with no success result. Preserve actual 30-second English benchmark scope, sampled PSS label and observed persisted owner approval notification rather than the reference's immediate approval message. BenchmarkScreen unchanged deliberately. No engine, database, icon or CI changes; no device visual acceptance claimed. Pending: processing/player parity, final visual review, runtime Tiny/Moonshine faults.

Batch 4a: reopened the exact final ZIP (SHA-256 above); ProcessingScreen ring, stage cards, spacing and actions already match the reference; retain the current extra pack/ASR failure classification. Player studio restores the reference compact one-line title/subtitle header, fullscreen entry, primary-tinted viewport border, equal-width workspace tabs and reference bilingual-export card and four metadata metric cards. Missing checksum is unavailable (not a fabricated value). Keep the current single PlayerView, live seek/coverage gates, job identity, saved-only export and Preview MP4 panel. Do not claim custom playback overlay parity: reference's 250dp viewport, tap/double-tap gestures, in-video controls, and remaining player differences require separate reconciliation. Device visual validation pending. Tiny and Moonshine Arabic runtime faults still pending.

Batch 4b: reopened TransVibe_شاشات_النهائي_الكامل.zip (same SHA-256). Restore reference 250dp video viewport, tap visibility, double-tap +/-10s feedback, top gradient speed/mute/fullscreen row, center transport and bottom LTR scrubber with compact timestamps. Keep one PlayerView, disable its native controls for both modes. Use latest callbacks for long-lived gestures, common seek entry dispatches live seeks exclusively through requestLiveSeek; no live speed changes. Preserve existing prior-volume restoration, 0.5x saved speed, pending-seek cancellation, retry and lifecycle/controller checks. Retain external live coverage/status warnings, avoid auto-hide while scrubbing/waiting, retain job identity, timeline and export. Update superseded structural contracts narrowly; add three tests. Device verification of gesture interception, accessibility, portrait/landscape, fullscreen, buffering, seek boundaries, live cancellation and subtitle overlap remains required; no pixel-identical claim.

Batch 5: final source recheck against the actual owner ZIP (same SHA-256). Restore direct studio entry for Home/History project selection, completed processing and notification. Retain the legacy ResultsEditor destination with an explicit saved-job advanced editor entry from the studio; do not duplicate the existing asynchronous undo/retranslate implementations or claim they are newly validated. Returning from that editor reuses the matching studio route. Restore the reference compact live-status card and Silero VAD typography/status coloring. Keep critical retry/cancel/status actions in fullscreen when needed, separate verified ranges, setup back stack, original export names, Preview-only MP4, and real unavailable checksum. These are deliberate functional-preservation deviations from the archive. Static source and CI acceptance are not pixel or physical-device acceptance. Remaining: real device visual/interaction verification and previously observed Tiny/Moonshine Arabic runtime failures. No changes to ASR, database, model profiles, icon, native code or signing/CI.
