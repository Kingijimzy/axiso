package dev.peanuts.app;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Environment;
import android.os.StatFs;

import java.io.File;
import java.util.List;

import dev.peanuts.axiso.PortFacts;
import dev.peanuts.axiso.PortProbe;

/**
 * The phone's side of the Axiso 2.0 Android port importer: reads the package details of a port APK from PackageManager
 * and hands the files and device values to {@link PortProbe}. The {@link PortFacts} go to PortDoctor. It only reads;
 * the copy into the managed folder is PortInstaller.
 */
final class PortReader {
    private PortReader() {}

    /** Package name, version and minimum Android API of an APK file on the phone; empty when the file is not an Android package */
    static PortProbe.Info archiveInfo(Context c, File apk) {
        PortProbe.Info info = new PortProbe.Info();
        if (c == null || apk == null) return info;
        try {
            PackageManager pm = c.getPackageManager();
            PackageInfo p = pm.getPackageArchiveInfo(apk.getPath(), 0);
            if (p != null) {
                info.packageName = p.packageName == null ? "" : p.packageName;
                info.versionName = p.versionName == null ? "" : p.versionName;
                info.versionCode = (int) p.getLongVersionCode();
                ApplicationInfo ai = p.applicationInfo;
                if (ai != null) info.minSdk = ai.minSdkVersion;
            }
        } catch (RuntimeException e) { /* not an Android package, or PackageManager refused: the facts stay empty */ }
        return info;
    }

    /** The OBB folder of a package as Android lays it out (Android/obb/&lt;package&gt;); null when the package name is not valid */
    static File obbFolder(String packageName) {
        if (!PortProbe.validPackage(packageName)) return null;
        return new File(new File(Environment.getExternalStorageDirectory(), "Android/obb"), packageName);
    }

    /**
     * The Port Doctor facts of one port's files on the phone.
     * @param info package details and recipe values; null reads them from the base APK
     */
    static PortFacts read(Context c, File apk, List<File> splits, File dataFolder, PortProbe.Info info) {
        PortProbe.Info in = info == null ? archiveInfo(c, apk) : info;
        int api = Build.VERSION.SDK_INT;
        int free = -1;
        try {
            free = (int) (new StatFs(c.getFilesDir().getPath()).getAvailableBytes() / (1024L * 1024L));
        } catch (RuntimeException e) { /* not read */ }
        return PortProbe.facts(apk, splits, obbFolder(in.packageName), dataFolder, in, api, free);
    }
}
