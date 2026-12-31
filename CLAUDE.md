# School Period Complication Project Guide

Wear OS complication and companion app for Robert's Galaxy Watch: shows the current school
period (`P1`, `Ntr`, `Lunch`) and a live countdown to the next bell.

## Build & Test Commands

- **Run the tests**: `.\gradlew.bat :app:testDebugUnitTest` (verified passing)
- **Build debug APK**: `.\gradlew.bat assembleDebug`
- **Build, test and install to the watch**: `.\deploy.ps1`

## ALWAYS DEPLOY TO THE WATCH AFTER CHANGING THE APP

Robert cannot see a change until it is on his wrist. So whenever code, resources or the
manifest here change, run `.\deploy.ps1` — it runs the tests, builds, installs, and reports the
version it read back *off the watch* rather than the version it thinks it built. Do this as
part of the normal shipping workflow, without asking. Then say plainly whether it reached the
watch, because sometimes it cannot:

- **The watch is unreachable.** The script says so and exits without installing. Report that;
  never describe the change as being on the watch.
- **The tests fail.** The script refuses to install, which is the point. Fix the tests.

Never install by hand with a remembered `adb connect <ip>:<port>`. **Every network detail about
this watch changes** — its IP, its randomized Wi-Fi MAC (a different one per radio band), and
its wireless-debugging port, which is reassigned whenever adbd restarts, including on any
Wi-Fi reconnect. The hardware serial `RFAX60DJKDZ` is the only stable identifier, which is why
`deploy.ps1` rediscovers the watch by mDNS on every run.

**`deploy.ps1` refuses to install on a device that is not a watch, and that check must stay.**
Robert's phone is usually connected to adb at the same time. The sibling watch-face repo's
auto-install rule only checked that *a* device was connected, and so pushed build after build
to the phone, where a watch face does nothing.

**If the watch stops accepting the connection, the pairing was cleared** — toggling wireless
debugging on the watch forgets this laptop. An open TCP port with a failed handshake is the
signature, and it is not the same as a refused port, which just means a stale mDNS record.
Only Robert can fix a lost pairing: he taps *Settings → Developer options → Wireless debugging
→ Pair new device* and reads out the 6-digit code, which exists nowhere but the watch screen.
Then `adb pair <ip>:<port> <code>`.

The tests cover the schedule, the day line, the breaks and the air reading, and they pass. **Nothing runs it
automatically** — this repo has no CI, so they only run in `deploy.ps1` or by hand.

## My Day, the phone card (`myday/`)

A home screen card for Robert's **phone**, not the watch. He chose the "Sputnik" design on 2026-12-30: the
weather is the picture, and a satellite circles it as the day goes by. Install it with `.\deploy-phone.ps1`.

- It has no bell schedule of its own. `myday/build.gradle.kts` copies `engine/`, `model/` and `airquality/`
  from the watch app at build time, so a schedule change needs **both** deploy scripts.
- `Moment.kt` decides what the poster says, in this order: live game, school day, game day, next event, day off.
  `Agenda.kt` makes the list, `Weather.kt` and `Bengals.kt` read the feeds. None of them touch Android, and
  `MyDayTest` covers them. `Poster.kt` draws; `Card.kt` puts it on the home screen; `Data.kt` fetches.
- The poster is a picture because a home screen will not load an app's own fonts.
- One UI lays a card out larger than its space and shrinks it. Size everything by the width it reports.
- The minute alarm is `RTC`, not `RTC_WAKEUP`: it must never wake the phone.
- Tapping the weather opens `WeatherActivity`: warnings, 24 hours, the week, and a Google button, which
  Robert wants kept. It opens the Google app's weather results. Google keeps its real weather screen to its own app.
- **The weather must follow him anywhere** (Robert, 2026-12-30). A move of over 3 km makes everything due at once,
  and a reading or warning kept for another place is never shown. The Weather Service covers only the United
  States; when it answers `InvalidPoint`, Open-Meteo gives the forecast and the screen says warnings are not available.
- "Now" is a reading from the nearest official station (within 15 km, under 75 minutes old); the forecast fills
  in when there is none. Days and hours ahead are the National Weather Service forecast.
- Robert keeps the card three rows tall and will not move his apps for it. A short card gets a shorter picture
  (`Poster.SHORT`) so that the list has room.
- **The wallpaper is part of the design** (`Mountains.kt`, Robert's pick on 2026-12-31). The card has no box and sits on
  mountains drawn by the app, orange by day, teal in rain, navy at night, black and orange during a Bengals game. It is a
  still picture for the home screen only, replaced when the color changes. Raise `DRAWING` when the drawing changes.
- If he picks another wallpaper, the app must leave it alone and the card gets its box back (`Mountains.plan`). It tells by
  the wallpaper's id. "Use the mountain wallpaper" on the setup page turns it on again.
- The open card is as wide as the row of app icons, and the plus sits beside the date (Robert, 2026-12-31).
- The card's rain chance is **this hour's**, the same number the weather screen shows. A later hour is always named.
- `Poster.draw(open = true)` has a clear background, so nothing in it may be filled with the ground color: use `hole()`.
- `Alerts.kt` skips warnings marked "Past", which stay in the feed after they are replaced. Never show "no
  warnings" unless a check succeeded; the screen says when the last check was if it is over 30 minutes old.
- Weather is from api.weather.gov (no key). The tank comes from the Civic app's `TankProvider`, which answers
  only apps signed with the same key.
- **This repo is public.** No screenshot of the real card, no event names, no location in a log.

## TV Home Panel (`tvhome/`)

Covers the ad banner on Robert's **Google TV** home screen with a drawing of Los Angeles that holds the weather,
his calendar, the next Bengals game and the Denon's sound mode. He chose "Griffith at dusk" on 2026-12-31. Google's
suggestions stay, because he likes them. Install it with `..\random-projects\google-tv\tv.cmd on`, `.\deploy-tv.ps1`, then `tv.cmd off`.

- It is an accessibility service, because only that can draw over Google's home screen, read where the ad is, and
  catch a remote button. Google scrambles its ids, so `HomeScreen.kt` goes by words, shapes and places. If Google
  redesigns the page the panel simply does not appear: read the new layout with `uiautomator dump` and fix the tests first.
- Pressing down from the tabs would land on the ad, which then fills the screen. The service moves the highlight to
  the first suggestion instead, and up from there goes Home.
- **Do not bring back the drive-in.** A full-screen drive-in replaced this for a few hours on 2026-12-31 (#21, reverted).
  Robert found it ugly, could not tell where he was when scrolling down, and prefers this panel.
- The Crunchyroll button switches the Denon between Dolby and stereo. The app learns the button the first time it is
  pressed, by seeing Crunchyroll open. Clearing the app's data makes it learn again.
- `Agenda`, `Alerts`, `Bengals`, `Data` and `Weather` are My Day's files, copied at build time. A change there needs
  `deploy-phone.ps1` **and** `deploy-tv.ps1`.
- The TV cannot tell where it is. `tv.place` in `local.properties` (not in git) says, to two decimals.
- `Scene.kt` draws by the real height of the sun. `PreviewActivity` shows made-up days: `adb shell am start -n
  com.shieldrj.tvhome.debug/com.shieldrj.tvhome.PreviewActivity -e page 1`.

## Architecture

- **`engine/ScheduleEngine.kt`** — the schedule tables and the "what period is it" logic. Pure
  Kotlin, no Android imports, which is why it is the part that can be tested. Keep it that way.
- **`engine/SchoolBreaks.kt`** — the dates with no student bells, from the PUSD 2026-27 calendar.
  It runs out on July 31, 2027: add the 2027-28 calendar before then. Until a day off is listed,
  the watch counts down bells on it.
- **`airquality/`** — after-hours (weekdays 5:30 PM–6:00 AM + weekends + school breaks) AirGradient Cloud API
  client, pure-Kotlin schedule/parser/models, and direct-boot-safe cache.
- **`model/ScheduleModels.kt`** — `BellPeriod`, `ScheduleType`, `PeriodStatus`.
- **`engine/SchoolDay.kt`** — the day as a list of stops, and where "now" is among them. Pure Kotlin.
- **`complication/`** — the Wear OS data sources and their refresh alarm. `PeriodComplicationService`
  fills one ordinary slot. `SchoolDayService` and `SchoolSkyService` feed the Foothills and Next Stop
  faces in `fremont-wellness-watchface`, pictures included (`SchoolDayArt.kt`). The size and place
  of those pictures are fixed in both repos: change both or neither.
- **`ui/MainActivity.kt`** — Compose Material3 full-day viewer and after-hours Home Air Quality view.

## THE SCHEDULE HERE IS A COPY, AND SHORT DAYS ARE MISSING

**Source of truth: the "Bell Schedule" tab of the Wellness Center spreadsheet**, read by
`wellness-center-test/apps-script-sheet/Code.js` (`getSheetByName("Bell Schedule")`). That sheet
is what the official visit records are computed against, and it already carries every variant —
regular, Friday, early dismissal, assembly and finals.

The tables in `ScheduleEngine.kt` are a hand-copied subset of it, cut to Robert's own day
(his decision, 2026-12-29):

- His day is 8:00 to 4:30. **Period 0 and Period 7 are left out on purpose. Do not add them.**
- 8:00 to the first bell is an "edge" row, not a class. The first bell is 8:25, or 8:55 on Friday.
- Dismissal (3:30, or 2:53 on Friday) to 4:30 is the "After School" edge row.

**Still missing: early dismissal, assembly and finals.** On those days (February 17 and May 27-28,
2027, among others) the watch shows the normal schedule, which is wrong.

**Before changing any time in `ScheduleEngine.kt`, read the sheet.** Do not copy from the
dashboard, and do not copy from here into the dashboard — both are downstream. Adding the
missing schedule variants means adding to `ScheduleType`, which currently knows only
`REGULAR`, `FRIDAY` and `WEEKEND`.

## Project Rules

1. **`ceilMinutes` rounds up on purpose.** A countdown reads "1m" for the whole final minute and
   only reaches "0m" when the bell actually rings. This matches how the watch face renders
   `TimeUnit.MINUTES` difference text, so the app and the complication never show different
   numbers at the same instant. Do not switch it to truncation.

2. **The complication hands the watch face a window, not a snapshot.** `windowStart` and
   `windowEnd` on `PeriodStatus` let the face tick a live countdown itself. Returning formatted
   text instead would freeze the number between updates.

3. **A refresh alarm fires at each status change.** The countdown needs no help, but the *label*
   ("P1" → "Pass" → "Lunch") only changes when the data source is asked for new data, and the
   platform's `UPDATE_PERIOD_SECONDS` is a throttled hint — a bell could come and go minutes
   before the label caught up. One alarm per status change closes that gap.

4. **Exact alarms are requested but not required.** API 31+ does not grant them to every app, so
   `canScheduleExactAlarms()` is checked and an inexact alarm is used otherwise. It still lands
   close to the bell and the countdown keeps ticking regardless. Never assume the exact path.

5. **The complication path must stay direct-boot-safe.** The service and its receiver are
   `directBootAware`, so they can run before the watch is unlocked. The bell schedule is a
   compiled-in table, and the AirGradient reading cache (`AirQualityCache`) uses
   `createDeviceProtectedStorageContext()` so reading it before unlock stays legal. Never add
   credential-encrypted storage reads on the complication or receiver path.

   **This did not fix the blank slot at startup, and do not expect it to.** That was the reason
   it was added, and the reason was wrong. See the next rule.

6. **The slot is blank for ~14 seconds after a reboot, and almost none of that is ours.**
   Measured from the watch's own boot log on 2026-09-14: the screen comes on at 21:20:52 with
   the face visible and the slot empty; WearServices does not get round to asking us for data
   until its `ComplicationRequesterJobService` fires at 21:21:00; we answer by 21:21:02; its
   `ComplicationDataRateLimitedEvaluator` takes until 21:21:05.7 — slow because our data is
   clock-driven rather than a snapshot — and it reaches the slot at 21:21:06.3.

   Two beliefs to avoid re-deriving:

   - **The lock screen has nothing to do with it.** This watch unlocks its credential storage
     automatically at boot, with no PIN. Robert unlocked the keyguard at 21:21:21, a full 15
     seconds *after* the data had already arrived. "It appears when I unlock" is a coincidence
     of timing, not cause and effect.
   - **"Everything else loads" is not a fair comparison.** Only this slot uses the third-party
     complication path. The weather, heart rate and sunset readouts are drawn by Samsung's Ultra
     Info Board face itself, in-process, and never wait on a provider.

   Our own share of the delay is about 2.4 seconds. Nudging the platform earlier does not work:
   the `requestUpdateAll()` sent from `LOCKED_BOOT_COMPLETED` at 21:20:53.9 was dropped, because
   WearServices' own receiver is not direct-boot aware and the user was still locked.

   To re-measure, reboot and then read the ring buffer, which keeps the whole boot:
   `adb -s <watch> logcat -d -b all`, and grep `processComplicationData`,
   `RateLimitedEvaluator`, `ComplicationDataSendingController`, `screen_toggled` and
   `WearableKeyguard.*WINDOW_UNLOCKED`. Field contents are `REDACTED`; timings are not.

7. **`local.properties` stays out of git** — it is gitignored, and holds the local SDK path
   plus the private `airgradient.token` (and optional `airgradient.serialno`). See
   `local.properties.example`.
