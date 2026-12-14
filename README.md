# Philips TV Remote (Android)

A native Android remote for the Philips **58PUS7855/12** (Saphi, 2020) over the
open JointSpace API (`http://<tv-ip>:1925/6/...`). Built because the TV's API
can't launch apps or switch sources directly — those are done with on-screen
navigation macros.

## Features

- **Power** — Wake-on-LAN, Standby, volume, channels
- **Navigatie** — full D-pad, OK, Back, Home, Options
- **Apps** — Netflix, Prime, Plex (Home-grid macros, anchored on Netflix)
- **Bronnen** — Netwerk, USB, HDMI 1, Gameconsole, HDMI 3 (Source-menu macros)
- **Ambilight** — on/off + Follow Video / Follow Audio styles
- **Lounge** — 14-colour lounge-light palette
- **Extra** — power state, absolute-volume presets (0–60 scale)

The TV IP is editable at the top of the app (default `192.168.1.80`) and saved
between launches.

## Getting the APK

### Option A — GitHub Actions (no local setup)
Every push to `main` builds the APK. Grab it from:
- the **Actions** tab → latest run → `PhilipsRemote-APK` artifact, or
- the **Releases** page → `latest` → `PhilipsRemote.apk`.

Install it on the phone (allow "install unknown apps" for your browser/files app).
It's a debug build, so it's unsigned for the Play Store but installs fine locally.

### Option B — Android Studio
Open the project; Android Studio will set up the Gradle wrapper on first sync.
Then **Run** to build and install on a connected device.

## Notes

- The **Apps** and **Bronnen** buttons drive the on-screen menus, so if you
  reorder your home screen apps or TV inputs, the step counts in `TvClient.kt`
  (`appMacro` / `sourceMacro`) need updating.
- Everything else (keys, Ambilight, volume, WoL) is a direct API call.
- Wake-on-LAN uses the TV's Wi-Fi MAC and the broadcast address; the TV needs
  its network-wake setting enabled.

## Config

- IP: in-app field (persisted).
- MAC for Wake-on-LAN: `MainActivity.kt` → `mac` (default `80:30:49:C7:15:1F`).
