package dev.peanuts.axiso;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Port Probe: reads the facts of one Android port from its files for {@link PortFacts} and {@link PortDoctor}
 * (Axiso 2.0, Android port importer). It only reads; it never moves or deletes a file.
 * <ul>
 * <li>{@link #facts}: the archive test (every zip entry reads to the end), the ABIs with code in
 *     {@code lib/<abi>/*.so} of the base APK and its splits, the file sizes, the OBB files and the game-data folder.</li>
 * <li>{@link #sha256}: the checksum of the base APK; {@link #facts} computes it only when a recipe names an expected
 *     one, so a large APK is not hashed for nothing.</li>
 * <li>Package name, version and minimum Android API come from PackageManager ({@link Info}, filled on the phone).</li>
 * </ul>
 * Pure Java: PortProbeJvmTest drives it.
 */
public final class PortProbe {
    private PortProbe() {}

    /** What only PackageManager and a recipe know about a port: its package details and the values a recipe names */
    public static final class Info {
        /** The port's package name; empty when the file is not an Android package */
        public String packageName = "";
        public String versionName = "";
        public int versionCode;
        /** The port's minimum Android API; 0 when not known */
        public int minSdk;
        /** Expected SHA-256 of the base APK (any letter case); empty when no checksum is known */
        public String expectedHash = "";
        /** Split APK file names the port needs; empty when not known */
        public final List<String> requiredSplits = new ArrayList<>();
        /** True when the port needs an OBB file */
        public boolean obbRequired;
    }

    /**
     * The Port Doctor facts for one port, read from its files.
     * @param apk the base APK, or null when it is missing
     * @param splits the split APKs imported with it; null or empty for a single APK
     * @param obbFolder the folder that holds the port's OBB files (on the phone: Android/obb/&lt;package&gt;), or null
     * @param dataFolder the port's game-data folder, or null when not known
     * @param info package details and recipe values; null leaves them empty
     * @param androidApi this device's Android API; 0 when not known
     * @param freeStorageMb free space on the target storage in MB; -1 when not known
     */
    public static PortFacts facts(File apk, List<File> splits, File obbFolder, File dataFolder, Info info,
                                  int androidApi, int freeStorageMb) {
        Info in = info == null ? new Info() : info;
        PortFacts f = new PortFacts();
        f.packageName = in.packageName == null ? "" : in.packageName;
        f.versionName = in.versionName == null ? "" : in.versionName;
        f.versionCode = in.versionCode;
        f.minSdk = in.minSdk;
        f.androidApi = androidApi;
        f.freeStorageMb = freeStorageMb;
        if (in.requiredSplits != null) f.requiredSplits.addAll(in.requiredSplits);
        f.obbRequired = in.obbRequired;
        f.expectedHash = in.expectedHash == null ? "" : in.expectedHash;

        boolean readable = apk != null && apk.isFile();
        TreeSet<String> abis = new TreeSet<>();
        if (apk != null && apk.isFile()) {
            f.apkBytes += apk.length();
            if (!zipReadable(apk)) readable = false;
            abis.addAll(abis(apk));
        }
        if (splits != null) {
            for (File s : splits) {
                if (s == null) continue;
                f.splits.add(s.getName());
                if (s.isFile()) {
                    f.apkBytes += s.length();
                    if (!zipReadable(s)) readable = false;
                    abis.addAll(abis(s));
                } else {
                    readable = false;
                }
            }
        }
        f.archiveReadable = readable;
        f.apkAbis.addAll(abis);
        f.obbBytes = bytesUnder(obbFolder);
        f.obbPresent = !obbFiles(obbFolder).isEmpty();
        f.dataBytes = bytesUnder(dataFolder);
        f.dataFolderPresent = hasFiles(dataFolder);
        if (!f.expectedHash.isEmpty() && apk != null && apk.isFile()) {
            try {
                f.actualHash = sha256(apk);
            } catch (IOException e) {
                f.actualHash = "";
            }
        }
        return f;
    }

    /** Whether the file is a zip archive whose entries all read to the end (the zip test); false for no file or a failed entry */
    public static boolean zipReadable(File file) {
        if (file == null || !file.isFile()) return false;
        byte[] buf = new byte[8192];
        try (ZipFile z = new ZipFile(file)) {
            Enumeration<? extends ZipEntry> en = z.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                if (e.isDirectory()) continue;
                try (InputStream in = z.getInputStream(e)) {
                    while (in.read(buf) > 0) {
                        // read every entry to its end: ZipFile checks the entry's CRC on the last read
                    }
                }
            }
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /** The ABIs that have native code in the APK (lib/&lt;abi&gt;/*.so), sorted; empty when none or unreadable */
    public static List<String> abis(File apk) {
        TreeSet<String> out = new TreeSet<>();
        if (apk == null || !apk.isFile()) return new ArrayList<>();
        try (ZipFile z = new ZipFile(apk)) {
            Enumeration<? extends ZipEntry> en = z.entries();
            while (en.hasMoreElements()) {
                String n = en.nextElement().getName();
                if (!n.startsWith("lib/") || !n.endsWith(".so")) continue;
                String[] p = n.split("/");
                if (p.length == 3 && !p[1].isEmpty()) out.add(p[1]);
            }
        } catch (IOException | RuntimeException e) {
            return new ArrayList<>();
        }
        return new ArrayList<>(out);
    }

    /** SHA-256 of a file, lower-case hex */
    public static String sha256(File f) throws IOException {
        MessageDigest md;
        try {
            md = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 is not available", e);
        }
        byte[] buf = new byte[8192];
        try (InputStream in = new FileInputStream(f)) {
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        }
        byte[] d = md.digest();
        StringBuilder b = new StringBuilder(d.length * 2);
        for (byte x : d) b.append(String.format(Locale.ROOT, "%02x", x & 0xff));
        return b.toString();
    }

    /** The .obb files in the folder, in file-name order; empty for a missing folder */
    public static List<File> obbFiles(File folder) {
        List<File> out = new ArrayList<>();
        File[] kids = folder == null ? null : folder.listFiles();
        if (kids == null) return out;
        for (File f : kids) if (f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(".obb")) out.add(f);
        out.sort((a, b) -> a.getName().compareTo(b.getName()));
        return out;
    }

    /** The bytes of every regular file under dir; 0 for a missing folder */
    public static long bytesUnder(File dir) {
        if (dir == null) return 0;
        if (dir.isFile()) return dir.length();
        long total = 0;
        File[] kids = dir.listFiles();
        if (kids == null) return 0;
        for (File f : kids) total += f.isDirectory() ? bytesUnder(f) : (f.isFile() ? f.length() : 0);
        return total;
    }

    /** Whether the folder holds at least one file (in a subfolder too); false for a missing folder */
    public static boolean hasFiles(File dir) {
        File[] kids = dir == null ? null : dir.listFiles();
        if (kids == null) return false;
        for (File f : kids) {
            if (f.isFile()) return true;
            if (f.isDirectory() && hasFiles(f)) return true;
        }
        return false;
    }

    /** Whether a package name is safe as one folder name: letters, digits, '.', '_' and '-', no "..", no dot at either end */
    public static boolean validPackage(String pkg) {
        if (pkg == null || pkg.isEmpty() || pkg.length() > 128) return false;
        if (pkg.startsWith(".") || pkg.endsWith(".") || pkg.contains("..")) return false;
        for (int i = 0; i < pkg.length(); i++) {
            char c = pkg.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '.' || c == '_' || c == '-';
            if (!ok) return false;
        }
        return true;
    }
}
