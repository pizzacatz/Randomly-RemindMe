# Randomly RemindMe

Reminders at random times through the day: drink water, look up from the screen, stretch. Set how many you want
and the hours they may appear; the app picks the moments.

This is a personal continuation of [the original by James Morris Studios](https://github.com/jamesmorrisstudios/Randomly-RemindMe),
which was discontinued in 2025. Everything the original kept for its Pro version is included, for free.

## Install

Download the APK from [Releases](https://github.com/pizzacatz/Randomly-RemindMe/releases/latest) and open it (Android 8 or newer).
After that the app finds and installs new versions itself: **Settings → Check for updates**.

It installs next to the original app and does not replace it. To bring reminders over, export them in the original
and open the file under **Settings → Back up and restore → Open a backup file**.

## What it does

- **Timing:** random, less random, even, interval or fixed times; per day, week or month; windows may run past midnight
- **Days:** days of the week, days and weeks of the month, months, every N days/weeks/months/years, or specific dates
- **Messages:** a list shown randomly or in order, or items from an RSS feed
- **Notifications:** several sounds, famous tunes or your own patterns as vibration, own icons, colors, priority, images, spoken reminders
- **Follow-up:** snooze, auto snooze, and a log of what was completed, with CSV export
- **Places:** allow, block or trigger reminders by location
- **Automation:** send an intent when a reminder fires or is tapped, and let apps such as Tasker trigger or gate one
- **Also:** theme colors, adjustable randomness, home screen widget, backup and restore

## What changed from the original

The source of the original's 2.x and Pro versions was never published; the last public source was 1.3.0 from 2015.
This version is new code (Kotlin and Jetpack Compose) written to match how the original behaves on current Android.
The logo and notification icons come from the original. Not carried over: the map for picking a location (search for an
address or use your position instead), the custom notification layout (Android no longer allows it in the same form),
the toolbar text color (contrast is automatic) and translations.

### Automation

Turn on *Receive intent trigger* or *Receive intent criteria* in a reminder's advanced options, then send a broadcast to
package `io.github.pizzacatz.randremind`, class `io.github.pizzacatz.randremind.sched.PluginReceiver`:

| Action | Effect |
|---|---|
| `io.github.pizzacatz.randremind.TRIGGER` | Show the reminder now |
| `io.github.pizzacatz.randremind.ALLOW` / `.DISALLOW` | Allow or block it until told otherwise |

with the text extra `reminder` set to the reminder's title or ID.

## Build

Needs JDK 17 and the Android SDK. `./gradlew testDebugUnitTest assembleDebug` builds a debug version that installs beside
the released one. `./release.sh` tests, builds, signs, tags and publishes the version set in `app/build.gradle.kts`; it needs the
signing key, which is not in this repository.

## License

Apache License 2.0, see [LICENSE](LICENSE). Copyright 2015 James Morris Studios. Logo by Chad Brewer.
Modified and rewritten in 2026.
