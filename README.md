# CarDeck

A customisable deck for the Jaecoo J7 head unit (Android Automotive 11): real apps in cards, your own layouts, six themes, climate
and quick commands always at hand. It lies over the car's own launcher and never replaces it. In English and Brazilian Portuguese.

**[Site, with the install](https://carlosrpg.github.io/CarDeck/)** ([em português](https://carlosrpg.github.io/CarDeck/pt/))

An independent project, not affiliated with Jaecoo, Chery or Desay SV. Use it at your own risk; set it up with the car parked. Video is
for passengers and for stops.

## Install on the car

Turn on USB debugging in the car's engineering menu, which asks for a password ([tutorial](https://jconfig.app/tutorial?lang=en),
[video in Portuguese](https://youtu.be/NuHgRiuhfWM?t=1743)), and plug a data cable into the car's USB port that
carries data, not one that only charges. Then one of:

- **From the browser:** the [site](https://carlosrpg.github.io/CarDeck/#install) in Chrome or Edge installs the app over a USB cable
  and gives the permissions.
- **Windows kit:** `CarDeck-FirstInstall.zip` of the latest [release](../../releases/latest); double-click `First-Install.cmd`.
- **By hand:** copy the APK of the latest [release](../../releases/latest) to a USB stick, install it with a file manager on the car, and
  type the commands below.

| Permission | Gives | Command |
|---|---|---|
| Draw over other apps (required) | The deck itself | `adb shell appops set --user 10 com.carlosrpg.cardeck SYSTEM_ALERT_WINDOW allow` |
| Accessibility service (required) | The app in front, Back, drawing over the car's bars; CarDeck switches its service on by itself | `adb shell pm grant --user 10 com.carlosrpg.cardeck android.permission.WRITE_SECURE_SETTINGS` |
| Move open apps (recommended) | An app that is already open goes to its card; the list of open apps | `adb shell pm grant --user 10 com.carlosrpg.cardeck android.permission.DUMP`<br>`adb shell pm grant --user 10 com.carlosrpg.cardeck android.permission.PACKAGE_USAGE_STATS` |
| Notification access | Music of the apps, next turn, notifications, messages | `adb shell cmd notification allow_listener com.carlosrpg.cardeck/.notifications.DeckNotificationListener 10` |
| Location | Weather, GPS speed as a second check | `adb shell pm grant --user 10 com.carlosrpg.cardeck android.permission.ACCESS_COARSE_LOCATION`<br>`adb shell pm grant --user 10 com.carlosrpg.cardeck android.permission.ACCESS_FINE_LOCATION`<br>`adb shell pm grant --user 10 com.carlosrpg.cardeck android.permission.ACCESS_BACKGROUND_LOCATION` |
| Microphone | Speaking to the deck without QuickSettings | `adb shell pm grant --user 10 com.carlosrpg.cardeck android.permission.RECORD_AUDIO` |

The car runs its apps as user 10. The app's settings show what is missing, with the right number. The permissions stay after a restart
and an update. Updating, going back to the car's launcher, removing and troubleshooting are on the site.

## Build

```bash
./gradlew app:testDebugUnitTest app:lintDebug app:assembleDebug   # simulated car, for the emulator
./gradlew app:assembleRelease -Pdeck.mock=false                   # head unit
node docs/site.test.mjs                                           # the site's install page against a simulated car
```

JDK 21. A release build is signed when `RELEASE_STORE_FILE`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS` and `RELEASE_KEY_PASSWORD` are
in `local.properties` or the environment, and unsigned otherwise.

- [Architecture](docs/ARCHITECTURE.md)
- [Design prototype](design/renders)
- [How changes are made](CLAUDE.md)

## Releases and the site

`.github/workflows/ci.yml` builds and tests every pull request and every merge without any secret. The job `release` signs the APK for the
car with the repository's secrets, checks its signature, its version and that the car in it is not the simulated one; the job
`publish`, which never sees the key, puts it in a GitHub release with its checksum, `version.json` and the Windows kit; the job `pages`
then puts `docs/` and that APK on the site. The app reads `latest/version.json` there to offer an update. For now all three run only by hand (Actions, CI, Run workflow, on `main`), with the next patch
version or the one typed there.

A new permission goes in `Permissions.kt`, both pages of the site, the kit and this table; a unit test compares them.
