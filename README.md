# Huelight

An Android app for controlling Philips Hue **Bluetooth** bulbs directly from your phone. It needs no bridge.

Free and open source (MIT). No account, no cloud, no ads, no tracking: the app only talks to your bulbs over Bluetooth.

## What's in it

- **App**: rooms (your own groups of bulbs) with brightness, warmth and colour sliders, colour presets,
  per-bulb controls and one-tap scenes captured from whatever a room looks like now.
- **Room widget** (resizable): power button, a tappable 10-step brightness bar, a warm→cool bar and the
  room's scenes. Extra rows appear as you make it taller. Long-press → reconfigure to change the room.
- **Scene grid widget** (resizable): every scene as a coloured tile.
- **Quick Settings tiles** "Huelight 1–3": each one toggles a room or applies a scene (set in Settings).
- **Effects** (room → *Effects* tab): Rainbow, Rainbow wave, My colours (your own palette, up to 8), Party, Ocean,
  Fireplace, Candle and Breathe, with Speed and Effect brightness sliders. Tap a card to start it and tap again to stop.
  A notification with a Stop button keeps it running in the background. Changing a light's power, colour or scene stops
  the effect on that light. Changing brightness (app, widget or tile) changes the effect's brightness instead.
  Candle and Breathe also work on white-only bulbs.
- **Adding lights**: the **+** in the top bar, or *Add lights* inside a room (new lights go straight into that room).
  Pick a target room in the sheet, use *Add all* for several bulbs, and tap *Blink* to see which bulb you just added.
  Bulbs already paired with this phone are listed separately and need no pairing mode. New lights get unique names.
- **Live mode** (Settings): keeps bulbs connected so widgets and tiles show real state and respond instantly.
  It uses more battery. When it's off, bulbs connect on demand (about 1–3 s) and disconnect after 45 s idle.

## Lock screen widgets (Galaxy S26 / One UI)

Both widgets declare `widgetCategory="home_screen|keyguard"`, the standard Android lock screen widget API.
Samsung publishes no separate third-party lock screen widget API.

- **Native One UI picker**: tested on a Galaxy S26 (One UI 9.0, Android 17). The lock screen editor only lists
  Samsung's own apps (Camera, Clock, Device care, Samsung Health, Weather). Even Samsung's private
  `samsung.appwidget.colorful.info` metadata with `targetHost=home|lock_and_aod` was accepted by the system but did
  not get Huelight listed, so it was not kept. The `keyguard` declaration still covers AOSP-style hosts (Android 16 QPR2+)
  and any future One UI that opens the picker.
- **Good Lock → LockStar** (the way to do it on One UI today, tested with LockStar 9.0.00.5): in the LockStar editor
  tap the **LockStar** button → **App Widgets** → Huelight → *Room controls*. (The *Add widgets* button under the clock is
  One UI's own Samsung-only list.) LockStar starts it at ~195×100 dp, which gives the compact layout; tap the widget
  and drag its corner handles to full width for the same layout as the home screen. Brightness taps on the locked
  screen reach the bulbs in under a second without unlocking.
  LockStar hides widgets when an image-based AOD clock or a ClockFace clock is active.
- **No unlock needed** for power, brightness, colour, warmth and scene taps on *Room controls*. These are broadcast
  actions (Glance `actionRunCallback`) that talk to the bulbs over BLE in the background.
- *Scene grid* switches to a static (non-scrolling) grid when the host reports it is on the lock screen, because
  Glance routes taps in scrolling lists through an activity, which would demand an unlock. LockStar reports itself as
  a home screen host, so for one-tap scenes there use *Room controls* (its scene row works locked).
- Anything that opens the app (setting up a room, reconfiguring) still asks you to unlock. This is intentional.
- Lock screen taps work after the first unlock following a reboot. Before then, Android keeps Huelight's saved data locked.

## Galaxy Watch (Wear OS) app: `wear/`

- **App**: shows your rooms with on/off switches. Open a room and turn the bezel or crown to change brightness.
- **Tile** ("Huelight"): a remote for one room, with on/off, −/+ brightness and six colour swatches.
  Tap the room name to switch rooms.
- The watch sends commands to Huelight on the phone over the Wear OS Data Layer, and the phone talks to the bulbs.
  Room status syncs back automatically, so no bulbs need pairing on the watch. Both apps share the
  package name `dev.beam.lights` and must be signed with the same key.

## Protocol

This uses the Hue Bluetooth GATT service `932c32bd-0000-47a2-835a-a8d455b859dd`:

| Char | Meaning | Format |
|------|---------|--------|
| `…0002…` | power | 1 byte, 0/1 |
| `…0003…` | brightness | 1 byte, 1–254 |
| `…0004…` | colour temperature | uint16 LE, mireds 153–454 |
| `…0005…` | colour | 2× uint16 LE, CIE x/y × 65535 |

## Build

Requires JDK 17 and the Android SDK (platform 35). Open the folder in Android Studio, or run:

```
gradle wrapper --gradle-version 8.11.1
gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

**Release builds** (`gradlew assembleRelease`) are what to install day to day and ship. They're shrunk and optimised with
R8 (about 4 MB instead of about 39 MB) and include Compose's startup profiles, so animations and drags are much smoother
than in a debug build. They're signed with your own key if a `keystore.properties` sits next to `settings.gradle.kts`
(`storeFile`, `storePassword`, `keyAlias`, `keyPassword`; git-ignored). Otherwise they use the debug key, so they install
as updates over existing builds and keep your lights and rooms. Switching to your own key later means uninstalling once.
The phone and watch apps must always be signed with the same key. The watch APK
(`gradlew :wear:assembleDebug`) is written to `wear/build/outputs/apk/debug/wear-debug.apk`. To install it, use
`adb pair` / `adb connect` with Wireless debugging on the watch.

## Pairing

A bulb only accepts pairing while it's in pairing mode. That means a new or factory-reset bulb for a few
minutes after power-on, or a bulb set to "Make visible" in the Philips Hue app. Android phones can hold
roughly 7 simultaneous Bluetooth LE connections, so very large rooms connect in turn.

## License

MIT, see [LICENSE](LICENSE).

Huelight is an independent project. It is not affiliated with, endorsed by or sponsored by Signify or Philips.
Philips and Hue are trademarks of their respective owners and are used here only to describe which bulbs the app works with.
