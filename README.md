# Aviator Signals

A free Android prototype for logging Aviator round results and studying the observed distribution.

## Features in this MVP
- Manual multiplier entry.
- Import a saved game screenshot and extract visible multiplier text using on-device ML Kit OCR.
- Local history (up to 300 rounds).
- Recent-sample statistics and Android notifications.
- GitHub Actions workflow to build a debug APK.

## Important limitations
- This app does not predict or know the next crash multiplier.
- Historical frequencies are descriptive only. They are not an edge or a reliable betting signal.
- Screenshot OCR works on screenshots the user explicitly selects. It does not secretly monitor other apps or read hidden game data.
- Continuous live screen monitoring is not included in this first build. Android requires explicit MediaProjection consent and a visible foreground service for that feature.
- No bets are placed and no betting account credentials are collected.

## Build APK
Push this project to a GitHub repository. The included workflow runs on every push to `main` and on manual dispatch. Download `app-debug.apk` from the Actions run artifacts.

## Local build
Requires JDK 17 and Gradle 8.9:
```bash
gradle assembleDebug
```
APK output: `app/build/outputs/apk/debug/app-debug.apk`
