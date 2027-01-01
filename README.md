# kinsync-android

Native Android (Kotlin) client for **KinSync** — a passive daily-pattern monitor for elderly
people living alone. This repo is the mobile half of the project; the backend is
[nithinvin/kinsync-api](https://github.com/nithinvin/kinsync-api).

## Project docs

Requirements, design, API contract, roadmap and runbooks live in
**[nithinvin/kinsync-docs](https://github.com/nithinvin/kinsync-docs)**:
[specs](https://github.com/nithinvin/kinsync-docs/tree/main/specs) ·
[design](https://github.com/nithinvin/kinsync-docs/tree/main/design) ·
[API contract](https://github.com/nithinvin/kinsync-docs/blob/main/design/api-contract.md) ·
[roadmap & status](https://github.com/nithinvin/kinsync-docs/blob/main/plan/roadmap.md) ·
[demo-phone runbook](https://github.com/nithinvin/kinsync-docs/blob/main/runbooks/android-demo-device.md).

This repo's own docs cover what's specific to the Android client:
- [`docs/design.md`](docs/design.md) — Phase-1 architecture, package layout, key decisions
- [`docs/setup.md`](docs/setup.md) — dev-machine and phone setup/tooling
- [`docs/build-and-install.md`](docs/build-and-install.md) — building and installing on a device
- [`CONSTITUTION.md`](CONSTITUTION.md) — non-negotiable coding/quality/security standards for
  this repo

## Current status: Phase-3 in progress (version `0.3.0-phase3`)

- 🟡 Baseline engine: the usual first unlock, check-in window, number of unlocks and active hours,
  learned every night on the phone and shown on the debug screen (P3).
- ✅ Two roles and pairing: the elder shows a 6-digit code, up to three caregivers enter it; new
  consent text that names what is sent (P4).
- 🟡 Heartbeat after the first unlock of the day, with the next check-in deadline; "Stop monitoring"
  also disconnects the family at the backend (P5).
- 🟡 "Everything OK? Tap to confirm" when the usual check-in window ends without an unlock, and once
  more after the 30-minute grace period (P6).
- 🟡 Family alert: a caregiver gets a push when a check-in is missed, sees all open alerts and can mark
  them as resolved for the whole family (P7).
- 🟡 Vacation mode: for up to 14 days the elder is asked only after 24 hours without activity, and those
  days do not change the usual day (P8).
- 🟡 Charging: when charging starts and stops, on the phone only.
- 🟡 Last active: the family sees when the phone was last used, updated about every hour, and can ask with
  "Check now". The elder sees who asked and can switch this off. New consent text (version 5) (P13).

Steps: kinsync-docs
[`plan/phase-3.md` §4](https://github.com/nithinvin/kinsync-docs/blob/main/plan/phase-3.md).

## Phase-2 (version `0.2.0-phase2`, tag `review-3`)

Phase-1 (tag `review-2`) proved the two biggest technical risks: a foreground service capturing
unlock / screen events into Room, onboarding with plain-language permission screens, a debug
list, and a `/health` check against `kinsync-api`.

Per [phase-2](https://github.com/nithinvin/kinsync-docs/blob/main/plan/phase-2.md), Phase-2
collects every on-device signal and shows it to the elder. Everything stays on the phone.

- ✅ Versioned consent listing every collected signal; re-consent after an upgrade (M1).
- ✅ App-usage intervals from `UsageStatsManager`, collected every 15 minutes (M2).
- ✅ "Last moved" from the significant-motion sensor, time only (M3).
- ✅ Still / walking / in a vehicle from the Activity Recognition Transition API, with its own
  permission screen (M4).
- ✅ "Your day so far" summary (the main screen until Phase-3): first unlock, unlocks, screen time, top
  apps, last moved, time per activity (M5).
- ✅ "My day" timeline: a 24-hour band and a list in time order of phone sessions (with the
  apps used), activity periods and movements, with a day picker (M6).
- ✅ Wrap-up: version `0.2.0-phase2`, docs, demo script; tag `review-3` on the demoed commit
  (M7).

The Phase-2 nice-to-haves (charging and call activity, 30-day auto-delete, a battery
measurement) moved to Phase-3, after Review III (decided 2026-10-09).

Live step tracker: kinsync-docs
[`plan/phase-2.md` §10](https://github.com/nithinvin/kinsync-docs/blob/main/plan/phase-2.md).

## Quick start

```bash
./gradlew assembleDebug     # build
./gradlew test              # JVM unit tests
./gradlew installDebug      # install on a connected device/emulator
```

See [docs/setup.md](docs/setup.md) if you don't yet have the Android SDK / Gradle set up.

## Tech stack

Kotlin, Jetpack Compose (Material 3), Navigation-Compose, Room, OkHttp, coroutines, Firebase Cloud
Messaging. `minSdk` 26,
`compileSdk`/`targetSdk` 35. No DI framework yet (see `docs/design.md`); manual dependency wiring
via `AppContainer`.
