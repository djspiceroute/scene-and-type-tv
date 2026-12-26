<p align="center">
  <img src="docs/logo.png" width="128" height="128" alt="Scene &amp; Type icon: three lines of a list, the middle one in focus">
</p>

<h1 align="center">Scene &amp; Type</h1>

<p align="center">
  <b>A quiet home screen for Android TV and Google TV.</b><br>
  One full-screen photograph, a clock, and your apps as a plain list of names.<br>
  No icon grid, no ads, no recommendation rows, no tracking.
</p>

<p align="center">
  <img src="docs/badges/platform.svg" height="22" alt="Platform: Android TV and Google TV">
  <img src="docs/badges/android.svg" height="22" alt="Android: 8.0+">
  <img src="docs/badges/java.svg" height="22" alt="Java: Android SDK 34">
  <img src="docs/badges/dependencies.svg" height="22" alt="dependencies: 0">
  <img src="docs/badges/ads.svg" height="22" alt="ads &amp; trackers: none">
  <img src="docs/badges/licence.svg" height="22" alt="licence: MIT">
</p>

<p align="center">
  <a href="#what-it-does">What it does</a> ·
  <a href="#privacy">Privacy</a> ·
  <a href="#before-you-install">Before you install</a> ·
  <a href="#install">Install</a> ·
  <a href="#remote">Remote</a> ·
  <a href="#india-focused-defaults">India-focused defaults</a> ·
  <a href="#credits-and-licence">Credits and licence</a>
</p>

<p align="center">
  <img src="docs/screenshots/home.jpg" alt="Home screen: a dune at sunrise, the clock, and the app list in thin type">
</p>

<table>
  <tr>
    <td width="50%"><img src="docs/screenshots/home-city.jpg" alt="Top bar focused over a city at dusk"><br><sub>Any wallpaper, same layout</sub></td>
    <td width="50%"><img src="docs/screenshots/festival.jpg" alt="A festival day: greeting and wallpaper change"><br><sub>Festival days change the greeting and the picture</sub></td>
  </tr>
  <tr>
    <td><img src="docs/screenshots/photo-credits.jpg" alt="Photo credits panel"><br><sub>Every photo is credited in the app</sub></td>
    <td><img src="docs/screenshots/music.jpg" alt="Music control"><br><sub>Music control for music apps</sub></td>
  </tr>
  <tr>
    <td><img src="docs/screenshots/settings-wallpaper.jpg" alt="Wallpaper settings"><br><sub>Wallpaper settings</sub></td>
    <td><img src="docs/screenshots/settings-tv.jpg" alt="TV settings"><br><sub>TV settings</sub></td>
  </tr>
</table>

> **Status:** a personal hobby project, shared as is. It was built for and tested on **one TV only**:
> a Sony BRAVIA 4K (VH21 platform, India model) on Android 12 / Google TV. That testing was done on the
> author's private build of the same code. This public copy (renamed package, fewer photos) compiles and is
> signed, but **has not itself been installed on a TV yet**. It may work on other Android TVs (Android 8 or
> later); it may also not. Read [Before you install](#before-you-install) first.

## What it does

- **Wallpaper first.** 30 photographs (landscapes, space, city skylines, festivals) and four drawn ones,
  rotating every hour, 3 hours, 6 hours, daily or never. Each photo's credit is shown in the app.
- **Type, not tiles.** Your apps are a list of names. Up and Down choose, OK opens, hold OK for a menu:
  move, hide, app info, uninstall, and whether the app shows under Recently played.
- **Top bar.** Profile, Inputs (HDMI devices by name), Wi-Fi, TV settings, Wallpaper, Home settings.
- **Clock, date and weather** in one corner. Weather is optional and off by default.
- **Recently played**, built on the TV itself from which apps you open and, if you allow it, what they report
  as playing.
- **Music control** for music apps (Spotify, YouTube Music and similar): title, artist, play and pause, skip.
- **Festival looks.** On festival days the greeting and wallpaper change. See
  [India-focused defaults](#india-focused-defaults).
- **Profiles.** Up to six, each with its own app order, hidden apps and Recently played. A profile can be
  given a name by hand or linked to a Google account on the TV (only to pick up a name and initial).
- **Double-press Home** goes back to the last app. Can be switched off.
- **Stays out of the way of the TV.** The app never registers as the TV's HOME app. The Home button is
  handled by a small accessibility helper that you switch on yourself and can switch off at any time.

## Privacy

- No analytics, no accounts, no ads. Everything the app stores stays in its private storage on the TV.
- **One** network request exists in the whole app: the weather, from [Open-Meteo](https://open-meteo.com/),
  sent with a latitude and longitude rounded to two decimals (about a kilometre). It is made only after you
  switch on *Internet features* in Home settings. All network code is in `Weather.java`.

## Permissions, and why

| Permission | Used for | When |
|---|---|---|
| `INTERNET` | The Open-Meteo weather request | Only after *Internet features* is switched on |
| `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION`, `ACCESS_WIFI_STATE` | The Wi-Fi network's name in the top bar (Android hides it without location) and the TV's position for weather | Only after *Location* is switched on; Android shows its own dialog |
| Notification access (`MediaWatchService`) | Reading media sessions for Recently played titles and the music control; a notification's title and app for the notice line and the system-update chip | Only after you grant notification access. Nothing is stored beyond the Recently played list |
| Accessibility service (`HomeKeyService`) | Answering the remote's Home button, and three Sony remote buttons (settings, YouTube, Prime Video) | Only after you switch the helper on. It reads nothing on screen |
| `REQUEST_DELETE_PACKAGES` | Opening Android's own "uninstall this app?" screen from the hold-OK menu | When you choose Uninstall; you confirm on Android's screen |

## Before you install

This replaces what the Home button does on your TV. It is designed to be easy to undo, but please read this.

- **You need a computer with `adb`** and Developer options with network (or USB) debugging enabled on the TV.
- **The TV drops Wi-Fi debugging in standby.** If `adb` cannot reach the TV, wake it first.
- **Do not disable or uninstall your TV's stock launcher or setup apps** to "make room" for this. On Google TV
  that means `com.google.android.apps.tv.launcherx` and `com.google.android.tungsten.setupwraith`. This app
  relies on the stock launcher staying installed as the fallback, and on some TVs the setup app holds the
  Wi-Fi credentials. Removing system apps is not part of this project.
- **Built-in safety net:** if Scene & Type fails to start twice in a row, the helper steps aside and the Home
  button opens the stock home screen again, until Scene & Type is opened from its tile and stays up.
- **Not tested here:** this public copy on any TV (see Status above), the two `tools/home-button-*.sh`
  scripts, TVs other than the one above, Android 13 and 14, non-Sony remotes' app buttons, a full
  power-off and power-on with the helper enabled (sleep and wake is tested), and the two-failure safety net
  outside of deliberate tests.

## Build

Needs JDK 17 and the Android SDK (platform 34, build-tools 34). Point Gradle at the SDK with `ANDROID_HOME`
or a `local.properties` file containing `sdk.dir=/path/to/Android/sdk`.

```bash
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## Install

```bash
adb connect <tv-ip>:5555
adb -s <tv-ip>:5555 install -r app/build/outputs/apk/debug/app-debug.apk
```

Scene & Type now appears among the TV's apps and works as an ordinary app. The Home button is unchanged
until you do the next step.

### Make it the home screen

Either on the TV: **Settings > System > Accessibility > Scene & Type home button > On**. Or from the computer
(the script is a dry run unless you add `--apply`, and changes only the accessibility-service list):

```bash
TV_HOST=<tv-ip>:5555 tools/home-button-on.sh           # shows what it would do
TV_HOST=<tv-ip>:5555 tools/home-button-on.sh --apply
```

### Optional: titles in Recently played and the music control

Android only shows media sessions to an app with notification access. Grant it on the TV under
**Settings > Apps > Special app access > Notification access**, or:

```bash
adb -s <tv-ip>:5555 shell cmd notification allow_listener io.github.djspiceroute.sceneandtype/io.github.djspiceroute.sceneandtype.MediaWatchService
```

Take it away again with `disallow_listener` in place of `allow_listener`.

## Go back to the stock home screen

Any one of these is enough:

1. On the TV: **Settings > System > Accessibility > Scene & Type home button > Off**.
2. `TV_HOST=<tv-ip>:5555 tools/home-button-off.sh --apply`
3. Uninstall: `adb -s <tv-ip>:5555 uninstall io.github.djspiceroute.sceneandtype`

Nothing else on the TV was changed, so nothing else needs restoring.

## Remote

| Where | Key | What happens |
|---|---|---|
| Home | Up, Down | Move through the app list |
| Home | OK | Open the app |
| Home | Hold OK | The app's menu: move, hide, Recently played on or off, app info, uninstall |
| Home | Back | Jump between the app list and the top bar |
| Top bar | Left, Right, OK | Profile, Inputs, Wi-Fi, TV settings, Wallpaper (next picture), Home settings |
| Anywhere | Home | Back to this screen. Twice quickly: back to the last app |

## India-focused defaults

This was made for a home in India, and some defaults show it. If you live elsewhere you will want to change
them; each lives in one place:

| What | Where |
|---|---|
| The festivals, their dates and their greetings (New Year, Lohri, Sankranti, Republic Day, Holi, Eid, Ugadi, Independence Day, Raksha Bandhan, Janmashtami, Ganesh Chaturthi, Navratri, Dussehra, Diwali, Guru Nanak Jayanti, Karnataka Rajyotsava, Christmas) | `app/src/main/java/io/github/djspiceroute/sceneandtype/Festivals.java` and `app/src/main/res/values/strings.xml` |
| Dates of festivals that move each year | Listed by hand in `Festivals.java` for **2027 and 2028 only**. After that they need adding, or those festivals simply stop appearing |
| Festival photographs and drawn festival pictures | `Festivals.java`; drawn ones are generated by `python3 tools/gen_art.py festivals` |
| The list of 20 weather cities (all Indian; the first is the default) | `Weather.java`. With *Location* on, the TV's own position is used instead |
| Greetings and all other text (English only) | `app/src/main/res/values/strings.xml` |

Festival looks can be switched off altogether in Home settings > Wallpaper.

## Changing the wallpapers

Photos are ordinary 1920×1080 JPEGs in `app/src/main/res/drawable-nodpi/`, listed in the `WALLPAPERS` array in
`MainActivity.java` with their captions in the same order in `wallpaper_captions` (`strings.xml`). Keep each
under about 1 MB. If you add a photo, check that its licence lets you redistribute it, and add it to
`CREDITS.md` and the in-app `photo_credits` list.

The drawn wallpapers, icon and banner are generated: `python3 tools/gen_art.py` and
`python3 tools/gen_icons.py` (both need Pillow).

## Credits and licence

- Code: [MIT](LICENSE).
- The Home-button technique follows [cleanyourtv](https://github.com/Gathin23/cleanyourtv) by Gathin (MIT),
  which is also a good place to look if you want a more conventional, themeable launcher. See
  [NOTICE.md](NOTICE.md).
- Photographs: Wikimedia Commons contributors and NASA/ESA, each under its own Creative Commons licence or in
  the public domain. **They are not MIT.** See [CREDITS.md](CREDITS.md).
- Fonts: Outfit and Barlow Condensed, SIL Open Font License 1.1.

This is an independent project, not affiliated with Sony, Google or any app shown in the screenshots.
