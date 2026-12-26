package dev.peanuts.app;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Build;
import android.os.StatFs;
import android.view.InputDevice;

import java.io.File;

import dev.peanuts.axiso.DeviceCapability;

/**
 * The phone's side of the Axiso 2.0 device model: fills a {@link DeviceCapability} from what Android reports (Build,
 * ActivityManager, StatFs), the GLES renderer the launcher probed (GpuGl), the driver facts the readiness check kept
 * (Prefs) and the thermal zones. A value this phone does not give stays at its "not known" value, so the advice shows a
 * dash there instead of guessing.
 */
final class DeviceReader {
    private DeviceReader() {}

    /** This phone's capability record, for the default driver */
    static DeviceCapability read(Context c) { return read(c, ""); }

    /**
     * This phone's capability record.
     * @param titleId the game whose driver is in use, or null for the default driver
     */
    static DeviceCapability read(Context c, String titleId) {
        String game = titleId == null ? "" : titleId;
        DeviceCapability d = new DeviceCapability();
        d.model = SiteRules.model(Build.MANUFACTURER, Build.MODEL);
        d.soc = (Build.SOC_MANUFACTURER + " " + Build.SOC_MODEL).trim();
        String gpu = GpuGl.name();
        d.gpu = gpu == null ? "" : gpu;
        d.abi = Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "";
        d.androidApi = Build.VERSION.SDK_INT;
        d.cores = Runtime.getRuntime().availableProcessors();
        try {
            ActivityManager am = c.getSystemService(ActivityManager.class);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                d.ramMb = (int) (mi.totalMem / (1024L * 1024L));
            }
        } catch (RuntimeException e) { /* not read: the advice shows a dash */ }
        try {
            d.freeStorageMb = (int) (new StatFs(c.getFilesDir().getPath()).getAvailableBytes() / (1024L * 1024L));
        } catch (RuntimeException e) { /* not read */ }
        try {
            String driver = GpuHere.label(c, game);
            d.driver = driver == null ? "" : driver;
            d.customDriver = GpuDriver.selected(c, game) != null;
            String vk = Prefs.facts(c, Prefs.driverChoice(c, game)).getOrDefault("vk.api", "");
            String[] parts = vk.split("\\.");
            if (parts.length >= 1 && !parts[0].trim().isEmpty()) {
                d.vulkanMajor = Integer.parseInt(parts[0].trim());
                d.vulkanMinor = parts.length >= 2 ? Integer.parseInt(parts[1].trim()) : 0;
            }
        } catch (RuntimeException e) {
            d.vulkanMajor = 0;
            d.vulkanMinor = 0;
        }
        d.controller = hasGamepad();
        d.thermal = thermalZones(new File("/sys/class/thermal"));
        return d;
    }

    /** Whether a non-virtual gamepad is connected now */
    private static boolean hasGamepad() {
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (d != null && !d.isVirtual() && d.supportsSource(InputDevice.SOURCE_GAMEPAD)) return true;
        }
        return false;
    }

    /** Whether at least one thermal zone has a temperature file (the same layout SocZones reads) */
    private static boolean thermalZones(File dir) {
        File[] zones = dir.listFiles();
        if (zones == null) return false;
        for (File z : zones) if (z.isDirectory() && new File(z, "temp").isFile()) return true;
        return false;
    }
}
