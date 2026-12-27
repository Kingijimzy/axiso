package dev.peanuts.axiso;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * PortRegistry and Benchmark on a plain JVM: the imported-port list keeps one row per package and never deletes files on a
 * remove; a benchmark summary comes only from measured windows, a pending result is taken once, and the run list keeps
 * one row a run. tests/test_axiso_core.py compiles the package and runs this. Prints "ok" (and nothing else) on success.
 */
public final class Axiso2JvmTest {
    private Axiso2JvmTest() {}

    private static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    private static void near(double a, double b, String what) { check(Math.abs(a - b) < 1e-6, what + " (got " + a + ")"); }

    public static void main(String[] args) throws Exception {
        registry();
        benchmark();
        System.out.println("ok");
    }

    private static void registry() throws IOException {
        Path tmp = Files.createTempDirectory("axiso-ports");
        File root = tmp.toFile();
        try {
            check(PortRegistry.load(root).isEmpty(), "a missing list is empty");
            PortRegistry.Entry a = new PortRegistry.Entry("com.example.game", "Example", "1.2", 12, 1000L, true, 2048L, 4096L);
            PortRegistry.add(root, a);
            PortRegistry.add(root, new PortRegistry.Entry("org.other.port", "Other", "2", 2, 2000L, false, 1L, 0L));
            check(PortRegistry.load(root).size() == 2, "two ports listed");
            check(PortRegistry.get(root, "com.example.game").ok, "first port keeps its state");
            PortRegistry.add(root, new PortRegistry.Entry("com.example.game", "Example 2", "1.3", 13, 3000L, false, 3072L, 4096L));
            List<PortRegistry.Entry> all = PortRegistry.load(root);
            check(all.size() == 2, "an added package replaces its row");
            PortRegistry.Entry e = PortRegistry.get(root, "com.example.game");
            check(e.versionCode == 13 && !e.ok && e.importedAt == 3000L, "the newer row wins");
            check(PortRegistry.remove(root, "org.other.port"), "remove reports the row went");
            check(!PortRegistry.remove(root, "org.other.port"), "a second remove finds nothing");
            check(PortRegistry.load(root).size() == 1 && PortRegistry.get(root, "org.other.port") == null, "the row is gone");
            boolean threw = false;
            try {
                PortRegistry.add(root, new PortRegistry.Entry("../bad", "", "", 0, 0L, false, 0L, 0L));
            } catch (IllegalArgumentException ex) {
                threw = true;
            }
            check(threw, "a package name that is not safe as a folder is refused");

            File list = PortRegistry.file(root);
            Files.write(list.toPath(), "not a list\n".getBytes(StandardCharsets.UTF_8));
            threw = false;
            try {
                PortRegistry.load(root);
            } catch (IOException ex) {
                threw = true;
            }
            check(threw, "a damaged list is refused");
        } finally {
            delete(tmp.toFile());
        }
    }

    private static void benchmark() throws IOException {
        check(Benchmark.summarize(new float[] {0, 0}) == null, "no measured window gives no summary");
        check(Benchmark.summarize(null) == null, "null gives no summary");
        Benchmark.Summary steady = Benchmark.summarize(new float[] {10, 10, 10, 0});
        check(steady != null && steady.samples == 3, "a zero window is skipped");
        near(steady.avgFps, 100.0, "100 fps from 10 ms windows");
        near(steady.medianMs, 10.0, "median frame time");
        near(steady.p99Ms, 10.0, "p99 frame time");
        Benchmark.Summary mixed = Benchmark.summarize(new float[] {20, 20, 10, 10, 50});
        near(mixed.avgFps, 1000.0 / 22.0, "average of the windows");
        near(mixed.medianMs, 20.0, "median of five windows");
        near(mixed.p99Ms, 50.0, "slowest window is p99 of five");
        float[] hundred = new float[100];
        for (int i = 0; i < 100; i++) hundred[i] = i + 1;
        Benchmark.Summary big = Benchmark.summarize(hundred);
        near(big.p99Ms, 99.0, "p99 of a hundred windows is the 99th");
        near(big.medianMs, 50.5, "median of a hundred windows");

        GameIdentity game = GameIdentity.switchGame("0100000000010000", "Test Game", "");
        Benchmark.Result r = Benchmark.result(game, "0100000000010000", "Test Game", "Turnip 27.0.0", 100, 60, mixed, 12345L);
        check(r.gameKey.equals("switch:0100000000010000"), "game key from the identity");
        check(!r.launchPassed, "an automatic run does not claim a passed input test");
        PerfLab.Run run = r.toRun();
        check(run.frameCapFps == 60 && run.driver.equals("Turnip 27.0.0"), "the run keeps the settings");
        near(run.avgFps, 1000.0 / 22.0, "the run keeps the measured average");
        DeviceCapability device = new DeviceCapability();
        device.model = "POCO F3";
        device.soc = "Snapdragon 870";
        device.gpu = "Adreno 650";
        device.abi = "arm64-v8a";
        device.androidApi = 33;
        device.ramMb = 8192;
        CompatibilityRecord rec = PerfLab.record(run, game, device, "Axiso benchmark");
        check(rec.status == Confidence.EXPERIMENTAL, "a record without an input test is EXPERIMENTAL");

        Path tmp = Files.createTempDirectory("axiso-bench");
        File dir = tmp.toFile();
        try {
            check(Benchmark.takePending(dir) == null, "no pending result at first");
            Benchmark.writePending(dir, r);
            check(new File(dir, Benchmark.PENDING).isFile(), "the pending file is made");
            Benchmark.Result p = Benchmark.takePending(dir);
            check(p != null && p.gameKey.equals(r.gameKey), "the pending result is read");
            check(Math.abs(p.avgFps - r.avgFps) < 1e-9 && p.when == 12345L && p.samples == 5, "every field survives the file");
            check(!new File(dir, Benchmark.PENDING).exists(), "the pending file is taken once");
            check(Benchmark.takePending(dir) == null, "a taken result is not read again");

            Files.createDirectories(dir.toPath());
            Files.write(new File(dir, Benchmark.PENDING).toPath(), "garbage\n".getBytes(StandardCharsets.UTF_8));
            check(Benchmark.takePending(dir) == null, "a damaged pending file gives no result");
            check(!new File(dir, Benchmark.PENDING).exists(), "and it is removed");

            File runs = new File(dir, Benchmark.RUNS);
            check(Benchmark.load(runs, "").isEmpty(), "a missing run list is empty");
            Benchmark.append(runs, r);
            Benchmark.Result other = Benchmark.result(GameIdentity.switchGame("0100000000020000", "Other", ""), "0100000000020000",
                    "Other", "system", 75, 30, steady, 23456L);
            Benchmark.append(runs, other);
            check(Benchmark.load(runs, "").size() == 2, "two runs are kept");
            List<Benchmark.Result> only = Benchmark.load(runs, "switch:0100000000010000");
            check(only.size() == 1 && only.get(0).gameKey.equals("switch:0100000000010000"), "the list filters by game");
            check(Benchmark.load(runs, "switch:0100000000020000").get(0).scalePercent == 75, "the other game's run is kept apart");
            Files.write(runs.toPath(), "bad header\n".getBytes(StandardCharsets.UTF_8));
            boolean threw = false;
            try {
                Benchmark.load(runs, "");
            } catch (IOException ex) {
                threw = true;
            }
            check(threw, "a damaged run list is refused");
        } finally {
            delete(tmp.toFile());
        }
    }

    private static void delete(File f) {
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) delete(k);
        }
        f.delete();
    }
}
