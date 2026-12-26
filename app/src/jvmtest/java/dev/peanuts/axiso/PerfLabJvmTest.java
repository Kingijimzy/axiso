package dev.peanuts.axiso;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * PerfLab and GameDoctor on a plain JVM: a setting is chosen only from measured runs, slow frames decide smoothness,
 * records carry only measured evidence, and the game doctor reports without changing anything.
 * tests/test_axiso_core.py compiles the package and runs this. Prints "ok" (and nothing else) on success.
 */
public final class PerfLabJvmTest {
    private PerfLabJvmTest() {}

    private static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    private static PerfLab.Run run(PerformanceProfile p, double avg, double median, double p99, boolean launch) {
        PerfLab.Run r = new PerfLab.Run();
        r.profile = p;
        r.avgFps = avg;
        r.medianMs = median;
        r.p99Ms = p99;
        r.launchPassed = launch;
        return r;
    }

    private static DeviceCapability device() {
        DeviceCapability d = new DeviceCapability();
        d.model = "POCO F3";
        d.soc = "Snapdragon 870";
        d.gpu = "Adreno 650";
        d.abi = "arm64-v8a";
        d.androidApi = 33;
        d.ramMb = 8192;
        return d;
    }

    public static void main(String[] args) throws Exception {
        perf();
        doctor();
        System.out.println("ok");
    }

    private static void perf() {
        // Nothing measured: no choice
        check(PerfLab.choose(null) == null, "null list has no choice");
        check(PerfLab.choose(Collections.<PerfLab.Run>emptyList()) == null, "empty list has no choice");
        PerfLab.Run empty = new PerfLab.Run();
        check(!empty.measured() && !empty.smooth(), "a run without numbers is not measured");
        check(PerfLab.choose(Collections.singletonList(empty)) == null, "an unmeasured run is never chosen");
        check(PerfLab.advice(Collections.singletonList(empty)).contains("No measured run"), "advice says nothing was measured: " + PerfLab.advice(Collections.singletonList(empty)));

        // Two smooth runs: the higher average FPS wins
        PerfLab.Run bal = run(PerformanceProfile.BALANCED, 30, 33.3, 40, true);
        PerfLab.Run perf = run(PerformanceProfile.PERFORMANCE, 45, 22.2, 30, true);
        List<PerfLab.Run> both = Arrays.asList(bal, perf);
        check(bal.measured() && bal.smooth(), "balanced is smooth");
        check(perf.measured() && perf.smooth(), "performance is smooth");
        check(PerfLab.choose(both) == perf, "the smooth run with more FPS wins");
        check(!PerfLab.advice(both).contains("PERFORMANCE") && PerfLab.advice(both).contains("Performance"), "advice names the profile: " + PerfLab.advice(both));
        check(PerfLab.advice(both).contains("45.0 fps"), "advice gives the measured FPS: " + PerfLab.advice(both));
        check(PerfLab.measured(both).size() == 2, "two measured runs");
        check(PerfLab.measured(Arrays.asList(bal, empty)).size() == 1, "the unmeasured run is dropped");

        // A fast but stuttering run does not beat a smooth one
        PerfLab.Run stutter = run(PerformanceProfile.MAXIMUM_GRAPHICS, 60, 16.7, 50, true);
        check(stutter.measured() && !stutter.smooth(), "p99 three times the median is not smooth");
        check(PerfLab.choose(Arrays.asList(stutter, bal)) == bal, "a smooth run beats a faster stuttering one");
        check(PerfLab.choose(Collections.singletonList(stutter)) == stutter, "with no smooth run the least stutter is kept");

        // With only stuttering runs: the lowest p99 wins
        PerfLab.Run stutter2 = run(PerformanceProfile.PERFORMANCE, 55, 18.2, 44, true);
        check(PerfLab.choose(Arrays.asList(stutter, stutter2)) == stutter2, "least stutter wins");
        String sad = PerfLab.advice(Arrays.asList(stutter, stutter2));
        check(sad.contains("No measured run was smooth") && sad.contains("44.0 ms"), "the advice says nothing was smooth: " + sad);
        // Exactly at the limit counts as smooth
        PerfLab.Run edge = run(PerformanceProfile.BALANCED, 30, 20, 40, true);
        check(edge.smooth(), "p99 at twice the median is smooth");
        PerfLab.Run over = run(PerformanceProfile.BALANCED, 30, 20, 40.01, true);
        check(!over.smooth(), "p99 over twice the median is not smooth");

        // Settings text and the compatibility record
        PerfLab.Run r = run(PerformanceProfile.BALANCED, 29.6, 33.4, 39.5, true);
        r.driver = "Turnip 27.0.0";
        r.resolutionScalePercent = 75;
        r.frameCapFps = 30;
        r.tempC = 41.5;
        check(r.settingsText().equals("Balanced, 75%, 30 fps cap, Turnip 27.0.0"), "settings text: " + r.settingsText());
        GameIdentity g = GameIdentity.switchGame("0100AAAA0000B000", "Sample Game", "1.0.0");
        CompatibilityRecord ok = PerfLab.record(r, g, device(), "tester");
        check(ok.status == Confidence.VERIFIED && ok.hasEvidence(), "a passed launch with numbers is VERIFIED with evidence");
        check(ok.avgFps == 30 && ok.frameTimeP99Ms == 39.5f && ok.tempC == 41.5f, "numbers are carried: " + ok.avgFps + " " + ok.frameTimeP99Ms + " " + ok.tempC);
        check(ok.gameKey.equals(g.key()) && ok.platform.equals("switch") && ok.deviceModel.equals("POCO F3"), "identity and device are carried");
        check(ok.graphics.equals("Balanced, 75%, 30 fps cap, Turnip 27.0.0"), "settings are carried: " + ok.graphics);
        CompatibilityBook book = new CompatibilityBook();
        book.add(ok);
        check(book.status(g.key(), "POCO") == Confidence.VERIFIED, "the record is accepted by the book");

        PerfLab.Run noLaunch = run(PerformanceProfile.BALANCED, 30, 33.3, 40, false);
        check(PerfLab.record(noLaunch, g, device(), "").status == Confidence.EXPERIMENTAL, "no launch test is never VERIFIED");
        CompatibilityRecord unmeasured = PerfLab.record(empty, g, device(), "");
        check(unmeasured.status == Confidence.EXPERIMENTAL && unmeasured.avgFps == 0 && unmeasured.frameTimeP99Ms == 0f, "unmeasured is EXPERIMENTAL with zeros");
        book.add(unmeasured);
        check(book.size() == 2, "an EXPERIMENTAL record is accepted");

        boolean threw = false;
        try { PerfLab.record(null, g, device(), ""); } catch (IllegalArgumentException e) { threw = true; }
        check(threw, "null run is refused");
        threw = false;
        try { PerfLab.record(r, null, device(), ""); } catch (IllegalArgumentException e) { threw = true; }
        check(threw, "null game is refused");
        threw = false;
        try { PerfLab.record(r, g, null, ""); } catch (IllegalArgumentException e) { threw = true; }
        check(threw, "null device is refused");
    }

    private static void doctor() throws Exception {
        ExecutionAdapters engines = ExecutionAdapters.defaults();
        GameIdentity sw = GameIdentity.switchGame("0100AAAA0000B000", "Sample Game", "1.0.0");

        // A built Switch game: OK, with the device notes as INFO
        EngineRouter.Route runRoute = EngineRouter.route(engines, sw, true, true);
        DeviceAdvisor.Recommendation advice = DeviceAdvisor.recommend(device());
        GameDoctor.Report ok = GameDoctor.check(runRoute, advice, null, null, null);
        check(ok.ok, "a runnable game with no faults is OK: " + ok.text());
        check(ok.of(Finding.Severity.ERROR).isEmpty(), "no error lines");
        check(ok.lines.get(0).text.contains("Switch native"), "the first line names the engine: " + ok.lines.get(0));
        check(ok.text().contains("Balanced"), "the device note is in the report: " + ok.text());
        check(ok.text().contains("OK") == false, "an OK line is INFO: " + ok.text());

        // A game that must be built: a warning, still OK
        GameDoctor.Report build = GameDoctor.check(EngineRouter.route(engines, sw, true, false), null, null, null, null);
        check(build.ok && build.of(Finding.Severity.WARNING).size() == 1, "needs-build is a warning, not an error: " + build.text());
        check(build.lines.get(0).text.contains("Build") && build.lines.get(0).text.contains("Play"), "the warning carries the next step: " + build.text());

        // An engine that is not built: an error that names what is missing
        GameIdentity port = GameIdentity.androidPort("com.example.port", "Port", "1.0");
        GameDoctor.Report noEngine = GameDoctor.check(EngineRouter.route(engines, port, true, true), null, null, null, null);
        check(!noEngine.ok && noEngine.of(Finding.Severity.ERROR).size() == 1, "a missing engine is an error: " + noEngine.text());
        check(noEngine.text().contains("A port APK"), "the error lists the requirements: " + noEngine.text());

        // Port findings keep their severity and fix
        PortFacts facts = new PortFacts();
        facts.packageName = "com.example.port";
        facts.obbRequired = true;
        facts.obbPresent = false;
        facts.minSdk = 31;
        facts.androidApi = 33;
        facts.freeStorageMb = 20000;
        facts.apkAbis.add("arm64-v8a");
        facts.expectedHash = "aa";
        facts.actualHash = "aa";
        facts.dataFolderPresent = true;
        List<Finding> findings = PortDoctor.diagnose(facts);
        GameDoctor.Report portReport = GameDoctor.check(null, null, findings, null, null);
        check(!portReport.ok, "a port with a missing OBB is not OK");
        check(portReport.of(Finding.Severity.ERROR).size() == 1, "one error: " + portReport.text());
        check(portReport.text().contains("OBB") && portReport.text().contains("Android/obb/"), "the fix is in the report: " + portReport.text());

        // Saves: empty vault is INFO; a damaged newest checkpoint is an ERROR
        Path tmp = Files.createTempDirectory("axiso-doctor");
        try {
            File save = tmp.resolve("save").toFile();
            check(save.mkdirs(), "save folder");
            Files.write(new File(save, "slot1.bin").toPath(), "data".getBytes(StandardCharsets.UTF_8));
            SaveGuardian guardian = new SaveGuardian(tmp.resolve("vault").toFile());
            String key = sw.storageKey();
            GameDoctor.Report noCp = GameDoctor.check(runRoute, null, null, guardian, key);
            check(noCp.ok && noCp.text().contains("No save checkpoint yet"), "empty vault is only INFO: " + noCp.text());
            File cp = guardian.checkpoint(key, save, "before boss");
            GameDoctor.Report good = GameDoctor.check(runRoute, null, null, guardian, key);
            check(good.ok && good.text().contains("verifies") && good.text().contains("1 checkpoint"), "a good checkpoint verifies: " + good.text());
            Files.write(new File(cp, "slot1.bin").toPath(), "tampered".getBytes(StandardCharsets.UTF_8));
            GameDoctor.Report bad = GameDoctor.check(runRoute, null, null, guardian, key);
            check(!bad.ok && bad.of(Finding.Severity.ERROR).size() == 1, "a damaged checkpoint is an ERROR: " + bad.text());
            check(bad.text().contains("damaged") && bad.text().contains("older checkpoint"), "the fix names an older checkpoint: " + bad.text());
            check(guardian.list(key).size() == 1, "the doctor changed nothing in the vault");
            check(new String(Files.readAllBytes(new File(save, "slot1.bin").toPath()), StandardCharsets.UTF_8).equals("data"), "the doctor changed nothing in the save folder");
        } finally {
            deleteTree(tmp.toFile());
        }

        // No game, no device: an empty but OK report
        GameDoctor.Report none = GameDoctor.check(null, null, null, null, null);
        check(none.ok && none.lines.isEmpty() && none.text().isEmpty(), "an empty report is OK");
    }

    private static void deleteTree(File f) {
        if (f == null) return;
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteTree(k);
        }
        f.delete();
    }
}
