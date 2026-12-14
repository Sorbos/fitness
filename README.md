# Fitness

A personal, offline Android app for logging strength workouts, with a Claude
skill as the coach. See [SPEC.md](SPEC.md) for the design and
[`skill/fitness-coach`](skill/fitness-coach) for the skill.

## Install on your phone

1. Open the latest run of the **Build APK** workflow in GitHub Actions and
   download the `fitness-apk` artifact (a zip containing `app-debug.apk`).
2. Unzip it on the phone and open the APK. Android asks you to allow
   installs from that app (your browser or file manager); allow it once.
3. Later builds install over the old one and keep your data, because every
   build is signed with the same key (`keystore/debug.keystore`).

That key is a throwaway debug key and is committed on purpose. The catch:
anyone could sign an APK with it that installs over this app. Only install
APKs from this repo's own workflow runs.

## Garmin rest alerts

When a rest period ends, the app posts a "Rest over" notification. To have it
buzz your watch: in Garmin Connect, go to the notification settings for your
device and allow notifications from **Fitness**.

## Use the coach

1. Zip `skill/fitness-coach/` and upload it as a custom skill in Claude's settings.
2. Ask Claude for a plan (or paste your context export, coming in milestone 2).
3. Copy Claude's reply, then in the app: **Plan → Import plan → Paste from clipboard → Accept**.

## Develop

```
./gradlew testDebugUnitTest   # unit, database and UI-flow tests (Robolectric)
./gradlew assembleDebug       # app/build/outputs/apk/debug/app-debug.apk
```

Needs JDK 17+ and the Android SDK (`sdk.dir` in `local.properties` or
`ANDROID_HOME`). The UI-flow test writes screenshots to `app/build/screens/`.
