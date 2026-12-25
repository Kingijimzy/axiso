package dev.peanuts.axiso;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A conservative first recommendation from the device alone (Axiso 2.0, Autopilot's first step). It never claims a setting
 * is verified: a recommendation built here is UNTESTED until a {@link CompatibilityRecord} for the same game and device says
 * otherwise. It also never picks Performance or Maximum Graphics on its own: a player raises a profile after a benchmark on
 * the device. Pure Java: AxisoCoreJvmTest drives it.
 */
public final class DeviceAdvisor {
    private DeviceAdvisor() {}

    /** A starting profile, how much it is worth, and the reasons in player words */
    public static final class Recommendation {
        public final PerformanceProfile profile;
        public final Confidence confidence;
        public final List<String> notes;

        Recommendation(PerformanceProfile profile, Confidence confidence, List<String> notes) {
            this.profile = profile;
            this.confidence = confidence;
            this.notes = Collections.unmodifiableList(new ArrayList<>(notes));
        }
    }

    /** Free storage below this many MB is called out */
    public static final int LOW_STORAGE_MB = 2048;

    /** Under this much RAM the advice is Battery Saver */
    public static final int SMALL_RAM_MB = 4096;

    /** Under this much RAM the advice is Balanced (Battery Saver is still the player's choice) */
    public static final int MID_RAM_MB = 6144;

    public static Recommendation recommend(DeviceCapability d) {
        List<String> notes = new ArrayList<>();
        PerformanceProfile profile;
        if (d.ramMb > 0 && d.ramMb < SMALL_RAM_MB) {
            profile = PerformanceProfile.BATTERY_SAVER;
            notes.add("Less than 4 GB of RAM: start at Battery Saver.");
        } else if (d.ramMb > 0 && d.ramMb < MID_RAM_MB) {
            profile = PerformanceProfile.BALANCED;
            notes.add("Under 6 GB of RAM: start at Balanced.");
        } else {
            profile = PerformanceProfile.BALANCED;
            notes.add("Start at Balanced. Raise it only after a benchmark on this device.");
        }
        if (d.freeStorageMb >= 0 && d.freeStorageMb < LOW_STORAGE_MB) {
            notes.add("Less than 2 GB of free storage: free some space before building.");
        }
        if (!d.vulkan()) {
            notes.add("Vulkan is not reported: native game graphics need a Vulkan driver.");
        }
        if (!d.arm64()) {
            notes.add("This app is built for arm64-v8a only.");
        }
        if (!d.thermal) {
            notes.add("This device gives no thermal readings: throttling cannot be detected here.");
        }
        return new Recommendation(profile, Confidence.UNTESTED, notes);
    }
}
