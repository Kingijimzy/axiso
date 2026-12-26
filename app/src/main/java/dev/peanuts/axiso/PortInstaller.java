package dev.peanuts.axiso;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Port Installer: copies a player's own port files into the app's managed folder for that package, then reports the Port
 * Doctor facts of the copy (Axiso 2.0, Android port importer). The player's source files are only read.
 * Layout under the library root: {@code ports/<package>/apk/base.apk}, {@code apk/<split file name>} and
 * {@code obb/<file>.obb}. A failed import leaves no half folder: files are copied into a staging folder first, and only
 * a complete copy replaces the managed folder. Pure Java: PortProbeJvmTest drives it.
 */
public final class PortInstaller {
    public static final String PORTS_DIR = "ports";
    public static final String APK_DIR = "apk", OBB_DIR = "obb", DATA_DIR = "data", BASE_NAME = "base.apk";

    private PortInstaller() {}

    /** The managed folder of one package under the library root, or null when the package name is not safe as a folder name */
    public static File portDir(File root, String packageName) {
        if (root == null || !PortProbe.validPackage(packageName)) return null;
        return new File(new File(root, PORTS_DIR), packageName);
    }

    /**
     * Copies the base APK, the split APKs and the OBB files into the managed folder of the package (replacing an earlier
     * import only when the new copy is complete), then returns the Port Doctor facts of the managed copy.
     * @param obbFolder the folder that holds the OBB files to import; null when there are none
     * @throws IOException when a copy fails: an earlier managed folder is left as it was
     */
    public static PortFacts install(File root, File apk, List<File> splits, File obbFolder, PortProbe.Info info,
                                    int androidApi, int freeStorageMb) throws IOException {
        if (root == null) throw new IllegalArgumentException("root is null");
        if (apk == null || !apk.isFile()) throw new IOException("the base APK file does not exist: " + apk);
        String pkg = info == null ? "" : info.packageName;
        File dest = portDir(root, pkg);
        if (dest == null) throw new IllegalArgumentException("package name is missing or not valid: " + pkg);
        File ports = new File(root, PORTS_DIR);
        if (!ports.isDirectory() && !ports.mkdirs()) throw new IOException("cannot make " + ports);
        File stage = new File(ports, ".staging-" + pkg + "-" + System.nanoTime());
        if (!stage.mkdirs()) throw new IOException("cannot make " + stage);
        try {
            File apkDir = new File(stage, APK_DIR);
            if (!apkDir.mkdirs()) throw new IOException("cannot make " + apkDir);
            copy(apk, new File(apkDir, BASE_NAME));
            List<String> splitNames = new ArrayList<>();
            if (splits != null) {
                for (File s : splits) {
                    if (s == null) continue;
                    if (!s.isFile()) throw new IOException("the split APK file does not exist: " + s);
                    String name = s.getName();
                    if (name.equals(BASE_NAME) || name.startsWith(".")) throw new IOException("the split APK needs its own file name: " + name);
                    if (splitNames.contains(name)) throw new IOException("two split APKs have the same file name: " + name);
                    splitNames.add(name);
                    copy(s, new File(apkDir, name));
                }
            }
            List<File> obbs = PortProbe.obbFiles(obbFolder);
            if (!obbs.isEmpty()) {
                File obbDir = new File(stage, OBB_DIR);
                if (!obbDir.mkdirs()) throw new IOException("cannot make " + obbDir);
                for (File o : obbs) copy(o, new File(obbDir, o.getName()));
            }
            File old = null;
            if (dest.exists()) {
                old = new File(ports, ".old-" + pkg + "-" + System.nanoTime());
                if (!dest.renameTo(old)) throw new IOException("cannot replace the earlier import: " + dest);
            }
            if (!stage.renameTo(dest)) {
                if (old != null) old.renameTo(dest);
                throw new IOException("cannot move the import into place: " + dest);
            }
            if (old != null) deleteTree(old);
            return scan(root, pkg, info, androidApi, freeStorageMb);
        } catch (IOException | RuntimeException e) {
            deleteTree(stage);
            throw e;
        }
    }

    /** The Port Doctor facts of the managed copy of a package, without a new copy; a missing import gives an unreadable archive */
    public static PortFacts scan(File root, String packageName, PortProbe.Info info, int androidApi, int freeStorageMb) {
        File dir = portDir(root, packageName);
        if (dir == null) throw new IllegalArgumentException("package name is missing or not valid: " + packageName);
        File apkDir = new File(dir, APK_DIR);
        List<File> splits = new ArrayList<>();
        File[] kids = apkDir.listFiles();
        if (kids != null) {
            File[] sorted = kids.clone();
            Arrays.sort(sorted, (a, b) -> a.getName().compareTo(b.getName()));
            for (File f : sorted) if (f.isFile() && !f.getName().equals(BASE_NAME)) splits.add(f);
        }
        File base = new File(apkDir, BASE_NAME);
        return PortProbe.facts(base.isFile() ? base : null, splits, new File(dir, OBB_DIR), new File(dir, DATA_DIR),
                info, androidApi, freeStorageMb);
    }

    /** Copies one file; a copy whose size differs from its source is refused */
    private static void copy(File from, File to) throws IOException {
        Files.copy(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
        if (to.length() != from.length()) throw new IOException("the copy is not complete: " + to.getName());
    }

    private static void deleteTree(File f) {
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteTree(k);
        }
        f.delete();
    }
}
