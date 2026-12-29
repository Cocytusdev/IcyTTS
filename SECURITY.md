# Security

## Reporting Issues

If you discover a security vulnerability in IcyTTS, please contact `cocytusdev@gmail.com` rather than opening a public issue.

## Configuration Hygiene

- Keystores (`*.jks`, `*.keystore`), exported certificates (`*.pem`), `local.properties`, and `app/google-services.json` are excluded from version control.
- Restrict `ICY_GOOGLE_TTS_API_KEY` in Google Cloud Console by Android package name (`com.cocytus.ttshw`), signing certificate SHA-1, and Cloud Text-to-Speech API scope.
