# FM4 Static Recomp - Android Port (arm64-v8a)

Unofficial Android port of i2kiselev/fm4-static-recomp, with the Android NDK / SDL3 / Vulkan / packaging shell adapted from arcanite24/pinyon-shift.

No copyrighted game files or prebuilt binaries are included.
Supply your own Xbox 360 Disc 1 dump (default.xex).

## Tested Hardware
- OPPO K13 Turbo Pro (Snapdragon 8s Gen 4 / Adreno 825, stock Vulkan driver)

## Build Steps (Windows)
1. Clone i2kiselev/shiftglue-sdk (fm4-static-recomp branch) with submodules into .local/shiftglue-sdk.
2. Run PC setup/codegen: .\tools\setup.ps1
3. Build Android native libs:
       python tools\fm4_android.py doctor
       python tools\fm4_android.py build
4. Package, install, and push Disc 1 files:
       python tools\fm4_android.py package
       python tools\fm4_android.py install
       python tools\fm4_android.py push-data --game-root C:\Path\To\FM4_Disc1

## Playing From an SD Card (No Import)
The game files can stay on an SD card (or anywhere in shared storage) instead
of being copied into the app. The game only reads them there; saves, settings,
caches and installed Disc 2/DLC content stay in the app's own `state/` folder.

1. Copy your extracted Disc 1 folder (`default.xex` + `media/`) to the SD card,
   e.g. `/storage/1A2B-3C4D/FM4/Disc1`. Optionally copy Disc 2's packages
   (`4d53091000000001`..`4`) and any DLC to their own folders.
2. In the launcher tap **Game Folder...**, pick the Disc 1 folder and choose
   **Use in place**. The first time, Android opens the **All files access**
   screen: turn it on for FM4 Recomp and go back; linking then finishes.
3. Disc 2 and DLC work the same way from **Drivers & DLC**: pick the folder and
   choose **Use in place**. They are still installed into your save on Play.

**Tools > Game Files Location** shows where each part is read from. It also
lets you type a path if the folder picker won't select the SD card's top
folder, grant access, stop using an external folder, or delete an old copy of
Disc 1 in app storage to free space. **Copy into app** in the same dialogs
copies the files into the app, as before.

Keep the card inserted while playing. A slow card can make loading slower than
internal storage.

Tested on a Snapdragon 8 Gen 2 phone with Disc 1 and Disc 2 played in place from
an SD card. Reports from other devices (Mali, Exynos, FAT32 cards) are welcome.
