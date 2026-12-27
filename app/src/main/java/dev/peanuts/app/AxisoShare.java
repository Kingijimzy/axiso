package dev.peanuts.app;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.util.Log;

import java.io.File;

/**
 * The files Axiso 2.0 hands to other apps: a compatibility report file and a Port Workshop backup package. They are
 * written into files/axiso/share and served read-only by {@link AxisoShareProvider}. The chooser of the share sheet
 * opens on the display the app is on.
 */
final class AxisoShare {
    private static final String TAG = "axiso";

    private AxisoShare() {}

    /** The folder the share provider serves */
    static File dir(Context c) { return new File(new File(AppStorage.root(c), "axiso"), "share"); }

    /** Whether a file name is one the provider serves: letters, digits, '-', '_' and '.', 96 characters at most */
    static boolean validName(String n) {
        if (n == null || n.isEmpty() || n.length() > 96 || n.startsWith(".")) return false;
        for (int i = 0; i < n.length(); i++) {
            char ch = n.charAt(i);
            boolean ok = (ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z') || (ch >= '0' && ch <= '9') || ch == '-' || ch == '_' || ch == '.';
            if (!ok) return false;
        }
        return true;
    }

    /** A safe share file name from a piece of text: a package name or a game key, cut to fit */
    static String name(String prefix, String key, String suffix) {
        StringBuilder b = new StringBuilder(prefix);
        if (key != null) {
            for (int i = 0; i < key.length(); i++) {
                char ch = key.charAt(i);
                boolean ok = (ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z') || (ch >= '0' && ch <= '9') || ch == '-' || ch == '_';
                b.append(ok ? ch : '_');
            }
        }
        int max = 96 - suffix.length();
        if (b.length() > max) b.setLength(max);
        return b.append(suffix).toString();
    }

    /** The provider address of a share file */
    static Uri uri(Context c, File f) {
        return Uri.parse("content://" + AxisoShareProvider.authority(c) + "/" + Uri.encode(f.getName()));
    }

    /** The share sheet for one file, read-only; when no app can take it, says where the file is */
    static void send(Activity a, File f, String mime, String subject, String title) {
        Uri uri = uri(a, f);
        Intent send = new Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
                .putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TITLE, f.getName());
        send.setClipData(ClipData.newRawUri(f.getName(), uri));
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        Intent chooser = Intent.createChooser(send, title);
        try {
            a.startActivity(chooser);
        } catch (ActivityNotFoundException | SecurityException e) {
            Log.w(TAG, "share: " + e);
            new dev.peanuts.ui.Sheet(a).setTitle("No app to share with")
                    .setMessage("No app on this phone can take this file. It is saved at:\n" + f.getAbsolutePath())
                    .setPositiveButton("OK", null).show();
        }
    }
}
