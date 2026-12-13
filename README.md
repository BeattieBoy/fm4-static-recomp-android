# Forza Motorsport 4 ? Static Recompilation (Android)

Android (`arm64-v8a`, Vulkan) port of [i2kiselev/fm4-static-recomp](https://github.com/i2kiselev/fm4-static-recomp) powered by ReXGlue / Pinyon Shift.

## Features (v0.5)
- **Built-in Launcher (`SetupActivity`)**: Import extracted Disc 1 (`default.xex` + `media/`) and **Disc 2 content packages** (`4d53091000000001..4`) via Android SAF folder picker without needing PC/ADB.
- **Display & Performance Controls**:
  - Live GPU & Auto-driver status banner at the top of the launcher.
  - FPS Limit (`30` / `60` / `120 FPS`) & VSync toggle.
  - Aspect Ratio (`Fill Screen` edge-to-edge or `16:9 Original`).
  - Resolution presets (`Native`, `720p`, `540p Mode`, `480p Mode`, `1440p 2X Super`) with pure native/bilinear output (no FSR/FXAA text blur).
  - Graphics Quality (`Balanced`, `Low`, `High`), `Show FPS Counter`, and `Async Shaders` (off by default to prevent missing HUD text).
- **GPU Driver Manager**:
  - `Auto` selects **System Driver** on Adreno 825 (Snapdragon 8s Gen 4) and bundled **Turnip Gen8 V37** on Adreno 7xx / 830.
  - `Import GPU Driver (.zip)` installs custom AdrenoTools drivers directly from Downloads.
- **Touch Controls & Host Menu**:
  - On-screen `MENU` button opens the Host Settings overlay in-game.
  - Configurable Touch visibility (`Auto` / `Always On` / `Off`), button scale (`0.8x` / `1.0x` / `1.2x`), opacity (`50%` / `100%` / `140%`), and **Touch Steering Sensitivity** (`0.75x` / `1.0x` / `1.35x` / `1.7x`).
- **Diagnostics & Saves**:
  - **Clear Shader Cache** button (wipes `state/cache/` safely without touching game files or saves).
  - **Save Crash Log to Downloads** (`fm4_static_recomp.log`) for bug reports.
  - **Backup Saves (.zip)** & **Restore Saves (.zip)**.

## Requirements
- Android 13+ (`arm64-v8a`) device with Vulkan support (tested on Snapdragon 8s Gen 4 / Adreno 825).
- Your own legal, extracted **Forza Motorsport 4 Disc 1 (1.0)** dump containing `default.xex` and `media/` (no ISO or GOD containers). Optional: extracted **Disc 2** folder (`4d53091000000001`?`4d53091000000004`).

## Setup
1. Install the latest `fm4-static-recomp.apk` from [Releases](../../releases).
2. Open the app and tap **Choose game folder** to select your extracted Disc 1 folder (`default.xex` + `media/`).
3. *(Optional)* Tap **Import Disc 2 Content (Folder)...** and pick your extracted Disc 2 folder to add extra cars/tracks.
4. Adjust graphics, steering sensitivity, or GPU driver (`Auto` recommended), then tap **Play**.
5. If the game crashes, reopen the launcher and tap **Save Crash Log to Downloads**, then attach the log to an issue.

## Credits
- Upstream recompilation: [i2kiselev/fm4-static-recomp](https://github.com/i2kiselev/fm4-static-recomp)
- Android / ShiftGlue runtime & Turnip driver notes: [arcanite24/pinyon-shift](https://github.com/arcanite24/pinyon-shift)
- Bundled Turnip Gen8 V37 (`Mesa Turnip`): [StevenMXZ/Adreno-Tools-Drivers](https://github.com/StevenMXZ/Adreno-Tools-Drivers)
