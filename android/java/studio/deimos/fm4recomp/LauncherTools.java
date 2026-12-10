package studio.deimos.fm4recomp;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.widget.Toast;
import java.io.*;
import java.util.*;
import java.util.zip.*;

final class LauncherTools {
    static final int REQ_DRIVER_ZIP = 0x5056;
    static final int REQ_BACKUP_SAVES = 0x5057;
    static final int REQ_RESTORE_SAVES = 0x5058;
    static final int REQ_EXPORT_LOG = 0x5059;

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
