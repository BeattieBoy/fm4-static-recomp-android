# Forza Motorsport 4 ? Static Recompilation (Android)

Android (`arm64-v8a`, Vulkan) port of [i2kiselev/fm4-static-recomp](https://github.com/i2kiselev/fm4-static-recomp) powered by ReXGlue / Pinyon Shift.

## Features (v0.6)
- **Landscape Launcher (`SetupActivity`)**:
  - Horizontal 2-column UI (`#141619` / `#1E2126` / `#8B1525` / `#B01E31`) with an updated adaptive app icon.
  - Live **Current Profile** summary card directly above **Play** (Resolution, FPS Target, Quality, Aspect Ratio, Controls/Gyro, GPU Driver, Disc 2 & DLC counts).
  - Settings organized to the right of Play across 4 sections: **Graphics**, **Controls**, **Drivers & DLC**, and **Tools**.
  - Import extracted Disc 1 (`default.xex` + `media/`), **Disc 2 content packages** (`4d53091000000001..4`), and **DLC / Car & Track Packs** (`--fm4_dlc_packages`) via Android SAF folder picker without needing PC/ADB.
- **Display & Performance Controls**:
  - Live GPU & Auto-driver status banner at the top of the launcher.
  - FPS Limit (`30` / `60` / `120 FPS`) & VSync toggle.
  - Aspect Ratio (`Fill Screen` edge-to-edge or `16:9 Original`).
  - Resolution presets (`Native`, `720p`, `540p Mode`, `480p Mode`, `1440p 2X Super`) with pure native/bilinear output (no FSR/FXAA text blur).
  - Graphics Quality (`Balanced`, `Low`, `High`), `Show FPS Counter`, and `Async Shaders` (off by default to prevent missing HUD text).
- **GPU Driver Manager**:
  - `Auto` selects **System Driver** on Adreno 825 (Snapdragon 8s Gen 4) and bundled **Turnip Gen8 V37** on Adreno 7xx / 830.
  - `Import GPU Driver (.zip)` installs custom AdrenoTools drivers directly from Downloads.
- **Touch Controls, Shifting & Gyroscope**:
  - **Gyroscope Tilt Steering**: Toggleable phone-tilt steering (`TYPE_GAME_ROTATION_VECTOR` / gravity fallback, landscape rotation-aware) with 4 sensitivity presets (`0.7x`?`1.8x`) and touch-stick priority override.
  - **Manual Shifting Layout (????)**: Switch between `Standard` and `Manual (????)` (`GAS`, `BRK`, `UP+`, `DN-`, `HB`, `CLU`, `REW`, `CAM`).
  - On-screen `MENU` button opens the Host Settings overlay in-game.
  - Configurable Touch visibility (`Auto` / `Always On` / `Off`), button scale (`0.8x` / `1.0x` / `1.2x`), opacity (`50%` / `100%` / `140%`), and **Touch Steering Sensitivity** (`0.75x` / `1.0x` / `1.35x` / `1.7x`).
- **Diagnostics, Integrity & Saves**:
  - **Verify Game Files (Integrity Check)**: Scans `default.xex`, `XMediaFacade_default.xex`, `SpeechFacade_default.xex`, `media/`, `.part` leftovers, Disc 2 & DLC package counts.
  - **Reset All Launcher Settings**: Restores launcher options to defaults without touching game files or saves.
  - **Clear Shader Cache** (wipes `state/cache/` safely without touching game files or saves).
  - **Save Crash Log to Downloads** (`fm4_static_recomp.log`), **Backup Saves (.zip)** & **Restore Saves (.zip)**.

## Requirements
- Android 13+ (`arm64-v8a`) device with Vulkan support (tested on Snapdragon 8s Gen 4 / Adreno 825).
- Your own legal, extracted **Forza Motorsport 4 Disc 1 (1.0)** dump containing `default.xex` and `media/` (no ISO or GOD containers). Optional: extracted **Disc 2** (`4d53091000000001`?`4d53091000000004`) and **DLC** package folders.

## Setup
1. Install the latest `fm4-static-recomp.apk` from [Releases](../../releases).
2. Open the app and tap **Game Folder...** to select your extracted Disc 1 folder (`default.xex` + `media/`).
3. *(Optional)* Open **Drivers & DLC** to import Disc 2 packages, DLC car/track packs, or a custom GPU driver (`.zip`).
4. Tune settings in **Graphics** / **Controls** (`Auto` GPU driver recommended), check your **Current Profile** summary, and tap **PLAY**.
5. If needed, open **Tools** to run **Verify Game Files**, **Reset All Launcher Settings**, or **Save Crash Log to Downloads**.

## Credits
- Upstream recompilation: [i2kiselev/fm4-static-recomp](https://github.com/i2kiselev/fm4-static-recomp)
- Android / ShiftGlue runtime & Turnip driver notes: [arcanite24/pinyon-shift](https://github.com/arcanite24/pinyon-shift)
- Bundled Turnip Gen8 V37 (`Mesa Turnip`): [StevenMXZ/Adreno-Tools-Drivers](https://github.com/StevenMXZ/Adreno-Tools-Drivers)
