package dev.peanuts.axiso;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * PortProbe and PortInstaller on a plain JVM with made-up APK files: the zip test, ABIs, splits, OBB, checksum,
 * the Port Doctor findings and the managed import copy. tests/test_axiso_core.py compiles the package and runs this.
 * Prints "ok" (and nothing else) on success.
 */
public final class PortProbeJvmTest {
    private PortProbeJvmTest() {}

    public static void main(String[] args) throws Exception {
        File tmp = Files.createTempDirectory("axiso-port").toFile();
        try {
            run(tmp);
        } finally {
            deleteTree(tmp);
        }
        System.out.println("ok");
    }

    private static void run(File tmp) throws Exception {
        // Package names: safe ones only can become a folder name
        check(PortProbe.validPackage("com.example.port"), "a normal package name is valid");
        check(!PortProbe.validPackage(""), "empty package is refused");
        check(!PortProbe.validPackage("../evil"), "a path is refused");
        check(!PortProbe.validPackage("a/b"), "a slash is refused");
        check(!PortProbe.validPackage("a..b"), "a double dot is refused");
        check(!PortProbe.validPackage(".hidden"), "a leading dot is refused");
        check(PortInstaller.portDir(new File(tmp, "lib"), "../evil") == null, "no folder for an unsafe package");

        File base = makeZip(new File(tmp, "port-base.apk"), "AndroidManifest.xml", "classes.dex", "lib/arm64-v8a/libgame.so");
        File split = makeZip(new File(tmp, "config.arm64_v8a.apk"), "lib/arm64-v8a/libextra.so");
        File armOnly = makeZip(new File(tmp, "old-arm.apk"), "lib/armeabi-v7a/libgame.so");
        File corrupt = new File(tmp, "bad.apk");
        Files.write(corrupt.toPath(), "this is not a zip".getBytes(StandardCharsets.UTF_8));
        File obbFolder = new File(tmp, "Android/obb/com.example.port");
        writeFile(new File(obbFolder, "main.1.com.example.port.obb"), "obbdata");
        File dataFolder = new File(tmp, "data");
        writeFile(new File(dataFolder, "saves/slot1.sav"), "save");

        PortProbe.Info info = new PortProbe.Info();
        info.packageName = "com.example.port";
        info.versionName = "1.0";
        info.versionCode = 7;
        info.minSdk = 31;
        info.expectedHash = PortProbe.sha256(base);
        info.requiredSplits.add("config.arm64_v8a.apk");
        info.obbRequired = true;

        // A complete, readable port: no ERROR finding
        PortFacts f = PortProbe.facts(base, Arrays.asList(split), obbFolder, dataFolder, info, 34, 8192);
        check(f.packageName.equals("com.example.port") && f.versionCode == 7 && f.minSdk == 31, "package details are kept");
        check(f.archiveReadable, "readable zips pass the archive test");
        check(f.apkAbis.equals(Arrays.asList("arm64-v8a")), "the APK's arm64 code is found: " + f.apkAbis);
        check(f.splits.equals(Arrays.asList("config.arm64_v8a.apk")), "the split name is kept: " + f.splits);
        check(f.apkBytes == base.length() + split.length(), "the base and split sizes are added");
        check(f.obbPresent && f.obbBytes == 7, "the OBB file is found and measured");
        check(f.dataFolderPresent && f.dataBytes == 4, "the game-data folder is found and measured");
        check(f.actualHash.equalsIgnoreCase(info.expectedHash), "the checksum is computed when one is expected");
        List<Finding> findings = PortDoctor.diagnose(f);
        check(PortDoctor.ok(findings), "the complete port has no error: " + findings);

        // A single APK with only 32-bit code
        PortFacts arm = PortProbe.facts(armOnly, null, null, null, null, 34, 8192);
        check(arm.apkAbis.equals(Arrays.asList("armeabi-v7a")), "the arm-only APK's ABI is found");
        check(arm.archiveReadable, "the arm-only APK is readable");
        List<Finding> armFindings = PortDoctor.diagnose(arm);
        check(has(armFindings, "NO_ARM64"), "an APK without arm64-v8a code is an error");
        check(has(armFindings, "NO_HASH"), "without an expected checksum the report says so");
        check(has(armFindings, "NO_DATA_FOLDER"), "without a data folder the report says so");

        // A damaged APK
        PortFacts bad = PortProbe.facts(corrupt, null, null, null, null, 34, 8192);
        check(!bad.archiveReadable, "a file that is not a zip fails the archive test");
        check(has(PortDoctor.diagnose(bad), "CORRUPT_ARCHIVE"), "a damaged APK is an error");
        check(has(PortDoctor.diagnose(bad), "NOT_A_PORT_APK"), "a file without package details is not a port APK");

        // A damaged split APK fails the archive test too
        PortFacts badSplit = PortProbe.facts(base, Arrays.asList(corrupt), obbFolder, dataFolder, info, 34, 8192);
        check(!badSplit.archiveReadable, "a damaged split fails the archive test");

        // Missing OBB, missing split, wrong checksum, old Android, low storage
        info.requiredSplits.add("config.x86_64.apk");
        PortFacts shortFacts = PortProbe.facts(base, Arrays.asList(split), new File(tmp, "no-obb"), null, info, 30, 100);
        List<Finding> shortFindings = PortDoctor.diagnose(shortFacts);
        check(has(shortFindings, "MISSING_OBB"), "a required OBB that is not there is an error");
        check(has(shortFindings, "MISSING_SPLIT"), "a required split that is not there is an error");
        check(has(shortFindings, "LOW_STORAGE"), "too little free storage is an error");
        check(has(shortFindings, "NO_DATA_FOLDER"), "a missing data folder stays INFO");
        info.requiredSplits.remove("config.x86_64.apk");
        info.expectedHash = "00ff";
        info.minSdk = 99;
        PortFacts wrong = PortProbe.facts(base, Arrays.asList(split), obbFolder, dataFolder, info, 34, 8192);
        List<Finding> wrongFindings = PortDoctor.diagnose(wrong);
        check(has(wrongFindings, "HASH_MISMATCH"), "a different checksum is an error");
        check(has(wrongFindings, "ANDROID_TOO_OLD"), "a higher minimum Android API is an error");
        info.expectedHash = PortProbe.sha256(base);
        info.minSdk = 31;

        // helpers on missing folders
        check(PortProbe.bytesUnder(null) == 0 && !PortProbe.hasFiles(null), "no folder means nothing inside");
        check(PortProbe.obbFiles(new File(tmp, "no-obb")).isEmpty(), "no OBB folder means no OBB files");

        // The managed import: copies base, split and OBB; the source files stay
        File lib = new File(tmp, "library");
        PortFacts installed = PortInstaller.install(lib, base, Arrays.asList(split), obbFolder, info, 34, 8192);
        File port = PortInstaller.portDir(lib, "com.example.port");
        check(port != null && new File(port, "apk/base.apk").isFile(), "the base APK is in the managed folder");
        check(new File(port, "apk/config.arm64_v8a.apk").isFile(), "the split APK is in the managed folder");
        check(new File(port, "obb/main.1.com.example.port.obb").isFile(), "the OBB file is in the managed folder");
        check(base.isFile() && split.isFile(), "the player's files are still there");
        check(PortProbe.sha256(new File(port, "apk/base.apk")).equals(PortProbe.sha256(base)), "the copied base APK matches the source");
        check(installed.archiveReadable && installed.apkAbis.equals(Arrays.asList("arm64-v8a")), "the managed copy passes the archive test and ABI check");
        check(installed.splits.equals(Arrays.asList("config.arm64_v8a.apk")), "the managed copy has its split");
        check(installed.obbPresent && installed.obbBytes == 7, "the managed copy has its OBB");
        check(installed.actualHash.equalsIgnoreCase(info.expectedHash), "the managed copy's checksum matches");
        check(PortDoctor.ok(PortDoctor.diagnose(installed)), "the managed import has no error: " + PortDoctor.diagnose(installed));
        PortFacts scanned = PortInstaller.scan(lib, "com.example.port", info, 34, 8192);
        check(scanned.archiveReadable && scanned.apkAbis.equals(Arrays.asList("arm64-v8a")), "scan reports the same archive facts");
        check(scanned.obbPresent && scanned.splits.size() == 1, "scan reports the same files");

        // A failed import leaves the earlier managed copy as it was and no staging folder
        boolean threw = false;
        try {
            PortInstaller.install(lib, base, Arrays.asList(new File(tmp, "missing-split.apk")), obbFolder, info, 34, 8192);
        } catch (IOException e) {
            threw = true;
        }
        check(threw, "a missing split file fails the import");
        PortFacts after = PortInstaller.scan(lib, "com.example.port", info, 34, 8192);
        check(after.archiveReadable && after.splits.size() == 1 && after.obbPresent, "a failed import keeps the earlier copy");
        check(noTemps(new File(lib, "ports")), "no staging or old folder is left");

        // A second complete import replaces the first: its files are gone
        PortProbe.Info second = new PortProbe.Info();
        second.packageName = "com.example.port";
        PortFacts replaced = PortInstaller.install(lib, armOnly, null, null, second, 34, 8192);
        check(replaced.apkAbis.equals(Arrays.asList("armeabi-v7a")) && replaced.splits.isEmpty(), "the second import replaced the first");
        check(!replaced.obbPresent, "the second import has no OBB");
        check(replaced.actualHash.isEmpty(), "no checksum is computed without an expected one");
        check(!new File(port, "apk/config.arm64_v8a.apk").exists(), "the old split is gone from the managed folder");
        check(noTemps(new File(lib, "ports")), "still no staging or old folder");

        // An invalid package or a missing base APK is refused
        PortProbe.Info badPkg = new PortProbe.Info();
        badPkg.packageName = "../evil";
        threw = false;
        try {
            PortInstaller.install(lib, base, null, null, badPkg, 34, 8192);
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        check(threw, "an unsafe package name is refused");
        threw = false;
        try {
            PortInstaller.install(lib, new File(tmp, "no-such.apk"), null, null, second, 34, 8192);
        } catch (IOException e) {
            threw = true;
        }
        check(threw, "a missing base APK is refused");
        check(noTemps(new File(lib, "ports")), "a refused import leaves no folder");
    }

    private static boolean has(List<Finding> findings, String code) {
        for (Finding f : findings) if (code.equals(f.code)) return true;
        return false;
    }

    private static boolean noTemps(File ports) {
        File[] kids = ports.listFiles();
        if (kids == null) return true;
        for (File k : kids) if (k.getName().startsWith(".staging-") || k.getName().startsWith(".old-")) return false;
        return true;
    }

    private static File makeZip(File file, String... entries) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) throw new IOException("cannot make " + parent);
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(file))) {
            for (String name : entries) {
                z.putNextEntry(new ZipEntry(name));
                z.write(("made up for the test: " + name).getBytes(StandardCharsets.UTF_8));
                z.closeEntry();
            }
        }
        return file;
    }

    private static void writeFile(File file, String text) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) throw new IOException("cannot make " + parent);
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    private static void deleteTree(File f) {
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteTree(k);
        }
        f.delete();
    }

    private static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
}
