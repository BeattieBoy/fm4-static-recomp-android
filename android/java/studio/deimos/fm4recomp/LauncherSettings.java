package studio.deimos.fm4recomp;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.Log;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class LauncherSettings {
    private static final String PREFS = "fm4_launcher";
    private static final int ACCENT = 0xFFE53935;
    private static final int MUTED = 0xFFB0B7C3;
    private static Spinner drvSpinner;
    private static List<String> drvValues = new ArrayList<>();
    private static final String[] MANAGED_PREFIXES = {
        "--fm4_frame_rate=", "--fm4_full_rate_scenes=", "--present_letterbox=",
        "--android_allow_resolution_scale=", "--resolution_scale=", "--fm4_level_of_detail=",
        "--fm4_race_msaa=", "--fm4_showroom_msaa=", "--fh1_msaa_single_sample=",
        "--swap_post_effect=", "--fm4_reflection_updates=", "--fm4_road_detail_blur=",
        "--fm4_depth_of_field=", "--fm4_soft_particles=", "--fm4_scenery_shadows=",
        "--fm4_full_rate_mirror=", "--fm4_full_rate_bloom=", "--fm4_crowds_every_race=",
        "--present_effect=", "--fm4_touch_controls=", "--fm4_touch_scale=", "--fm4_touch_opacity=",
        "--fm4_show_fps=", "--vulkan_present_mode=", "--async_shader_compilation=",
        "--fh1_async_specialized_passes=", "--android_gpu_driver=", "--fm4_steer_sens=", "--fm4_disc2_packages="
    };
    private static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics()));
    }
    private static TextView label(Context c, LinearLayout col, String t, float sp, int color, boolean bold) {
        TextView tv = new TextView(c);
        tv.setText(t); tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(tv); return tv;
    }
    private static ArrayAdapter<String> darkAdapter(final Context c, List<String> items) {
        return new ArrayAdapter<String>(c, android.R.layout.simple_spinner_item, items) {
            @Override public View getView(int p, View cv, ViewGroup pr) {
                TextView tv = (TextView) super.getView(p, cv, pr);
                tv.setTextColor(Color.WHITE); tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15); return tv;
            }
            @Override public View getDropDownView(int p, View cv, ViewGroup pr) {
                TextView tv = (TextView) super.getDropDownView(p, cv, pr);
                tv.setTextColor(Color.WHITE); tv.setBackgroundColor(0xFF1E242D);
                tv.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10)); return tv;
            }
        };
    }
    private static Spinner addSpinner(final Context c, LinearLayout col, final File base,
            String title, String[] items, final String prefKey, int defIdx) {
        final SharedPreferences prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        label(c, col, title, 14, MUTED, false).setPadding(0, dp(c, 10), 0, dp(c, 4));
        Spinner sp = new Spinner(c);
        sp.setAdapter(darkAdapter(c, Arrays.asList(items)));
        int cur = prefs.getInt(prefKey, defIdx);
        sp.setSelection(cur >= 0 && cur < items.length ? cur : defIdx, false);
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                prefs.edit().putInt(prefKey, pos).apply(); sync(c, base);
            }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });
        col.addView(sp);
        return sp;
    }
    private static void addCheck(final Context c, LinearLayout col, final File base,
            String title, final String prefKey, boolean defVal) {
        final SharedPreferences prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        CheckBox cb = new CheckBox(c);
        cb.setTextColor(Color.WHITE); cb.setText(title);
        cb.setChecked(prefs.getBoolean(prefKey, defVal));
        cb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton v, boolean checked) {
                prefs.edit().putBoolean(prefKey, checked).apply(); sync(c, base);
            }
        });
        col.addView(cb);
    }
    private static void addBtn(Context c, LinearLayout col, String title, View.OnClickListener fn) {
        Button b = new Button(c);
        b.setText(title); b.setAllCaps(false); b.setTextColor(Color.WHITE); b.setBackgroundColor(0xFF28303D);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, 8);
        b.setOnClickListener(fn);
        col.addView(b, lp);
    }
    static void refreshDrivers(Context c, File base) {
        if (drvSpinner == null) return;
        SharedPreferences prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        List<String> labels = new ArrayList<>();
        drvValues = new ArrayList<>();
        labels.add("Auto (Turnip 7xx/830, Stock 825)"); drvValues.add("auto");
        labels.add("System Driver (Qualcomm / Mali)"); drvValues.add("system");
        for (String d : LauncherTools.installedDrivers(base)) {
            labels.add(d); drvValues.add(d);
        }
        drvSpinner.setAdapter(darkAdapter(c, labels));
        String cur = prefs.getString("drv_name", "auto");
        int idx = drvValues.indexOf(cur);
        drvSpinner.setSelection(idx >= 0 ? idx : 0, false);
    }
    static void attach(final Activity act, LinearLayout col, final File base) {
        final SharedPreferences prefs = act.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        label(act, col, "Performance & Display", 18, ACCENT, true).setPadding(0, dp(act, 20), 0, 0);
        label(act, col, LauncherTools.gpuSummary(), 13, 0xFF81C784, false).setPadding(0, dp(act, 4), 0, dp(act, 4));
        addSpinner(act, col, base, "FPS Limit",
                new String[] {"30 FPS (Stable / Battery)", "60 FPS (Smooth)", "120 FPS (Max)"}, "fps_idx", 1);
        addSpinner(act, col, base, "Aspect Ratio",
                new String[] {"Fill Screen (No Black Bars)", "16:9 (Original)"}, "aspect_idx", 0);
        addSpinner(act, col, base, "Resolution",
                new String[] {"Native (Full Screen)", "720p (Balanced)",
                        "540p Mode (Weak GPU Boost)", "480p Mode (Ultra Weak GPU)",
                        "1440p (2X Super - Flagship)"}, "res_idx_v4", 0);
        addSpinner(act, col, base, "Graphics Quality",
                new String[] {"Balanced (Console)", "Low (Weak Device / Max FPS)",
                        "High (Flagship - 2x MSAA)"}, "gfx_idx", 0);
        label(act, col, "GPU Driver", 14, MUTED, false).setPadding(0, dp(act, 10), 0, dp(act, 4));
        drvSpinner = new Spinner(act); col.addView(drvSpinner); refreshDrivers(act, base);
        drvSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                if (pos >= 0 && pos < drvValues.size()) {
                    prefs.edit().putString("drv_name", drvValues.get(pos)).apply(); sync(act, base);
                }
            }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });
        addSpinner(act, col, base, "Touch Controls",
                new String[] {"Auto (Hide with Controller)", "Always On", "Off"}, "touch_idx", 0);
        addSpinner(act, col, base, "Touch Button Size",
                new String[] {"Compact (0.8x)", "Normal (1.0x)", "Large (1.2x)"}, "tsize_idx", 1);
        addSpinner(act, col, base, "Touch Opacity",
                new String[] {"Low (50%)", "Medium (100%)", "High (140%)"}, "topac_idx", 1);
        addSpinner(act, col, base, "Touch Steering Sensitivity",
                new String[] {"Smooth (0.75x)", "Normal (1.0x)", "Responsive (1.35x)", "Sharp (1.7x)"}, "steer_idx", 1);
        addCheck(act, col, base, "Show FPS Counter", "show_fps", false);
        addCheck(act, col, base, "VSync (Prevent Tearing)", "vsync", true);
        addCheck(act, col, base, "Async Shaders (Experimental, may hide UI text)", "async_shaders_v3", false);
        label(act, col, "Tools, Drivers & Saves", 18, ACCENT, true).setPadding(0, dp(act, 20), 0, 0);
        String d2Lbl = LauncherTools.disc2DirIfPresent(base) != null ? "Import Disc 2 Content (Ready - Reimport)..." : "Import Disc 2 Content (Folder)...";
        addBtn(act, col, d2Lbl, new View.OnClickListener() {
            @Override public void onClick(View v) {
                act.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), LauncherTools.REQ_DISC2_FOLDER);
            }
        });
        addBtn(act, col, "Clear Shader Cache", new View.OnClickListener() {
            @Override public void onClick(View v) {
                int n = LauncherTools.clearShaderCache(base);
                android.widget.Toast.makeText(act, "Cleared shader cache (" + n + " files)", android.widget.Toast.LENGTH_LONG).show();
            }
        });
        addBtn(act, col, "Import GPU Driver (.zip)...", new View.OnClickListener() {
            @Override public void onClick(View v) {
                act.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), LauncherTools.REQ_DRIVER_ZIP);
            }
        });
        addBtn(act, col, "Save Crash Log to Downloads", new View.OnClickListener() {
            @Override public void onClick(View v) { LauncherTools.exportLog(act, base); }
        });
        addBtn(act, col, "Backup Saves (.zip)...", new View.OnClickListener() {
            @Override public void onClick(View v) {
                act.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip")
                        .putExtra(Intent.EXTRA_TITLE, "fm4_saves_backup.zip"), LauncherTools.REQ_BACKUP_SAVES);
            }
        });
        addBtn(act, col, "Restore Saves (.zip)...", new View.OnClickListener() {
            @Override public void onClick(View v) {
                act.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), LauncherTools.REQ_RESTORE_SAVES);
            }
        });
        sync(act, base);
    }

    static void sync(Context c, File base) {
        SharedPreferences prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        int fpsIdx = prefs.getInt("fps_idx", 1);
        int aspectIdx = prefs.getInt("aspect_idx", 0);
        int resIdx = prefs.getInt("res_idx_v4", 0);
        int gfxIdx = prefs.getInt("gfx_idx", 0);
        String drv = prefs.getString("drv_name", "auto");
        int touchIdx = prefs.getInt("touch_idx", 0);
        int tsizeIdx = prefs.getInt("tsize_idx", 1);
        int topacIdx = prefs.getInt("topac_idx", 1);
        int steerIdx = prefs.getInt("steer_idx", 1);
        boolean showFps = prefs.getBoolean("show_fps", false);
        boolean vsync = prefs.getBoolean("vsync", true);
        boolean asyncSh = prefs.getBoolean("async_shaders_v3", false);

        boolean ultraLow = (resIdx == 3);
        boolean lowMode = (resIdx == 2 || ultraLow || gfxIdx == 1);
        boolean highMode = (!lowMode && gfxIdx == 2);

        List<String> out = new ArrayList<>();
        File cfgDir = new File(base, "state/config");
        cfgDir.mkdirs();
        File argsFile = new File(cfgDir, "android-arguments.txt");
        if (argsFile.isFile()) {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(
                    new FileInputStream(argsFile), StandardCharsets.UTF_8))) {
                for (String ln; (ln = br.readLine()) != null; ) {
                    String t = ln.trim();
                    if (t.isEmpty()) continue;
                    boolean managed = false;
                    for (String px : MANAGED_PREFIXES) {
                        if (t.startsWith(px)) { managed = true; break; }
                    }
                    if (!managed) out.add(ln);
                }
            } catch (IOException ignored) {}
        }

        out.add("--fm4_frame_rate=" + (fpsIdx == 0 ? "30" : (fpsIdx == 2 ? "120" : "60")));
        out.add("--fm4_full_rate_scenes=" + (fpsIdx != 0));
        out.add("--present_letterbox=" + (aspectIdx == 1));
        out.add("--android_allow_resolution_scale=" + (resIdx == 4));
        out.add("--resolution_scale=" + (resIdx == 4 ? "2" : "1"));
        out.add("--fm4_level_of_detail=" + (highMode ? "high" : "console"));
        out.add("--fm4_race_msaa=" + (lowMode ? "off" : "2x"));
        out.add("--fm4_showroom_msaa=" + (lowMode ? "off" : (highMode ? "4x" : "2x")));
        out.add("--fh1_msaa_single_sample=" + ultraLow);
        out.add("--swap_post_effect=none");
        out.add("--fm4_reflection_updates=" + (highMode ? "every_race" : "console"));
        out.add("--fm4_road_detail_blur=" + (!lowMode));
        out.add("--fm4_depth_of_field=" + (!lowMode));
        out.add("--fm4_soft_particles=" + (!lowMode));
        out.add("--fm4_scenery_shadows=" + (!lowMode));
        out.add("--fm4_full_rate_mirror=" + highMode);
        out.add("--fm4_full_rate_bloom=" + highMode);
        out.add("--fm4_crowds_every_race=" + highMode);
        out.add("--present_effect=bilinear");
        out.add("--fm4_touch_controls=" + (touchIdx == 1 ? "on" : (touchIdx == 2 ? "off" : "auto")));
        out.add("--fm4_touch_scale=" + (tsizeIdx == 0 ? "0.8" : (tsizeIdx == 2 ? "1.2" : "1.0")));
        out.add("--fm4_touch_opacity=" + (topacIdx == 0 ? "0.5" : (topacIdx == 2 ? "1.4" : "1.0")));
        out.add("--fm4_show_fps=" + showFps);
        out.add("--vulkan_present_mode=" + (vsync ? "fifo" : "immediate"));
        out.add("--async_shader_compilation=" + asyncSh);
        out.add("--fh1_async_specialized_passes=" + asyncSh);
        out.add("--android_gpu_driver=" + (drv != null && !drv.isEmpty() ? drv : "auto"));
        out.add("--fm4_steer_sens=" + (steerIdx == 0 ? "0.75" : (steerIdx == 2 ? "1.35" : (steerIdx == 3 ? "1.7" : "1.0"))));
        File d2 = LauncherTools.disc2DirIfPresent(base);
        if (d2 != null) out.add("--fm4_disc2_packages=" + d2.getAbsolutePath());

        try (BufferedWriter bw = new BufferedWriter(new OutputStreamWriter(
                new FileOutputStream(argsFile), StandardCharsets.UTF_8))) {
            for (String ln : out) { bw.write(ln); bw.newLine(); }
        } catch (IOException e) {
            Log.w("FM4Launcher", "sync args failed", e);
        }
    }
}
