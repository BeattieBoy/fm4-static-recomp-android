package studio.deimos.fm4recomp;

import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.system.ErrnoException;
import android.system.Os;
import android.util.Log;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.view.Display;
import android.view.Surface;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Matrix;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import org.libsdl.app.SDLSurface;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.libsdl.app.SDLActivity;

/**
 * SDL's activity with the game's paths and arguments (AP-1.4, AP-3.3).
 *
 * The game reads its folders from the environment, as tools/pinyon.py sets
 * them on a PC: PINYON_SHIFT_GAME_ROOT holds the files extracted from the
 * player's disc and PINYON_SHIFT_STATE_ROOT the saves, settings, caches, logs
 * and mods. Both live in the app's external files folder, which needs no
 * permission and is reachable over adb and MTP, so a save copies between the
 * device and a PC as a folder. Process environment set here, before SDL
 * starts the native thread, is what the game's getenv sees.
 *
 * Tooling can override any variable with a string extra named env.NAME and
 * pass game arguments as a string-array extra named args:
 *
 *   adb shell am start -n studio.deimos.fm4recomp/.Fm4Activity \
 *       --es env.PINYON_SHIFT_FH1_RENDER_TEST_SCRIPT /sdcard/.../route.fh1test \
 *       --esa args --gpu_backend=null
 */
public class Fm4Activity extends SDLActivity implements SensorEventListener {
    private SensorManager sensorManager;
    private Sensor gyroSensor;
    private boolean gyroEnabled;
    private volatile boolean nativeLoaded;
    private final float[] rotMat = new float[9];
    private float accelFiltered = 0.0f;
    private static final String TAG = "PinyonShift";
    private static final int REQUEST_GPU_DRIVER_ZIP = 0x5053;
    private File driversDir;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        File external = getExternalFilesDir(null);
        File base = external != null ? external : getFilesDir();
        setDefaultEnvironment("HOME", getFilesDir().getAbsolutePath());
        setDefaultEnvironment("PINYON_SHIFT_STATE_ROOT",
                new File(base, "state").getAbsolutePath());
        // Disc 1 in the app's folder, or where the player keeps it (an SD
        // card, read in place: ExternalStorage). Set at every start, so a
        // folder linked or unlinked since the last start counts.
        setEnvironment("PINYON_SHIFT_GAME_ROOT",
                ExternalStorage.gameRoot(this, base).getAbsolutePath());
        // Custom GPU drivers (Mesa Turnip) the player copied in, chosen with
        // android_gpu_driver; the runtime copies the chosen one inside.
        driversDir = new File(base, "state/drivers");
        setDefaultEnvironment("REX_ANDROID_DRIVERS_DIR", driversDir.getAbsolutePath());
        // Drivers packaged with the game (Mesa Turnip builds known to work),
        // and the one recommended for this GPU, which android_gpu_driver
        // "auto" (the default) loads.
        installBundledDrivers();
        String adreno = adrenoModel();
        if (adreno != null) {
            setDefaultEnvironment("PINYON_SHIFT_ADRENO_MODEL", adreno);
            String recommended = recommendedDriver(adreno);
            if (recommended != null) {
                // The bundled driver, or a Turnip driver the player imported
                // when the package came without one (a build missing the
                // .so ships its folder with only NOTICE.txt).
                String usable = usableTurnipDriver(recommended);
                if (usable != null) {
                    if (!usable.equals(recommended)) {
                        Log.w(TAG, "bundled GPU driver " + recommended
                                + " has no library: auto uses the imported " + usable);
                    }
                    setDefaultEnvironment("REX_ANDROID_RECOMMENDED_DRIVER", usable);
                } else if (prefersAutoDriver()) {
                    Log.w(TAG, "no Turnip driver installed: auto uses the system driver");
                    toast("No Turnip GPU driver found: running on the phone's own driver,"
                            + " which can show a black screen. Import one in Drivers & DLC.");
                }
            }
        }
        // Rally, once tools/prepare-fh1-rally.py's overlay was copied into
        // state/cache (the PC launcher verifies it before the same flag);
        // the game still checks the enabled package and the stage mapping.
        if (new File(base, "state/cache/rally_adapter/rally-stage.toml").isFile()) {
            setDefaultEnvironment("PINYON_SHIFT_RALLY_PREPARED", "1");
        }
        applyPendingMods(base);
        copyBundledShaderCache(base);
        // The build's provenance, packaged as an asset, for logs and crash
        // reports (the game reads it beside the executable elsewhere).
        File manifest = new File(getFilesDir(), "pinyon_shift_build.json");
        try (InputStream in = getAssets().open("pinyon_shift_build.json");
             OutputStream out = new FileOutputStream(manifest)) {
            byte[] buffer = new byte[8192];
            for (int read; (read = in.read(buffer)) > 0; ) {
                out.write(buffer, 0, read);
            }
            setEnvironment("PINYON_SHIFT_BUILD_MANIFEST", manifest.getAbsolutePath());
        } catch (IOException error) {
            Log.w(TAG, "no build manifest in the package", error);
        }
        Intent intent = getIntent();
        Bundle extras = intent != null ? intent.getExtras() : null;
        if (extras != null) {
            for (String key : extras.keySet()) {
                if (key.startsWith("env.")) {
                    Object value = extras.get(key);
                    if (value != null) {
                        setEnvironment(key.substring(4), value.toString());
                    }
                }
            }
        }
        recordDisplayEnvironment();
        super.onCreate(savedInstanceState);
        // A race played on a controller touches nothing, and a screen that
        // times out sends the game to the background, where it pauses (a
        // scripted route stalls the same way). Only while this window shows.
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(lp);
        }
        // Scripted routes started from the PC: over the lock screen, with the
        // screen on, so a device that slept between runs does not hold the
        // game behind the lock. A launch from the home screen never asks.
        if (getIntent().getBooleanExtra("show_when_locked", false)) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        }
        gyroEnabled = getSharedPreferences("fm4_launcher", Context.MODE_PRIVATE).getBoolean("gyro_steer", false);
        if (gyroEnabled) {
            sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
            if (sensorManager != null) {
                gyroSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
                if (gyroSensor == null) gyroSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY);
                if (gyroSensor == null) gyroSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
                gyroEnabled = (gyroSensor != null);
            }
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (gyroEnabled && sensorManager != null && gyroSensor != null) {
            sensorManager.registerListener(this, gyroSensor, SensorManager.SENSOR_DELAY_GAME);
        }
    }

    @Override protected void onPause() {
        if (sensorManager != null) sensorManager.unregisterListener(this);
        if (nativeLoaded) { try { nativeSetGyroSteer(0.0f); } catch (Throwable ignored) {} }
        super.onPause();
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    @Override public void onSensorChanged(SensorEvent event) {
        if (!gyroEnabled || !nativeLoaded || event.values == null) return;
        Display d = getDisplay();
        int rot = d != null ? d.getRotation() : Surface.ROTATION_90;
        float axis = 0.0f;
        int t = event.sensor.getType();
        if (t == Sensor.TYPE_GAME_ROTATION_VECTOR && event.values.length >= 3) {
            SensorManager.getRotationMatrixFromVector(rotMat, event.values);
            float sinTilt = (rot == Surface.ROTATION_270) ? -rotMat[7] : rotMat[7];
            float angle = (float) Math.asin(Math.max(-1.0f, Math.min(1.0f, sinTilt)));
            axis = Math.max(-1.0f, Math.min(1.0f, angle / 0.65f));
        } else if (event.values.length >= 2) {
            float ny = Math.max(-1.0f, Math.min(1.0f, event.values[1] / 9.81f));
            float sinTilt = (rot == Surface.ROTATION_270) ? -ny : ny;
            float raw = Math.max(-1.0f, Math.min(1.0f, (float) Math.asin(sinTilt) / 0.65f));
            accelFiltered = accelFiltered * 0.72f + raw * 0.28f;
            axis = accelFiltered;
        }
        try { nativeSetGyroSteer(axis); } catch (Throwable ignored) {}
    }

    // Native logging survives ROMs which silence logcat. This is a launch
    // snapshot, not a measurement of the panel's HDR output.
    private void recordDisplayEnvironment() {
        Display display = getDisplay();
        if (display == null) return;
        Display.Mode mode = display.getMode();
        setEnvironment("REX_ANDROID_DISPLAY_DIAGNOSTICS", String.format(Locale.ROOT,
                "%s / Android %s; display=%d mode=%d %dx%d@%.2f rotation=%d; "
                        + "brightness=%d brightness_mode=%d window_brightness=%.3f color_mode=%d",
                Build.MODEL, Build.VERSION.RELEASE, display.getDisplayId(), mode.getModeId(),
                mode.getPhysicalWidth(), mode.getPhysicalHeight(), mode.getRefreshRate(),
                display.getRotation(),
                Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, -1),
                Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE, -1),
                getWindow().getAttributes().screenBrightness, getWindow().getColorMode()));
    }

    // The C++ runtime first, then the ReXGlue runtime, which holds SDL and
    // registers its Java natives when loaded, then the game (libmain.so),
    // whose SDL_main SDL calls.
    private void copyBundledShaderCache(File base) {
        File dst = new File(base, "state/cache/shaders/shareable/4D530910.fbo.vk.xpso");
        if (dst.isFile() && dst.length() > 0) return;
        dst.getParentFile().mkdirs();
        try (InputStream in = getAssets().open("shaders/4D530910.fbo.vk.xpso");
             OutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        } catch (IOException ignored) {}
    }

    @Override
    protected String[] getLibraries() {
        return new String[] {"c++_shared", "rexruntime", "main"};
    }

    // The native libraries are built for ARMv8.2-A (NN-1.11): an older core
    // would crash on the first LSE atomic, possibly in a library's static
    // initializer. SDL shows a link error from here as a dialog instead.
    @Override
    public void loadLibraries() {
        if (!cpuHasFeatures("atomics", "asimdrdm")) {
            throw new UnsatisfiedLinkError("FM4 Recomp needs an ARMv8.2 CPU "
                    + "(Cortex-A55, Cortex-A75 or newer); this device's CPU is older.");
        }
        super.loadLibraries();
        nativeLoaded = true;
    }

    // Whether the kernel lists every given feature for the CPU. True when
    // /proc/cpuinfo cannot be read, so an unusual kernel does not lock out a
    // CPU that would run the game.
    private static boolean cpuHasFeatures(String... features) {
        try (BufferedReader reader = new BufferedReader(new FileReader("/proc/cpuinfo"))) {
            for (String line; (line = reader.readLine()) != null; ) {
                if (!line.startsWith("Features")) continue;
                List<String> listed = java.util.Arrays.asList(line.substring(line.indexOf(':') + 1).trim().split("\\s+"));
                for (String feature : features) {
                    if (!listed.contains(feature)) return false;
                }
                return true;
            }
        } catch (IOException ignored) {
            // Unreadable: let the libraries load.
        }
        return true;
    }

    // The save sync folder in the app's media folder on internal storage,
    // made when missing; null when there is none.
    @SuppressWarnings("deprecation")
    private File syncFolder() {
        File[] media = getExternalMediaDirs();
        if (media == null || media.length == 0 || media[0] == null) return null;
        File sync = new File(media[0], "sync");
        if (!sync.isDirectory() && !sync.mkdirs()) {
            Log.w(TAG, "Cannot create the save sync folder " + sync);
            return null;
        }
        return sync;
    }

    // The intent's args, then the lines of state/config/android-arguments.txt,
    // which the setup screen writes (1000 Club offline with title update v4).
    @Override
    protected String[] getArguments() {
        Intent intent = getIntent();
        String[] given = intent != null ? intent.getStringArrayExtra("args") : null;
        List<String> arguments = new ArrayList<>();
        File _b = getExternalFilesDir(null); if (_b == null) _b = getFilesDir();
        new File(_b, "state/user").mkdirs(); new File(_b, "state/cache").mkdirs(); new File(_b, "state/config").mkdirs(); new File(_b, "state/logs").mkdirs();
        arguments.add("--game_data_root=" + ExternalStorage.gameRoot(this, _b).getAbsolutePath());
        arguments.add("--user_data_root=" + new File(_b, "state/user").getAbsolutePath());
        arguments.add("--cache_root=" + new File(_b, "state/cache").getAbsolutePath());
        arguments.add("--fm4_config_root=" + new File(_b, "state/config").getAbsolutePath());
        arguments.add("--log_file=" + new File(_b, "state/logs/fm4_static_recomp.log").getAbsolutePath());
        // Save sync (docs/SAVE_SYNC.md): Android/media/<package>/sync, unlike
        // the files folder under Android/data, is open to a sync app with
        // all-files access (Syncthing-Fork), so pointing one at it shares the
        // line in the arguments file override it (an empty value turns sync
        // off); scripted routes turn it off in the game.
        File sync = syncFolder();
        if (given != null) Collections.addAll(arguments, given);
        File external = getExternalFilesDir(null);
        File file = new File(external != null ? external : getFilesDir(), SetupActivity.ARGUMENTS_FILE);
        if (file.isFile()) {
            try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
                for (String line; (line = reader.readLine()) != null; ) {
                    if (line.trim().startsWith("--")) arguments.add(line.trim());
                }
            } catch (IOException error) {
                Log.w(TAG, "launch arguments not read", error);
            }
        }
        return arguments.toArray(new String[0]);
    }

    // enabled_mods from a mod set the setup screen copied before the game had
    // written its settings file; the game reads the list at start.
    private static void applyPendingMods(File base) {
        File pending = new File(base, SetupActivity.PENDING_MODS_FILE);
        File config = new File(base, SetupActivity.CONFIG_FILE);
        if (!pending.isFile() || !config.isFile()) return;
        try (BufferedReader reader = new BufferedReader(new FileReader(pending))) {
            String mods = reader.readLine();
            SetupActivity.applyEnabledMods(config, mods != null ? mods.trim() : "");
            if (!pending.delete()) Log.w(TAG, "pending mods not removed");
        } catch (IOException error) {
            Log.w(TAG, "pending mods not applied", error);
        }
    }

    // The Adreno GPU's model number ("740"), from the kernel driver, or from
    // the SoC where that is not readable; null when not an Adreno.
    private static String adrenoModel() {
        try (BufferedReader reader = new BufferedReader(
                new FileReader("/sys/class/kgsl/kgsl-3d0/gpu_model"))) {
            String line = reader.readLine();
            Matcher match = line != null ? Pattern.compile("Adreno(\\d{3})").matcher(line) : null;
            if (match != null && match.find()) {
                return match.group(1);
            }
        } catch (IOException ignored) {
            // Not readable here: the SoC below.
        }
        if (Build.VERSION.SDK_INT >= 31) {
            switch (Build.SOC_MODEL) {
                case "SM8450": case "SM8475": return "730";
                case "SM8550": case "QCS8550": return "740";
                case "SM8635": return "735";
                case "SM8650": return "750";
                case "SM7475": return "725";
                case "SM7550": return "720";
                case "SM7675": return "732";
                case "SM8735": return "825";
                case "SM8750": return "830";
                default: break;
            }
        }
        return null;
    }

    // Adreno 7xx and 8xx: Mesa Turnip Gen8 V37 (measured on the Adreno 740
    // and 830 against the system driver, and on the 740 against newer Turnip
    // builds). Others keep the system's.
    private static String recommendedDriver(String adreno) {
        return adreno.startsWith("7") || "830".equals(adreno) ? "turnip-gen8-v37" : null;
    }

    // The driver folder "auto" should load: the recommended one when it holds
    // a driver library, else an imported Turnip driver (the one whose name
    // matches the recommended one's, ignoring case and punctuation, first),
    // else null.
    private String usableTurnipDriver(String recommended) {
        if (hasDriverLibrary(new File(driversDir, recommended))) return recommended;
        File[] folders = driversDir.listFiles();
        if (folders == null) return null;
        String wanted = recommended.replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.ROOT);
        List<String> turnip = new ArrayList<>();
        for (File folder : folders) {
            String name = folder.getName();
            if (name.startsWith(".") || !hasDriverLibrary(folder)) continue;
            String key = name.replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.ROOT);
            if (key.equals(wanted)) return name;
            if (key.contains("turnip")) turnip.add(name);
        }
        if (turnip.isEmpty()) return null;
        Collections.sort(turnip);
        return turnip.get(turnip.size() - 1);
    }

    private static boolean hasDriverLibrary(File folder) {
        File[] files = folder.listFiles();
        if (files == null) return false;
        for (File file : files) {
            if (file.isFile() && file.getName().endsWith(".so")) return true;
        }
        return false;
    }

    // Whether the launch uses android_gpu_driver "auto" (the launcher's
    // default): a driver the player picked by name is the game's to report.
    private boolean prefersAutoDriver() {
        String driver = getSharedPreferences(LauncherSettings.PREFS, Context.MODE_PRIVATE)
                .getString("drv_name", "auto");
        return driver == null || driver.isEmpty() || "auto".equals(driver);
    }

    // Called from the game's native thread when the GPU driver asked for
    // could not be loaded and the system's runs instead.
    public void onGpuDriverFallback() {
        toast("The custom GPU driver did not load: running on the phone's own driver,"
                + " which can show a black screen. Check Drivers & DLC, or the log.");
    }

    // Copies each driver folder under the package's assets/drivers into
    // state/drivers, where a file is missing or differs in size.
    private void installBundledDrivers() {
        try {
            String[] names = getAssets().list("drivers");
            if (names == null) return;
            for (String name : names) {
                String[] files = getAssets().list("drivers/" + name);
                if (files == null || files.length == 0) continue;
                File folder = new File(driversDir, name);
                folder.mkdirs();
                for (String file : files) {
                    File target = new File(folder, file);
                    long size;
                    try (InputStream in = getAssets().open("drivers/" + name + "/" + file)) {
                        size = 0;
                        byte[] buffer = new byte[65536];
                        for (int read; (read = in.read(buffer)) > 0; ) size += read;
                    }
                    if (target.length() == size) continue;
                    try (InputStream in = getAssets().open("drivers/" + name + "/" + file);
                         OutputStream out = new FileOutputStream(target)) {
                        copy(in, out);
                    }
                    Log.i(TAG, "bundled GPU driver " + name + ": " + file + " installed");
                }
            }
        } catch (IOException error) {
            Log.w(TAG, "bundled GPU drivers not installed", error);
        }
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[65536];
        for (int read; (read = in.read(buffer)) > 0; ) {
            out.write(buffer, 0, read);
        }
    }

    // SETTINGS > GRAPHICS > IMPORT DRIVER (.ZIP): the system document picker,
    // then the chosen adrenotools package unpacked into state/drivers.
    // Called from the game's native thread.
    public void importGpuDriver() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("*/*");
                intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[] {"application/zip",
                        "application/x-zip-compressed", "application/octet-stream"});
                try {
                    startActivityForResult(intent, REQUEST_GPU_DRIVER_ZIP);
                } catch (Exception error) {
                    Log.e(TAG, "no document picker", error);
                    toast("No file picker available on this device");
                }
            }
        });
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode != REQUEST_GPU_DRIVER_ZIP) {
            super.onActivityResult(requestCode, resultCode, data);
            return;
        }
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        final Uri uri = data.getData();
        new Thread(new Runnable() {
            @Override
            public void run() {
                String result;
                try {
                    result = "GPU driver " + unpackDriver(uri)
                            + " imported: choose it in SETTINGS > GRAPHICS > GPU DRIVER and restart";
                } catch (IOException error) {
                    Log.e(TAG, "GPU driver import failed", error);
                    result = "GPU driver not imported: " + error.getMessage();
                }
                toast(result);
            }
        }, "GpuDriverImport").start();
    }

    // Unpacks an adrenotools driver zip (meta.json and the driver .so, the
    // files at any depth) into state/drivers/<the zip's name>.
    private String unpackDriver(Uri uri) throws IOException {
        String display = "driver";
        try (Cursor cursor = getContentResolver().query(uri,
                new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) {
                display = cursor.getString(0);
            }
        }
        String name = display.replaceAll("(?i)\\.zip$", "")
                .replaceAll("[^A-Za-z0-9._-]+", "-").toLowerCase(Locale.ROOT);
        if (name.isEmpty() || name.startsWith(".")) name = "driver";
        File folder = new File(driversDir, name);
        File staging = new File(driversDir, "." + name + ".importing");
        deleteTree(staging);
        staging.mkdirs();
        boolean library = false;
        try (InputStream in = getContentResolver().openInputStream(uri);
             ZipInputStream zip = new ZipInputStream(in)) {
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
                if (entry.isDirectory()) continue;
                String file = new File(entry.getName()).getName();
                if (file.isEmpty() || file.startsWith(".")) continue;
                library |= file.endsWith(".so");
                try (OutputStream out = new FileOutputStream(new File(staging, file))) {
                    copy(zip, out);
                }
            }
        }
        if (!library) {
            deleteTree(staging);
            throw new IOException("the zip holds no driver library (.so)");
        }
        deleteTree(folder);
        if (!staging.renameTo(folder)) {
            throw new IOException("cannot create " + folder);
        }
        return name;
    }

    private static void deleteTree(File file) {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) deleteTree(child);
        }
        file.delete();
    }

    private void toast(final String text) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(Fm4Activity.this, text, Toast.LENGTH_LONG).show();
            }
        });
    }

    private static native void nativeSetGyroSteer(float axis);

    private static void setDefaultEnvironment(String name, String value) {
        if (Os.getenv(name) == null) {
            setEnvironment(name, value);
        }
    }

    private static void setEnvironment(String name, String value) {
        try {
            Os.setenv(name, value, true);
        } catch (ErrnoException error) {
            Log.e(TAG, "setenv " + name + " failed", error);
        }
    }
}
