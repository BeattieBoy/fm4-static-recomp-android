package studio.deimos.fm4recomp;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.util.TypedValue;
import android.widget.Toast;
import java.io.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

final class LauncherTools {
    static final int REQ_DRIVER_ZIP = 0x5056;
    static final int REQ_BACKUP_SAVES = 0x5057;
    static final int REQ_RESTORE_SAVES = 0x5058;
    static final int REQ_EXPORT_LOG = 0x5059;
    static final int REQ_DISC2_FOLDER = 0x505A;
    static final int REQ_DLC_FOLDER = 0x505B;

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics()));
    }

    static GradientDrawable cardBg(int color, float radiusDp, Context c) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(color);
        gd.setCornerRadius(dp(c, radiusDp));
        return gd;
    }

    static StateListDrawable roundedBg(int normalColor, int pressedColor, float radiusDp, Context c) {
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[] {android.R.attr.state_pressed}, cardBg(pressedColor, radiusDp, c));
        sld.addState(new int[] {android.R.attr.state_focused}, cardBg(pressedColor, radiusDp, c));
        sld.addState(new int[] {-android.R.attr.state_enabled}, cardBg(0xFF282C33, radiusDp, c));
        sld.addState(new int[0], cardBg(normalColor, radiusDp, c));
        return sld;
    }

    static List<String> installedDrivers(File base) {
        List<String> out = new ArrayList<>();
        File[] kids = new File(base, "state/drivers").listFiles();
        if (kids == null) return out;
        for (File f : kids) {
            if (!f.isDirectory() || f.getName().startsWith(".")) continue;
            File[] inner = f.listFiles();
            if (inner != null) for (File sub : inner) if (sub.isFile() && sub.getName().endsWith(".so")) { out.add(f.getName()); break; }
        }
        Collections.sort(out);
        return out;
    }

    static String unpackDriver(Context c, File base, Uri uri) throws IOException {
        String display = "driver";
        try (Cursor cur = c.getContentResolver().query(uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cur != null && cur.moveToFirst() && !cur.isNull(0)) display = cur.getString(0);
        }
        String name = display.replaceAll("(?i)\\.zip$", "").replaceAll("[^A-Za-z0-9._-]+", "-").toLowerCase(Locale.ROOT);
        if (name.isEmpty() || name.startsWith(".")) name = "driver";
        File folder = new File(base, "state/drivers/" + name), staging = new File(base, "state/drivers/." + name + ".imp");
        deleteTree(staging); staging.mkdirs();
        boolean hasSo = false;
        try (InputStream in = c.getContentResolver().openInputStream(uri); ZipInputStream zip = new ZipInputStream(in)) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                if (e.isDirectory()) continue;
                String fn = new File(e.getName()).getName();
                if (fn.isEmpty() || fn.startsWith(".")) continue;
                hasSo |= fn.endsWith(".so");
                try (OutputStream out = new FileOutputStream(new File(staging, fn))) { copy(zip, out); }
            }
        }
        if (!hasSo) { deleteTree(staging); throw new IOException("No .so inside zip"); }
        deleteTree(folder);
        if (!staging.renameTo(folder)) throw new IOException("Rename failed");
        return name;
    }

    static void exportLog(Activity act, File base) {
        File log = new File(base, "state/logs/fm4_static_recomp.log");
        if (!log.isFile() || log.length() == 0) {
            Toast.makeText(act, "Log file is empty yet", Toast.LENGTH_LONG).show();
            return;
        }
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Downloads.DISPLAY_NAME, "fm4_static_recomp.log.txt");
                cv.put(MediaStore.Downloads.MIME_TYPE, "text/plain");
                cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                Uri uri = act.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (uri != null) {
                    try (InputStream in = new FileInputStream(log); OutputStream out = act.getContentResolver().openOutputStream(uri)) { copy(in, out); }
                    Toast.makeText(act, "Saved to Download/fm4_static_recomp.log.txt", Toast.LENGTH_LONG).show();
                    return;
                }
            } catch (Exception ignored) {}
        }
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain")
                .putExtra(Intent.EXTRA_TITLE, "fm4_static_recomp.log.txt");
        act.startActivityForResult(i, REQ_EXPORT_LOG);
    }

    static void writeLogToUri(Context c, File base, Uri uri) throws IOException {
        File log = new File(base, "state/logs/fm4_static_recomp.log");
        try (InputStream in = new FileInputStream(log); OutputStream out = c.getContentResolver().openOutputStream(uri)) { copy(in, out); }
    }

    static int backupSaves(Context c, File base, Uri outUri) throws IOException {
        File root = new File(base, "state/user");
        int[] count = {0};
        try (OutputStream os = c.getContentResolver().openOutputStream(outUri); ZipOutputStream zos = new ZipOutputStream(os)) {
            if (root.isDirectory()) zipDir(root, root, zos, count);
        }
        return count[0];
    }

    static int restoreSaves(Context c, File base, Uri inUri) throws IOException {
        File root = new File(base, "state/user");
        root.mkdirs();
        String rootCanon = root.getCanonicalPath() + File.separator;
        int count = 0;
        try (InputStream is = c.getContentResolver().openInputStream(inUri); ZipInputStream zis = new ZipInputStream(is)) {
            for (ZipEntry e; (e = zis.getNextEntry()) != null; ) {
                if (e.isDirectory()) continue;
                File outFile = new File(root, e.getName());
                if (!outFile.getCanonicalPath().startsWith(rootCanon)) continue;
                outFile.getParentFile().mkdirs();
                try (OutputStream out = new FileOutputStream(outFile)) { copy(zis, out); }
                count++;
            }
        }
        return count;
    }

    static String gpuSummary() {
        String adreno = null;
        try (BufferedReader br = new BufferedReader(new FileReader("/sys/class/kgsl/kgsl-3d0/gpu_model"))) {
            String ln = br.readLine();
            Matcher m = ln != null ? Pattern.compile("Adreno(\\d{3})").matcher(ln) : null;
            if (m != null && m.find()) adreno = m.group(1);
        } catch (IOException ignored) {}
        if (adreno == null && Build.VERSION.SDK_INT >= 31) {
            switch (Build.SOC_MODEL) {
                case "SM8450": case "SM8475": adreno = "730"; break;
                case "SM8550": case "QCS8550": adreno = "740"; break;
                case "SM8635": adreno = "735"; break;
                case "SM8650": adreno = "750"; break;
                case "SM7475": adreno = "725"; break;
                case "SM7550": adreno = "720"; break;
                case "SM7675": adreno = "732"; break;
                case "SM8735": adreno = "825"; break;
                case "SM8750": adreno = "830"; break;
                default: break;
            }
        }
        if (adreno == null) return "GPU: Non-Adreno | Auto -> System Driver";
        boolean turnip = adreno.startsWith("7") || "830".equals(adreno);
        return "Adreno " + adreno + " | Auto: " + (turnip ? "Turnip Gen8" : "System Driver");
    }

    static int clearShaderCache(File base) {
        File cache = new File(base, "state/cache");
        int n = countFiles(cache);
        deleteTree(cache);
        cache.mkdirs();
        return n;
    }

    // Disc 2's folder: the one linked in place (an SD card), or game/disc2.
    static File disc2Dir(Context c, File base) {
        File linked = ExternalStorage.linked(c, ExternalStorage.DISC2);
        return linked != null ? linked : new File(base, "game/disc2");
    }

    static File disc2DirIfPresent(Context c, File base) {
        File dir = disc2Dir(c, base);
        return ExternalStorage.countDisc2(dir) > 0 ? dir : null;
    }

    static int countDisc2Packages(Context c, File base) {
        return ExternalStorage.countDisc2(disc2Dir(c, base));
    }

    // The DLC folder: the one linked in place, or game/dlc.
    static File dlcDir(Context c, File base) {
        File linked = ExternalStorage.linked(c, ExternalStorage.DLC);
        return linked != null ? linked : new File(base, "game/dlc");
    }

    static File dlcDirIfPresent(Context c, File base) {
        File dir = dlcDir(c, base);
        return countRegularPackages(dir) > 0 ? dir : null;
    }

    static int countDlcPackages(Context c, File base) {
        return countRegularPackages(dlcDir(c, base));
    }

    static int countRegularPackages(File f) {
        if (!f.exists()) return 0;
        if (f.isFile()) {
            String n = f.getName();
            return (!n.startsWith(".") && !n.endsWith(".part") && f.length() > 0) ? 1 : 0;
        }
        int n = 0; File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) n += countRegularPackages(k);
        return n;
    }

    static int importDisc2Tree(Context c, File base, Uri tree) throws IOException {
        Map<String, Uri> found = new LinkedHashMap<>();
        collectDisc2(c, tree, DocumentsContract.getTreeDocumentId(tree), found);
        if (found.isEmpty()) throw new IOException("No Disc 2 packages (4d53091000000001..4) found");
        File dir = new File(base, "game/disc2");
        dir.mkdirs();
        int copied = 0;
        for (Map.Entry<String, Uri> e : found.entrySet()) {
            File dst = new File(dir, e.getKey()), part = new File(dst.getPath() + ".part");
            try (InputStream in = c.getContentResolver().openInputStream(e.getValue());
                 OutputStream out = new FileOutputStream(part)) {
                if (in == null) throw new IOException("Cannot read " + e.getKey());
                copy(in, out);
            }
            if (dst.exists()) dst.delete();
            if (!part.renameTo(dst)) throw new IOException("Rename failed: " + e.getKey());
            copied++;
        }
        return copied;
    }

    private static final class DlcItem {
        final Uri uri; final String rel; final long size;
        DlcItem(Uri uri, String rel, long size) { this.uri = uri; this.rel = rel; this.size = size; }
    }

    static int importDlcTree(Context c, File base, Uri tree) throws IOException {
        List<DlcItem> items = new ArrayList<>();
        collectDlc(c, tree, DocumentsContract.getTreeDocumentId(tree), "", items);
        if (items.isEmpty()) throw new IOException("No DLC package files found in selected folder");
        File root = new File(base, "game/dlc");
        String rootCanon = root.getCanonicalPath() + File.separator;
        int total = 0;
        for (DlcItem it : items) {
            File dst = new File(root, it.rel);
            if (!dst.getCanonicalPath().startsWith(rootCanon)) continue;
            if (dst.isFile() && it.size > 0 && dst.length() == it.size) { total++; continue; }
            dst.getParentFile().mkdirs();
            File part = new File(dst.getPath() + ".part");
            try (InputStream in = c.getContentResolver().openInputStream(it.uri);
                 OutputStream out = new FileOutputStream(part)) {
                if (in == null) throw new IOException("Cannot read " + it.rel);
                copy(in, out);
            }
            if (dst.exists()) dst.delete();
            if (!part.renameTo(dst)) throw new IOException("Rename failed: " + it.rel);
            total++;
        }
        return total;
    }

    private static void collectDlc(Context c, Uri tree, String docId, String prefix, List<DlcItem> out) throws IOException {
        Uri ch = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId);
        try (Cursor cur = c.getContentResolver().query(ch, new String[] {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE}, null, null, null)) {
            if (cur == null) return;
            while (cur.moveToNext()) {
                String id = cur.getString(0), name = cur.getString(1), mime = cur.getString(2);
                long sz = cur.getLong(3);
                if (name == null || name.isEmpty() || name.startsWith(".") || name.contains("/")) continue;
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                    collectDlc(c, tree, id, prefix + name + "/", out);
                } else {
                    String lo = name.toLowerCase(Locale.ROOT);
                    if (lo.endsWith(".part") || lo.endsWith(".txt") || lo.endsWith(".nfo")
                            || lo.endsWith(".md") || lo.endsWith(".url") || lo.equals("thumbs.db")) continue;
                    out.add(new DlcItem(DocumentsContract.buildDocumentUriUsingTree(tree, id), prefix + name, sz));
                }
            }
        }
    }

    private static void collectDisc2(Context c, Uri tree, String docId, Map<String, Uri> out) throws IOException {
        Uri ch = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId);
        try (Cursor cur = c.getContentResolver().query(ch, new String[] {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE}, null, null, null)) {
            if (cur == null) return;
            while (cur.moveToNext()) {
                String id = cur.getString(0), name = cur.getString(1), mime = cur.getString(2);
                if (name == null) continue;
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) collectDisc2(c, tree, id, out);
                else {
                    String lo = name.toLowerCase(Locale.ROOT);
                    if (lo.equals("4d53091000000001") || lo.equals("4d53091000000002")
                            || lo.equals("4d53091000000003") || lo.equals("4d53091000000004")) {
                        out.put(lo, DocumentsContract.buildDocumentUriUsingTree(tree, id));
                    }
                }
            }
        }
    }

    static String verifyGameFiles(Context c, File base) {
        StringBuilder sb = new StringBuilder();
        File external = ExternalStorage.linked(c, ExternalStorage.GAME);
        // The copy marker belongs to a copy into the app; a linked folder has none.
        boolean incomplete = external == null && new File(base, "game/.copy-incomplete").exists();
        File gbase = ExternalStorage.gameRoot(c, base);
        File xex = new File(gbase, "default.xex");
        File xmedia = new File(gbase, "XMediaFacade_default.xex");
        File speech = new File(gbase, "SpeechFacade_default.xex");
        File media = new File(gbase, "media");
        if (!media.isDirectory()) media = new File(gbase, "Media");
        int[] stats = {0, 0};
        long[] bytes = {0};
        scanDir(gbase, stats, bytes);
        int mediaFiles = countFiles(media);
        int d2 = countDisc2Packages(c, base);
        int dlc = countDlcPackages(c, base);
        boolean xpso = new File(base, "state/cache/shaders/shareable/4D530910.fbo.vk.xpso").isFile();

        boolean ok = !incomplete && xex.isFile() && xex.length() > (1L << 20) && mediaFiles > 50 && stats[1] == 0;
        sb.append("Overall Status: ").append(ok ? "HEALTHY (Ready to Play)" : "ISSUES DETECTED").append("\n\n");
        sb.append("Disc 1 location: ").append(external != null ? gbase + " (in place)" : "app storage").append("\n");
        if (external != null && !ExternalStorage.hasAccess()) {
            sb.append("[FAIL] All files access is off: the external folder cannot be read\n");
        }
        sb.append(incomplete ? "[FAIL] Copy incomplete marker present\n" : "[OK] No incomplete copy marker\n");
        sb.append(xex.isFile() && xex.length() > (1L << 20)
                ? String.format(Locale.ROOT, "[OK] default.xex (%.1f MB)\n", xex.length() / 1048576.0)
                : "[FAIL] default.xex missing or corrupted\n");
        sb.append(xmedia.isFile() ? "[OK] XMediaFacade_default.xex\n" : "[WARN] XMediaFacade_default.xex missing\n");
        sb.append(speech.isFile() ? "[OK] SpeechFacade_default.xex\n" : "[WARN] SpeechFacade_default.xex missing\n");
        sb.append(mediaFiles > 50
                ? "[OK] media/ folder (" + mediaFiles + " files)\n"
                : "[FAIL] media/ folder incomplete (" + mediaFiles + " files)\n");
        sb.append(stats[1] == 0
                ? "[OK] No leftover .part temp files\n"
                : "[WARN] Leftover .part files: " + stats[1] + "\n");
        sb.append(String.format(Locale.ROOT, "\nDisc 1 Total: %d files (%.2f GB)\n", stats[0], bytes[0] / 1073741824.0));
        sb.append("Disc 2 Packages: ").append(d2).append(" / 4\n");
        sb.append("DLC / Packs: ").append(dlc).append(" file(s)\n");
        sb.append("Bundled Shader Cache: ").append(xpso ? "Present" : "Will extract on Play").append("\n");
        return sb.toString();
    }

    static void resetSettings(Context c, File base) {
        c.getSharedPreferences("fm4_launcher", Context.MODE_PRIVATE).edit().clear().commit();
        LauncherSettings.sync(c, base);
    }

    private static void scanDir(File f, int[] stats, long[] bytes) {
        if (!f.exists()) return;
        if (f.isFile()) {
            stats[0]++;
            bytes[0] += f.length();
            if (f.getName().endsWith(".part")) stats[1]++;
            return;
        }
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) scanDir(k, stats, bytes);
    }

    private static int countFiles(File f) {
        if (!f.exists()) return 0;
        if (f.isFile()) return 1;
        int n = 0; File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) n += countFiles(k);
        return n;
    }

    private static void zipDir(File root, File cur, ZipOutputStream zos, int[] count) throws IOException {
        File[] kids = cur.listFiles(); if (kids == null) return;
        for (File f : kids) {
            if (f.isDirectory()) { zipDir(root, f, zos, count); continue; }
            String rel = root.toURI().relativize(f.toURI()).getPath();
            zos.putNextEntry(new ZipEntry(rel));
            try (InputStream in = new FileInputStream(f)) { copy(in, zos); }
            zos.closeEntry(); count[0]++;
        }
    }
    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[65536];
        for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
    }
    private static void deleteTree(File f) {
        File[] c = f.listFiles(); if (c != null) for (File k : c) deleteTree(k);
        f.delete();
    }
}
