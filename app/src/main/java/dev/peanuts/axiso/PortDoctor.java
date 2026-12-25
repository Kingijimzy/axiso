package dev.peanuts.axiso;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Port Doctor: turns the facts of one imported Android port into findings with exact reasons and safe next steps
 * (Axiso 2.0, Port Doctor). It reports; it never deletes or moves a file itself. An installation is OK only when there is
 * no ERROR finding: a port whose APK installed is not called working here.
 * <ul>
 * <li>NOT_A_PORT_APK: no package name.</li>
 * <li>CORRUPT_ARCHIVE: the APK or a data archive failed the zip test.</li>
 * <li>NO_ARM64: the APK has code, but none for arm64-v8a.</li>
 * <li>MISSING_SPLIT: a split APK the recipe needs was not imported.</li>
 * <li>MISSING_OBB: the port needs an OBB file and it was not found.</li>
 * <li>HASH_MISMATCH: the computed checksum is not the expected one.</li>
 * <li>ANDROID_TOO_OLD: the port's minimum API is above this device's.</li>
 * <li>LOW_STORAGE: free space is below the port's need (its files plus 512 MB).</li>
 * </ul>
 * Pure Java: AxisoCoreJvmTest drives it.
 */
public final class PortDoctor {
    public static final String ABI_ARM64 = "arm64-v8a";
    /** Headroom added to a port's files when storage is checked, in MB */
    public static final int HEADROOM_MB = 512;

    private PortDoctor() {}

    public static List<Finding> diagnose(PortFacts f) {
        List<Finding> out = new ArrayList<>();
        boolean hasPackage = f.packageName != null && !f.packageName.isEmpty();
        if (!hasPackage) {
            out.add(new Finding(Finding.Severity.ERROR, "NOT_A_PORT_APK",
                    "This file is not an Android app package: no package name was found.",
                    "Pick the port's base APK file again."));
        }
        if (!f.archiveReadable) {
            out.add(new Finding(Finding.Severity.ERROR, "CORRUPT_ARCHIVE",
                    "The APK or its data archive is damaged and cannot be read.",
                    "Copy the file again from where you saved it, then import it again. Files already on the phone are not changed."));
        }
        if (!f.apkAbis.isEmpty()) {
            boolean arm64 = false;
            for (String abi : f.apkAbis) if (ABI_ARM64.equals(abi)) arm64 = true;
            if (!arm64) {
                out.add(new Finding(Finding.Severity.ERROR, "NO_ARM64",
                        "This APK has no arm64-v8a code (it has: " + String.join(", ", f.apkAbis) + "). This app runs 64-bit ARM code only.",
                        "Use an arm64-v8a build of this port."));
            }
        }
        List<String> missing = new ArrayList<>();
        for (String s : f.requiredSplits) if (!f.splits.contains(s)) missing.add(s);
        if (!missing.isEmpty()) {
            out.add(new Finding(Finding.Severity.ERROR, "MISSING_SPLIT",
                    "Split APKs are missing: " + String.join(", ", missing) + ".",
                    "Import the complete set of split APKs of this port together. The base APK alone does not hold all of its code."));
        }
        if (f.obbRequired && !f.obbPresent) {
            String pkg = hasPackage ? f.packageName : "<package>";
            out.add(new Finding(Finding.Severity.ERROR, "MISSING_OBB",
                    "This port needs its OBB expansion data, and it was not found.",
                    "Import the OBB file of this port, or copy its Android/obb/" + pkg + " folder, then check again."));
        }
        String expected = f.expectedHash == null ? "" : f.expectedHash;
        String actual = f.actualHash == null ? "" : f.actualHash;
        if (!expected.isEmpty() && !actual.isEmpty() && !expected.equalsIgnoreCase(actual)) {
            out.add(new Finding(Finding.Severity.ERROR, "HASH_MISMATCH",
                    "The file's checksum is not the expected one: it is not the copy this port expects, or it is damaged.",
                    "Import the original file again. A partial copy or a different game version gives this result."));
        } else if (expected.isEmpty()) {
            out.add(new Finding(Finding.Severity.INFO, "NO_HASH",
                    "No expected checksum is known for this file, so its integrity cannot be checked.",
                    "Nothing to do. The other checks still ran."));
        }
        if (f.minSdk > 0 && f.androidApi > 0 && f.minSdk > f.androidApi) {
            out.add(new Finding(Finding.Severity.ERROR, "ANDROID_TOO_OLD",
                    "This port needs Android API " + f.minSdk + " or newer; this device has API " + f.androidApi + ".",
                    "Use a build of the port made for this Android version, or a newer device."));
        }
        if (f.freeStorageMb >= 0) {
            long need = f.neededMb();
            if (f.freeStorageMb < need) {
                out.add(new Finding(Finding.Severity.ERROR, "LOW_STORAGE",
                        String.format(Locale.ROOT, "Not enough free storage: this port needs about %d MB and %d MB is free (%d MB short).",
                                need, f.freeStorageMb, need - f.freeStorageMb),
                        "Free space in Settings > Library > Storage, then check again."));
            }
        }
        if (!f.dataFolderPresent) {
            out.add(new Finding(Finding.Severity.INFO, "NO_DATA_FOLDER",
                    "No game-data folder was found for this port yet.",
                    "Import the game data with the port's importer. A port can also make the folder on its first start."));
        }
        return out;
    }

    /** Only the ERROR findings */
    public static List<Finding> errors(List<Finding> findings) {
        List<Finding> out = new ArrayList<>();
        for (Finding x : findings) if (x.severity == Finding.Severity.ERROR) out.add(x);
        return out;
    }

    /** Whether the port can be set up: no ERROR finding (INFO and WARNING stay in the report) */
    public static boolean ok(List<Finding> findings) { return errors(findings).isEmpty(); }
}
