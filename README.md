# FM4 Static Recomp ? Android (arm64-v8a)

[![Latest release](https://img.shields.io/github/v/release/davydovdaniil4406-prog/fm4-static-recomp-android?label=release)](https://github.com/davydovdaniil4406-prog/fm4-static-recomp-android/releases/latest)
[![Platform](https://img.shields.io/badge/platform-Android%20arm64--v8a%20%7C%20Vulkan-green)](#requirements)
[![License](https://img.shields.io/badge/license-BSD--3--Clause-blue)](LICENSE)

Unofficial **Android (`arm64-v8a`)** static recompilation port of Xbox 360 *Forza Motorsport 4*, built on [i2kiselev/fm4-static-recomp](https://github.com/i2kiselev/fm4-static-recomp) with Android NDK / SDL3 / Vulkan and touch controls adapted from [arcanite24/pinyon-shift](https://github.com/arcanite24/pinyon-shift).

> **Legal & Game Files:** No copyrighted Xbox 360 files or assets are included in this repository or releases. You must supply your own legal **Forza Motorsport 4 (Disc 1, 1.0)** dump (`default.xex` + game folders, ~7.5 GB).

## Features (v0.2)

- **Android Launcher Screen:** Configure graphics, performance, and controls before every launch without digging through config files.
- **On-Screen Touch Gamepad:** Floating lower-left steering stick, `RT` / `LT`, `A / B / X / Y`, `LB / RB`, `START` / `BACK` (`Auto`, `Always On`, `Off`).
- **FPS & Resolution Tuning:** `30 / 60 / 120 FPS` target, surface downscaling (`Native`, `720p`, `540p`, `480p`, `2X Super`) with proportional touch coordinate mapping, plus `Low / Balanced / High` graphics presets, `VSync`, `Async Shaders`, and `Show FPS`.
- **Bundled Shader Cache:** Ships `4D530910.fbo.vk.xpso` to reduce first-run Vulkan pipeline stutters.
- **External Controller Support:** Works with Xbox/Bluetooth controllers alongside touch controls.

## Requirements

- Android device with **ARMv8.2-A** 64-bit CPU (`atomics` + `asimdrdm`) and **Vulkan**.
- Tested on **OPPO K13 Turbo Pro** (Snapdragon 8s Gen 4 / Adreno 825, stock Vulkan driver, Android 16).
- **Disc 1 (`1.0` code image)** dump (`~7.5 GB` free space). Prebuilt APK releases are compiled against the Disc 1 `1.0` code image (`rev1` dumps require rebuilding from source).

## Quick Install (APK)

1. Download the latest APK from [Releases](https://github.com/davydovdaniil4406-prog/fm4-static-recomp-android/releases).
2. Copy your extracted FM4 **Disc 1** folder (containing `default.xex`) to the phone (e.g. `Download/FM4_Disc1`).
3. Open **FM4 Recomp**, tap **Choose folder...**, and select `FM4_Disc1` (the launcher copies the files into `Android/data/studio.deimos.fm4recomp/files/game/base/`).
4. Adjust FPS, Resolution, Graphics Quality, and Touch Controls, then tap **Play**.

## Build from Source (Windows -> Android arm64-v8a)

See [ANDROID.md](ANDROID.md) for full NDK/SDK/ShiftGlue setup steps.
