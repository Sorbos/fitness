# Fitness rest timer for the watch (Approach S62)

A small Connect IQ watch app. Open it on the watch when you start training: it
shows **Ready**, and each time you log a set in the phone app it counts down the
rest, shows what's next, and buzzes at zero. Starting a workout on the phone also
asks the watch to open it ("Open Fitness?" on the watch).

The phone talks to it through Garmin Connect, so Garmin Connect must be
installed and the watch paired. The watch only receives the timer while this
app is open. The phone's "Rest over" notification still buzzes the watch as a
backup (turn off Fitness notifications in Garmin Connect if you get two buzzes).

## Build (once, on your computer)

Garmin's compiler and the S62 device files need a Garmin sign-in, so this part
runs on your computer, not in GitHub Actions.

1. Install the **Connect IQ SDK Manager** from
   <https://developer.garmin.com/connect-iq/sdk/>. Open it, sign in with your
   Garmin account, download the latest SDK and, under Devices, the
   **Approach S62**.
2. Install **VS Code** and its **Monkey C** extension (by Garmin).
3. In VS Code, open the command palette and run
   **Monkey C: Generate a Developer Key**. Keep the key; it signs every
   version, and the watch only accepts updates signed with the same key.
4. Open this `garmin` folder in VS Code and run
   **Monkey C: Build for Device**, pick **Approach S62**, and choose an output
   folder. You get `garmin.prg` (rename it `Fitness.prg` if you like).

Command-line alternative, with the SDK's `bin` folder on your PATH:

```
monkeyc -d approachs62 -f monkey.jungle -o Fitness.prg -y /path/to/developer_key.der
```

If the compiler reports an error, paste it to Claude: this code was written
without access to Garmin's compiler.

## Install over USB

1. Plug the watch into the computer with its charging cable.
2. Copy `Fitness.prg` into the watch's `GARMIN/Apps` folder.
   On a Mac the watch may not show up in Finder; the free OpenMTP app can copy to it.
3. Unplug. **Fitness** appears in the watch's list of apps.

To update, build again with the same key and copy the new file over the old one.

## Messages (phone → watch)

`{ "t": "rest", "left": <seconds>, "total": <seconds>, "label": "<text>" }` starts or
replaces the countdown; `{ "t": "clear" }` stops it (rest skipped, workout ended).
The phone sends seconds left rather than a clock time, so the clocks never need to
agree. The app id in `manifest.xml` must match `GarminLink.APP_ID` in the Android app.
