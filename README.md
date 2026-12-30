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
  <img src="docs/screenshots/home.jpg" alt="Home screen: a hillside city at dusk, icons at the top left, the clock and weather at the top right, and the app list in thin type">
</p>

<table>
  <tr>
    <td width="50%"><img src="docs/screenshots/home-bright-photo.jpg" alt="The same layout on a bright photo of a dune, with dark text"><br><sub>Text and shade follow the photo: dark text on bright pictures</sub></td>
    <td width="50%"><img src="docs/screenshots/settings-wallpaper.jpg" alt="Wallpaper settings"><br><sub>Wallpaper settings</sub></td>
  </tr>
  <tr>
    <td><img src="docs/screenshots/settings-weather.jpg" alt="Weather and internet settings"><br><sub>Weather and internet settings</sub></td>
    <td><img src="docs/screenshots/remote-guide.jpg" alt="Remote guide page"><br><sub>The Remote guide in Home settings</sub></td>
  </tr>
  <tr>
    <td><img src="docs/screenshots/music.jpg" alt="Music control"><br><sub>Music control for music apps</sub></td>
    <td><img src="docs/screenshots/top-bar.jpg" alt="Top bar with the Wi-Fi icon selected, showing the network name"><br><sub>Top bar: the selected icon shows its name</sub></td>
  </tr>
</table>

<sub>Screenshots are from the author's TV, version 0.2. The initial in the profile circle is blanked out.</sub>

> **Status:** a personal hobby project, shared as is. It was built for and tested on **one TV only**:
> a Sony BRAVIA 4K (VH21 platform, India model) on Android 12 / Google TV. That testing was done on the
> author's private build of the same code. This public copy (renamed package, fewer photos) compiles and is
> signed, but **has not itself been installed on a TV yet**. It may work on other Android TVs (Android 8 or
> later); it may also not. Read [Before you install](#before-you-install) first.

## What it does

- **Wallpaper first.** 30 photographs (landscapes, space, city skylines, festivals) and four drawn ones,
  rotating every hour, 3 hours, 6 hours, daily or never. Each photo's credit is shown in the app, and
  *This photo* in settings names the one on screen.
- **Type, not tiles.** Your apps are a list of names. Up and Down choose, OK opens, hold OK for a menu:
  move, hide, app info, uninstall, and whether the app shows under Recently played.
- **Top bar.** A profile circle and four icons: Inputs (HDMI devices by name), Wi-Fi, TV settings and
  Home settings. The selected icon shows its name.
- **Clock, date and weather** in one corner, with a weather icon that knows day from night. Three clock
  sizes, an optional greeting, °C or °F. Weather is optional and off by default; the place is the TV's own
  location, one of 20 listed cities, or any city you search for.
- **Text that follows the photo.** The shade behind the text and the colour of the text are taken from the
  picture, with dark text on the few bright photos.
- **Idle screen.** After 1, 5 or 10 minutes without a key press (or never), the photo dims and only a large,
  still clock, the date, the weather and the photo's credit remain. Nothing moves.
- **Opening animation** when the TV is switched on or wakes with this screen in front: *Type in Motion*
  (about 1.9 seconds, the default), *Scene Reveal* (0.85 seconds) or off. Any button skips it.
- **Remote guide.** A page in Home settings listing what each button does.
- **Recently played**, built on the TV itself from which apps you open and, if you allow it, what they report
  as playing.
- **Music control** for music apps (Spotify, YouTube Music and similar): title, artist, play and pause, skip.
- **Notification line** (a notification's title, shown briefly on Home). **Off by default** in this public
  version; switch it on under Home settings > TV > Notifications on Home.
- **Festival looks.** On festival days the greeting and wallpaper change. See
  [India-focused defaults](#india-focused-defaults).
- **Profiles.** Up to six, each with its own app order, hidden apps and Recently played. The first profile
  needs nothing. **Each further profile has to be linked to a Google account that is already on the TV**,
  chosen in Android's own account picker; the profile's name is typed by hand. The switcher only appears
  once there are two profiles.
- **Double-press Home** goes back to the last app. Can be switched off.
- **Stays out of the way of the TV.** The app never registers as the TV's HOME app. The Home button is
  handled by a small accessibility helper that you switch on yourself and can switch off at any time.

## Privacy

- No analytics, no accounts of its own, no ads. Everything the app stores stays in its private storage on
  the TV, and Android backups are switched off for it.
- **Two** kinds of network request exist in the whole app, both to [Open-Meteo](https://open-meteo.com/),
  both only after you switch on *Internet features* in Home settings, and both in `Weather.java`:
  1. **The weather**, sent with a latitude and longitude rounded to two decimals (about a kilometre).
  2. **City search**, only when you use *Search for a city*: the name you type is sent, nothing else.
- As with any web request, Open-Meteo's servers see the TV's public IP address.
- **If you link a Google account to a profile**, the account's full address is saved in the app's private
  file `files/profiles.json` on the TV, so the profile can be matched to the account later. It is never
  sent anywhere and other apps cannot read it. Removing the profile removes it.

## Permissions, and why

| Permission | Used for | When |
|---|---|---|
| `INTERNET` | The two Open-Meteo requests (weather, city search) | Only after *Internet features* is switched on |
| `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION`, `ACCESS_WIFI_STATE` | The Wi-Fi network's name in the top bar (Android hides it without location) and the TV's position for weather | Only after *Location* or *Use TV location* is switched on; Android shows its own dialog |
| Notification access (`MediaWatchService`) | Reading media sessions for Recently played titles and the music control; a notification's title and app for the notification line (off by default) and the system-update chip | Only after you grant notification access. Nothing is stored beyond the Recently played list |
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
- **Not tested here:** this public copy on any TV (see Status above); the two `tools/home-button-*.sh`
  scripts on a real TV (they were only run against a stand-in for `adb`); TVs other than the one above;
  Android 8 to 11, 13 and 14 (Android 8 is only the minimum the app declares); non-Sony remotes' app
  buttons; and the two-failure safety net outside of deliberate tests.
- **No screen-reader support.** The app has not been made to work with TalkBack, and its text sizes are fixed.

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
(the script is a dry run unless you add `--apply`, and changes only the accessibility-service list; it
stops without changing anything if it cannot read that list from the TV, so other accessibility services
are not switched off by mistake):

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
| Home | Right | The music control while it is on screen; otherwise what you last played in that app |
| Home | Back | Jump between the app list and the icons at the top |
| Top bar | Left, Right, OK | Profile, Inputs, Wi-Fi, TV settings, Home settings |
| Settings | Left, Right | Change a value. Back leaves the page |
| Home | Play, Pause, Next, Previous (if the remote has them) | Control the music shown in the music control |
| Anywhere | Home | Back to this screen. Twice quickly: back to the last app |

The same list is in the app under Home settings > Remote guide. To change the wallpaper, use Home settings >
Wallpaper > Change wallpaper now.

## India-focused defaults

This was made for a home in India, and some defaults show it. If you live elsewhere you will want to change
them; each lives in one place:

| What | Where |
|---|---|
| The festivals, their dates and their greetings (New Year, Lohri, Sankranti, Republic Day, Holi, Eid, Ugadi, Independence Day, Raksha Bandhan, Janmashtami, Ganesh Chaturthi, Navratri, Dussehra, Diwali, Guru Nanak Jayanti, Karnataka Rajyotsava, Christmas) | `app/src/main/java/io/github/djspiceroute/sceneandtype/Festivals.java` and `app/src/main/res/values/strings.xml` |
| Dates of festivals that move each year | Listed by hand in `Festivals.java` for **2027 to 2035**. 2027 to 2031 are from drikpanchang.com; 2032 to 2035 are from hindupad.com and are **not fully confirmed**, and Eid from 2032 is calculated and can be a day out. After 2035 those festivals simply stop appearing |
| Festival photographs and drawn festival pictures | `Festivals.java`; drawn ones are generated by `python3 tools/gen_art.py festivals` |
| The list of 20 weather cities (all Indian; the first is the default) | `Weather.java`. *Use TV location* or *Search for a city* (any city in the world) replaces it |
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
- Icons in the top bar and the weather line: [Material Symbols](https://fonts.google.com/icons) by Google,
  Apache License 2.0.
- Fonts: Outfit and Barlow Condensed, SIL Open Font License 1.1.

This is an independent project, not affiliated with Sony, Google or any app shown in the screenshots.
