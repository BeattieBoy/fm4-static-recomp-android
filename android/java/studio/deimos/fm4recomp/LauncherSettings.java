package studio.deimos.fm4recomp;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.Log;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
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
    private static final String[] MANAGED_PREFIXES = {
        "--fm4_frame_rate=", "--fm4_full_rate_scenes=", "--android_allow_resolution_scale=",
        "--resolution_scale=", "--fm4_level_of_detail=", "--fm4_race_msaa=", "--fm4_showroom_msaa=",
        "--fh1_msaa_single_sample=", "--swap_post_effect=", "--fm4_reflection_updates=",
        "--fm4_road_detail_blur=", "--fm4_depth_of_field=", "--fm4_soft_particles=",
        "--fm4_scenery_shadows=", "--fm4_full_rate_mirror=", "--fm4_full_rate_bloom=",
        "--fm4_crowds_every_race=", "--present_effect=", "--fm4_touch_controls=",
        "--fm4_show_fps=", "--vulkan_present_mode=", "--async_shader_compilation=",
        "--fh1_async_specialized_passes="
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
    private static void addSpinner(final Context c, LinearLayout col, final File base,
            String title, String[] items, final String prefKey, int defIdx) {
        final SharedPreferences prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        label(c, col, title, 14, MUTED, false).setPadding(0, dp(c, 10), 0, dp(c, 4));
        Spinner sp = new Spinner(c);
        sp.setAdapter(new ArrayAdapter<String>(c, android.R.layout.simple_spinner_item, items) {
            @Override public View getView(int p, View cv, ViewGroup pr) {
                TextView tv = (TextView) super.getView(p, cv, pr);
                tv.setTextColor(Color.WHITE); tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15); return tv;
            }
            @Override public View getDropDownView(int p, View cv, ViewGroup pr) {
                TextView tv = (TextView) super.getDropDownView(p, cv, pr);
                tv.setTextColor(Color.WHITE); tv.setBackgroundColor(0xFF1E242D);
                tv.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10)); return tv;
            }
        });
        int cur = prefs.getInt(prefKey, defIdx);
        sp.setSelection(cur >= 0 && cur < items.length ? cur : defIdx, false);
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                prefs.edit().putInt(prefKey, pos).apply(); sync(c, base);
            }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });
        col.addView(sp);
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
    static void attach(Context c, LinearLayout col, File base) {
        label(c, col, "Performance & Display", 18, ACCENT, true).setPadding(0, dp(c, 20), 0, 0);
        addSpinner(c, col, base, "FPS Limit",
                new String[] {"30 FPS (Stable / Battery)", "60 FPS (Smooth)", "120 FPS (Max)"}, "fps_idx", 1);
        addSpinner(c, col, base, "Resolution",
                new String[] {"Native (Full Screen)", "720p (Balanced)", "540p (Weak GPU)",
                        "480p (Ultra Weak GPU)", "2X Super (1440p)"}, "res_idx", 0);
        addSpinner(c, col, base, "Graphics Quality",
                new String[] {"Balanced (Console)", "Low (Weak Device / Max FPS)", "High (Flagship GPU)"},
                "gfx_idx", 0);
        addSpinner(c, col, base, "Touch Controls",
                new String[] {"Auto (Hide with Controller)", "Always On", "Off"}, "touch_idx", 0);
        addCheck(c, col, base, "Show FPS Counter", "show_fps", false);
        addCheck(c, col, base, "VSync (Prevent Tearing)", "vsync", true);
        addCheck(c, col, base, "Async Shaders (Less Stutter)", "async_shaders", true);
        sync(c, base);
    }
    static void sync(Context c, File base) {
        SharedPreferences prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        int fps = prefs.getInt("fps_idx", 1), res = prefs.getInt("res_idx", 0);
        int gfx = prefs.getInt("gfx_idx", 0), touch = prefs.getInt("touch_idx", 0);
        String[] surf = {"native", "720p", "540p", "480p", "native"};
        prefs.edit().putString("surface_res", surf[res >= 0 && res < surf.length ? res : 0]).apply();
        List<String> m = new ArrayList<>();
        m.add("--fm4_frame_rate=" + (fps == 0 ? "30" : (fps == 2 ? "120" : "60")));
        m.add("--fm4_full_rate_scenes=" + (fps == 2 ? "true" : "false"));
        m.add("--android_allow_resolution_scale=" + (res == 4 ? "true" : "false"));
        m.add("--resolution_scale=" + (res == 4 ? "2" : "1"));
        String msaaR = gfx == 2 ? "2x" : "off", msaaS = gfx == 1 ? "off" : (gfx == 2 ? "4x" : "2x");
        String fx = gfx == 1 ? "none" : "fxaa", lowOff = gfx == 1 ? "false" : "true";
        m.addAll(Arrays.asList("--fm4_level_of_detail=" + (gfx == 2 ? "high" : "console"),
                "--fm4_race_msaa=" + msaaR, "--fm4_showroom_msaa=" + msaaS,
                "--fh1_msaa_single_sample=" + (gfx == 1 ? "true" : "false"), "--swap_post_effect=" + fx,
                "--fm4_reflection_updates=" + (gfx == 2 ? "every_race" : "console"),
                "--fm4_road_detail_blur=" + lowOff, "--fm4_depth_of_field=" + lowOff,
                "--fm4_soft_particles=" + lowOff, "--fm4_scenery_shadows=" + lowOff,
                "--fm4_full_rate_mirror=false", "--fm4_full_rate_bloom=false",
                "--fm4_crowds_every_race=false", "--present_effect=" + (gfx == 2 ? "fsr" : "bilinear")));
        m.add("--fm4_touch_controls=" + (touch == 1 ? "on" : (touch == 2 ? "off" : "auto")));
        m.add("--fm4_show_fps=" + (prefs.getBoolean("show_fps", false) ? "true" : "false"));
        m.add("--vulkan_present_mode=" + (prefs.getBoolean("vsync", true) ? "fifo" : "immediate"));
        String av = prefs.getBoolean("async_shaders", true) ? "true" : "false";
        m.add("--async_shader_compilation=" + av); m.add("--fh1_async_specialized_passes=" + av);
        File file = new File(base, SetupActivity.ARGUMENTS_FILE);
        file.getParentFile().mkdirs();
        List<String> lines = new ArrayList<>();
        if (file.isFile()) {
            try (InputStream in = new FileInputStream(file)) {
                byte[] buf = new byte[(int) file.length()]; int off = 0;
                for (int n; off < buf.length && (n = in.read(buf, off, buf.length - off)) > 0; ) off += n;
                for (String ln : new String(buf, 0, off, StandardCharsets.UTF_8).split("\n")) {
                    String t = ln.trim(); if (t.isEmpty()) continue;
                    boolean k = false;
                    for (String p : MANAGED_PREFIXES) { if (t.startsWith(p)) { k = true; break; } }
                    if (!k) lines.add(t);
                }
            } catch (IOException e) { Log.w("FM4Launcher", "read args", e); }
        }
        lines.addAll(m);
        try (OutputStream out = new FileOutputStream(file)) {
            out.write((String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) { Log.w("FM4Launcher", "write args", e); }
    }
}
