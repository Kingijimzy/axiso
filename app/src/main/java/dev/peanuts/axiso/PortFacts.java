package dev.peanuts.axiso;

import java.util.ArrayList;
import java.util.List;

/**
 * What the Port Doctor was told about one imported Android port (Axiso 2.0, Port Doctor). The Android side reads these facts
 * from the files and from PackageManager; this class is plain data so the rules can be tested without a phone.
 */
public final class PortFacts {
    /** The port APK's package name; empty when the file is not an Android package */
    public String packageName = "";
    public String versionName = "";
    public int versionCode;
    /** The port's minimum Android API, 0 when not known */
    public int minSdk;
    /** This device's Android API, 0 when not known */
    public int androidApi;
    /** Free space on the target storage in MB; -1 when not known */
    public int freeStorageMb = -1;

    /** Expected checksum of the imported file (any letter case); empty when no checksum is known */
    public String expectedHash = "";
    /** Checksum the app computed for the imported file; empty when not computed */
    public String actualHash = "";

    public long apkBytes;
    public long obbBytes;
    public long dataBytes;

    /** False when a zip test of the APK or of its data archive failed */
    public boolean archiveReadable = true;
    /** True when this port needs an OBB expansion file */
    public boolean obbRequired;
    /** True when the needed OBB file was found */
    public boolean obbPresent;
    /** True when the game-data folder for this port already exists */
    public boolean dataFolderPresent;

    /** ABIs the APK contains, as PackageManager reports them (e.g. "arm64-v8a", "armeabi-v7a") */
    public final List<String> apkAbis = new ArrayList<>();
    /** Split APK names that were imported (empty for a single APK) */
    public final List<String> splits = new ArrayList<>();
    /** Split APK names this port needs, filled from the recipe; empty when not known */
    public final List<String> requiredSplits = new ArrayList<>();

    /** The storage this port needs, in MB: its files plus 512 MB of headroom for saves, caches and rebuilds */
    public long neededMb() { return (apkBytes + obbBytes + dataBytes) / (1024L * 1024L) + 512L; }
}
