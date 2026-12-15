# PS remote

An Android remote for the PS5, made for apps like Netflix and YouTube and for moving around the PS5 menus.
It only sends button presses: nothing is streamed, and the PS5 stays on its normal Wi-Fi and internet connection.

## How it connects: Wi-Fi (Remote Play)

The app opens a PS5 Remote Play session with audio and video switched off (chiaki-ng's controller-only mode), over your normal router.

- **Setup:** sign in to PSN once, then pair with the 8-digit code from PS5 › Settings › System › Remote Play › Link Device.
- **Buttons:** every controller button, including PS, △, □, L1/R1/L2/R2 and Options.
- **Power:** wakes the PS5 from rest mode and can put it into rest mode.
- **Typing:** goes into the PS5's own on-screen keyboard. Apps with their own keyboard, such as Netflix and YouTube search, are navigated with the arrows.
- **Video apps:** they work. When Netflix is open the PS5 reports "protected content", which only blocks Remote Play *video*, and this app doesn't use video.
- **Staying connected:** a persistent notification keeps the connection alive in the background and when the phone is locked.
- **Reconnecting:** opening the app reconnects to the last PS5. Unexpected drops are retried after 2, 5, 10, 20 and 30 seconds.
- **Controller tab:** every button, both analog sticks (drag; tap for L3/R3) and the touchpad (swipe with up to two fingers; tap to click).
- **TV remote tab:** a square d-pad around a big OK key, a swipe mode, and six keys underneath that you can change in Settings.
- **Outside the app:** remote buttons in the notification (also on the lock screen), a home-screen widget, and two Quick Settings tiles (open the remote; play/pause).
- **Volume buttons:** while connected and the app is open, they can skip back/forward or move up/down (Settings).
- **Voice typing:** the mic in the typing bar types what you say into the PS5's keyboard.
- **What's playing:** the game or app running on the PS5, from your PSN status (needs a PSN sign-in; PS5s don't report it on the local network).
- **Settings:** light, dark or system theme, vibration strength, large buttons and a left-handed controller layout.

Connection methods live behind `core/RemoteTransport.kt`, so another method can be added without touching the UI.

## Why there's no Bluetooth mode

We tested Bluetooth on a real PS5 with a Pixel 7 Pro, and a phone on its own can't do it:

- **Acting as a DualSense:** not possible. The PS5 checks that controllers are genuine using cryptography.
- **Classic Bluetooth keyboard (Android HID Device profile):** the PS5 starts pairing, then fails with "The passkey might not be correct". The PS5 makes keyboards type a code shown on the TV. Android presents itself as "display + yes/no", not as a keyboard, and apps can't change that.
- **Bluetooth Low Energy keyboard (HID over GATT):** the PS5 says "The PS5 doesn't support this Bluetooth accessory" without even connecting. It judges the phone by how it presents itself during the search.

A small extra device, for example a microcontroller acting as a real Bluetooth keyboard and taking commands from the phone over Wi-Fi, could get around this. That's outside the scope of this project.

## Building

Needs Android Studio (or JDK 17 + the Android SDK) and NDK 27.2.12479018.

```
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug         # install on a phone connected over USB
```

### Remote Play engine

The Wi-Fi method uses `chiaki-lib` from [chiaki-ng](https://github.com/streetpea/chiaki-ng), copied into `third_party/`.
It needs C code generated from `third_party/chiaki-ng/lib/protobuf/takion.proto` by
[nanopb](https://jpa.kapsi.fi/nanopb/download/) 0.4.9.2. Generate it into `app/src/main/cpp/generated/`:

```
cd third_party/chiaki-ng/lib/protobuf
nanopb_generator -D ../../../../app/src/main/cpp/generated takion.proto
```

Without those generated files the app still builds, but it can only find and wake the PS5; it can't connect.

## Notes and limits

- The phone and the PS5 must be on the same router. If automatic search doesn't find the PS5, enter its IP address. You can find it on the PS5 under Settings › Network › Connection Status.
- Wake-from-rest needs PS5 › Settings › System › Power Saving › Features Available in Rest Mode, with both "Stay Connected to the Internet" and "Enable Turning On PS5 from Network" turned on.
- Sign-in uses Sony's own page; your password only goes to Sony. The phone keeps the numeric PSN account ID and, for "What's playing", the PSN refresh token, encrypted with a key in the Android Keystore. Signing out (or "Forget PSN sign-in" in Settings) deletes the token. Cookies are cleared after sign-in, so friends can sign in with their own accounts.
- Fitbit watches: Google closed third-party Fitbit OS apps on 28 November 2026, so there is no Versa 2 remote.

## Licence

Copyright (C) 2026 Oluwasweets. This app is free software, licensed under the GNU Affero General Public License v3.0 only, with an additional permission to link with OpenSSL (the same terms as chiaki-ng). See [`LICENSE`](LICENSE).

This app includes chiaki-ng (AGPL-3.0 with an OpenSSL exception; see `third_party/chiaki-ng/COPYING`), nanopb (zlib), and Jerasure and gf-complete (BSD).
Because of the AGPL, anyone you give the APK to is entitled to this source code, so share the project folder along with it.
