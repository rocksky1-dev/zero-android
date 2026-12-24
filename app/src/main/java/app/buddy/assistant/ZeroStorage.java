package app.buddy.assistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;

import java.io.File;

/**
 * Unified storage & All-Files-Access helper for Zero:
 *  - Manages Android 11+ MANAGE_EXTERNAL_STORAGE (All Files Access) permission prompt & status.
 *  - Default shared folder when no project folder is selected: Downloads/Zero (/storage/emulated/0/Download/Zero).
 *  - When a user selects a project folder for a chat, resolves that exact folder and tells the AI
 *    up front via aiFolderContext() so all file creation, edits, and saves land in the right folder live.
 */
final class ZeroStorage {
    private static final String PREFS = "zero_storage";
    private static final String KEY_PROMPTED = "all_files_prompted";
    private static final String KEY_PROJECT_ROOT = "selected_project_root";

    private ZeroStorage() {
    }

    static boolean hasAllFilesAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return Environment.isExternalStorageManager();
        }
        return true;
    }

    /** Creates & returns the default public Downloads/Zero folder. */
    static File defaultZeroDir() {
        File dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        File zero = new File(dl, "Zero");
        if (!zero.exists()) {
            try { zero.mkdirs(); } catch (Throwable ignored) {}
        }
        return zero;
    }

    /** Optional user-picked external root directory (e.g. /storage/emulated/0/MyProject). */
    static String savedProjectRoot(Context c) {
        if (c == null) return "";
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String p = sp.getString(KEY_PROJECT_ROOT, "");
        return p == null ? "" : p.trim();
    }

    static void setSavedProjectRoot(Context c, String absPath) {
        if (c == null) return;
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        sp.edit().putString(KEY_PROJECT_ROOT, absPath == null ? "" : absPath.trim()).apply();
    }

    /** Returns the active workspace folder (selected project folder if set, else Downloads/Zero). */
    static File activeDir(Context c, Sessions.Session ses) {
        if (ses != null && ses.folder != null && !ses.folder.isEmpty() && !ses.ownFolder) {
            File ext = new File(Environment.getExternalStorageDirectory(), ses.folder);
            if (hasAllFilesAccess()) {
                if (!ext.exists()) {
                    try { ext.mkdirs(); } catch (Throwable ignored) {}
                }
                if (ext.isDirectory()) return ext;
            }
            if (c != null) {
                File work = new File(new File(Linux.root(c), "root/.buddy/work"), ses.folder);
                if (!work.exists()) {
                    try { work.mkdirs(); } catch (Throwable ignored) {}
                }
                if (work.isDirectory()) return work;
            }
        }
        String custom = savedProjectRoot(c);
        if (!custom.isEmpty()) {
            File f = new File(custom);
            if (!f.exists()) {
                try { f.mkdirs(); } catch (Throwable ignored) {}
            }
            if (f.isDirectory()) return f;
        }
        return defaultZeroDir();
    }

    /** Clean short label for UI & MediaStore RELATIVE_PATH. */
    static String activeDownloadSubpath(Sessions.Session ses) {
        if (ses != null && ses.folder != null && !ses.folder.isEmpty() && !ses.ownFolder) {
            return "Download/Zero/" + ses.folder;
        }
        return "Download/Zero";
    }

    /**
     * Context block prepended to AI prompts so Zero always knows which exact folder
     * is assigned before creating, editing, or saving any files.
     */
    static String aiFolderContext(Context c, Sessions.Session ses) {
        boolean granted = hasAllFilesAccess();
        File zeroDir = defaultZeroDir();
        String linuxZeroWork = "/root/.buddy/work";
        StringBuilder sb = new StringBuilder();
        if (ses != null && ses.folder != null && !ses.folder.isEmpty() && !ses.ownFolder) {
            sb.append("[ACTIVE PROJECT FOLDER: ").append(ses.folder)
              .append(" | Linux: ").append(linuxZeroWork).append("/").append(ses.folder)
              .append(" | Phone Downloads fallback: ").append(zeroDir.getAbsolutePath())
              .append("]\n");
            sb.append("Create, edit, and save ALL files, code, builds, and media for this task inside this project folder. ");
            sb.append("When exporting files for the user on their phone, use save_to_downloads (which saves into Downloads/Zero).");
        } else {
            sb.append("[DEFAULT WORKSPACE FOLDER: Downloads/Zero (").append(zeroDir.getAbsolutePath())
              .append(") | Linux work: ").append(linuxZeroWork).append("]\n");
            sb.append("No custom project folder is selected. Save all user-facing created/exported files, media, apps, and documents into Downloads/Zero (using save_to_downloads).");
        }
        if (!granted) {
            sb.append(" (Note: All Files Access is not yet granted in Android settings.)");
        }
        sb.append("\n\n");
        return sb.toString();
    }

    /** Opens Android's All Files Access settings screen for Zero. */
    static void requestAllFilesAccess(Activity a) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || a == null) return;
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
            i.setData(Uri.parse("package:" + a.getPackageName()));
            a.startActivity(i);
        } catch (Throwable e) {
            try {
                a.startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            } catch (Throwable ignored) {}
        }
    }

    /** Prompts once on first launch if All Files Access isn't granted yet, and ensures Downloads/Zero exists. */
    static void maybePrompt(Activity a) {
        if (a == null) return;
        defaultZeroDir();
        if (hasAllFilesAccess()) return;
        SharedPreferences sp = a.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (sp.getBoolean(KEY_PROMPTED, false)) return;
        sp.edit().putBoolean(KEY_PROMPTED, true).apply();
        new AlertDialog.Builder(a)
                .setTitle("Allow All Files Access")
                .setMessage("Grant All Files Access so Zero can create, edit, and save project files directly inside your selected folders and Downloads/Zero.")
                .setPositiveButton("Allow", (d, w) -> requestAllFilesAccess(a))
                .setNegativeButton("Later", null)
                .show();
    }
}
