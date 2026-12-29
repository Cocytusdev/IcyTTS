# Changelog

## R1.7 (107) - 2026-12-28

- Target Android 16 (API 36) on AGP 8.13.2 / Kotlin 2.2 with edge-to-edge system bar insets across all activities.
- Migrate billing flow to Google Play Billing 9.2.1 with auto-reconnection and transactional Firestore quota persistence.
- Update ML Kit Digital Ink to 19.0.0 and uCrop to 2.2.11 for 16 KB memory page alignment.
- Switch gallery and audio imports to Android Photo Picker and SAF, removing media read permissions from `AndroidManifest.xml`.
- Upgrade Google Mobile Ads to 24.9.0 with anchored adaptive banners and debug/release ad unit separation.
- Preserve `DrawView` strokes across multi-window resizes and tie async work to `lifecycleScope`.

## R1.6 (106)

- Production release targeting Android 15 (API 35).
