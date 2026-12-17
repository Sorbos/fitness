# Fitness — spec (v1 draft)

A personal, offline-first Android app for logging strength workouts and
bodyweight, with a Claude skill as the coach. Built for one person,
sideloaded, with no account and no server.

## The loop

```
 ┌──────────── app (phone, offline) ────────────┐        ┌──── Claude chat ────┐
 │ log sets → progression rules → working wts   │        │  fitness-coach skill │
 │ daily weigh-in → 7-day trend                 │──copy──▶  reads context,      │
 │                                              │context │  discusses, outputs  │
 │ Import plan ◀── validate + diff + accept ────│◀─paste─│  full plan JSON      │
 └──────────────────────────────────────────────┘  plan  └─────────────────────┘
```

The plan format and the context export are defined once, in
[`skill/fitness-coach/references/plan-format.md`](skill/fitness-coach/references/plan-format.md).
The app and the skill both follow that file.

## Decisions

| Topic | Decision |
|---|---|
| Users | One person. No login, no cloud. |
| Platform | Android only, sideloaded APK. Kotlin + Jetpack Compose, Room for storage. |
| Connectivity | Fully offline. The only thing that leaves the phone is what the user copies. |
| Scope | Strength workouts + daily bodyweight. No food, sleep, supplements or bloodwork. |
| Program source | Plans written by Claude through the skill, imported by paste. Editable in the app. |
| Schedule | Rotation: the next workout is whichever comes next, whatever the day. No reminders. |
| Effort | RIR, logged per set. |
| Weights | The plan can set them; the app's progression rule moves them; the user can override them in the app at any time. |
| Garmin | v1: the rest timer's end alert is a phone notification, which Garmin mirrors to the watch as a vibration. A real watch app is out of scope for v1. |
| Backup | None (user's choice). The context export holds the plan and recent history, but not all of it. |
| Units | kg. |

## Screens

Bottom tabs: **Today · Weight · History · Progress · Plan**. Settings opens from Today;
the Workout screen opens over everything while a session is open.

1. **Today**: the next workout in the rotation with its exercises and target
   weights. Start it, or pick a different workout. Shows the latest
   bodyweight trend in one line.
2. **Workout** (the screen that matters):
   - One card per exercise: target sets × rep range @ RIR, working weight, notes.
   - Set rows are prefilled with the working weight, last session's reps for
     that set (or the bottom of the range), and the target RIR. Tapping ✓
     confirms a set exactly as prefilled. Steppers adjust reps, RIR and weight
     before confirming. **One tap if it went as planned, two to three if not.**
   - Confirming a set starts the rest timer for that exercise's `rest`.
   - Change the weight: for today only, or update the working weight.
   - Skip an exercise, or add an extra set.
   - Finishing the workout runs progression and advances the rotation.
     Leaving mid-workout keeps it open, and it can be resumed.
   - Screen stays on during a workout. Large touch targets.
3. **Weigh-in**: enter today's weight (one entry per day; a new one replaces
   the old). Shows the 7-day average, the current rate (kg/week, least squares
   over the last 14 days, needs ≥ 5 entries spanning ≥ 7 days), weeks to the
   goal, and the list of entries (✕ deletes one). A chart (30 days / 90 days /
   all) shows daily weigh-ins as dots, the 7-day average as a line and the
   goal as a dashed line. Tap or drag across it to read exact values.
4. **Progress**: workouts per week (last 12 weeks), then every exercise
   with a finished session, most recent first. Tapping one shows its
   estimated 1RM per session (Epley, from the session's best set), the top
   weight per session, and a table of sessions. A session that beats every
   earlier one is a PR: ringed on the chart and marked in the table (the
   first session is not a PR; ties are not PRs). Exercises only ever logged
   at weight 0 are tracked by best reps instead; once weight is added, only
   the weighted sets count.
5. **Plan**: the active plan (read-only view). Actions:
   - **Copy context**: puts the `fitness-context/v1` export on the clipboard.
   - **Import plan**: paste → validate → diff → accept (see the format doc).
   - **Edit**: change sets, reps, RIR, rest or notes per exercise; reorder,
     add or remove exercises. An edit creates a new plan version marked
     "edited in app", so the next context export reflects it.
   - **Plan history**: earlier versions, viewable, re-activatable.
6. **History**: past sessions, newest first. Tap one to see its sets; tap a
   set to fix or delete it, or delete the whole session. Editing does **not**
   re-run past progression.
7. **Recovery** (Health Connect): with Health Connect connected, Today shows
   a "Last night" card (sleep, resting HR, HRV, each next to its usual value:
   the median of the 14 days before) and yesterday's steps. Tapping it opens 30
   days of charts. The app reads, never writes, and only while it's open (no
   background access). A night's sleep counts on the day you woke up, awake
   stages are subtracted, and an overlapping copy of the same night from a
   second app is ignored. The context export gets a Recovery section (last 14
   days) so Claude can take sleep and resting HR into account.
8. **Settings**: profile for the context export (age, height, goal weight,
   target rate), and Health Connect: connect, permissions, and which data
   types arrived in the last 14 days. The rest alert's sound and vibration follow the "Rest over"
   notification channel in Android settings.

## Progression rule

Runs per exercise when a workout is finished, over the sets logged for that
exercise in that session (only if all planned sets were logged; skipped
exercises don't count):

1. **Hit**: every set reps ≥ `reps.max` and the last set's RIR ≥ `rir`
   → working weight += `increment`, misses = 0.
2. **Miss**: any set reps < `reps.min` → misses += 1. If misses reach 2 →
   working weight × 0.9, rounded down to a multiple of `increment`;
   misses = 0.
3. Otherwise **hold**: same weight, misses unchanged.

A day-only weight change (step 2 of the Workout screen) skips progression for
that exercise that session. Bodyweight exercises (`weight` 0) progress the
same way, as added load; the app suggests reps first via the prefill.

## Rest timer and the watch

- Logging a set schedules an exact alarm for the end of the rest
  (`USE_EXACT_ALARM`, granted automatically on Android 13+). The countdown is
  shown in the app only; the end time is stored, so it survives the app being
  closed.
- When the alarm fires, the app posts a **high-priority notification** ("Rest
  over: Bench press, set 3 of 3") with vibration. Garmin Connect forwards
  notifications to the watch if this app is allowed in its notification
  settings, so the watch buzzes.
- No ongoing countdown notification, so the watch isn't buzzed by every update.
- **To check on the real device:** that the alert reaches the watch.

## Data model (Room)

- `PlanVersion(id, json, name, source: IMPORT|APP_EDIT, createdAt, active)`
- `ExerciseState(exerciseId PK, workingWeightKg, misses, updatedAt)`
- `Session(id, planVersionId, workoutId, workoutName, startedAt, finishedAt?)`
- `SetLog(id, sessionId, exerciseId, setIndex, weightKg, reps, rir, loggedAt, dayOverride: bool)`
- `BodyWeight(date PK, kg, loggedAt)`
- `AppState(nextWorkoutId, restEndsAt, restTotalSec, restLabel)`: one row
- `Profile(id = 0, ageYears, heightCm, goalKg, targetRateKgPerWeek = 0.5)`: one row

Schema changes go through Room auto-migrations (schemas exported under
`app/schemas/`); a migration test checks that version-1 data survives.

The plan is stored as the validated JSON text and parsed on load
(kotlinx.serialization), so the import format and the stored format are the
same thing.

## Build and install

- Gradle project under `app/`. `minSdk` 29, target the latest SDK.
- GitHub Actions builds a debug APK on every push and attaches it as a
  workflow artifact. Download it on the phone and install it. Every build
  is signed with the same committed debug key, so updates install over the
  old version without wiping data (see README).
- Unit tests: plan parsing and validation (valid example, each kind of
  invalid input), the diff, the progression rule, the weight trend and
  rate, and the context export. The example plan in the skill folder is a
  test fixture, so the two can't drift apart. It also ships as the app's
  "starter plan".
- Database, migration and repository tests and UI-flow tests (import → log →
  finish; settings → weigh-in → history → copy context → edit → plan history)
  run on the JVM with Robolectric.

## Milestones

1. **Log a workout** ✅: import a plan, the Today and Workout screens,
   progression, rotation, the rest timer with its notification. Usable in the
   gym from here.
2. **Close the loop** ✅: copy context, weigh-in, plan history, editing a plan
   in the app, editing history.
3. **Charts** ✅: weigh-in chart, per-exercise charts, PR markers.
4. **Watch**: sleep, resting HR, HRV and steps from Health Connect ✅. Next:
   a Garmin Connect IQ app showing the rest countdown on the wrist ✅
   (`garmin/`, Approach S62, sideloaded over USB). The phone sends "rest N
   seconds" through Garmin Connect each time a set is logged, and "clear" when
   rest is skipped or the workout ends; starting a workout asks the watch to
   open the app. Built on the user's computer: Garmin's compiler and device
   files need a Garmin sign-in.

## Installing the skill

`skill/fitness-coach/` is a standard Claude skill folder. Zip it and upload it
as a custom skill in Claude's settings, or place it in
`~/.claude/skills/` for Claude Code. Personal details are not in the skill:
they come from the app's Settings through the context export, because this
repo is public.
