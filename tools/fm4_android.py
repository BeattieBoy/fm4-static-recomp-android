import argparse, json, os, shutil, subprocess, sys, zipfile
from pathlib import Path
import apk_sign

ROOT = Path(__file__).resolve().parents[1]
CFG = json.loads((ROOT / "config" / "android-toolchain.json").read_text("utf-8"))
PKG, WORK = CFG["package"], ROOT / ".local" / "android"
DEV_FILES = f"/sdcard/Android/data/{PKG}/files"
LIBS = ("librexruntime.so", "librexgpu-fh1.so", "libfm4_static_recomp_SpeechFacade_default.so",
        "libfm4_static_recomp_XMediaFacade_default.so", "libmain.so")
HOOKS = ("libhook_impl.so", "libmain_hook.so", "libfile_redirect_hook.so", "libgsl_alloc_hook.so")

def pick(p: Path, pin: str) -> Path:
    if (p / pin).is_dir(): return p / pin
    ds = sorted([d for d in p.iterdir() if d.is_dir()], reverse=True) if p.is_dir() else []
    return ds[0] if ds else p / pin

def sdk_dir() -> Path:
    for c in [os.environ.get("ANDROID_HOME"), os.environ.get("ANDROID_SDK_ROOT"),
              os.path.expandvars(r"%LOCALAPPDATA%\Android\Sdk")]:
        if c and Path(c).is_dir(): return Path(c)
    raise SystemExit("Android SDK not found")

def rexsdk() -> Path:
    return ROOT / ".local/shiftglue-sdk"

def tools():
    sdk, pins = sdk_dir(), CFG["android_sdk"]
    ndk = Path(os.environ["ANDROID_NDK_HOME"]) if os.environ.get("ANDROID_NDK_HOME") else pick(sdk / "ndk", pins["ndk"])
    bt = pick(sdk / "build-tools", pins["build_tools"])
    jar = pick(sdk / "platforms", pins["platform"]) / "android.jar"
    jbin = next((Path(j) / "bin" for j in [os.environ.get("JAVA_HOME"), *sorted(Path(r"C:\Program Files\Eclipse Adoptium").glob("jdk-17*")), r"C:\Program Files\Android\Android Studio\jbr"] if j and (Path(j) / "bin/javac.exe").is_file()), None)
    javac = jbin / "javac.exe" if jbin else Path(shutil.which("javac") or "javac")
    llvm = ndk / "toolchains/llvm/prebuilt/windows-x86_64/bin"
    def find_t(n):
        for pat in (ROOT / ".local/toolchain", ROOT.parent / "pinyon-shift/.local/toolchain", sdk / "cmake"):
            hits = sorted(pat.glob(f"**/{n}.exe")) if pat.is_dir() else []
            if hits: return hits[-1]
        return Path(shutil.which(n) or n)
    return dict(sdk=sdk, ndk=ndk, bt=bt, jar=jar, adb=sdk / "platform-tools/adb.exe", aapt2=bt / "aapt2.exe",
                d8=bt / "d8.bat", javac=javac, strip=llvm / "llvm-strip.exe",
                libcxx=ndk / "toolchains/llvm/prebuilt/windows-x86_64/sysroot/usr/lib/aarch64-linux-android/libc++_shared.so",
                cmake=find_t("cmake"), ninja=find_t("ninja"))

def run(cmd, **kw):
    if subprocess.run([str(x) for x in cmd], **kw).returncode: sys.exit(1)

def cmd_doctor(a):
    t = tools()
    for k in ("sdk", "ndk", "jar", "javac", "cmake", "ninja"): print(f"{k}: {t[k]}")
    print("rexsdk:", rexsdk())
    print("rexglue.exe:", next(iter(sorted((ROOT / ".local").glob("**/rexglue.exe"))), None))

def cmd_build(a):
    if not (ROOT / ".local/generated/code-image.cmake").is_file():
        raise SystemExit("Run tools\\codegen.ps1 first.")
    t, sdk = tools(), rexsdk()
    bdir, env = ROOT / "out/build/android-arm64-release", dict(os.environ, ANDROID_NDK_HOME=str(t["ndk"]))
    cg = next(iter(sorted((ROOT / ".local").glob("**/rexglue.exe"))), sdk / "out/win-amd64/Release/rexglue.exe")
    if not (bdir / "build.ninja").is_file():
        cfg = [t["cmake"], "--preset", "android-arm64-release", f"-DREXSDK_DIR={sdk.as_posix()}",
               f"-DCMAKE_MAKE_PROGRAM={t['ninja']}", f"-DPYTHON_EXECUTABLE={sys.executable}"]
        if cg.is_file(): cfg.append(f"-DFM4_STATIC_RECOMP_REXGLUE_CODEGEN={cg.as_posix()}")
        run(cfg, cwd=ROOT, env=env)
    tgts = ["fm4_static_recomp", "fm4_static_recomp_SpeechFacade_default", "fm4_static_recomp_XMediaFacade_default",
            *[Path(h).stem.removeprefix("lib") for h in HOOKS]]
    run([t["cmake"], "--build", bdir, "--target", *tgts, "-j", str(a.jobs)], cwd=ROOT, env=env)
    ffx = sdk / "thirdparty/fidelityfx-vk"
    if (ffx / "CMakeLists.txt").is_file():
        fb = bdir / "fidelityfx-vk"
        if not (fb / "build.ninja").is_file():
            run([t["cmake"], "-S", ffx, "-B", fb, "-G", "Ninja", f"-DCMAKE_MAKE_PROGRAM={t['ninja']}",
                 "-DCMAKE_BUILD_TYPE=Release", f"-DCMAKE_TOOLCHAIN_FILE={(t['ndk']/'build/cmake/android.toolchain.cmake').as_posix()}",
                 "-DANDROID_ABI=arm64-v8a", f"-DANDROID_PLATFORM=android-{CFG['min_sdk']}", "-DANDROID_STL=c++_static"], cwd=ROOT, env=env)
        run([t["cmake"], "--build", fb, "--target", "amd_fidelityfx_vk", "-j", str(a.jobs)], cwd=ROOT, env=env)
    cmd_package(a, t)

BUNDLED_DRIVER = "turnip-gen8-v37"

def bundled_driver() -> Path:
    """The folder of the GPU driver Auto loads on Adreno 7xx/830: meta.json and the library it
    names. Without the library the app quietly runs the system driver (a black screen past the
    menus on some phones), so the package stops here instead."""
    looked = []
    for d in (WORK / "drivers" / BUNDLED_DRIVER, ROOT / "android/drivers" / BUNDLED_DRIVER):
        looked.append(str(d))
        meta = d / "meta.json"
        if not meta.is_file(): continue
        try: lib = json.loads(meta.read_text("utf-8")).get("libraryName", "")
        except ValueError as e: raise SystemExit(f"Bundled GPU driver: {meta} is not valid JSON ({e})")
        if not lib or not (d / lib).is_file() or (d / lib).stat().st_size == 0:
            raise SystemExit(f"Bundled GPU driver: {meta} names '{lib}', which is missing from {d}")
        return d
    raise SystemExit("Bundled GPU driver missing: no meta.json and driver library in " + " or ".join(looked)
                     + ". Unpack the Turnip Gen8 V37 adrenotools zip (see the NOTICE.txt there) into one of them.")

def cmd_package(a, t=None):
    t, sdk, bdir = t or tools(), rexsdk(), ROOT / "out/build/android-arm64-release"
    bundled_driver()
    libs = [max([p for p in bdir.glob(f"**/{n}") if "CMakeFiles" not in p.parts], key=lambda p: p.stat().st_mtime) for n in LIBS + HOOKS]
    ffx = bdir / "fidelityfx-vk/ffx-api/libamd_fidelityfx_vk.so"
    if ffx.is_file(): libs.append(ffx)
    libs.append(t["libcxx"])
    st = WORK / "package"; shutil.rmtree(st, ignore_errors=True)
    for d in ("lib", "classes", "dex"): (st / d).mkdir(parents=True)
    (st / "AndroidManifest.xml").write_text((ROOT / "android/AndroidManifest.xml").read_text("utf-8").replace("<manifest ", f'<manifest package="{PKG}" ', 1), "utf-8")
    res, uns = st / "res.zip", st / "unsigned.apk"
    run([t["aapt2"], "compile", "--dir", ROOT / "android/res", "-o", res])
    run([t["aapt2"], "link", "-o", uns, "-I", t["jar"], "--manifest", st / "AndroidManifest.xml", res,
         "--min-sdk-version", str(CFG["min_sdk"]), "--target-sdk-version", str(CFG["target_sdk"]), "--version-name", "0.6.3", "--version-code", "603"])
    srcs = sorted((sdk / "thirdparty/sdl3/android-project/app/src/main/java").rglob("*.java")) + sorted((ROOT / "android/java").rglob("*.java"))
    run([t["javac"], "-source", "1.8", "-target", "1.8", "-nowarn", "-Xlint:-options", "-bootclasspath", t["jar"], "-classpath", t["jar"], "-encoding", "UTF-8", "-d", st / "classes", *srcs])
    cj = st / "classes.jar"
    with zipfile.ZipFile(cj, "w", zipfile.ZIP_DEFLATED) as z:
        for p in sorted((st / "classes").rglob("*.class")): z.write(p, p.relative_to(st / "classes").as_posix())
    run([t["d8"], "--release", "--min-api", str(CFG["min_sdk"]), "--lib", t["jar"], "--output", st / "dex", cj])
    with zipfile.ZipFile(uns, "a", zipfile.ZIP_DEFLATED, strict_timestamps=False) as apk:
        apk.write(st / "dex/classes.dex", "classes.dex")
        for af in sorted((ROOT / "android/assets").rglob("*")) if (ROOT / "android/assets").is_dir() else []:
            if af.is_file(): apk.write(af, "assets/" + af.relative_to(ROOT / "android/assets").as_posix())
        xpso = ROOT / "config/shaders/4D530910.fbo.vk.xpso"
        if xpso.is_file(): apk.write(xpso, "assets/shaders/4D530910.fbo.vk.xpso")
        drv = bundled_driver()
        for f in sorted(drv.iterdir()):
            if f.is_file(): apk.write(f, f"assets/drivers/{BUNDLED_DRIVER}/{f.name}")
        for l in libs:
            out_l = st / "lib" / l.name; run([t["strip"], "--strip-debug", "-o", out_l, l])
            apk.write(out_l, f"lib/arm64-v8a/{l.name}")
    out_apk = WORK / "fm4-static-recomp.apk"
    k, c = apk_sign.signing_key(WORK / "signing", WORK / "signing/fm4-local.keystore")
    out_apk.write_bytes(apk_sign.sign(uns.read_bytes(), k, c))
    print("APK:", out_apk)

def cmd_install(a): run([tools()["adb"], "install", "-r", WORK / "fm4-static-recomp.apk"])
def cmd_push(a):
    t, g = tools(), a.game_root.resolve()
    run([t["adb"], "shell", "mkdir", "-p", f"{DEV_FILES}/game/base", f"{DEV_FILES}/state"])
    run([t["adb"], "push", "--sync", f"{g}{os.sep}.", f"{DEV_FILES}/game/base"])
    run([t["adb"], "shell", f"find '{DEV_FILES}' -user shell -exec chmod a+rwX {{}} +"])

p = argparse.ArgumentParser(); sub = p.add_subparsers(dest="c", required=True)
sub.add_parser("doctor").set_defaults(fn=cmd_doctor)
b = sub.add_parser("build"); b.add_argument("--jobs", type=int, default=4); b.set_defaults(fn=cmd_build)
sub.add_parser("package").set_defaults(fn=cmd_package)
sub.add_parser("install").set_defaults(fn=cmd_install)
pd = sub.add_parser("push-data"); pd.add_argument("--game-root", type=Path, required=True); pd.set_defaults(fn=cmd_push)
a = p.parse_args(); a.fn(a)