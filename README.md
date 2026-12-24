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

## Calendars on your phone (optional)

Roozyar can show events from the calendars already set up on your phone (Google, Outlook, Samsung and others) next to your plans.

1. Make sure the account is added in Android **Settings → Accounts** and its calendar is switched on in your phone's Calendar app.
2. Open **Settings → Phone calendars → Allow calendar access** in Roozyar.

It reads events through Android's Calendar Provider with the `READ_CALENDAR` permission. There is no sign-in, no Google Cloud project and no API key, and it is read-only: Roozyar never creates, edits or deletes calendar events. Events refresh each time you open the app (window: about 60 days back to one year ahead). Tap an event to see its details or open it in your Calendar app.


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
