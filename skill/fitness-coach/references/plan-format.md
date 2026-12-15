# Plan format — `fitness-plan/v1`

This file is the single source of truth for the plan format. The app's importer
and the `fitness-coach` skill both follow it. Change it here first, bump the
version, then update both.

A plan is one JSON object, delivered inside a single fenced ```json block.
The app strips the fence (and any text outside it) before parsing.

## Shape

```json
{
  "format": "fitness-plan/v1",
  "name": "Cut — Upper/Lower",
  "changes": ["Swapped leg extension for Bulgarian split squat", "Bench rep range 6–10 → 5–8"],
  "notes": "Free-text coaching notes shown in the app's plan screen.",
  "rotation": [
    {
      "id": "upper-a",
      "name": "Upper A",
      "exercises": [
        {
          "id": "bench-press",
          "name": "Barbell bench press",
          "sets": 3,
          "reps": [6, 10],
          "rir": 2,
          "weight": 60,
          "increment": 2.5,
          "rest": 150,
          "notes": "Pause the first rep."
        }
      ]
    }
  ]
}
```

## Fields

### Plan

| Field      | Type            | Required | Meaning |
|------------|-----------------|----------|---------|
| `format`   | string          | yes      | Must be exactly `fitness-plan/v1`. |
| `name`     | string          | yes      | Shown in the app. |
| `changes`  | string[]        | no       | Short human-readable changelog vs the previous plan. Shown on import. |
| `notes`    | string          | no       | General coaching notes. |
| `rotation` | workout[]       | yes      | 1–10 workouts, done in order, wrapping around. |

### Workout

| Field       | Type        | Required | Meaning |
|-------------|-------------|----------|---------|
| `id`        | string      | yes      | Kebab-case, unique within the plan. |
| `name`      | string      | yes      | Shown in the app. |
| `exercises` | exercise[]  | yes      | 1–12 exercises, in order. |

### Exercise

| Field       | Type        | Required | Default | Meaning |
|-------------|-------------|----------|---------|---------|
| `id`        | string      | yes      |         | Kebab-case. **Stable across plans and workouts**: the same lift always has the same id, because history and progression are keyed on it. |
| `name`      | string      | yes      |         | Display name. |
| `sets`      | int 1–10    | yes      |         | Working sets (warm-ups are not logged). |
| `reps`      | [int, int]  | yes      |         | Rep range `[min, max]`, `min ≤ max`. Use `[n, n]` for a fixed target. |
| `rir`       | int 0–5     | no       | 2       | Target reps in reserve. |
| `weight`    | number ≥ 0  | no       | —       | Working weight in kg. **Omit to keep the app's current working weight** (see Import). `0` = bodyweight. |
| `increment` | number > 0  | no       | 2.5     | Step for progression and rounding, in kg. |
| `rest`      | int seconds | no       | 120     | Rest timer between sets. |
| `notes`     | string      | no       |         | Cue shown during the workout. |

Units are always kg. Unknown fields are rejected so typos surface instead of
being silently ignored.

## Import semantics

1. Parse and validate. Any error → show it, change nothing.
2. Show a diff vs the active plan: added/removed/changed workouts and
   exercises, weight overrides, plus the plan's `changes` list.
3. On accept, the new plan becomes active; the old one is kept in plan history.
4. Working weights, per exercise id:
   - `weight` present → set the working weight to it and reset its miss count.
   - `weight` absent and the app already has a working weight → keep it.
   - `weight` absent and no history → the app asks for a weight on first use.
5. The rotation pointer resets to the first workout. The user can pick a
   different workout on the Today screen.

## Context export — `fitness-context/v1`

What the app copies to the clipboard for Claude. Plain Markdown, meant to be
read rather than parsed:

~~~markdown
# fitness-context/v1
Exported: 2026-12-14

## Profile
Age 33 · Height 183 cm · Goal weight 77 kg · Target rate 0.5 kg/week

## Bodyweight (7-day average)
Today 80.4 · 1 wk ago 80.9 · 2 wk ago 81.3 · Rate −0.45 kg/wk · ETA ~7 wk

## Recovery (watch via Health Connect, last 14 days)
Usual (14-day median): sleep 7 h 10 · resting HR 52 · HRV 48 ms
12-13: sleep 7 h 25 · RHR 51 · HRV 50 ms · steps 10412
12-14: sleep 5 h 40 · RHR 57 · HRV 38 ms · steps 6230 (so far)

## Working weights
bench-press 62.5 kg (0 misses) · leg-press 150 kg (1 miss) · …

## Sessions (last 28 days)
### 2026-12-12 · Upper A
bench-press: 62.5×10 @2, 62.5×9 @2, 62.5×8 @1
…

## Active plan
```json
{ …the full active plan JSON… }
```
~~~

The Recovery section appears only when the user has connected Health Connect.
Any value can be missing on a given day (the watch wasn't worn, or that data
type isn't shared). A night's sleep is listed on the day the user woke up.
