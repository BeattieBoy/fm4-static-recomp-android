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
