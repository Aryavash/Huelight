# Beam

An Android app for controlling Philips Hue **Bluetooth** bulbs directly from your phone. It needs no bridge.

## What's in it

- **App**: rooms (your own groups of bulbs) with brightness, warmth and colour sliders, colour presets,
  per-bulb controls and one-tap scenes captured from whatever a room looks like now.
- **Room widget** (resizable): power button, a tappable 10-step brightness bar, a warm→cool bar and the
  room's scenes. Extra rows appear as you make it taller. Long-press → reconfigure to change the room.
- **Scene grid widget** (resizable): every scene as a coloured tile.
- **Quick Settings tiles** "Beam 1–3": each one toggles a room or applies a scene (set in Settings).
- **Live mode** (Settings): keeps bulbs connected so widgets and tiles show real state and respond instantly.
  It uses more battery. When it's off, bulbs connect on demand (about 1–3 s) and disconnect after 45 s idle.

## Lock screen widgets (Galaxy S26 / One UI)

Both widgets declare `widgetCategory="home_screen|keyguard"`, the standard Android lock screen widget API.
Samsung publishes no separate third-party lock screen widget API.

- **Native One UI picker**: tested on a Galaxy S26 (One UI 9.0, Android 17). The lock screen editor only lists
  Samsung's own apps (Camera, Clock, Device care, Samsung Health, Weather). Even Samsung's private
  `samsung.appwidget.colorful.info` metadata with `targetHost=home|lock_and_aod` was accepted by the system but did
  not get Beam listed, so it was not kept. The `keyguard` declaration still covers AOSP-style hosts (Android 16 QPR2+)
  and any future One UI that opens the picker.
- **Good Lock → LockStar** (the way to do it on One UI today): edit the lock screen in LockStar → *Add widget* →
  Beam → *Room controls*.
  LockStar hides widgets when an image-based AOD clock or a ClockFace clock is active.
- **No unlock needed** for power, brightness, colour, warmth and scene taps on *Room controls*. These are broadcast
  actions (Glance `actionRunCallback`) that talk to the bulbs over BLE in the background.
- *Scene grid* switches to a static (non-scrolling) grid when the host reports it is on the lock screen, because
  Glance routes taps in scrolling lists through an activity, which would demand an unlock. LockStar reports itself as
  a home screen host, so for one-tap scenes there use *Room controls* (its scene row works locked).
- Anything that opens the app (setting up a room, reconfiguring) still asks you to unlock. This is intentional.
- Lock screen taps work after the first unlock following a reboot. Before then, Android keeps Beam's saved data locked.

## Galaxy Watch (Wear OS) app: `wear/`

- **App**: shows your rooms with on/off switches. Open a room and turn the bezel or crown to change brightness.
- **Tile** ("Beam lights"): a remote for one room, with on/off, −/+ brightness and six colour swatches.
  Tap the room name to switch rooms.
- The watch sends commands to Beam on the phone over the Wear OS Data Layer, and the phone talks to the bulbs.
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

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. The watch APK
(`gradlew :wear:assembleDebug`) is written to `wear/build/outputs/apk/debug/wear-debug.apk`. To install it, use
`adb pair` / `adb connect` with Wireless debugging on the watch.

## Pairing

A bulb only accepts pairing while it's in pairing mode. That means a new or factory-reset bulb for a few
minutes after power-on, or a bulb set to "Make visible" in the Philips Hue app. Android phones can hold
roughly 7 simultaneous Bluetooth LE connections, so very large rooms connect in turn.
