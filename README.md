# IcyTTS

[![Google Play](https://img.shields.io/badge/Google_Play-com.cocytus.ttshw-414141?logo=google-play)](https://play.google.com/store/apps/details?id=com.cocytus.ttshw)
![Android](https://img.shields.io/badge/Android-API%2026--36-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?logo=kotlin&logoColor=white)

IcyTTS is an assistive communication Android app published on Google Play that turns handwritten strokes, camera or photo text, keyboard input, and saved phrases into speech. It combines offline on-device synthesis with cloud neural voices (Google Cloud Text-to-Speech Chirp 3 HD).

## Overview

The app is designed for fast, low-friction speech output when typing or speaking directly is inconvenient:

- **Handwriting canvas (`DrawView`)**: Captures touch strokes with historical pointer events and timestamps for on-device recognition through ML Kit Digital Ink, preserving active drawings across split-screen and multi-window resizes.
- **Multi-script OCR (`OcrHelper`)**: Extracts text from camera captures or images chosen via the Android Photo Picker, crops regions with uCrop, and runs concurrent ML Kit text recognizers across Latin, Chinese, Japanese, Korean, and Devanagari scripts using Kotlin coroutines.
- **Dual TTS pipeline**: Supports local synthesis through Android `TextToSpeech` (with pitch/rate presets and installed voice selection) and cloud synthesis over REST (`OkHttp`) against Google Cloud Text-to-Speech Chirp 3 HD voices.
- **Quick-phrase soundboard**: Side drawer backed by `RecyclerView` (`QuickPhraseAdapter`) for instant playback of synthesized phrases or custom audio clips, with `WorkManager` periodic cleanup (`CachePruneWorker`) for transient crop and audio buffers.
- **Account quota & billing**: Google Sign-In + Firebase Authentication paired with transactional Cloud Firestore character-quota tracking and repeatable character-pack purchases on Google Play Billing 9.

## Tech Stack

| Layer | Libraries / Tools |
| :--- | :--- |
| Language & Build | Kotlin 2.2, Gradle 8.13 (Kotlin DSL + Version Catalog), AGP 8.13.2, Target SDK 36 (Android 16) |
| UI | AndroidX AppCompat, Material Components, ConstraintLayout, DrawerLayout, Preference KTX, Edge-to-Edge WindowInsets |
| Machine Learning | ML Kit Digital Ink Recognition (`19.0.0`), ML Kit Text Recognition v2 (`16.0.1`), uCrop (`2.2.11`) |
| Speech & Networking | Android `TextToSpeech`, Google Cloud Text-to-Speech REST API, OkHttp `4.12` |
| Backend & Monetization | Firebase Auth, Cloud Firestore, Google Play Billing KTX (`9.2.1`), Google Mobile Ads (`24.9.0`) |
| Background Work | AndroidX WorkManager CoroutineWorker (`2.10.0`) |

## Architecture Notes

- **Idempotent consumable billing**: Because character packs (`icypaid`) are repeatable one-time purchases, `SettingsActivity` records processed purchase tokens inside a Firestore transaction on `users/{uid}` alongside local `SharedPreferences` before calling `consumeAsync`. This avoids double-crediting during network retries and keeps purchased quota intact across reinstalls without relying on removed device purchase-history APIs.
- **16 KB page alignment**: All JNI dependencies (`mlkit:digital-ink-recognition:19.0.0`, `mlkit:text-recognition:16.0.1`, `ucrop:2.2.11`) and packaging flags (`useLegacyPackaging = false`, `extractNativeLibs="false"`) are configured for 16 KB memory page-size compatibility on 64-bit Android 15/16 devices.
- **Zero storage permissions**: Image and audio imports rely exclusively on the system Photo Picker (`PickVisualMedia`) and Storage Access Framework (`GetContent`).

## Building Locally

1. Clone the repository and open it in Android Studio (JDK 17, Android SDK 36).
2. Create `local.properties` from `local.properties.example` and add a restricted Cloud Text-to-Speech key:
   ```properties
   ICY_GOOGLE_TTS_API_KEY=your_api_key
   ```
3. Copy your Firebase configuration to `app/google-services.json` (see `app/google-services.json.example` for schema).
4. Build and run the `debug` variant. Debug builds automatically use Google's public AdMob test ad unit IDs; `release` builds bind to production ad units.

## Links

- Google Play Store: [IcyTTS (`com.cocytus.ttshw`)](https://play.google.com/store/apps/details?id=com.cocytus.ttshw)
- Privacy Policy & Terms of Service: [https://cocytusdev.github.io/IcyTTS](https://cocytusdev.github.io/IcyTTS)
