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

## Rest countdown on the watch

A small Connect IQ app for the Approach S62 shows the rest countdown on the
wrist. See [garmin/README.md](garmin/README.md) to build it and copy it to the
watch over USB.

## Sleep and heart rate from the watch

In Garmin Connect, turn on Health Connect sharing (sleep, heart rate, steps).
Then in the app: **Today → Settings → Health Connect → Connect** and allow
the data types. Today then shows last night's sleep and resting heart rate, and
the context you copy for Claude includes the last two weeks.

## Use the coach

1. Zip `skill/fitness-coach/` and upload it as a custom skill in Claude's settings.
2. In the app: **Plan → Copy context**, paste it into Claude, and ask for a new
   plan (or just talk the week through). The export holds your profile,
   bodyweight trend, working weights, the last four weeks of sessions and the
   active plan.
3. Copy Claude's reply, then in the app: **Plan → Import plan → Paste from clipboard → Accept**.

Small tweaks don't need Claude: **Plan → Edit plan** changes sets, reps, RIR,
rest and notes, and adds, removes or reorders exercises. Every import and edit
is a new version under **Plan → Plan history**, and any version can be made
active again. Fill in **Today → Settings** first so the export includes your
goal.

## Develop

```
./gradlew testDebugUnitTest   # unit, database and UI-flow tests (Robolectric)
./gradlew assembleDebug       # app/build/outputs/apk/debug/app-debug.apk
```

Needs JDK 17+ and the Android SDK (`sdk.dir` in `local.properties` or
`ANDROID_HOME`). The UI-flow test writes screenshots to `app/build/screens/`.
