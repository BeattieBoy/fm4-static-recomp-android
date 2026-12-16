package studio.deimos.fm4recomp;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Point;
import android.graphics.Typeface;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class LauncherSettings {
    static final String PREFS = "fm4_launcher";
    static final int BG_BASE = 0xFF141619;
    static final int CARD_BG = 0xFF1E2126;
    static final int BTN_IDLE = 0xFF272B33;
    static final int BURGUNDY = 0xFF8B1525;
    static final int GARNET = 0xFFB01E31;
    static final int TEXT_MAIN = 0xFFF3F5F8;
    static final int TEXT_MUTED = 0xFFA2ABB8;

    private static Spinner drvSpinner;
    private static List<String> drvValues = new ArrayList<>();
    private static Runnable changeListener;
    private static LinearLayout hostContainer;
    private static Activity hostActivity;
    private static File hostBase;
    private static CheckBox hostMaliCheck;
    private static int activeTab = 0;

    private static final String[] MANAGED_PREFIXES = {
        "--fm4_frame_rate=", "--fm4_full_rate_scenes=", "--present_letterbox=",
        "--android_allow_resolution_scale=", "--resolution_scale=", "--fm4_level_of_detail=",
        "--fm4_race_msaa=", "--fm4_showroom_msaa=", "--fh1_msaa_single_sample=",
        "--swap_post_effect=", "--fm4_reflection_updates=", "--fm4_road_detail_blur=",
        "--fm4_depth_of_field=", "--fm4_soft_particles=", "--fm4_scenery_shadows=",
        "--fm4_full_rate_mirror=", "--fm4_full_rate_bloom=", "--fm4_crowds_every_race=",
        "--present_effect=", "--fm4_touch_controls=", "--fm4_touch_scale=", "--fm4_touch_opacity=",
        "--fm4_show_fps=", "--vulkan_present_mode=", "--async_shader_compilation=",
        "--fh1_async_specialized_passes=", "--android_gpu_driver=", "--fm4_steer_sens=",
        "--fm4_disc2_packages=", "--fm4_gyro_steer=", "--fm4_gyro_sens=",
        "--fm4_touch_layout=", "--fm4_dlc_packages=",
        "--present_allow_overscan_cutoff=", "--present_safe_area_x=", "--present_safe_area_y="
    };

    // Fill Screen's stretch/crop balance. The game's picture is 16:9; Fill
    // Screen always covers a wider (or taller) screen, and this slider, in
    // FILL_STEPS steps, sets how: step 0 stretches the whole picture, the last
    // step crops it (top and bottom on a phone) with no stretch, and the steps
    // between crop part of it and stretch the rest. It drives the presenter's
    // overscan cut-off: the safe area is the least share of the picture kept
    // on screen, and the presenter never crops more than the screen needs.
    // 16:9 Original never crops.
    static final String FILL_PREF = "fill_crop_step";
    static final int FILL_STEPS = 10;
    static final int FILL_DEFAULT = 0;

    // How much wider (or taller) than 16:9 the screen is, >= 1. The game runs
    // landscape.
    static double screenRatio(Context c) {
        WindowManager wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) return 1.0;
        Point p = new Point();
        wm.getDefaultDisplay().getRealSize(p);
        int w = Math.max(p.x, p.y), h = Math.min(p.x, p.y);
        if (w <= 0 || h <= 0) return 1.0;
        double r = (w * 9.0) / (h * 16.0);
        return r >= 1.0 ? r : 1.0 / r;
    }

    static int fillStep(SharedPreferences prefs) {
        return Math.max(0, Math.min(FILL_STEPS, prefs.getInt(FILL_PREF, FILL_DEFAULT)));
    }

    // The presenter's safe area in percent for a step; 100 means no cropping.
    static int safeAreaPercent(Context c, int step) {
        double kept = 100.0 * (1.0 - step / (double) FILL_STEPS * (1.0 - 1.0 / screenRatio(c)));
        // Floor at the last step so no sliver of stretch is left; the
        // presenter crops no more than the screen needs anyway.
        int pct = step >= FILL_STEPS ? (int) Math.floor(kept) : (int) Math.round(kept);
        return Math.max(1, Math.min(100, pct));
    }

    // {stretch %, crop %} the presenter gives at a step: it keeps the safe
    // area's share of the picture (or all it needs) and stretches that share
    // to the screen.
    static int[] fillAmounts(Context c, int step) {
        double r = screenRatio(c);
        double kept = Math.max(safeAreaPercent(c, step) / 100.0, 1.0 / r);
        return new int[] {
            Math.max(0, (int) Math.round((r * kept - 1.0) * 100.0)),
            Math.max(0, (int) Math.round((1.0 - kept) * 100.0))
        };
    }

    private static String fillHint(Context c, int step) {
        int[] a = fillAmounts(c, step);
        if (a[0] == 0 && a[1] == 0) return "This screen is 16:9: nothing is stretched or cropped.";
        return "Stretched " + a[0] + "%  |  Cropped " + a[1] + "%";
    }

    // The slider in its own box, shown only while Aspect Ratio is Fill Screen.
    private static LinearLayout addFillSlider(final Context c, LinearLayout col, final File base) {
        final SharedPreferences prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        col.addView(box, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        int cur = fillStep(prefs);
        final TextView title = label(c, box, "Fill: Stretch <-> Crop (" + cur + "/" + FILL_STEPS + ")",
                12, TEXT_MUTED, false);
        title.setPadding(0, dp(c, 8), 0, dp(c, 2));
        SeekBar bar = new SeekBar(c);
        bar.setMax(FILL_STEPS);
        bar.setProgress(cur);
        bar.setProgressTintList(ColorStateList.valueOf(GARNET));
        bar.setThumbTintList(ColorStateList.valueOf(0xFFE35D6E));
        box.addView(bar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        final TextView hint = label(c, box, fillHint(c, cur), 11.5f, TEXT_MAIN, false);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean user) {
                title.setText("Fill: Stretch <-> Crop (" + v + "/" + FILL_STEPS + ")");
                hint.setText(fillHint(c, v));
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {
                prefs.edit().putInt(FILL_PREF, s.getProgress()).apply();
                sync(c, base);
            }
        });
        box.setVisibility(prefs.getInt("aspect_idx", 0) == 0 ? View.VISIBLE : View.GONE);
        return box;
    }

    private static int dp(Context c, float v) {
        return LauncherTools.dp(c, v);
    }

    private static TextView label(Context c, LinearLayout col, String t, float sp, int color, boolean bold) {
        TextView tv = new TextView(c);
        tv.setText(t);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(tv);
        return tv;
    }

    private static LinearLayout makeCard(Context c, LinearLayout parent, String title) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(LauncherTools.cardBg(CARD_BG, 14, c));
        card.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(c, 10);
        parent.addView(card, lp);
        if (title != null && !title.isEmpty()) {
            TextView hdr = label(c, card, title.toUpperCase(Locale.ROOT), 12, 0xFFE35D6E, true);
            hdr.setPadding(0, 0, 0, dp(c, 6));
        }
        return card;
    }

    private static LinearLayout makeRow(Context c, LinearLayout parent) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setWeightSum(2.0f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, 4);
        parent.addView(row, lp);
        return row;
    }

    private static LinearLayout makeCell(Context c, LinearLayout row, boolean left) {
        LinearLayout cell = new LinearLayout(c);
        cell.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        if (left) lp.rightMargin = dp(c, 6);
        else lp.leftMargin = dp(c, 6);
        row.addView(cell, lp);
        return cell;
    }

    private static ArrayAdapter<String> darkAdapter(final Context c, List<String> items) {
        return new ArrayAdapter<String>(c, android.R.layout.simple_spinner_item, items) {
            @Override public View getView(int p, View cv, ViewGroup pr) {
                TextView tv = (TextView) super.getView(p, cv, pr);
                tv.setTextColor(TEXT_MAIN);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                tv.setPadding(dp(c, 6), dp(c, 6), dp(c, 6), dp(c, 6));
                return tv;
            }
            @Override public View getDropDownView(int p, View cv, ViewGroup pr) {
                TextView tv = (TextView) super.getDropDownView(p, cv, pr);
                tv.setTextColor(TEXT_MAIN);
                tv.setBackgroundColor(CARD_BG);
                tv.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
                return tv;
            }
        };
    }

    private static Spinner addSpinner(final Context c, LinearLayout col, final File base,
            String title, String[] items, final String prefKey, int defIdx) {
        final SharedPreferences prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        TextView tv = label(c, col, title, 12, TEXT_MUTED, false);
        tv.setPadding(0, dp(c, 4), 0, dp(c, 3));
        Spinner sp = new Spinner(c);
        sp.setBackground(LauncherTools.cardBg(BTN_IDLE, 8, c));
        sp.setAdapter(darkAdapter(c, Arrays.asList(items)));
        int cur = prefs.getInt(prefKey, defIdx);
        sp.setSelection(cur >= 0 && cur < items.length ? cur : defIdx, false);
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                prefs.edit().putInt(prefKey, pos).apply();
                sync(c, base);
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
        cb.setTextColor(TEXT_MAIN);
        cb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        cb.setText(title);
        cb.setChecked(prefs.getBoolean(prefKey, defVal));
        cb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton v, boolean checked) {
                prefs.edit().putBoolean(prefKey, checked).apply();
                sync(c, base);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, 2);
        col.addView(cb, lp);
    }

    private static Button addBtn(Context c, LinearLayout col, String title, boolean accent, View.OnClickListener fn) {
        Button b = new Button(c);
        b.setText(title);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackground(LauncherTools.roundedBg(accent ? BURGUNDY : BTN_IDLE, GARNET, 10, c));
        b.setPadding(dp(c, 12), dp(c, 8), dp(c, 12), dp(c, 8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, 7);
        b.setOnClickListener(fn);
        col.addView(b, lp);
        return b;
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

    static String[] summaryPairs(Context c, File base) {
        SharedPreferences prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        int fpsIdx = prefs.getInt("fps_idx", 1);
        int aspectIdx = prefs.getInt("aspect_idx", 0);
        int resIdx = prefs.getInt("res_idx_v4", 0);
        int gfxIdx = prefs.getInt("gfx_idx", 0);
        String drv = prefs.getString("drv_name", "auto");
        int layoutIdx = prefs.getInt("tlayout_idx", 0);
        boolean gyro = prefs.getBoolean("gyro_steer", false);
        boolean vsync = prefs.getBoolean("vsync", true);
        int d2 = LauncherTools.countDisc2Packages(c, base);
        int dlc = LauncherTools.countDlcPackages(c, base);

        String[] resNames = {"Native", "720p", "540p", "480p", "1440p 2x"};
        String res = (resIdx >= 0 && resIdx < resNames.length) ? resNames[resIdx] : "Native";
        String fps = (fpsIdx == 0 ? "30 FPS" : (fpsIdx == 2 ? "120 FPS" : "60 FPS")) + (vsync ? " ? VSync" : "");
        String gfx = (resIdx == 2 || resIdx == 3 || gfxIdx == 1) ? "Low (Perf)" : (gfxIdx == 2 ? "High (2x MSAA)" : "Balanced");
        String aspect = "16:9 Original";
        if (aspectIdx != 1) {
            int[] fill = fillAmounts(c, fillStep(prefs));
            aspect = "Fill Screen" + (fill[0] == 0 && fill[1] == 0 ? ""
                    : " (" + fill[0] + "% stretch, " + fill[1] + "% crop)");
        }
        String ctrl = (layoutIdx == 1 ? "Manual (M???)" : "Standard") + (gyro ? " + Gyro" : "");
        String drvShort = "auto".equals(drv) ? "Auto" : ("system".equals(drv) ? "System" : drv);
        String packs = "D2: " + d2 + "/4 ? DLC: " + dlc;
        return new String[] {
            "Resolution", res,
            "Frame Rate", fps,
            "Quality", gfx,
            "Aspect", aspect,
            "Controls", ctrl,
            "Driver", drvShort,
            "Packs", packs
        };
    }

    static void attach(final Activity act, LinearLayout root, final File base,
            final CheckBox maliCheck, Runnable onChanged) {
        hostActivity = act;
        hostContainer = root;
        hostBase = base;
        hostMaliCheck = maliCheck;
        changeListener = onChanged;
        rebuild();
        sync(act, base);
    }

    static void rebuild() {
        if (hostActivity == null || hostContainer == null) return;
        final Activity act = hostActivity;
        final File base = hostBase;
        final SharedPreferences prefs = act.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        hostContainer.removeAllViews();

        // Tab strip
        final LinearLayout tabBar = new LinearLayout(act);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setWeightSum(4.0f);
        LinearLayout.LayoutParams tbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tbLp.bottomMargin = dp(act, 10);
        hostContainer.addView(tabBar, tbLp);

        final ScrollView scroll = new ScrollView(act);
        scroll.setVerticalScrollBarEnabled(false);
        hostContainer.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1.0f));

        final LinearLayout body = new LinearLayout(act);
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body);

        final LinearLayout[] pages = new LinearLayout[4];
        final Button[] tabBtns = new Button[4];
        String[] tabNames = {"Graphics", "Controls", "Drivers & DLC", "Tools"};

        for (int i = 0; i < 4; i++) {
            pages[i] = new LinearLayout(act);
            pages[i].setOrientation(LinearLayout.VERTICAL);
            pages[i].setVisibility(i == activeTab ? View.VISIBLE : View.GONE);
            body.addView(pages[i]);

            final int tabIdx = i;
            Button tb = new Button(act);
            tb.setText(tabNames[i]);
            tb.setAllCaps(false);
            tb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            tb.setTypeface(Typeface.DEFAULT_BOLD);
            tb.setPadding(dp(act, 6), dp(act, 8), dp(act, 6), dp(act, 8));
            tb.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
            if (i < 3) bLp.rightMargin = dp(act, 6);
            tb.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    activeTab = tabIdx;
                    for (int k = 0; k < 4; k++) {
                        pages[k].setVisibility(k == activeTab ? View.VISIBLE : View.GONE);
                        tabBtns[k].setBackground(LauncherTools.roundedBg(
                                k == activeTab ? BURGUNDY : CARD_BG, GARNET, 10, act));
                        tabBtns[k].setTextColor(k == activeTab ? Color.WHITE : TEXT_MUTED);
                    }
                    scroll.scrollTo(0, 0);
                }
            });
            tb.setBackground(LauncherTools.roundedBg(i == activeTab ? BURGUNDY : CARD_BG, GARNET, 10, act));
            tb.setTextColor(i == activeTab ? Color.WHITE : TEXT_MUTED);
            tabBtns[i] = tb;
            tabBar.addView(tb, bLp);
        }

        // --- TAB 0: Graphics ---
        LinearLayout gCard1 = makeCard(act, pages[0], "Display & Quality");
        LinearLayout gRow1 = makeRow(act, gCard1);
        addSpinner(act, makeCell(act, gRow1, true), base, "FPS Limit",
                new String[] {"30 FPS (Battery)", "60 FPS (Smooth)", "120 FPS (Max)"}, "fps_idx", 1);
        Spinner aspectSpinner = addSpinner(act, makeCell(act, gRow1, false), base, "Aspect Ratio",
                new String[] {"Fill Screen", "16:9 Original"}, "aspect_idx", 0);
        final LinearLayout fillBox = addFillSlider(act, gCard1, base);
        aspectSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                prefs.edit().putInt("aspect_idx", pos).apply();
                fillBox.setVisibility(pos == 0 ? View.VISIBLE : View.GONE);
                sync(act, base);
            }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });

        LinearLayout gRow2 = makeRow(act, gCard1);
        addSpinner(act, makeCell(act, gRow2, true), base, "Resolution",
                new String[] {"Native (Full)", "720p (Balanced)", "540p (Perf)", "480p (Fast)", "1440p (2x)"},
                "res_idx_v4", 0);
        addSpinner(act, makeCell(act, gRow2, false), base, "Graphics Preset",
                new String[] {"Balanced", "Low (Max FPS)", "High (2x MSAA)"}, "gfx_idx", 0);

        LinearLayout gCard2 = makeCard(act, pages[0], "Rendering Options");
        addCheck(act, gCard2, base, "VSync (Prevent screen tearing)", "vsync", true);
        addCheck(act, gCard2, base, "Show FPS Counter on screen", "show_fps", false);
        addCheck(act, gCard2, base, "Async Shaders (Experimental, may hide menu text)", "async_shaders_v3", false);

        // --- TAB 1: Controls & Gyro ---
        LinearLayout cCard1 = makeCard(act, pages[1], "On-Screen Controls & Shifting");
        LinearLayout cRow1 = makeRow(act, cCard1);
        addSpinner(act, makeCell(act, cRow1, true), base, "Touch Controls",
                new String[] {"Auto (Hide w/ Pad)", "Always On", "Off"}, "touch_idx", 0);
        addSpinner(act, makeCell(act, cRow1, false), base, "Shifting Layout",
                new String[] {"Standard (Auto)", "Manual (????)"}, "tlayout_idx", 0);

        LinearLayout cRow2 = makeRow(act, cCard1);
        addSpinner(act, makeCell(act, cRow2, true), base, "Button Size",
                new String[] {"Compact (0.8x)", "Normal (1.0x)", "Large (1.2x)"}, "tsize_idx", 1);
        addSpinner(act, makeCell(act, cRow2, false), base, "Opacity",
                new String[] {"Low (50%)", "Medium (100%)", "High (140%)"}, "topac_idx", 1);

        addSpinner(act, cCard1, base, "Touch Stick Sensitivity",
                new String[] {"Smooth (0.75x)", "Normal (1.0x)", "Responsive (1.35x)", "Sharp (1.7x)"}, "steer_idx", 1);

        LinearLayout cCard2 = makeCard(act, pages[1], "Gyroscope Tilt Steering");
        addCheck(act, cCard2, base, "Enable Gyroscope Steering (Tilt phone to steer)", "gyro_steer", false);
        addSpinner(act, cCard2, base, "Gyro Sensitivity",
                new String[] {"Low (0.7x)", "Normal (1.0x)", "Responsive (1.4x)", "Sharp (1.8x)"}, "gyro_sens_idx", 1);

        // --- TAB 2: Drivers & Packs ---
        LinearLayout dCard1 = makeCard(act, pages[2], "Vulkan GPU Driver");
        label(act, dCard1, LauncherTools.gpuSummary(), 12.5f, 0xFF81C784, false).setPadding(0, 0, 0, dp(act, 6));
        drvSpinner = new Spinner(act);
        drvSpinner.setBackground(LauncherTools.cardBg(BTN_IDLE, 8, act));
        dCard1.addView(drvSpinner);
        refreshDrivers(act, base);
        drvSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                if (pos >= 0 && pos < drvValues.size()) {
                    prefs.edit().putString("drv_name", drvValues.get(pos)).apply();
                    sync(act, base);
                }
            }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });
        addBtn(act, dCard1, "Import Custom GPU Driver (.zip)...", true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                act.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), LauncherTools.REQ_DRIVER_ZIP);
            }
        });

        LinearLayout dCard2 = makeCard(act, pages[2], "Disc 2 & DLC / Car & Track Packs");
        int d2Cnt = LauncherTools.countDisc2Packages(act, base);
        int dlcCnt = LauncherTools.countDlcPackages(act, base);
        addBtn(act, dCard2, d2Cnt > 0 ? ("Disc 2 Packages (" + d2Cnt + "/4) ? Reimport...") : "Import Disc 2 Folder...", false,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        act.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), LauncherTools.REQ_DISC2_FOLDER);
                    }
                });
        addBtn(act, dCard2, dlcCnt > 0 ? ("DLC & Packs (" + dlcCnt + " files) ? Add More...") : "Import DLC / Car & Track Packs...", true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        act.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), LauncherTools.REQ_DLC_FOLDER);
                    }
                });

        // --- TAB 3: Tools & System ---
        if (act instanceof SetupActivity) storageCard((SetupActivity) act, pages[3], base);
        LinearLayout tCard1 = makeCard(act, pages[3], "Integrity & Maintenance");
        addBtn(act, tCard1, "Verify Game Files (Integrity Check)", true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                Toast.makeText(act, "Checking game files...", Toast.LENGTH_SHORT).show();
                new Thread(new Runnable() {
                    @Override public void run() {
                        final String report = LauncherTools.verifyGameFiles(act, base);
                        act.runOnUiThread(new Runnable() {
                            @Override public void run() {
                                new AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                                        .setTitle("Integrity Check")
                                        .setMessage(report)
                                        .setPositiveButton("OK", null)
                                        .show();
                            }
                        });
                    }
                }).start();
            }
        });
        addBtn(act, tCard1, "Reset All Launcher Settings", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                new AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Reset Settings")
                        .setMessage("Restore graphics, controls, gyro and driver settings to defaults? Game files and saves will NOT be touched.")
                        .setPositiveButton("Reset", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) {
                                LauncherTools.resetSettings(act, base);
                                rebuild();
                                Toast.makeText(act, "Settings reset to defaults", Toast.LENGTH_SHORT).show();
                            }
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
            }
        });
        addBtn(act, tCard1, "Clear Shader Cache", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                int n = LauncherTools.clearShaderCache(base);
                Toast.makeText(act, "Cleared shader cache (" + n + " files)", Toast.LENGTH_LONG).show();
            }
        });

        LinearLayout tCard2 = makeCard(act, pages[3], "Logs & Save Backups");
        addBtn(act, tCard2, "Save Crash Log to Downloads", false, new View.OnClickListener() {
            @Override public void onClick(View v) { LauncherTools.exportLog(act, base); }
        });
        LinearLayout saveRow = makeRow(act, tCard2);
        addBtn(act, makeCell(act, saveRow, true), "Backup Saves (.zip)", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                act.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip")
                        .putExtra(Intent.EXTRA_TITLE, "fm4_saves_backup.zip"), LauncherTools.REQ_BACKUP_SAVES);
            }
        });
        addBtn(act, makeCell(act, saveRow, false), "Restore Saves (.zip)", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                act.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), LauncherTools.REQ_RESTORE_SAVES);
            }
        });

        if (hostMaliCheck != null) {
            LinearLayout tCard3 = makeCard(act, pages[3], "Experimental GPU Fallback");
            label(act, tCard3, "For Mali / Tensor / Exynos / Dimensity GPUs that close at startup. Keep off on Snapdragon.",
                    12, TEXT_MUTED, false).setPadding(0, 0, 0, dp(act, 6));
            if (hostMaliCheck.getParent() instanceof ViewGroup) {
                ((ViewGroup) hostMaliCheck.getParent()).removeView(hostMaliCheck);
            }
            tCard3.addView(hostMaliCheck);
        }
    }

    // Where the game files are: in the app, or read in place from an SD card
    // or shared storage (ExternalStorage). Folders are linked by choosing them
    // with "Game Folder..." or the Disc 2 / DLC import buttons.
    private static void storageCard(final SetupActivity act, LinearLayout page, final File base) {
        LinearLayout card = makeCard(act, page, "Game Files Location (SD Card)");
        boolean access = ExternalStorage.hasAccess();
        final File game = ExternalStorage.linked(act, ExternalStorage.GAME);
        final File disc2 = ExternalStorage.linked(act, ExternalStorage.DISC2);
        final File dlc = ExternalStorage.linked(act, ExternalStorage.DLC);
        label(act, card, "All files access: " + (access ? "granted" : "not granted (needed to play from an SD card)"),
                12, access ? TEXT_MUTED : 0xFFFFB74D, false);
        label(act, card, "Disc 1: " + (game != null ? game.getAbsolutePath() : "app storage"), 12, TEXT_MAIN, false);
        label(act, card, "Disc 2: " + (disc2 != null ? disc2.getAbsolutePath() : "app storage"), 12, TEXT_MAIN, false);
        label(act, card, "DLC: " + (dlc != null ? dlc.getAbsolutePath() : "app storage"), 12, TEXT_MAIN, false);
        label(act, card, "To play from an SD card, choose the folder with Game Folder... (Disc 1) or the Disc 2 / DLC "
                + "buttons, then pick \"Use in place\". Nothing is copied.", 11.5f, TEXT_MUTED, false);
        if (!access) {
            addBtn(act, card, "Grant All Files Access...", true, new View.OnClickListener() {
                @Override public void onClick(View v) { ExternalStorage.requestAccess(act); }
            });
        }
        addBtn(act, card, "Type a Disc 1 Folder Path...", false, new View.OnClickListener() {
            @Override public void onClick(View v) { act.enterGamePath(); }
        });
        if (game != null) {
            addBtn(act, card, "Stop Using External Disc 1 Folder", false, new View.OnClickListener() {
                @Override public void onClick(View v) { act.unlinkFolder(ExternalStorage.GAME, "Disc 1"); }
            });
            if (new File(base, "game/base").isDirectory()) {
                addBtn(act, card, "Delete Old Disc 1 Copy in App Storage", false, new View.OnClickListener() {
                    @Override public void onClick(View v) { act.deleteInternalCopy("game/base", "Disc 1"); }
                });
            }
        }
        if (disc2 != null) {
            addBtn(act, card, "Stop Using External Disc 2 Folder", false, new View.OnClickListener() {
                @Override public void onClick(View v) { act.unlinkFolder(ExternalStorage.DISC2, "Disc 2"); }
            });
        }
        if (dlc != null) {
            addBtn(act, card, "Stop Using External DLC Folder", false, new View.OnClickListener() {
                @Override public void onClick(View v) { act.unlinkFolder(ExternalStorage.DLC, "DLC"); }
            });
        }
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
        int tlayoutIdx = prefs.getInt("tlayout_idx", 0);
        boolean gyro = prefs.getBoolean("gyro_steer", false);
        int gyroSensIdx = prefs.getInt("gyro_sens_idx", 1);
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
        int safeArea = aspectIdx == 1 ? 100 : safeAreaPercent(c, fillStep(prefs));
        out.add("--present_allow_overscan_cutoff=" + (safeArea < 100));
        out.add("--present_safe_area_x=" + safeArea);
        out.add("--present_safe_area_y=" + safeArea);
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
        out.add("--fm4_touch_layout=" + (tlayoutIdx == 1 ? "manual" : "standard"));
        out.add("--fm4_gyro_steer=" + gyro);
        out.add("--fm4_gyro_sens=" + (gyroSensIdx == 0 ? "0.7" : (gyroSensIdx == 2 ? "1.4" : (gyroSensIdx == 3 ? "1.8" : "1.0"))));
        out.add("--fm4_show_fps=" + showFps);
        out.add("--vulkan_present_mode=" + (vsync ? "fifo" : "immediate"));
        out.add("--async_shader_compilation=" + asyncSh);
        out.add("--fh1_async_specialized_passes=" + asyncSh);
        out.add("--android_gpu_driver=" + (drv != null && !drv.isEmpty() ? drv : "auto"));
        out.add("--fm4_steer_sens=" + (steerIdx == 0 ? "0.75" : (steerIdx == 2 ? "1.35" : (steerIdx == 3 ? "1.7" : "1.0"))));
        File d2 = LauncherTools.disc2DirIfPresent(c, base);
        if (d2 != null) out.add("--fm4_disc2_packages=" + d2.getAbsolutePath());
        File dlc = LauncherTools.dlcDirIfPresent(c, base);
        if (dlc != null) out.add("--fm4_dlc_packages=" + dlc.getAbsolutePath());

        try (BufferedWriter bw = new BufferedWriter(new OutputStreamWriter(
                new FileOutputStream(argsFile), StandardCharsets.UTF_8))) {
            for (String ln : out) { bw.write(ln); bw.newLine(); }
        } catch (IOException e) {
            Log.w("FM4Launcher", "sync args failed", e);
        }
        if (changeListener != null) changeListener.run();
    }
}
