package dev.peanuts.axiso;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Performance Lab: picks a setting from measured runs and never from a guess (Axiso 2.0, Adaptive Performance Engine).
 * <ul>
 * <li>A {@link Run} with a number that was not measured (0) is not used for a choice.</li>
 * <li>A run is smooth when its slow frames (p99) are at most {@link #SMOOTH_RATIO} times its median frame time.</li>
 * <li>{@link #choose} returns the smooth measured run with the highest average FPS; when no measured run is smooth, it
 *     returns the measured run with the lowest p99 (the least stutter). It returns null when nothing was measured.</li>
 * <li>{@link #record} makes a {@link CompatibilityRecord} from one run: VERIFIED only when the launch test passed and the
 *     numbers are there; otherwise EXPERIMENTAL. Nothing is called better without its measurement.</li>
 * </ul>
 * Pure Java: PerfLabJvmTest drives it.
 */
public final class PerfLab {
    /** A run is smooth when p99 frame time is at most this many times the median frame time */
    public static final double SMOOTH_RATIO = 2.0;

    private PerfLab() {}

    /** One measured run: one settings set on one device, with its numbers. A number that was not measured stays 0. */
    public static final class Run {
        public PerformanceProfile profile = PerformanceProfile.CUSTOM;
        /** The graphics driver in use, as the player reads it */
        public String driver = "";
        /** Render scale in percent of the panel; 100 = native panel */
        public int resolutionScalePercent = 100;
        /** The resolution preset the run used, in player words (e.g. "720p" or "Handheld"); empty for a plain percent scale */
        public String resolutionLabel = "";
        /** Frame rate cap in FPS; 0 = no cap */
        public int frameCapFps;
        public double avgFps;
        /** Median frame time in milliseconds */
        public double medianMs;
        /** 99th percentile frame time in milliseconds (the slow frames) */
        public double p99Ms;
        /** Highest temperature seen, in degrees C; 0 when not measured */
        public double tempC;
        /** Whether the launch test passed in this run: the game reached play, drew the picture and took input */
        public boolean launchPassed;

        /** Whether the numbers a choice needs were all measured */
        public boolean measured() { return avgFps > 0 && medianMs > 0 && p99Ms > 0; }

        /** Whether the measured run is smooth: slow frames at most SMOOTH_RATIO times the median frame time */
        public boolean smooth() { return measured() && p99Ms <= SMOOTH_RATIO * medianMs; }

        /** The settings in player words, e.g. "Balanced, 720p (100%), 30 fps cap, Turnip 27.0.0" */
        public String settingsText() {
            String cap = frameCapFps > 0 ? frameCapFps + " fps cap" : "no cap";
            String drv = driver == null || driver.isEmpty() ? "system driver" : driver;
            String res = resolutionLabel == null || resolutionLabel.isEmpty() ? resolutionScalePercent + "%" : resolutionLabel;
            return profile.label + ", " + res + ", " + cap + ", " + drv;
        }
    }

    /**
     * The run to keep from a set of measured runs, or null when none was measured. The smooth run with the highest
     * average FPS wins; when no run is smooth, the one with the lowest p99 frame time wins.
     */
    public static Run choose(List<Run> runs) {
        if (runs == null) return null;
        Run bestSmooth = null, leastStutter = null;
        for (Run r : runs) {
            if (r == null || !r.measured()) continue;
            if (leastStutter == null || r.p99Ms < leastStutter.p99Ms
                    || (r.p99Ms == leastStutter.p99Ms && r.avgFps > leastStutter.avgFps)) leastStutter = r;
            if (r.smooth() && (bestSmooth == null || r.avgFps > bestSmooth.avgFps
                    || (r.avgFps == bestSmooth.avgFps && r.p99Ms < bestSmooth.p99Ms))) bestSmooth = r;
        }
        return bestSmooth != null ? bestSmooth : leastStutter;
    }

    /** One text for the player about the chosen run; says plainly when nothing was measured or nothing was smooth */
    public static String advice(List<Run> runs) {
        Run r = choose(runs);
        if (r == null) return "No measured run yet, so no setting is chosen. Run the benchmark first.";
        String nums = String.format(Locale.ROOT, "%.1f fps, median %.1f ms, slow frames %.1f ms", r.avgFps, r.medianMs, r.p99Ms);
        if (r.smooth()) return "Best measured run: " + r.settingsText() + " (" + nums + ").";
        return "No measured run was smooth. The least stutter is " + r.settingsText() + " (" + nums + ").";
    }

    /**
     * A compatibility record made from one measured run. VERIFIED when the launch test passed and the run was measured
     * (the record then carries its evidence); EXPERIMENTAL otherwise.
     */
    public static CompatibilityRecord record(Run run, GameIdentity game, DeviceCapability device, String tester) {
        if (run == null) throw new IllegalArgumentException("run is null");
        if (game == null) throw new IllegalArgumentException("game is null");
        if (device == null) throw new IllegalArgumentException("device is null");
        CompatibilityRecord c = new CompatibilityRecord();
        c.gameKey = game.key();
        c.gameVersion = game.version;
        c.platform = game.platform.tag;
        c.deviceModel = device.model;
        c.soc = device.soc;
        c.gpu = device.gpu;
        c.driver = run.driver == null ? "" : run.driver;
        c.androidApi = device.androidApi;
        c.ramMb = device.ramMb;
        c.graphics = run.settingsText();
        c.tester = tester == null ? "" : tester;
        c.launchPassed = run.launchPassed;
        c.avgFps = run.measured() ? (int) Math.round(run.avgFps) : 0;
        c.frameTimeP99Ms = run.measured() ? (float) run.p99Ms : 0f;
        c.tempC = run.tempC > 0 ? (float) run.tempC : 0f;
        c.status = run.launchPassed && run.measured() ? Confidence.VERIFIED : Confidence.EXPERIMENTAL;
        return c;
    }

    /** The measured runs only, in the order given */
    public static List<Run> measured(List<Run> runs) {
        List<Run> out = new ArrayList<>();
        if (runs != null) for (Run r : runs) if (r != null && r.measured()) out.add(r);
        return out;
    }
}
