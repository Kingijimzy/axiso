package dev.peanuts.axiso;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Benchmark: numbers from a measured run of one game, kept as a small tab-separated file (Axiso 2.0, Performance Center).
 * <ul>
 * <li>{@link #summarize} turns the host's one-second frame-rate windows into an average FPS, a median frame time and a
 *     p99 frame time (of the same one-second windows, not of single frames: the host publishes one window a second). A
 *     window with no frame (0) is not counted, and no window gives null.</li>
 * <li>A {@link Result} is one finished benchmark of one game with the settings it ran with; {@link Result#toRun()} makes
 *     a {@link PerfLab.Run} from it. An automatic run does not test input, so its launch test stays false and
 *     {@link PerfLab#record} makes it EXPERIMENTAL.</li>
 * <li>The game process writes one pending result when the run ends ({@link #writePending}); the launcher takes it on its
 *     next resume ({@link #takePending}), appends it to the game's run list ({@link #append}) and makes the record.</li>
 * </ul>
 * Pure Java: Axiso2JvmTest drives it.
 */
public final class Benchmark {
    public static final String PENDING = "axiso-benchmark-pending.tsv", RUNS = "axiso-benchmark-runs.tsv";
    /** Seconds of measured windows a benchmark takes, after the warm-up */
    public static final int DEFAULT_SECONDS = 30;
    /** Seconds at the start of the game that are not measured */
    public static final int WARMUP_SECONDS = 5;
    private static final String MAGIC = "axiso-benchmark";
    private static final int FORMAT = 2;
    private static final int FIELDS = 16;
    /** Format 1 rows (before the resolution preset was kept) have this many fields */
    private static final int FIELDS_V1 = 14;

    private Benchmark() {}

    /** The summary of measured one-second windows */
    public static final class Summary {
        public final int samples;
        public final double avgFps;
        public final double medianMs;
        public final double p99Ms;

        Summary(int samples, double avgFps, double medianMs, double p99Ms) {
            this.samples = samples;
            this.avgFps = avgFps;
            this.medianMs = medianMs;
            this.p99Ms = p99Ms;
        }

        /** One player sentence, e.g. "45.5 fps, median 20.0 ms, slowest second 50.0 ms" */
        public String text() {
            return String.format(Locale.ROOT, "%.1f fps, median %.1f ms, slowest second %.1f ms", avgFps, medianMs, p99Ms);
        }
    }

    /**
     * The summary of the given frame times in milliseconds, each one window. Values that are not positive are skipped.
     * Returns null when nothing was measured.
     */
    public static Summary summarize(float[] frameMs) {
        if (frameMs == null) return null;
        float[] v = new float[frameMs.length];
        int n = 0;
        for (float x : frameMs) if (x > 0 && !Float.isNaN(x) && !Float.isInfinite(x)) v[n++] = x;
        if (n == 0) return null;
        float[] sorted = Arrays.copyOf(v, n);
        Arrays.sort(sorted);
        double mean = 0;
        for (int i = 0; i < n; i++) mean += sorted[i];
        mean /= n;
        double median = (n % 2 == 1) ? sorted[n / 2] : ((double) sorted[n / 2 - 1] + sorted[n / 2]) / 2.0;
        int p99i = (int) Math.ceil(n * 0.99) - 1;
        if (p99i < 0) p99i = 0;
        if (p99i >= n) p99i = n - 1;
        return new Summary(n, 1000.0 / mean, median, sorted[p99i]);
    }

    /** One finished benchmark of one game, with the settings it ran with */
    public static final class Result {
        public String gameKey = "";
        public String titleId = "";
        public String gameName = "";
        public String profile = PerformanceProfile.CUSTOM.name();
        public String driver = "";
        public int scalePercent = 100;
        public int capFps;
        /** The resolution preset the run used; empty when the game has none or the run kept a plain percent scale */
        public String presetId = "", presetLabel = "";
        public double avgFps, medianMs, p99Ms, tempC;
        public int samples;
        public long when;
        public boolean launchPassed;

        /** The PerfLab run this result measured */
        public PerfLab.Run toRun() {
            PerfLab.Run r = new PerfLab.Run();
            try {
                r.profile = PerformanceProfile.valueOf(profile);
            } catch (RuntimeException e) {
                r.profile = PerformanceProfile.CUSTOM;
            }
            r.driver = driver == null ? "" : driver;
            r.resolutionScalePercent = scalePercent;
            r.resolutionLabel = presetLabel == null ? "" : presetLabel;
            r.frameCapFps = capFps;
            r.avgFps = avgFps;
            r.medianMs = medianMs;
            r.p99Ms = p99Ms;
            r.tempC = tempC;
            r.launchPassed = launchPassed;
            return r;
        }

        String line() {
            return Tsv.esc(gameKey) + "\t" + Tsv.esc(titleId) + "\t" + Tsv.esc(gameName) + "\t" + Tsv.esc(profile) + "\t"
                    + Tsv.esc(driver) + "\t" + scalePercent + "\t" + capFps + "\t" + avgFps + "\t" + medianMs + "\t" + p99Ms + "\t"
                    + tempC + "\t" + samples + "\t" + when + "\t" + (launchPassed ? "1" : "0") + "\t"
                    + Tsv.esc(presetId) + "\t" + Tsv.esc(presetLabel);
        }

        static Result parse(String line, int n) throws IOException {
            String[] f = line.split("\t", -1);
            if (f.length != FIELDS && f.length != FIELDS_V1) throw new IOException("bad benchmark row " + n + ": " + f.length + " fields");
            Result r = new Result();
            r.gameKey = Tsv.unesc(f[0]);
            r.titleId = Tsv.unesc(f[1]);
            r.gameName = Tsv.unesc(f[2]);
            r.profile = Tsv.unesc(f[3]);
            r.driver = Tsv.unesc(f[4]);
            r.scalePercent = (int) intOf(f[5], n);
            r.capFps = (int) intOf(f[6], n);
            r.avgFps = doubleOf(f[7], n);
            r.medianMs = doubleOf(f[8], n);
            r.p99Ms = doubleOf(f[9], n);
            r.tempC = doubleOf(f[10], n);
            r.samples = (int) intOf(f[11], n);
            r.when = intOf(f[12], n);
            r.launchPassed = "1".equals(f[13]);
            if (f.length >= FIELDS) {
                r.presetId = Tsv.unesc(f[14]);
                r.presetLabel = Tsv.unesc(f[15]);
            }
            return r;
        }

        private static long intOf(String s, int n) throws IOException {
            try {
                return Long.parseLong(s);
            } catch (NumberFormatException e) {
                throw new IOException("bad number on benchmark row " + n);
            }
        }

        private static double doubleOf(String s, int n) throws IOException {
            try {
                return Double.parseDouble(s);
            } catch (NumberFormatException e) {
                throw new IOException("bad number on benchmark row " + n);
            }
        }
    }

    /** A result from a summary without an input test: launchPassed stays false, so a record made from it is EXPERIMENTAL */
    public static Result result(GameIdentity game, String titleId, String name, String driver, int scalePercent, int capFps,
                                Summary s, long when) {
        return result(game, titleId, name, driver, "", "", scalePercent, capFps, s, when, false);
    }

    /**
     * A result of one benchmark run with the settings it used. launchPassed is true only when the run's input test
     * passed: the player tapped the game's input prompt and the game screen took the tap, or (in a future test) the
     * same was proven another way. Without it a record stays EXPERIMENTAL.
     */
    public static Result result(GameIdentity game, String titleId, String name, String driver, String presetId, String presetLabel,
                                int scalePercent, int capFps, Summary s, long when, boolean launchPassed) {
        if (game == null) throw new IllegalArgumentException("game is null");
        if (s == null) throw new IllegalArgumentException("summary is null");
        Result r = new Result();
        r.gameKey = game.key();
        r.titleId = titleId == null ? "" : titleId;
        r.gameName = name == null ? "" : name;
        r.driver = driver == null ? "" : driver;
        r.presetId = presetId == null ? "" : presetId;
        r.presetLabel = presetLabel == null ? "" : presetLabel;
        r.scalePercent = scalePercent;
        r.capFps = capFps;
        r.avgFps = s.avgFps;
        r.medianMs = s.medianMs;
        r.p99Ms = s.p99Ms;
        r.samples = s.samples;
        r.when = when;
        r.launchPassed = launchPassed;
        return r;
    }

    /** Writes one pending result into dir (the game process calls this at the end of a benchmark); the file is replaced as a whole */
    public static void writePending(File dir, Result r) throws IOException {
        if (dir == null) throw new IllegalArgumentException("dir is null");
        if (r == null) throw new IllegalArgumentException("result is null");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("cannot make " + dir);
        Path p = new File(dir, PENDING).toPath().toAbsolutePath();
        Path tmp = p.resolveSibling(p.getFileName().toString() + ".tmp");
        Files.write(tmp, (r.line() + "\n").getBytes(StandardCharsets.UTF_8));
        try {
            Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** Takes the pending result, if any, and removes the file; null when there is none or it cannot be read */
    public static Result takePending(File dir) {
        if (dir == null) return null;
        Path p = new File(dir, PENDING).toPath();
        if (!Files.exists(p)) return null;
        Result r = null;
        try {
            List<String> lines = Files.readAllLines(p, StandardCharsets.UTF_8);
            for (String line : lines) {
                if (line.isEmpty()) continue;
                try {
                    r = Result.parse(line, 1);
                } catch (IOException e) {
                    r = null;
                }
                break;
            }
        } catch (IOException e) {
            r = null;
        } finally {
            try {
                Files.deleteIfExists(p);
            } catch (IOException e) { /* the next run writes it again */ }
        }
        return r;
    }

    /** Adds a result to the run list file (made with its header when it is new) */
    public static void append(File file, Result r) throws IOException {
        if (file == null) throw new IllegalArgumentException("file is null");
        if (r == null) throw new IllegalArgumentException("result is null");
        Path p = file.toPath().toAbsolutePath();
        Path dir = p.getParent();
        if (dir != null && !Files.isDirectory(dir)) Files.createDirectories(dir);
        String text;
        if (!Files.exists(p) || Files.size(p) == 0) {
            text = MAGIC + "\t" + FORMAT + "\n" + r.line() + "\n";
            Files.write(p, text.getBytes(StandardCharsets.UTF_8));
        } else {
            text = r.line() + "\n";
            Files.write(p, text.getBytes(StandardCharsets.UTF_8), java.nio.file.StandardOpenOption.APPEND);
        }
    }

    /** The results in the run list (only gameKey when it is not empty); a missing file is an empty list, a damaged file an IOException */
    public static List<Result> load(File file, String gameKey) throws IOException {
        List<Result> out = new ArrayList<>();
        if (file == null) return out;
        Path p = file.toPath();
        if (!Files.exists(p)) return out;
        List<String> lines = Files.readAllLines(p, StandardCharsets.UTF_8);
        if (lines.isEmpty()) return out;
        String[] head = lines.get(0).split("\t", -1);
        if (head.length != 2 || !MAGIC.equals(head[0]) || !(String.valueOf(FORMAT).equals(head[1]) || "1".equals(head[1]))) {
            throw new IOException("not an Axiso benchmark list: " + p);   // format 1 (before the resolution preset) still reads
        }
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isEmpty()) continue;
            Result r = Result.parse(line, i + 1);
            if (gameKey == null || gameKey.isEmpty() || gameKey.equals(r.gameKey)) out.add(r);
        }
        return out;
    }
}
