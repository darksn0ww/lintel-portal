# Changelog

<img src="docs/images/logo.svg" alt="Lintel logo" width="320">

## 2.1.0

**Lintel for Portal 2.1.0 is a re-launch of Lintel v2, to bring the TV version to feature parity.** The Portal
and the Lintel TV app now share version numbers, and **every new feature, setting and fix here applies to both**:
a second calendar tile, one screensaver and exact weather from your Home Assistant home.

> **Already on 2.0.1? Install 2.1.0 once with the setup script.** The update check in 2.0.1 is broken on the
> Portal's Android 10 and refuses every update as "signed with a different key", so 2.0.1 can't update itself.
> Run the [setup script](README.md#quick-setup) once, and from 2.1.0 on, updates install from the app as normal.

### Icon and theme packs

Make every app on your home screen look like it belongs. Pick a pack under **Settings from phone > Home screen > Icon pack** (the
setup guide has a step for it too) and Lintel restyles the icons of the apps you already have installed.

- **Eight packs:** Google TV, Apple TV, Frosted glass, Mono, Neon outline, Sticker, Soft clay and Duotone.
- **Any app works.** A pack restyles each app's own icon or banner (wide tiles in the Apple TV look, round in the Google TV look), so an app nobody has drawn an icon for still fits in. With no pack picked, nothing changes.
- **Theme the widgets too,** on by default, so the clock, weather, heating, calendar and Now playing match the pack.
- **Colours you choose:** Neon outline has an accent colour, and Duotone has its two colours, with presets on the phone page.
- **Small and light on purpose.** Lintel doesn't ship an icon library. It restyles the icons that are already on
  the device, so the app stays small and keeps its resource use down.

### Second calendar tile

- A second calendar, shown as its own tile. Pick which calendars go on it from your phone.
- It is **Off**, **Always on**, or **On a schedule** (days and hours; hours ending earlier than they start run past midnight).
- Optionally show it only while a Home Assistant person or switch says you are home, with a three-minute grace
  so a brief dropout doesn't flicker it. The phone page disables that field until Home Assistant is connected
  and explains how it works.
- **It appears whenever you turn it on,** even if you saved your home screen layout before 2.1.
- The weather card says "Home" only when the tile follows your location, not just a schedule.

### Now playing placement

- Under Layout > Now playing, put it in place of the second calendar (the default), the calendar, the heating, the weather or the clock, in a row of its own, or turn it off. If the card it replaces isn't showing, it takes the calendar's place.

### One screensaver

- A dimmed clock with the weather and album art. A **master switch**, plus two ways to start it: **While music plays**
  (after 2 minutes without a touch, by default) and **When idle** (after 5 minutes, music or not).
  Both times are yours to set.

### Weather from your Home Assistant home

- `"location": "home"` takes the weather location from Home Assistant's own home instead of your internet
  connection's town. A typed town and coordinates are the fallback if Home Assistant can't be reached.

### Fixes and polish

- **Calendars refresh straight away** when the screen wakes or you come home, so you don't see old events. Turn it off with **Read the calendars again when the screen wakes** (`calendarRefreshOnWake`).
- **Updating works on Android 10 and earlier:** the update's signature was being read wrongly, so every update was refused.
- The weather card keeps the temperature on one line, so a two-digit or negative temperature no longer wraps its degree sign and pushes the forecast off the card.
- **Every setting is on the phone page,** except your favourites, which you arrange on the Portal itself.
- The setup script checks the release is signed with Lintel's key before installing it on Windows too.
- Added `SECURITY.md`, a checksum-pinned Gradle wrapper and an updated test-only library.

---

Version 2.0.1 was the first public release: touch and accessibility polish.
