# Roozyar (روزیار) for Android

**v1.0.0 · Persian (default) and English**

A native, offline-first Android planner combining a Jalali calendar, time boxing, and a Pomodoro study tracker. The interface is Persian by default (right-to-left) with English one tap away in Settings; Jalali dates are primary and Gregorian dates appear secondarily. The calendar week starts on Saturday.

## What's in this first build

- **Dashboard:** daily and weekly study goals, a year-long GitHub/Anki-style study heatmap with clickable days and streak statistics, today's task preview, and timer controls.
- **Calendar:** Month, Week, 3-day, Day and Schedule views with a Google Calendar-style hour grid: pinch to zoom the hours, long-press and drag to create a task, and tap any item to edit or delete it. Persian month and weekday names; Jalali dates are primary, with Gregorian dates secondary.
- **Time Box:** three daily priorities, a brain dump that can be converted into tasks, non-study activities, unscheduled tasks, and a half-hour timeline from 07:00 to 23:00. Tap a row for 30 minutes, or long-press and drag across rows to select a longer block before naming it. Each task has an explicit “Track with study timer and study goals” checkbox. Only tracked study tasks can launch the Pomodoro tracker and count toward study hours.
- **Pomodoro:** configurable focus, short-break, long-break, and long-break cadence. While active, a circular clock shows elapsed time around the dial and remaining time in its center; overtime is shown after the target. The target produces a sound/vibration notification, but the timer continues until manually finished. Focus time is saved as an actual study session.
- **Study records:** subject, task, course, chapter, project, notes, tags, subject-based colors, per-session color override, manual entry with Jalali date/time, edit, and delete.
- **Goals:** adjustable daily and weekly goals. When a weekly target is reached, the suggested targets rise gradually (daily +5 min and weekly +30 min), within sensible caps.
- **Local persistence:** Room database on the phone. Android cloud/device backup is disabled; JSON export/import is available, including a best-effort importer for the older Time Box JSON export. Study goals and timer settings are included in Roozyar backups.
- **Phone calendars:** read-only events from the calendars already on your phone, with per-calendar visibility toggles. Cached locally and refreshed whenever you open the app.
- **Design system:** one Roozyar palette (indigo for actions, teal for progress, slate for quiet controls) in light and dark, following Android's light/dark setting. Optional "Match system colors" switch in Settings uses Material You wallpaper colors on Android 12+. All screens share the components in `RoozyarUi.kt` and the tokens in `RoozyarTheme.kt` — see the comment at the top of `RoozyarTheme.kt` for the rules.

The project has not yet been compiled or run on a physical Android device in the environment it was written in; check the first build and test on a phone before publishing. Publishing steps for Google Play, Cafe Bazaar and F-Droid are in [docs/PUBLISHING.md](docs/PUBLISHING.md). The privacy policy is in [PRIVACY.md](PRIVACY.md).

## Build

Requirements: JDK 17 and Android SDK platform 36 with Build Tools 35.0.0. The Gradle wrapper (8.13) is included.

```bash
./gradlew :app:assembleDebug
```

The APK is at `app/build/outputs/apk/debug/app-debug.apk`. GitHub Actions builds it on every push (artifact **roozyar-debug-apk**), and builds signed release files when you push a tag like `v1.0.0`.

## Calendars on your phone (optional)

Roozyar can show events from the calendars already set up on your phone (Google, Outlook, Samsung and others) next to your plans.

1. Make sure the account is added in Android **Settings → Accounts** and its calendar is switched on in your phone's Calendar app.
2. Open **Settings → Phone calendars → Allow calendar access** in Roozyar.

It reads events through Android's Calendar Provider with the `READ_CALENDAR` permission. There is no sign-in, no Google Cloud project and no API key, and it is read-only: Roozyar never creates, edits or deletes calendar events. Events refresh each time you open the app (window: about 60 days back to one year ahead). Tap an event to see its details or open it in your Calendar app.

## About the committed debug keystore

`app/debug.keystore` is a throwaway debug key (alias `androiddebugkey`, password `android`). It exists so the signature does not change between CI runs. Do not use it for a store release; create a separate release keystore (see docs/PUBLISHING.md) and keep it private.

Android refuses to update an app over a build signed with a different key. When you first install a build signed with this key, uninstall the old one (export a backup from Settings first if it holds data).

## App architecture

- Kotlin + Jetpack Compose + Material 3
- Room for local subjects, tasks, daily plans, study sessions, and cached phone-calendar events
- Android ICU `Calendar` with the Persian calendar locale for Jalali conversion (using the public calendar factory, not hidden ICU APIs)
- Android foreground service for the Pomodoro clock and target notifications
- Android Calendar Provider (`READ_CALENDAR`, read-only) for phone calendars
- GitHub Actions for debug APK builds

## Important implementation notes

- The timer stores its start time and target in app preferences and calculates elapsed time from the wall clock. It does not depend on a Compose screen being active. A bounded partial wake lock keeps the CPU available until the configured target so the sound/vibration alert can fire while the screen is off; it is released at the target and on manual finish.
- The foreground timer service uses Android's `specialUse` foreground-service type. This is intended for personal sideloading/testing; publishing on Google Play will require reviewing the current foreground-service declaration and Play policy requirements. Android's Force stop action prevents all app background work; if you reopen Roozyar, it restores the wall-clock timer state and can show an overdue target alert, but it cannot notify while force-stopped.
- The database deliberately does **not** use destructive migration fallback. Any future schema change must include a Room migration to protect local study history.
- A Roozyar JSON restore replaces local planner data (subjects, tasks, daily plans, study sessions, and supported saved goals/timer settings). A legacy Time Box import replaces planning tasks and the daily priorities/brain dump while preserving study sessions and subjects. Calendar caches are left alone. Export before restoring. Files without a recognized Roozyar or legacy Time Box shape are rejected before the database is touched.
- The original browser Time Box app's exact exported JSON schema has not been tested against a real export file yet. The importer handles common `tasks`, `date`, `priorities`, and `brainDump` fields, but a real exported file should be used to validate and refine compatibility.

## Package

`com.sepehr.timebox`

### Build fix: Room/KSP compatibility

If the build fails in `:app:kspDebugKotlin` with `unexpected jvm signature V`,
make sure all Room artifacts use the same modern version. This project pins
Room runtime, KTX, and compiler to **2.8.5**, which supports Kotlin 2.x with
KSP2. Do not mix Room compiler 2.6.x with Kotlin 2.1/KSP2.


## Latest interface changes

- The Calendar tab now opens in **Week** view and renders a vertically scrollable hour grid from 06:00 to midnight. Switch to **Day** for a wider single-day grid; Month and Schedule remain available.
- The dashboard heatmap covers roughly one year, with seven day rows, Saturday-first columns, four green activity levels, muted future cells for scheduled study blocks, clickable day summaries, and streak/average/active-day statistics. Only recorded study sessions contribute to the green intensity and study statistics.
- In Time Box, tap a half-hour row for a 30-minute block or long-press and drag to choose a longer range. The selected start time and duration are prefilled in the task editor.
- The active Pomodoro timer uses a circular progress dial with elapsed time and remaining/overtime text.

These interface changes are implemented in the source, but this archive has not yet been built or run on a device in this environment. Re-run the GitHub Actions build and test the gestures, scrolling, and timer rendering on the target phone.
