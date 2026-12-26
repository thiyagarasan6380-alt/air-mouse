<div align="center">

<img src="assets/banner.svg" width="100%" alt="Air Mouse: air mouse and trackpad modes">

<br><br>

<img src="app/src/main/res/drawable-nodpi/air_mouse_icon_rounded.png" width="96" alt="Air Mouse logo">

# Air Mouse Presenter

A Bluetooth air mouse, virtual trackpad and slide remote for Android.

[![Download APK](https://img.shields.io/badge/⬇_Download_APK-2ea44f?style=for-the-badge&logo=android&logoColor=white)](https://github.com/thiyagarasan6380-alt/air-mouse/releases/latest/download/air-mouse.apk)

[![Latest version](https://img.shields.io/github/v/release/thiyagarasan6380-alt/air-mouse?style=flat-square&color=2ea44f&label=latest)](https://github.com/thiyagarasan6380-alt/air-mouse/releases/latest)
![Android 9+](https://img.shields.io/badge/Android-9%2B-000000?style=flat-square)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack_Compose-000000?style=flat-square)

</div>

## Contents

[About](#about) · [Features](#features) · [Requirements](#requirements) · [Installation](#installation) · [Connecting](#connecting) · [How to use](#how-to-use) · [How it works](#how-it-works) · [Troubleshooting](#troubleshooting) · [Development](#development)

## About

Air Mouse turns your phone into a wireless mouse and presentation remote. Your computer sees it as a normal Bluetooth keyboard and mouse, so it needs no Wi-Fi, cable, server or desktop software.

## Features

- **Air mouse mode:** point and tilt the phone to move the cursor
- **Trackpad mode:** move, tap, two-finger scroll and right-click
- **Slide controls:** previous, next, start, black screen and end
- **Laser pointer:** PowerPoint shortcut
- **Steady aiming:** drift removal, wrist-tilt correction, smoothing and tremor filtering
- **Adjustable speed** with a slider
- **Dark UI** with the screen kept on while presenting

## Requirements

| Item | Needed |
|---|---|
| Phone | Android 9 (API 28) or later |
| Sensor | Gyroscope, for air mouse mode |
| Bluetooth | Phone support for the HID Device profile |
| Computer | Any computer that accepts a Bluetooth mouse and keyboard |

## Installation

1. Open this page on your phone and tap **Download APK**.
2. Open the downloaded file.
3. Allow installs from unknown sources if asked.

To update, download again and install over the old version. All builds are on the [Releases page](https://github.com/thiyagarasan6380-alt/air-mouse/releases).

## Connecting

1. Remove any old pairing between the phone and the computer.
2. Turn on Bluetooth on both.
3. Open the app, allow **Nearby devices** and wait for **Ready**.
4. Tap **Make phone visible** and allow it.
5. On the computer, add your phone as a Bluetooth device and confirm the code.
6. If needed, tap **Connect to (computer name)** in the app.

Next time, open the app and tap **Connect**.

## How to use

### Air mouse
Hold the round pad and turn or tilt the phone. Release to leave the cursor in place. Rest the phone on a table for a few seconds after opening the app so it can measure sensor drift.

### Trackpad

| Gesture | Result |
|---|---|
| Slide one finger | Move the cursor |
| Tap | Left click |
| Tap with two fingers | Right click |
| Slide two fingers up or down | Scroll |
| Hold **Left click** and slide on the pad | Drag |

### Presentation buttons

| Button | Key sent |
|---|---|
| Previous / Next | Left / Right arrow |
| Start | F5 |
| Laser | Ctrl + L |
| Black | B |
| End | Esc |

Some slide apps and viewers use different shortcuts, so Start, Laser or Black may not work in all of them.

## How it works

1. The app registers with Android's `BluetoothHidDevice` API as a keyboard and mouse.
2. In air mouse mode, gyroscope readings are corrected, smoothed and turned into cursor movement.
3. In trackpad mode, touch gestures become movement, clicks and scrolling.
4. Buttons send ordinary key presses.

## Troubleshooting

| Problem | What to try |
|---|---|
| Stuck on **Starting Bluetooth** | Turn Bluetooth off and on, close other remote apps and reopen |
| **Does not support Bluetooth mouse mode** | The phone does not provide the HID Device profile |
| Paired but nothing moves | Remove the pairing on both devices and pair with the app open |
| Scrolling does not work after an update | Pair the devices again |
| Cursor drifts | Rest the phone still for a few seconds |
| Update will not install | Uninstall the old version, then install the new one |

## Development

| Part | Technology |
|---|---|
| Language | Kotlin |
| UI | Jetpack Compose |
| Connection | Bluetooth HID |
| Build and release | GitHub Actions |

Each push of code to `main` builds the APK and publishes a new release. To build locally with JDK 17, Gradle 8.9 and the Android SDK:

```bash
gradle assembleDebug
```

---

<div align="center">Created by <b>T-Yagoo</b></div>
