# Lintel for Portal 2.1.0

A re-launch of Lintel v2 that brings the TV version to feature parity: the Portal and the TV app now share version numbers, and every new feature, setting and fix applies to both. New:

- **Icon and theme packs:** eight packs (Google TV, Apple TV, Frosted glass, Mono, Neon outline, Sticker, Soft clay, Duotone) that restyle the icons of the apps you already have installed, so any app works. Widgets can match, and Lintel stays small because it doesn't ship an icon library.
- **A second calendar tile:** off, always on, or on a schedule, optionally only while Home Assistant says you are home.
- **One screensaver:** a dim clock, weather and album art, with a master switch and **While music plays** and/or **When idle** starts.
- **Weather from your Home Assistant home** (`"location": "home"`).
- **Updates work on Android 10 and earlier**, and the weather card no longer wraps the degree sign.
- Calendars refresh straight away when the screen wakes or you come home (can be turned off).
- Now playing can go in place of any top-row card, or off.
- Every setting is on the phone page except your favourites.

**On 2.0.1? Install this one with the setup script.** 2.0.1's update check is broken on the Portal's Android 10 and refuses updates as "signed with a different key". After one manual install of 2.1.0, updates install from the app as normal.

Full list: [CHANGELOG.md](../CHANGELOG.md).
