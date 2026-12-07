# Lintel for Portal

<img src="docs/images/logo.svg" alt="Lintel logo: a beam over a doorway with a screen beneath it" width="320">

A calm, ad-free, touch-friendly home screen for the **Facebook Portal**, with your weather, calendars,
cameras, smart home and music on it. It is [Lintel](https://github.com/darksn0ww/lintel), the home screen
for Google TV, adapted for a 10-inch touch screen with no remote. Written in Kotlin with Compose.

**Website: [lintel.brwn.is/portal](https://lintel.brwn.is/portal/)**

**[Quick setup](#quick-setup)** · [Features](#features) · [Supported devices](#supported-devices) ·
[Apps on a Portal](#apps-on-a-portal) · [Settings](#settings) · [Second calendar](#second-calendar-tile) ·
[Permissions](#permissions) · [Security](#security) · [Bug reports](#bug-reports) · [Known limits](#known-limits)

![Home screen in the Apple TV style: clock, weather, heating and calendar widgets over favourites and Continue watching](docs/images/home-apple.png)

| Apple style, scrolled down | Google style home screen | Music screen, Apple style |
| --- | --- | --- |
| ![Favourites, Continue watching, cameras and apps](docs/images/home-apple-more.png) | ![Home screen in the Google TV style](docs/images/home-google.png) | ![Screensaver with album art, the time and the weather](docs/images/music-apple.png) |

| Screensaver, Apple style | Screensaver, Google style | Music screen, Google style |
| --- | --- | --- |
| ![Screensaver with the time, weather, next events and the state of the home](docs/images/screensaver-apple.png) | ![Screensaver in the Google TV style](docs/images/screensaver-google.png) | ![Screensaver with music in the Google TV style](docs/images/music-google.png) |

*Demo data throughout.* [Lintel's README](https://github.com/darksn0ww/lintel#screenshots) has more screenshots of the
TV version, which is the same design.

## Features

**On the home screen**

- **Widgets:** clock, weather with a forecast, heating, a calendar from any number of iCal / webcal links, and
  an optional second [calendar](#second-calendar-tile) tile that shows always, on a schedule, and/or only while Home Assistant says you are at home (or wherever you choose)
- **[Icon and theme packs](#icon-and-theme-packs):** eight ways to restyle the icons of the apps you already have
- **Touch all the way:** every tile, button and card responds to a tap; a long press rearranges your
  favourites with arrows and a remove button; screens have a Back bar; no remote-style focus rings
- **Favourites and All apps:** a row of your favourite apps (media apps, say) and an **All apps** button at
  its end that opens every other app in a full-screen grid
- **Weather and calendar screens:** ten days of weather with each day's hours and details, and thirty days of events
- **Continue watching and Now playing:** artwork with previous, play or pause and next; tap the artwork to open the player
- **Cameras:** stills, and live video from [Home Assistant](https://github.com/darksn0ww/lintel#cameras) or RTSP links
- **Wallpaper:** photos from Unsplash by category, with a "New wallpaper" tile, or your own picture
- **Layout:** choose which widgets and rows show, and in what order

**The screensaver**

- After a few minutes (five by default) with no touch, the screen dims to the time, the date, today's weather and
  the days ahead, what is coming up, and how your home is. Everything drifts a few pixels each minute so nothing
  sits on the same spot for hours
- Tap the **clock** on the home screen to start it yourself
- On the screensaver: tap the **weather**, the **calendar** or **Now playing** to open them straight away, use the
  music buttons without waking it, or tap anywhere else to wake it

**Smart home** (through [Home Assistant](https://github.com/darksn0ww/lintel#heating-from-home-assistant))

- A touch-friendly smart home panel: thermostat, robot vacuum with its map, lights and plugs. Open it from the
  heating card; it fills the screen when expanded, with a close button, and Back closes it
- A doorbell press can show its camera over whatever you're watching
- Without Home Assistant, heating can come straight from tado°, view only

**Looking after itself**

- **Settings from your phone:** scan a code on the Portal, with an optional PIN
- **Home screen:** Lintel becomes the Portal's home screen; its own launcher is just hidden from the list
- **Updates:** from the Portal, or by itself if you turn that on

Developed on one Portal (see [Supported devices](#supported-devices)). Most of the settings and smart home
features are shared with Lintel, so [its README](https://github.com/darksn0ww/lintel#readme) has the details
(heating, cameras, the smart home panel, camera pop-ups).

## Supported devices

| Device | Status |
| --- | --- |
| **Facebook Portal, 10-inch** (model name "Portal", Android 10, 800x1280 touch screen) | Supported. This is what it was built and tried on |
| Portal+, Portal Mini, Portal Go, Portal TV | **Untested.** They may work. Portal TV is a different kind of device: Lintel for Google TV is the likely choice there |
| Any other Android 9+ device with a touch screen | May work, not tried |
| Google TV and Android TV | Use [Lintel](https://github.com/darksn0ww/lintel) instead |

What Lintel needs from a Portal: **adb access** over USB (the setup script helps). Facebook's software may or
may not offer developer settings on yours: if it doesn't, this project can't help. The Portal has no Google
Play Services and no Play Store, so apps come from elsewhere (see [Apps on a Portal](#apps-on-a-portal)).

## Quick setup

One command, run on a computer with the Portal plugged into it by USB. Nothing needs installing first.

**macOS or Linux** (Terminal):

    curl -fsSL https://lintel.brwn.is/portal/setup.sh | bash

**Windows** (PowerShell, **not yet tried on a real PC**):

    irm https://lintel.brwn.is/portal/setup.ps1 | iex

Those short links redirect to the latest [release](https://github.com/darksn0ww/lintel-portal/releases/latest). To skip the redirect, use
`https://github.com/darksn0ww/lintel-portal/releases/latest/download/setup.sh` (or `setup.ps1`) instead.

**You only need the computer once.** The script walks you through turning on USB debugging, backs the Portal
up, installs the latest release, makes Lintel the home screen, asks about notification access, and offers to
[take the Facebook apps you don't use off the Portal](docs/debloat-portal.md) (reversible) and to turn on Wi-Fi
debugging so later updates need no cable. For a new install you can then set everything up
[from your phone](#settings-from-your-phone), where a short guide asks the questions, or answer them in the script.
If `adb` is missing it offers to download it from Google.

Afterwards:

| To | Do this on the Portal or your phone |
| --- | --- |
| Change settings | **Settings from phone** in All apps |
| Update | Let it update itself, or choose **Update** in All apps |
| Rearrange favourites | Press and hold an app |
| Start the screensaver | Tap the clock |

To install your own build or reuse settings: `bash setup.sh --apk my.apk --config config.json`, or on Windows
set `$env:TVD_APK` and `$env:TVD_CONFIG` first. With a Portal this computer already talks to,
`bash setup.sh --device <ip:port> --apk my.apk` updates without asking anything (it skips the backup).

Running a script straight from the internet means trusting it: you can download and read
[setup.sh](setup.sh) or [setup.ps1](setup.ps1) first.

## Apps on a Portal

The Portal runs Android but has no Play Store. Apps made for **TV** often install and run well on its touch
screen, because they are designed for a big screen. What I found on the Portal this was built on:

| App | What happened |
| --- | --- |
| Spotify (the TV build) | Works |
| Plex (the TV build) | Works. It signs in through a browser page, like the phone app |
| Apple TV (the TV build) | **Crashes on launch.** A divide by zero in Apple's own native library, which seems to depend on a TV display the Portal doesn't have. Nothing to install will fix it |
| YouTube (the TV build) | **Won't install:** it needs Android 12L, and the Portal has Android 10. A web wrapper around `youtube.com/tv` is one way round; none is included here |

### Installing a TV app with adb

You need the computer you used for setup, with the Portal plugged in by USB (or on Wi-Fi debugging).

1. **Find the TV build on [APKMirror](https://www.apkmirror.com/).** Search for the app name and pick the
   entry marked **(Android TV)**. For example, [Spotify (Android TV)](https://www.apkmirror.com/apk/spotify-ab/spotify-music-for-android-tv-android-tv/)
   and [Plex (Android TV)](https://www.apkmirror.com/apk/plex-inc/plex-stream-movies-tv-android-tv/).
   Check the version's **minimum Android** line: the Portal has Android 10, so anything that asks for Android 11
   or newer won't install.
2. **Pick the right variant.** The 10-inch Portal is **arm64**, so choose `arm64-v8a`, or `arm64-v8a + arm-v7a`.
   Any screen density is fine. Download the file.
3. **Check that it's connected:** `adb devices` should list the Portal.
4. **If you downloaded a plain `.apk`,** install it with:

       adb install -r the-app.apk

5. **If you downloaded a bundle** (`.apkm`, `.xapk` or `.apks`, which APKMirror uses for apps built as several
   pieces), it is a zip file. Unzip it and install every `.apk` inside together:

       unzip the-app.apkm -d the-app
       adb install-multiple -r the-app/*.apk

   I haven't tried the bundle route on a Portal yet. If it fails, please
   [open an issue](https://github.com/darksn0ww/lintel-portal/issues) with the error.
6. **Open it** from **All apps** in Lintel. Add it to your favourites by pressing and holding it.

If `adb install` says `INSTALL_FAILED_OLDER_SDK`, the app needs a newer Android than the Portal has.
`INSTALL_FAILED_NO_MATCHING_ABIS` means you picked the wrong CPU variant. `INSTALL_FAILED_UPDATE_INCOMPATIBLE`
means a copy with a different signature is already installed: uninstall it first with `adb uninstall <package>`.

APKMirror says it checks that each file is signed by the app's real developer, but you are still installing
software from outside any store, so only use apps you trust.

To copy an app you already have on your own TV, `adb pull` its APK from the TV and `adb install` it on the Portal.
Apps downloaded from unofficial places are your own risk. Lintel opens any app that has a launcher entry,
including on a touch device.

## Settings from your phone

The page groups settings by topic: where you are, smart home, cameras, calendars, the home screen, the screensaver, and updates. The setup guide walks through the same groups.

On the Portal, choose **Settings from phone** in All apps and scan the code with your phone. The Portal shows a
short web page that changes the same settings as `config.json`, with an optional PIN. The page is **not
encrypted** on your network (see [Security](#security)).

## Icon and theme packs

Pick a pack under **Settings from phone > Home screen > Icon pack** (the setup guide has a step for it too) and
Lintel restyles the icons of the apps you already have installed: **Google TV**, **Apple TV**, **Frosted glass**,
**Mono**, **Neon outline**, **Sticker**, **Soft clay** or **Duotone**. With none picked, apps look as they do now.

- **Any app works,** because a pack only restyles each app's own icon or banner. The Apple TV look gets wide
  tiles and the Google TV look gets round ones.
- **Widgets can match:** the clock, weather, heating, calendar and Now playing can follow the pack (on by default).
- **Your colours:** Neon outline takes one accent colour (blank keeps each app's own colour) and Duotone takes two,
  with presets (Sunset, Ocean, Ember, Forest, Slate) on the phone page.
- **Small by design:** Lintel doesn't ship an icon library. It restyles the icons already on the device, which keeps
  the app small and its resource use down.

## Second calendar tile

A second calendar, shown as its own card in the top row (and in the screensaver's "Up next"). Choose which
calendars go on it, and when it shows, [from your phone](#settings-from-your-phone) (Calendars) or in the
settings file. Its timing is one of:

- **Off**: never shown.
- **Always on**: shown all the time.
- **On a schedule**: shown only on the days and between the hours you set. A schedule needs at least one
  day and a start that differs from the end; hours that end earlier than they start run past midnight and
  count as the day they began.

Whichever you pick, you can also add a Home Assistant `entity`: then the card shows only while that says you
are home, as well as within the schedule.

```json
"alternateCalendar": {
  "name": "Other",
  "calendars": ["webcal://example.com/other-calendar.ics"],
  "mode": "schedule",
  "schedule": {"days": ["mon", "tue", "wed", "thu", "fri"], "from": "09:00", "to": "17:00"},
  "entity": "person.you"
}
```

- `mode` is `off`, `always` or `schedule`. Settings from before there were modes still work: with a
  `schedule` they are on a schedule, otherwise they are always on, and then need an `entity`.
- `entity` is optional: a Home Assistant `person` or any entity whose state is `home` or `on` while you are
  in. It needs the `homeAssistant` settings (URL and token) to be filled in as well.
- With an `entity`, you are treated as away only after **three minutes** of "not home", so a brief dropout
  doesn't make the card flicker. If Home Assistant can't be reached, the card stays as it was.
- Outside its schedule, or while you are away, nothing is fetched from this calendar and nothing is kept.
- With the card showing, the top row has five equal cards: the weather shrinks to three days and says "Home"
  instead of the town, and the two calendars show start times only.
- **Making Home Assistant know when you're home:** the phone app's GPS can only report when it can reach your
  Home Assistant, so without remote access it never says "away". A router check does: with UniFi, add the
  **UniFi Network** integration, track your phone, and add that tracker to your person. Turn off the phone's
  private Wi-Fi address for your home network, and set the detection time to about five minutes.

## Updates

Lintel looks once a day for a newer release on GitHub and, if you allow it, shows an **Update** tile in All
apps. Choosing it downloads the release, checks it against its published checksum and signature, and asks Android
to install it. `updateCheck` turns the look-up off.

## Permissions

The setup script asks for each of these, one at a time.

| Permission | Why |
| --- | --- |
| Home screen | Lintel is set as the Portal's home app, so the Home button opens it. The script does this; if it can't, press Home and choose Lintel and Always |
| Notification access (optional) | Reads what is playing, for "Continue watching", "Now playing" and the screensaver's music buttons. It opts out of receiving notifications |
| Install apps (optional) | Lets Lintel install its own signed updates. The Portal is on Android 10, which can't update an app by itself, so you choose **Update** and Android asks |

Lintel for Portal does **not** use an accessibility service: the Portal has no remote to catch.

## Settings

`config.json` is imported into the app's private storage and is git-ignored. **Never commit it**: it holds your
API key and private links. If a new file can't be read, the Portal keeps the old settings and says so on screen.
[config.example.json](config.example.json) shows every key; most are shared with Lintel and explained in
[its settings table](https://github.com/darksn0ww/lintel#settings). The ones that belong to the Portal version:

| Key | Meaning |
| --- | --- |
| `allAppsButton` | `true` puts an **All apps** arrow at the end of the favourites row (Portal setup writes this for you) |
| `dimmedScreen` | Master switch for the screensaver (on unless `false`) |
| `musicScreen`, `musicMinutes` | Start the screensaver while music plays, after this many minutes without a touch (default 2) |
| `calendarRefreshOnWake` | `false` stops the calendars being read again when the screen wakes or the home screen comes back (on by default). They are still read every 15 minutes, and not again within 2 minutes of the last time |
| `iconPack` | The [icon pack](#icon-and-theme-packs): `google`, `apple`, `glass`, `mono`, `neon`, `sticker`, `clay` or `duo`. Blank (the default) leaves the apps' own icons |
| `themeWidgets` | `false` stops the widgets following the icon pack (on by default) |
| `neonAccent` | The Neon outline colour as `"#RRGGBB"`; blank keeps each app's own colour |
| `duotone` | The two Duotone colours, as `["#RRGGBB", "#RRGGBB"]` |
| `ambientScreen`, `ambientMinutes` | Also start it as a [screensaver](#features), music or no music, after this many minutes (1 to 120, default 5) |
| `location` | `"auto"` finds the weather location from your internet connection; `"home"` takes it from Home Assistant's home location (exact, needs the `homeAssistant` settings; a typed town and coordinates are the fallback) |
| `alternateCalendar` | A second calendar tile, always on, on a schedule and/or by your Home Assistant location: see [below](#second-calendar-tile). Old `workCalendar` settings still work |
| `layout` | As in Lintel, with one more widget: `"alternate"` (the old name `"work"` still works). Leave it out of `widgets` to never show the alternate calendar |

Every setting can also be changed [from your phone](#settings-from-your-phone), except your favourites, which you arrange on the Portal itself.

## Build and install

1. Tell Gradle where the SDK is: set `ANDROID_HOME`, or add `sdk.dir=...` to `local.properties`. You need JDK 17
   and the Android SDK (platform 35).
2. Plug the Portal in with USB debugging on, then:

       ./gradlew assembleRelease
       adb install -r app/build/outputs/apk/release/app-release.apk
       adb shell cmd package set-home-activity io.github.darksn0ww.lintel/.MainActivity

3. Copy the example settings, edit them, and put them on the Portal. The app moves the file into its private
   storage when it starts:

       cp config.example.json config.json
       adb push config.json /sdcard/Android/data/io.github.darksn0ww.lintel/files/config.json
       adb shell am force-stop io.github.darksn0ww.lintel
       adb shell am start -n io.github.darksn0ww.lintel/.MainActivity

4. For "Continue watching" (optional), allow notification access once:

       adb shell cmd notification allow_listener io.github.darksn0ww.lintel/io.github.darksn0ww.lintel.MediaListener

Builds are signed with your local Android debug key unless you set up release signing. Updating an installed app
from another computer needs the same key. The Portal runs ARM, so no emulator build is needed.

## Bug reports

If something isn't working, the Portal can tell us what happened without anyone needing adb:

1. On the Portal, choose **Settings from phone** and scan the code.
2. Open **Report a problem** at the bottom of the page.
3. Say what went wrong, choose **Copy report**, then paste it into a
   [new issue](https://github.com/darksn0ww/lintel-portal/issues/new).

Nothing is sent by itself. The report has the device model and Android version, which permissions are on, how many
of each thing is set up, whether each connection last worked, why Android recently closed Lintel, where it last
crashed, and a short log of changes. It leaves out names, addresses, links, keys and tokens, but read it before
posting: issues are public.

## Tried and tested

You could ask your own AI agent to build something like this, and you're welcome to. Lintel was built with one
(Claude) alongside its author. What you get here is the slow part: many rounds of testing on a real Portal,
bug fixes and code reviews, with the code all here to read. [Security](#security) says what that does and doesn't cover.

## Security

Lintel for Portal is written with AI (Claude). It has had AI code reviews and has automated tests, but **no
independent human security audit**. The code is all here, so you don't have to take this on trust. Most of what
[Lintel's security notes](https://github.com/darksn0ww/lintel#security) say applies here too: what leaves the
device (weather, wallpaper, calendar links), where your tokens and links are kept, and the smart home controls.
Things specific to a Portal:

- **USB and Wi-Fi debugging** let a computer install and run anything on the Portal. Leave them off when you
  aren't using them. Wi-Fi debugging switches itself off at every restart.
- **The phone settings page is not encrypted** on your network. Use it on a network you trust, and set a PIN.
- **Calendar links are often private.** Keep it in `config.json` on the Portal, never in a public place.
- Don't remove Google's services, the setup app or system updates when you [debloat](docs/debloat-portal.md).

Found a security hole? Please [report it privately](https://github.com/darksn0ww/lintel-portal/security/advisories/new)
rather than opening a public issue. Leave tokens, camera links and calendar links out of the report.

## Known limits

- **Not every Portal is tried:** it was built on one 10-inch Portal. Others may need changes.
- **No video apps from a store:** see [Apps on a Portal](#apps-on-a-portal). Apple TV's TV build crashes and
  YouTube's won't install.
- **A Portal restart** switches Wi-Fi debugging off, and the first Home press after installing Lintel may show the
  Portal's own launcher once until you choose Lintel and Always.
- **Cameras** are slower on a Portal than on a TV: RTSP video is processor-heavy. Stills are the safer choice.
- The [phone settings](#settings-from-your-phone) page is not encrypted.
- "Continue watching" only knows what apps report. Some give no artwork or episode number.
- **Untested:** other Portal models, Google Nest, tado X, and the Windows setup script on a real PC.

## Extras

- [Taking the unused Facebook apps off a Portal](docs/debloat-portal.md)

## Credits

This is a fork of [Lintel](https://github.com/darksn0ww/lintel), made for the Facebook Portal.

Optional "Continue watching" artwork: TV data and images from [TVmaze](https://www.tvmaze.com)
(CC BY-SA); film images from [Wikipedia](https://www.wikipedia.org) pages, which belong to their owners.

Weather data by [Open-Meteo](https://open-meteo.com) (CC BY 4.0). Photos from
[Unsplash](https://unsplash.com). Font: [Inter](https://github.com/rsms/inter), under the
[SIL Open Font License](licenses/Inter-OFL.txt).

Not affiliated with Meta, Facebook, Google, Apple, Plex, Spotify, Ubiquiti, Home Assistant,
tado° or Unsplash.

## Licence

[MIT](LICENSE)
