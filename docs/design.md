# KinSync Android — Design Notes (Phase-1)

**Companion documents:** project-wide requirements, architecture, API contract and roadmap live
in [kinsync-docs](https://github.com/nithinvin/kinsync-docs) —
[requirements](https://github.com/nithinvin/kinsync-docs/blob/main/specs/requirements.md),
[architecture](https://github.com/nithinvin/kinsync-docs/blob/main/design/architecture.md),
[API contract](https://github.com/nithinvin/kinsync-docs/blob/main/design/api-contract.md),
[roadmap](https://github.com/nithinvin/kinsync-docs/blob/main/plan/roadmap.md). This document only covers what's specific to the Android client
and what was actually built in Phase-1.

## Scope of this document

Phase-1's job (per [phase-1](https://github.com/nithinvin/kinsync-docs/blob/main/plan/phase-1.md)) is to retire two technical risks early:

1. Do the Android background-collection APIs (unlock/screen broadcasts, special permissions,
   battery-optimization allowlisting) behave as expected on a real device?
2. Can this client already reach the deployed backend over HTTPS?

No baseline computation, deviation detection, pairing, or escalation logic exists yet — that's
Phase-2 onward.

## Package layout

```
com.kinsync.android
├── KinSyncApplication.kt      Application subclass, owns the manual DI container
├── AppContainer.kt            Manual dependency container (no DI framework yet — see CONSTITUTION.md §VII)
├── MainActivity.kt            Single Activity hosting all Compose content
├── consent/                   Local consent + onboarding-completion state (FR-7.1, FR-7.3)
├── collector/                 Unlock/screen event capture: Room entity, DAO, BroadcastReceiver,
│                              foreground Service, boot and app-update receivers (FR-2.1, FR-2.4)
├── usage/                     App-usage intervals: UsageStatsManager reader, interval builder,
│                              collector, background job, Room entity + DAO (FR-2.2)
├── movement/                  "Last moved": significant-motion trigger, Room entity + DAO (FR-2.7)
├── activityrecognition/       Still / walking / in vehicle: Play services transition request,
│                              receiver, mapper, Room entity + DAO (FR-2.3)
├── charging/                  Charging started / stopped: receiver, Room entity + DAO (FR-2.8)
├── summary/                   Daily summary logic in plain Kotlin: unlocks, screen time, top apps,
│                              time per activity; home-screen app lookup (FR-2.5 precursor)
├── timeline/                  "My day" logic in plain Kotlin: phone sessions, activity periods,
│                              movement bursts, one day's ordered timeline (FR-2.5)
├── baseline/                  "Your usual day" in plain Kotlin: usable days, median, check-in window;
│                              nightly background job, Room entity + DAO (FR-3)
├── data/                      Room database, migrations + type converters (schemas in app/schemas/)
├── pairing/                   Registration and pairing (FR-1): repository, encrypted session store,
│                              models and name rules
├── heartbeat/                 Check-in deadline and heartbeat (FR-7.2): deadline rule, sender, state store,
│                              retry worker, status shown to the elder
├── lastactive/                Last active time for the family (FR-9): last phone use, sender, retry worker,
│                              the elder's switch
├── schedule/                  Alarms that start the regular jobs: app usage, usual day, last active time
├── vacation/                  Vacation mode (FR-4.7): dates in Room, allowed limits, planner
├── alerts/                    Push address and Firebase service for both roles, alert notifications (FR-5)
├── permissions/                Usage-access, battery-optimization and activity-recognition helpers
├── network/                   HealthApiClient (`/health`) and KinSyncApiClient (registration, pairing,
│                              heartbeat, alerts)
└── ui/                        Compose screens (role selection, onboarding, family and caregiver
                               pairing, vacation mode, alerts, "Your day so far" summary, "My day"
                               timeline, debug list), the elder's main page in ui/home,
                               shared helpers in ui/common, theme, nav
```

## Key design decisions

- **No DI framework yet.** A single `AppContainer` interface + `DefaultAppContainer`
  implementation wires up the database, consent manager, and network client. Hilt/Dagger can be
  introduced in a later phase if the object graph grows enough to justify it (constitution §VII).
- **Foreground `Service` for collection, not just a manifest receiver.** `ACTION_SCREEN_ON` /
  `ACTION_SCREEN_OFF` / `ACTION_USER_PRESENT` are implicit system broadcasts that Android has
  blocked from manifest registration since API 26. `MonitoringService` registers
  `UnlockEventReceiver` dynamically and keeps the process alive (foreground service, `specialUse`
  type) so collection survives normal OEM background-process culling — a prerequisite for the
  dead-man's-switch design in later phases (NFR-2).
- **`BootCompletedReceiver`** restarts the service after a reboot, and
  **`PackageReplacedReceiver`** (`MY_PACKAGE_REPLACED`) restarts it after an app update, but
  only when `ConsentState.canCollect` is true (onboarding finished and the current consent text
  agreed) — collection never starts without consent (FR-2.4, FR-7.1).
- **Room stores only local, on-device signals.** `UnlockEvent(eventType, timestampEpochMillis)`
  `AppUsageInterval(packageName, startEpochMillis, endEpochMillis)`,
  `MovementEvent(timestampEpochMillis)` and
  `ActivityTransitionRecord(activity, kind, timestampEpochMillis)`. No content, no location. App names stay on the phone
  (NFR-1).
- **"Last moved" uses the significant-motion sensor only.** `SignificantMotionDetector` arms
  Android's one-shot `TYPE_SIGNIFICANT_MOTION` trigger inside `MonitoringService` and re-arms it
  after each trigger; only the time is stored. There is no accelerometer sampling and no step
  counting (Phase-2 decision 1). Phones without the sensor show "last moved is not available".
  Movement is recorded only while `ConsentState.canCollect` is true, because Android can
  restart the service (`START_STICKY`) without a consent check.
- **Still / walking / in vehicle comes from the Activity Recognition Transition API** (Google
  Play services, `play-services-location`). `ActivityTransitionRegistrar` asks for ENTER and EXIT
  of `STILL`, `WALKING` and `IN_VEHICLE` only, delivered to `ActivityTransitionReceiver` through
  a mutable `PendingIntent`. Play services forgets the request after a reboot or an app update,
  so `MonitoringService` registers again every time it starts; `MonitoringService.stop`
  removes it. The receiver converts each event's time since boot to wall-clock time
  (`ActivityTransitionMapper`, plain Kotlin, JVM-tested) and stores only the activity, the kind
  of change and the time, and only while `ConsentState.canCollect` is true. Rows are unique on
  (activity, kind, time), so a repeated delivery is stored once. The `ACTIVITY_RECOGNITION`
  runtime permission (Android 10+) is asked for on its own screen with a plain-language reason;
  the elder can say "Not now", and the debug screen then offers to allow it later.
- **Charging** (Phase-3) stores only when it started and stopped, not the battery level or the kind of
  charger. `MonitoringService` registers `ChargingEventReceiver`, and events are recorded only while
  `ConsentState.canCollect` is true. It is never reported as activity: power can come back without a person.
- **"My family" is the elder's main page** (Phase-3 P12; before that it was "Your day so far"). `ElderHome`
  puts an open "Everything OK?" question first, then a vacation that is on or planned, then the
  family, and `ElderMenu` leads to every other page. The question, the vacation and the menu are also there
  before a name is entered and while the family is being disconnected.
  - `AppPage` gives the main pages of both roles the same header, the heart of the app icon and the name.
    It also does the scrolling, so what is inside it must not scroll by itself.
- **"Your day so far"** (Phase-2 M5) shows the first unlock and the
  number of unlocks (`USER_PRESENT` only; the screen also turns on for notifications), screen
  time, the three most used apps, when the phone last moved, and the time spent still, walking
  and in a vehicle. All numbers come from plain-Kotlin functions in `summary/` with JVM tests.
  Screen time merges overlapping app intervals so split screen is counted once. Like Android's
  own screen time, it leaves out the default home-screen app (`HomeScreenApps`; not every
  `HOME` app, because Settings has a fallback home screen). Time per activity replays the
  transitions from the last one before midnight; a repeated ENTER is ignored and an activity
  still in progress counts until now. The screen refreshes once a minute. The debug list stays
  one tap away ("See everything KinSync recorded") and keeps "Stop monitoring".
- **"My day" timeline** (Phase-2 M6) opens from the main page ("My day, hour by hour"). It shows one day at a time; "Day before" and "Day after" pick the day
  (never past today). At the top, a 24-hour band has one lane each for phone use, activity and
  movement, with a "now" line for today. Below it, a list in time order says the same in words.
  All of it is built by plain-Kotlin functions in `timeline/` with JVM tests:
  - *Phone sessions* (`PhoneSessions`): the screen turning on starts a session and turning off
    ends it. A session with an unlock reads "Unlocked the phone"; one without reads "Screen
    turned on" (for example a notification). The apps used during the session are listed under
    it (three, then "and N more"), home screen left out. App use is not listed interval by
    interval: the demo phone records about 350 intervals a day, most under a minute. If a
    screen-off was missed (service stopped), the session ends at the next screen-on.
  - *Activity periods* (`ActivityPeriods`): the same replay as the summary's time per
    activity, which now adds up these periods.
  - *Movement bursts* (`MovementBursts`): the motion sensor can fire many times during one
    walk, so movements less than 10 minutes apart are one line ("The phone moved, 4 times").
  The timeline of today refreshes once a minute; an earlier day is read once (both still
  follow new rows written to the database).
- **Regular jobs are started by alarms** (`RegularJob`, `RegularJobReceiver`): app usage every 15 minutes, the
  usual day every night, the last active time every hour. Each alarm sets the next one and starts a one-time
  WorkManager job. Periodic WorkManager jobs are not used. After each run WorkManager cancels the finished
  job by its id, which also removes the next run if another job was added at that moment; the job then stays
  away until Android starts KinSync again. This was seen in a test with WorkManager 2.9.1, and the code is the
  same in 2.11.0.
  - The alarms are not exact, so that Android can bundle them. Collecting app usage does not wake the phone.
  - The repeat of an undelivered heartbeat can get lost in the same way, so each alarm also starts that
    again. It only repeats real activity (ADR-0007).
- **App usage is collected in the background**, once when monitoring starts
  (including every app open) and then every 15 minutes. `MonitoringService.start` starts the
  job and `MonitoringService.stop` cancels it; the job itself also checks consent and usage
  access before reading anything. Each run reads `UsageStatsManager.queryEvents()` from a stored
  cursor to now and turns resume/pause events into foreground intervals
  (`AppUsageIntervalBuilder`, plain Kotlin, JVM-tested). An app still in the foreground holds
  the cursor at its start so the next run finishes that interval; rows are unique on
  (package, start), so re-reading never duplicates. Reads never go back more than 24 hours.
- **The baseline is learned on the phone every night** (Phase-3 P3, rules in
  [ADR-0007](https://github.com/nithinvin/kinsync-docs/blob/main/design/decisions/0007-phone-computed-check-in-deadline.md)).
  `BaselineWorker` runs around 03:30, and once whenever monitoring starts. It collects app usage first,
  because the phone may have slept since the last collection. `UsableDays` picks the
  days, `UsualDayCalculator` works out the usual day, and `BaselineUpdater` stores the result as
  the single row of `baseline`. While there are fewer than 7 usable days, only their number is
  stored and `usualDay` is null.
  - Minutes count from 03:00 (`ElderDay`), so nights and changes to summer time need no special
    cases.
  - *Recording gaps:* Android keeps app usage while KinSync is closed. If an app was opened more
    than 5 minutes before the first event of any kind that KinSync recorded that day, KinSync was
    not running, the real first unlock is unknown, and the day is left out. On the demo phone this
    finds 2026-11-13 and no normal day. A gap later in the day is not detected; it does not change
    the first unlock.
  - An hour counts as active if the phone was unlocked in it on at least half of the days.
- **Two roles in one app** (Phase-3 P4). A new phone first asks who will use it. The role is not
  stored on its own (`KinSyncDestinations.startDestinationFor`): finished onboarding means an
  elder's phone, and a registration names its role. An install from Phase-1 or 2 is therefore an
  elder's phone and is never asked. A caregiver's phone never gives monitoring consent, so
  `ConsentState.canCollect` stays false and nothing is collected on it.
- **Nothing is sent before the elder connects family.** The elder's phone registers at the backend
  only when a name is entered under "My family". `PairingRepository` is the only user of
  `KinSyncApiClient`, which sends the role, the name and pairing codes.
  - While "My family" is visible it loads the list every 30 seconds, and every 5 seconds while a code is
    shown, so the code disappears as soon as a caregiver has used it. It stops when the screen is hidden.
  - If the backend answers `401`, the registration is removed and the person enters a name again.
- **The device token is encrypted with an Android Keystore key** (`KeystoreCipher`, AES-256-GCM) and
  kept in app-private preferences. `EncryptedSharedPreferences` was not used because Google has
  deprecated it. Every save makes a new key, so a damaged key never blocks registering again; an
  unreadable session counts as "not registered". `DeviceSession.toString` leaves out token and name.
- **A heartbeat needs a person** (Phase-3 P5, rules in ADR-0007). Only an unlock or the answer to the
  nudge calls `HeartbeatSender.onActivity`, which reports the first activity of each elder's day. The sender
  tries at once; if that fails, `HeartbeatWorker` repeats it when there is a network, with pauses of
  one minute and more. A repeat can never look like new activity:
  - The deadline is calculated from the time of the unlock, not from the time of sending.
  - When that deadline has passed, the heartbeat is dropped.
  - Every attempt has a higher number, stored before sending, so the backend ignores late copies.
- **The nudge follows the deadline that the backend holds** (Phase-3 P6). `NudgePlan` counts back from it,
  so phone and backend cannot disagree. `Nudge` shows the question, sets the next alarm and takes the
  question back after any activity, also while that activity waits for a connection.
  - It uses `AlarmManager`, because a phone that lies still delays WorkManager jobs for hours. Exact
    alarms need no extra permission while KinSync is exempt from battery optimization.
  - The alarm is set again whenever `MonitoringService` starts.
  - Unlocking the phone answers it. So does the "I'm OK" button, even while the phone is locked with a
    PIN, or a tap anywhere on the notification once the phone is unlocked. Without a PIN, Android 10
    wants two taps on the lock screen. The main page and "Your day so far" show the same question.
- **The unlock after a reboot** happens before Android starts any app. `BootCompletedReceiver` counts it
  only if the phone has a PIN, pattern or password and is not locked at that moment.
- **Short test times:** `-PKINSYNC_TEST_WINDOW_MINUTES=2` ends the window two minutes after every activity.
  Release builds ignore it, and "My family" says that it is a test version. Never leave such a build
  on a phone that is really used.
- **Vacation mode** (Phase-3 P8, rules in ADR-0007) has no switch: every rule asks whether a date lies in a
  `VacationPeriod`, so it starts and ends by itself, also while the app is closed.
  - `CheckInRules.after` looks at the day after the activity. If it is a vacation day, the relaxed limit
    applies: a question after 24 hours without activity.
  - The backend gets a new deadline at most every 3 hours, apart from the first activity of a day. Activity in
    between is kept in `HeartbeatState.unreportedActivityEpochMillis`, so the 24 hours count from the last
    real activity.
  - `VacationPlanner` stores a change first and then reports the tap. Without a connection the usual retry
    delivers it, and the screen says that the server does not know yet.
  - `UsableDays` leaves vacation days out. If too few days are left to calculate a usual day,
    `BaselineUpdater` keeps the one it has.
  - With a short test window, the relaxed limit is three times that window.
- **Alerts for the caregiver** (Phase-3 P7). The backend pushes through Firebase Cloud Messaging.
  - While KinSync is not on screen, Google Play services shows the notification, even if the process has
    ended. While it is on screen, `FamilyMessagingService` shows it. Both use the alert id as tag, so an
    alert has only one notification.
  - The push is only a wake-up call. While the caregiver screen is visible, it loads the alerts every
    15 seconds, so an alert is seen even if the push was lost. Open and resolved alerts are loaded
    separately, so that a long history never hides an open one.
  - If loading fails, the known alerts stay, with a warning, and the screen never says "No open alerts".
  - Resolving asks first, because it counts for the whole family and cannot be undone.
  - `PushTokenWorker` sends the push address each time KinSync is opened and whenever Firebase
    issues a new one. It keeps no record of what was sent, so a lost address is repaired by itself.
  - Firebase is switched off in the manifest and started only after the phone is registered, on an
    elder's phone also only after the elder has agreed to the current consent text. Withdrawing consent
    gives the address up.
  - `firebase-messaging` stays at 25.0.2: later versions deprecate the push token in favour of the
    Firebase installation id, and the API contract uses the token.
- **Last active time for the family** (Phase-3 P13, rules in ADR-0008). The phone sends one time: the end of
  the last use, or the present moment while it is in use.
  - It is kept apart from the heartbeat. `LastActiveSender` knows neither the heartbeat nor the nudge, so a
    phone that reports every hour cannot delay an alert. A test sends 30 hours of updates to prove it.
  - "In use" is asked from Android at that moment (screen on and unlocked), not taken from the events. If a
    screen-off was missed, only the unlock counts, so the family never gets a time without proof.
  - The silent "Check now" push is answered directly in `FamilyMessagingService`, because the phone is kept
    awake only until that method returns. If this fails, the worker repeats it.
  - Sending and deleting share one lock, so a late update cannot bring back a time that the elder has just
    had deleted. The switch is stored on the phone and also outlasts a new registration.
  - The caregiver's screen looks for the answer every 3 seconds for at most 30 seconds.
- **Withdrawing consent** ("Stop monitoring", after a question, or "No" on the consent screen) stops
  collection at once and marks the registration as "withdrawing". `WithdrawalWorker` then deletes the
  profile at the backend and tries until it works, also after a restart. Until then no heartbeat is
  sent, no family can be connected, and the elder is told that the family is not disconnected yet.
- **Every schema change has a real Room migration** (`data/Migrations.kt`), never a
  destructive fallback, so a phone updated in place keeps its history. Exported schemas in
  `app/schemas/` are packaged into the instrumented tests, and `MigrationTest` checks each step.
- **`HealthApiClient`** only ever calls `GET /health` — no elder activity data is sent. The backend base URL is validated as `https://`
  at startup (`BackendConfig.requireHttps`, in `DefaultAppContainer`) rather than inside the
  reusable client, so the client itself stays trivially unit-testable against a plain-HTTP
  `MockWebServer`.
- **Large-text Material 3 theme.** `KinSyncTypography` bumps default type sizes to satisfy the
  elder-facing usability requirement (NFR-6) ahead of any dedicated accessibility pass.
- **Onboarding is a 4-step linear flow**: consent → usage-access rationale (Settings deep-link) →
  activity-recognition permission (can be skipped) → battery-optimization allowlist (+ `POST_NOTIFICATIONS` request on API 33+) → debug/home screen.
  Each permission screen re-checks its permission on `ON_RESUME` so the "Continue" button unlocks
  automatically after the user returns from Settings.
- **Consent is versioned** (`CURRENT_CONSENT_VERSION` in `consent/ConsentManager.kt`). The
  consent screen lists every collected signal and, from version 3, everything that is sent to the
  backend; whenever either list changes, the version is bumped.
  An install that agreed to an older text (Phase-1 installs count as version 1) is shown the
  consent screen again with a "KinSync has changed" title. Agreeing returns straight to the main
  screen; declining stops `MonitoringService` and clears consent. Collectors added from Phase-2
  onwards must check `ConsentState.canCollect` before recording anything.

## What's explicitly out of scope for Phase-1

Per [phase-1](https://github.com/nithinvin/kinsync-docs/blob/main/plan/phase-1.md): baseline computation, deviation detection, escalation logic, pairing, FCM push,
caregiver app/UI, SMS fallback, and Activity Recognition motion capture. `UsageStatsManager`
querying itself is also deferred to Phase-2 — Phase-1 only requests the permission and shows the
rationale screen, per the plan's explicit Phase-1 deliverable list.

## Backend base URL

The app reads the backend origin from `BuildConfig.KINSYNC_BASE_URL`, sourced from the
`KINSYNC_BASE_URL` Gradle property (set in [gradle.properties](../gradle.properties), currently
pointing at the Hetzner-deployed instance). Override it per-build with
`-PKINSYNC_BASE_URL=https://your-host` without editing tracked files.

## Threat-model notes specific to this client

- `PACKAGE_USAGE_STATS` and battery-optimization exemption are both sensitive, user-visible
  permissions; both onboarding screens explain, in plain language, exactly why they're requested
  before the Settings deep-link is shown (FR-2.2).
- `UnlockEventReceiver` receives only protected broadcasts, which Android lets no other app send. It is
  registered as exported: with "not exported", AndroidX asks senders for a private permission on
  Android 12 and older, System UI does not hold it, and every unlock is lost.
- The monitoring foreground-service notification (`IMPORTANCE_MIN`) is intentionally low-priority
  but never hidden — the elder must always be able to see that monitoring is active (transparency,
  FR-2.5's spirit, even though the full transparency log screen is a later phase).
