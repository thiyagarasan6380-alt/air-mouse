<div align="center">

<img src="app/src/main/res/drawable-nodpi/air_mouse_icon_rounded.png" width="120" alt="Air Mouse logo">

# Air Mouse Presenter

**Turn your Android phone into a Bluetooth laser pointer and slide remote.**

No Wi-Fi, no cables and no software on the computer.

![Kotlin](https://img.shields.io/badge/Kotlin-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-4285F4?logo=jetpackcompose&logoColor=white)
![Android 9+](https://img.shields.io/badge/Android-9%2B-3DDC84?logo=android&logoColor=white)
![Build APK](https://github.com/thiyagarasan6380-alt/air-mouse/actions/workflows/build.yml/badge.svg)


[![Download APK](https://img.shields.io/badge/Download-APK-000000?style=for-the-badge&logo=android&logoColor=white)](https://github.com/thiyagarasan6380-alt/air-mouse/releases/latest/download/air-mouse.apk)

[![Latest version](https://img.shields.io/github/v/release/thiyagarasan6380-alt/air-mouse?label=Latest%20version)](https://github.com/thiyagarasan6380-alt/air-mouse/releases/latest)

</div>

## Features

- **Trackpad mode:** move, tap, two-finger scroll and right-click

- **Point and tilt** to move the cursor using the phone's gyroscope
- **Slide controls:** previous, next, start, black screen and end
- **Laser pointer** shortcut for PowerPoint
- **Smooth aiming** with wrist-tilt correction, drift removal and tremor filtering
- **Glass-style UI** with an adjustable pointer speed

## How it works

The app uses Android's `BluetoothHidDevice` API, so the computer sees the phone as an ordinary Bluetooth keyboard and mouse. Gyroscope readings become mouse movement, and the buttons send key presses.

## Install

1. On your phone, [download the latest APK](https://github.com/thiyagarasan6380-alt/air-mouse/releases/latest/download/air-mouse.apk).
2. Open the file and allow installs from unknown sources.

To update, download it again and install over the old version. [All versions](https://github.com/thiyagarasan6380-alt/air-mouse/releases).

## Connect

1. Remove any old pairing between the phone and the computer.
2. Open the app, allow **Nearby devices** and wait for **Ready**.
3. Tap **Make phone visible for pairing**.
4. On the computer, add your phone as a Bluetooth device.
5. If needed, tap **Connect to (computer name)** in the app.

## Controls

| Control | Action | Key sent |
|---|---|---|
| Hold to point | Move the cursor | Mouse movement |
| Previous / Next | Change slide | Left / Right |
| Start | Start the slideshow | F5 |
| Laser | PowerPoint laser pointer | Ctrl + L |
| Black | Blank the screen | B |
| End | Exit the slideshow | Esc |
| Click | Left click | Mouse button |

## Requirements

- Android 9 (API 28) or later
- A gyroscope
- A phone that supports the Bluetooth HID Device profile
- A computer with Bluetooth

## Build

Every push builds the APK with GitHub Actions, so Android Studio isn't needed. To build locally with JDK 17, Gradle 8.9 and the Android SDK:

```bash
gradle assembleDebug
```

---

<div align="center">Created by <b>T-Yagoo</b></div>
