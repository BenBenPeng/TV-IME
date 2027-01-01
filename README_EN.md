# TV极简输入法 (TV Minimal IME)

<p align="center"><img src="app/src/main/res/drawable-nodpi/tvime_logo.webp" width="112" alt="TV-IME Logo"></p>

<p align="center">
  <a href="README.md">简体中文</a> | <b>English</b>
</p>

[![Release](https://img.shields.io/github/v/release/BenBenPeng/TV-IME?color=2563eb&label=Release)](https://github.com/BenBenPeng/TV-IME/releases)
[![Downloads](https://img.shields.io/github/downloads/BenBenPeng/TV-IME/total?color=059669&label=Downloads)](https://github.com/BenBenPeng/TV-IME/releases)
[![Build](https://img.shields.io/github/actions/workflow/status/BenBenPeng/TV-IME/build.yml?label=Build)](https://github.com/BenBenPeng/TV-IME/actions)
[![License](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)
[![Platform](https://img.shields.io/badge/Platform-Android%20TV%205.0%2B-orange.svg)](#installation--setup-adb)

A secure, minimalist offline input method designed for TV. **The smallest Chinese TV keyboard we know of: about 100 KB!** Offline Chinese Pinyin, English input, remote control and phone QR-code cross-screen typing, all included.

---

## What's new in 1.0.6

- Added ADB fallback instructions to the settings screen, automatically using the TV's current local IP address for Fire TV and similar devices.
- Matching Chinese and English typography, with a left-aligned white command block above the QR code. The QR code and settings button remain intact.
- About 100 KB, with the existing package, signing certificate and Android 5.0+ support. Install over the previous version.

## What's new in 1.0.5

- About 100 KB: R8 strips unused code and resources, with lossless dictionary compression.
- Smaller solid Shift arrow (yellow when locked); backspace key is labeled 删除, with its existing behavior unchanged.
- Retains mobile QR typing, original logo and Android 5.0+ support.

## What's new in 1.0.4

- CN/EN and full/half-width mode keys match the symbol button size; only the active color changes.
- Clearer Menu key hints for language and punctuation switching.

## What's new in 1.0.3

- Larger 18sp letter, number and punctuation keycaps; Chinese action labels, candidate text and layout are unchanged.
- Uppercase long-press popup stays at 18sp with a distinct blue-gray background.
- New lightweight cartoon keyboard launcher icon.
- Preserves the existing offline dictionary, English default and LAN QR typing. No voice module or additional dictionary; APK under 1 MB.

---

## Can't open keyboard settings? Enable directly with ADB (Fire TV and similar devices)

If your TV does not open input-method settings or does not let you select a third-party keyboard (for example, Fire TV), install TV-IME and use ADB to **make it the default input method**.

Enable ADB debugging on your TV and connect the computer and TV to the same local network. For Fire TV, replace `192.168.1.100` with your TV's actual IP address:

```bash
adb connect 192.168.1.100:5555
adb -s 192.168.1.100:5555 shell settings get secure default_input_method
adb -s 192.168.1.100:5555 shell ime enable com.tv.ime/.TvImeService
adb -s 192.168.1.100:5555 shell ime set com.tv.ime/.TvImeService
adb -s 192.168.1.100:5555 shell settings get secure default_input_method
```

If the last command returns `com.tv.ime/.TvImeService`, the switch succeeded. Allow the ADB authorization prompt on the TV if shown. Keep the original keyboard installed; to restore it, use `adb shell ime set` followed by the input method ID recorded before switching.

Default input method selection has been verified on a second-generation Fire TV Stick 4K Max (Fire OS 8). Apps using their own built-in keyboards may not follow the system default. See [Amazon's official ADB guide](https://developer.amazon.com/docs/fire-tv/connecting-adb-to-device) for more connection details.

---

## UI & Feature Previews

### 1. Compact 1/3-Screen Three-Column TV Keyboard
![TV-IME TV Keyboard Preview](docs/images/tv-keyboard-preview.svg)

### 2. Mobile QR Cross-Screen Typing & Highlights
![TV-IME Mobile QR & Features Overview](docs/images/features-overview.svg)

---

## Key Features

| Module | Description |
| :--- | :--- |
| **Compact 1/3-Screen TV UI** | Three-column dark layout (QR card + 7-column QWERTY + numpad & hide key), occupying only ~1/3 of screen height so search results remain clearly visible. |
| **Full D-Pad Remote Control** | Intercepts `DPAD_UP/DOWN/LEFT/RIGHT`, `DPAD_CENTER`, `DEL`, and `BACK` while visible, with a unified 4×12 virtual cursor that never leaks focus back to the underlying app. |
| **Offline Pinyin Engine (Full & Initials)** | Dynamic forward-maximum syllable segmentation (e.g. `huangyan` → `谎言`), continuous multi-character typing with partial consumption, and high-frequency initials prediction (`hy`, `wm`, etc.). |
| **Caps Lock** | Press Shift to lock uppercase, or hold a letter for a single uppercase character. |
| **LAN QR Code Cross-Screen Input** | Built-in lightweight HTTP server (port `16888`). Scan the on-screen QR code with your phone's camera or WeChat to type or paste long URLs directly into the TV input box. |
| **Separated Chinese / English Symbols** | Dedicated full-width Chinese punctuation and half-width English symbol pages with one-click toggle and clear top-bar status indicator. |

---

## Architecture

```mermaid
flowchart LR
    TV["📺 Android TV Input Box"]
    IME["TV-IME Service"]
    PY["Offline Pinyin Engine<br/>Segmentation / Initials / Dict"]
    LAN["LAN HTTP Server :16888<br/>QR Web Input Page"]
    PHONE["📱 Phone Browser / WeChat"]

    PHONE -- "Type / Paste" --> LAN
    LAN --> IME
    PY --> IME
    IME -- "InputConnection" --> TV
```

---

## Installation & Setup (ADB)

1. Download the latest `TV-IME-*.apk` from the [**Releases page**](https://github.com/BenBenPeng/TV-IME/releases/latest).
2. Install and enable via ADB:

```bash
adb install -r TV-IME-1.0.6.apk
adb shell ime enable com.tv.ime/.TvImeService
adb shell ime set com.tv.ime/.TvImeService
```

> You can also sideload the APK via USB drive, then enable **TV极简输入法** under **Settings → System → Keyboard**.

---

## Remote Control Guide

- **D-Pad**: Navigate seamlessly across the 4×12 grid; press **Up** on the top row while composing Pinyin to select candidates.
- **Center / OK**: Short press commits a letter or candidate; hold a letter, then press Up and OK for uppercase. Shift locks uppercase; Menu switches language or punctuation width.
- **Back**: deletes composing letter → exits symbol page → hides keyboard.

---

## Cloud Build (GitHub Actions)

No local Android SDK required—[.github/workflows/build.yml](.github/workflows/build.yml) handles everything:
1. Fork this repository and push to `main`, or trigger **Run workflow** in the **Actions** tab;
2. GitHub Actions builds the lightweight APK directly;
3. Push a `v*` tag (e.g. `git tag v1.0 && git push origin v1.0`) to automatically publish a GitHub Release with the APK attached.

---

## License

Released under the [MIT License](LICENSE).

---

## References & Acknowledgements

Originally based on [SonyTV-IME](https://github.com/alexfan0323-spec/SonyTV-IME), this project has undergone functional refactoring and extensive R8 size optimization and is now maintained independently. We thank the original authors for their open-source contributions and retain the original MIT license and copyright notice.
