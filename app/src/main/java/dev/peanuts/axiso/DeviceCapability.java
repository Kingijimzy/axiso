package dev.peanuts.axiso;

/**
 * What this phone or handheld can do, as far as the app could read it. Every field has a "not known" value (empty text, 0,
 * false), so a phone that hides one value shows a dash there and nothing breaks. Pure Java: the Android side fills it in.
 */
public final class DeviceCapability {
    /** Market model name, e.g. "POCO F3" */
    public String model = "";
    /** Processor name, e.g. "Snapdragon 870" (or the SoC board name when only that is read) */
    public String soc = "";
    /** GPU renderer name, as Vulkan or the system reports it */
    public String gpu = "";
    /** Graphics driver version text, empty when not read */
    public String driver = "";
    /** The ABI the app runs as, e.g. "arm64-v8a" */
    public String abi = "";

    /** Android API level, e.g. 33 for Android 13; 0 when not read */
    public int androidApi;
    /** CPU cores; 0 when not read */
    public int cores;
    /** Total RAM in MB; 0 when not read */
    public int ramMb;
    /** Highest Vulkan version the device reports; 0.0 when Vulkan is not reported */
    public int vulkanMajor, vulkanMinor;
    /** Free space on the app's storage, in MB; -1 when not read */
    public int freeStorageMb = -1;
    /** Whether a graphics driver other than the system one is selected */
    public boolean customDriver;
    /** Whether a controller is connected now */
    public boolean controller;
    /** Whether thermal readings are readable on this device */
    public boolean thermal;

    /** RAM in whole GB, 0 when not read */
    public int ramGb() { return ramMb > 0 ? (ramMb + 511) / 1024 : 0; }

    public boolean vulkan() { return vulkanMajor >= 1; }

    public boolean arm64() { return "arm64-v8a".equals(abi); }
}
