package studio.deimos.fm4recomp;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.DocumentsContract;
import android.provider.Settings;
import android.util.Log;

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Game files kept outside the app: on an SD card or in shared storage.
 *
 * The launcher can copy Disc 1, Disc 2 and DLC into the app's files folder.
 * It can also leave them where they are and pass their real paths to the
 * game (--game_data_root, --fm4_disc2_packages, --fm4_dlc_packages). The
 * game only reads the game folder; saves, caches and installed content
 * stay in state/. Reading a folder outside the app needs "All files access"
 * (MANAGE_EXTERNAL_STORAGE), which the player grants in system settings.
 *
 * The linked folders are kept in their own preferences, so "Reset All
 * Launcher Settings" does not forget them.
 */
final class ExternalStorage {
    private static final String TAG = "FM4Storage";
    private static final String PREFS = "fm4_storage";

    static final String GAME = "game_root";
    static final String DISC2 = "disc2_root";
    static final String DLC = "dlc_root";

    private static final String[] DISC2_NAMES = {
            "4d53091000000001", "4d53091000000002", "4d53091000000003", "4d53091000000004"};

    private ExternalStorage() {}

    // ---- All files access ---------------------------------------------

    static boolean hasAccess() {
        return Environment.isExternalStorageManager();
    }

    // Opens the system's "All files access" switch for this app. The answer
    // comes back as the activity's onResume.
    static void requestAccess(Activity activity) {
        try {
            activity.startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + activity.getPackageName())));
        } catch (Exception error) {
            try {
                activity.startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            } catch (Exception again) {
                Log.w(TAG, "no all-files access screen", again);
            }
        }
    }

    // ---- Linked folders -----------------------------------------------

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // The linked folder of a kind, or null when that kind is in the app's folder.
    static File linked(Context c, String kind) {
        String path = prefs(c).getString(kind, null);
        return path == null || path.isEmpty() ? null : new File(path);
    }

    static void link(Context c, String kind, File folder) {
        prefs(c).edit().putString(kind, folder.getAbsolutePath()).commit();
    }

    static void unlink(Context c, String kind) {
        prefs(c).edit().remove(kind).commit();
    }

    // The folder the game reads Disc 1 from: the linked one, or game/base.
    static File gameRoot(Context c, File base) {
        File external = linked(c, GAME);
        return external != null ? external : new File(base, "game/base");
    }

    // Whether the linked Disc 1 folder exists and can be read now. False
    // when the SD card is out or access was taken back.
    static boolean linkedGameReadable(Context c) {
        File external = linked(c, GAME);
        return external != null && hasAccess() && new File(external, "default.xex").isFile();
    }

    // ---- Folder picker answers to real paths ----------------------------

    // The real path behind a folder chosen with ACTION_OPEN_DOCUMENT_TREE,
    // or null for a provider without one (a cloud drive, for example).
    static File pathFromTree(Context c, Uri tree) {
        if (tree == null || !"com.android.externalstorage.documents".equals(tree.getAuthority())) {
            return null;
        }
        String id;
        try {
            id = DocumentsContract.getTreeDocumentId(tree);
        } catch (IllegalArgumentException error) {
            return null;
        }
        int colon = id.indexOf(':');
        if (colon < 0) return null;
        File root = volumeRoot(c, id.substring(0, colon));
        if (root == null) return null;
        String relative = id.substring(colon + 1);
        return relative.isEmpty() ? root : new File(root, relative);
    }

    // The mount point of a storage volume by the picker's id: "primary" for
    // the internal shared storage, the filesystem UUID (1A2B-3C4D) for an SD card.
    private static File volumeRoot(Context c, String volume) {
        StorageManager manager = c.getSystemService(StorageManager.class);
        if (manager != null) {
            for (StorageVolume v : manager.getStorageVolumes()) {
                File dir = v.getDirectory();
                if (dir == null) continue;
                boolean match = "primary".equalsIgnoreCase(volume)
                        ? v.isPrimary() : volume.equalsIgnoreCase(v.getUuid());
                if (match) return dir;
            }
        }
        if ("primary".equalsIgnoreCase(volume)) return Environment.getExternalStorageDirectory();
        File guess = new File("/storage/" + volume);
        return guess.isDirectory() ? guess : null;
    }

    // The mount points of removable volumes (SD cards, USB drives), as a
    // starting point when the player types a path.
    static List<String> removableRoots(Context c) {
        List<String> out = new ArrayList<>();
        StorageManager manager = c.getSystemService(StorageManager.class);
        if (manager == null) return out;
        for (StorageVolume v : manager.getStorageVolumes()) {
            File dir = v.getDirectory();
            if (dir != null && v.isRemovable()) out.add(dir.getAbsolutePath());
        }
        return out;
    }

    // ---- Checking a folder before it is linked --------------------------

    // Null when the folder holds an extracted Disc 1, else what is wrong.
    static String checkGameFolder(File dir) {
        if (!dir.isDirectory()) return "cannot read " + dir + " (is All files access on, and the card in?)";
        if (!new File(dir, "default.xex").isFile()) {
            return "no default.xex in " + dir + ": choose the extracted Disc 1 folder, not an ISO or GOD package";
        }
        if (child(dir, "media") == null) return "no media folder in " + dir + ": the Disc 1 copy is incomplete";
        return null;
    }

    // The folder holding Disc 2's packages: the chosen one or a folder up to
    // three levels inside it. Null when there is none.
    static File findDisc2Folder(File dir) {
        ArrayDeque<File> queue = new ArrayDeque<>();
        ArrayDeque<Integer> depths = new ArrayDeque<>();
        queue.add(dir);
        depths.add(0);
        while (!queue.isEmpty()) {
            File folder = queue.poll();
            int depth = depths.poll();
            if (countDisc2(folder) > 0) return folder;
            if (depth >= 3) continue;
            File[] kids = folder.listFiles();
            if (kids == null) continue;
            for (File kid : kids) {
                if (kid.isDirectory() && !kid.getName().startsWith(".")) {
                    queue.add(kid);
                    depths.add(depth + 1);
                }
            }
        }
        return null;
    }

    static int countDisc2(File dir) {
        if (dir == null) return 0;
        int n = 0;
        for (String name : DISC2_NAMES) {
            File f = child(dir, name);
            if (f != null && f.isFile() && f.length() > 0) n++;
        }
        return n;
    }

    // A child by name, ignoring case (FAT and exFAT cards, and the "Media"
    // spelling some dumps use).
    private static File child(File dir, String name) {
        File exact = new File(dir, name);
        if (exact.exists()) return exact;
        File[] kids = dir.listFiles();
        if (kids == null) return null;
        for (File kid : kids) {
            if (kid.getName().toLowerCase(Locale.ROOT).equals(name)) return kid;
        }
        return null;
    }
}
