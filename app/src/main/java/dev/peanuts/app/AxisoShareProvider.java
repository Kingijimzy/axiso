package dev.peanuts.app;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Serves the files Axiso 2.0 shares with other apps, read-only: content://&lt;application ID&gt;.axisoshare/&lt;name&gt;,
 * from files/axiso/share only and only names {@link AxisoShare#validName} accepts (no folder, no other file of the
 * app). The grant is the share intent's one-time read permission. Manifest: app/src/main/AndroidManifest.xml.
 */
public final class AxisoShareProvider extends ContentProvider {
    public static String authority(Context c) { return c.getPackageName() + ".axisoshare"; }

    private File file(Uri uri) throws FileNotFoundException {
        String n = uri.getLastPathSegment();
        if (uri.getPathSegments().size() != 1 || !AxisoShare.validName(n)) throw new FileNotFoundException(String.valueOf(uri));
        File f = new File(AxisoShare.dir(getContext()), n);
        if (!f.isFile()) throw new FileNotFoundException(n + ": no longer there");
        return f;
    }

    @Override public boolean onCreate() { return true; }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new SecurityException("shared files are read-only");
        return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
        File f;
        try {
            f = file(uri);
        } catch (FileNotFoundException e) {
            return null;
        }
        MatrixCursor c = new MatrixCursor(new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        c.addRow(new Object[] {f.getName(), f.length()});   // lint: MatrixCursor row needs Object[] — fine
        return c;
    }

    @Override public String getType(Uri uri) {
        String n = uri.getLastPathSegment();
        if (!AxisoShare.validName(n)) return null;
        return n.endsWith(".zip") ? "application/zip" : "text/tab-separated-values";
    }

    @Override public Uri insert(Uri uri, ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String s, String[] a) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException(); }
}
