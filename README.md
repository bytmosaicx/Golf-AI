# Golf AI

Android-first driving log, navigation launcher, and parking location assistant for a 2016 Volkswagen Golf.

## Current scope
- Local-first trip and parking records
- GPS-based trip tracking with explicit user permissions
- Launch installed navigation apps (Amap / Baidu Maps) through Android intents
- Bluetooth connection state as a driving-mode hint, never as proof of vehicle motion
- No OBD2 dependency in v1

## Build
Open this project in Android Studio, or run:
```bash
./gradlew assembleDebug
```

The GitHub Actions workflow builds a debug APK on pushes and manual dispatch.

## Privacy
Location and trip data remain on-device in this initial version. No cloud upload is implemented.
