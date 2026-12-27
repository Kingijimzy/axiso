package dev.peanuts.app;

import android.content.Context;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import dev.peanuts.axiso.Benchmark;
import dev.peanuts.axiso.BenchmarkPlan;
import dev.peanuts.axiso.GameIdentity;
import dev.peanuts.axiso.PerfLab;
import dev.peanuts.ui.Sheet;

/**
 * Performance Center and the automatic benchmark loop (Axiso 2.0, Adaptive Performance Engine).
 * <ul>
 * <li>A benchmark plan runs the game up to three times, one after the other: with its current settings, with the
 * lowest Resolution preset it offers, and with the lowest frame rate cap it offers (only for a game on the frame limit
 * list). The player's own settings are put back as soon as each run's result arrives and when the plan ends.</li>
 * <li>Each run starts the game with extra "axiso_benchmark"; GameActivity samples the host's frame rate once a second
 * for 30 seconds after a 5 second warm-up, then asks for one tap on the game screen (the input test) for up to 20
 * seconds, writes one pending result into files/axiso/ and stops the game.</li>
 * <li>The launcher takes the result on its next resume, adds it to the game's run list and to the Compatibility Center
 * (VERIFIED when the run was measured and its input test passed, else EXPERIMENTAL), starts the next step or shows
 * the best setting that PerfLab chooses from the plan's runs.</li>
 * </ul>
 */
final class BenchmarkUi {
    private static List<BenchmarkPlan.Step> plan;   // the plan that runs now, null when none
    private static int planIndex;
    private static Game planGame;
    private static String savedPreset = "";         // the game's stored Resolution preset before the plan
    private static boolean savedCapOwn;             // whether the game had its own frame rate cap
    private static int savedCap;                    // that cap, when it had one
    private static final List<PerfLab.Run> planRuns = new ArrayList<>();

    private BenchmarkUi() {}

    /** The app's Axiso 2.0 files: pending benchmark, run list */
    static File dir(Context c) { return new File(AppStorage.root(c), "axiso"); }

    static File runsFile(Context c) { return new File(dir(c), Benchmark.RUNS); }

    /** The plan for one game: its current settings, the lowest Resolution preset, the lowest frame rate cap */
    static List<BenchmarkPlan.Step> planFor(Context c, Game g, Profile prof) {
        List<String[]> presets = new ArrayList<>();
        for (ResPresets.Preset p : ResPresets.presets(prof)) presets.add(new String[] {p.id, p.label});
        String currentPreset = Prefs.resolutionChoice(c, g.titleId);
        int currentCap = capFps(Prefs.fpsCap(c, g.titleId));
        List<Integer> caps = null;
        if (Prefs.limited(g.titleId)) {
            caps = new ArrayList<>();
            for (int v : FrameRateCaps.paceCaps(prof)) if (v >= 0) caps.add(capFps(v));
        }
        return BenchmarkPlan.build(currentPreset, presets, currentCap, caps);
    }

    /** A stored frame limit as FPS: 0 is 60 fps, a positive value is itself, Game owned or unknown is 0 (left out) */
    private static int capFps(int stored) { return stored == 0 ? 60 : Math.max(0, stored); }

    /** Asks, then starts the benchmark plan of this game through the normal start path */
    static void run(MainActivity a, Game g) {
        Profile prof = Profile.of(g.titleId);
        if (prof == null) { a.error(g.name + " has no profile in this app: there is nothing to benchmark."); return; }
        List<BenchmarkPlan.Step> steps = planFor(a, g, prof);
        Ui.explain(a, "Run benchmark · " + g.name,
                        "Axiso runs " + g.name + (steps.size() == 1 ? " once" : " " + steps.size() + " times, each with other settings")
                                + " and measures " + Benchmark.DEFAULT_SECONDS + " seconds of frame rate after " + Benchmark.WARMUP_SECONDS + " seconds of warm-up. The game stops by itself after each run.\n\n"
                                + BenchmarkPlan.text(steps),
                        "After each run the game asks for one tap: that input test lets a measured run count as verified. Without the tap the record stays experimental. "
                                + "The GPU driver is not changed. Your settings come back when the plan ends.")
                .setPositiveButton(steps.size() == 1 ? "Start" : "Start " + steps.size() + " runs", (d, w) -> start(a, g, steps))
                .setNegativeButton("Cancel", null).show();
    }

    private static void start(MainActivity a, Game g, List<BenchmarkPlan.Step> steps) {
        plan = steps;
        planIndex = 0;
        planGame = g;
        planRuns.clear();
        savedPreset = Prefs.resPreset(a, g.titleId);
        savedCapOwn = Prefs.ownFpsCap(a, g.titleId);
        savedCap = Prefs.fpsCap(a, g.titleId);
        apply(a, g);
        launchStep(a);
    }

    /** Applies the current step's settings for the game */
    private static void apply(Context c, Game g) {
        BenchmarkPlan.Step s = plan.get(planIndex);
        if (!s.presetId.isEmpty()) Prefs.resPreset(c, g.titleId, s.presetId);
        if (s.capFps != BenchmarkPlan.CURRENT_CAP) Prefs.fpsCap(c, g.titleId, s.capFps);
    }

    /** Puts the player's own settings back */
    private static void restore(MainActivity a) {
        if (planGame == null) return;
        Prefs.resPreset(a, planGame.titleId, savedPreset == null ? "" : savedPreset);
        Prefs.fpsCap(a, planGame.titleId, savedCapOwn ? savedCap : null);
    }

    private static boolean launchStep(MainActivity a) {
        if (plan == null || planGame == null || planIndex >= plan.size()) return false;
        BenchmarkPlan.Step s = plan.get(planIndex);
        a.benchmark(planGame, s.capFps, s.presetId, s.presetLabel);
        return true;
    }

    /** Stops a waiting plan and puts the player's settings back (Performance Center's Stop plan) */
    static void cancelPlan(MainActivity a) {
        if (plan == null) return;
        restore(a);
        plan = null;
        planGame = null;
        planRuns.clear();
        dev.peanuts.ui.Toasts.makeText(a, "Benchmark plan stopped. Your settings are back.", Toast.LENGTH_LONG).show();
    }

    /** MainActivity.onResume: takes a finished benchmark's pending result, saves it, continues the plan or shows the numbers */
    static void onResume(MainActivity a) {
        if (a.isFinishing()) return;
        Benchmark.Result r = Benchmark.takePending(dir(a));
        if (r == null) return;
        String err = null;
        try {
            Benchmark.append(runsFile(a), r);
            CompatibilityUi.addResult(a, r);
        } catch (IOException | RuntimeException e) {
            err = SaveManagerUi.msg(e);
        }
        if (plan != null && planGame != null && r.titleId.equalsIgnoreCase(planGame.titleId)) {
            planRuns.add(r.toRun());
            restore(a);   // the player's settings are back at once; the next step sets its own
            if (planIndex + 1 < plan.size()) {
                planIndex++;
                apply(a, planGame);
                dev.peanuts.ui.Toasts.makeText(a, "Run " + planIndex + " of " + plan.size() + " done. Starting the next run…", Toast.LENGTH_LONG).show();
                if (launchStep(a)) return;
                planIndex--;   // the next run could not start: the plan ends here
                restore(a);
            }
            List<PerfLab.Run> runs = new ArrayList<>(planRuns);
            String who = r.gameName.isEmpty() ? r.titleId : r.gameName;
            StringBuilder detail = new StringBuilder();
            for (int i = 0; i < plan.size() && i <= planIndex; i++) {
                PerfLab.Run got = i < runs.size() ? runs.get(i) : null;
                detail.append(plan.get(i).label()).append(": ");
                if (got == null) detail.append("no measured run\n");
                else detail.append(String.format(Locale.ROOT, "%.1f fps, median %.1f ms, slowest second %.1f ms", got.avgFps, got.medianMs, got.p99Ms))
                        .append(got.launchPassed ? " · input test passed\n" : " · no input test\n");
            }
            detail.append("\nDriver: ").append(r.driver.isEmpty() ? "system driver" : r.driver)
                    .append("\nRuns measured: ").append(runs.size())
                    .append(err != null ? "\nA result could not be saved: " + err
                            : "\nSaved to the Compatibility Center. A run with a passed input test is verified; any other is experimental.");
            plan = null;
            planGame = null;
            planRuns.clear();
            Ui.explain(a, "Benchmark result", who + ", " + runs.size() + (runs.size() == 1 ? " run\n\n" : " runs\n\n") + PerfLab.advice(runs), detail.toString())
                    .setPositiveButton("OK", null)
                    .setNeutralButton("Compatibility Center", (d, w) -> CompatibilityUi.open(a, r.gameKey)).show();
            return;
        }
        List<PerfLab.Run> runs = new ArrayList<>();
        try {
            for (Benchmark.Result x : Benchmark.load(runsFile(a), r.gameKey)) runs.add(x.toRun());
        } catch (IOException e) {
            err = err == null ? SaveManagerUi.msg(e) : err;
        }
        String who = r.gameName.isEmpty() ? r.titleId : r.gameName;
        String text = who + ": " + String.format(Locale.ROOT, "%.1f fps, median %.1f ms, slowest second %.1f ms", r.avgFps, r.medianMs, r.p99Ms)
                + "\n\n" + PerfLab.advice(runs);
        String detail = "Driver: " + (r.driver.isEmpty() ? "system driver" : r.driver)
                + "\nSettings: " + r.toRun().settingsText()
                + "\nOne-second windows measured: " + r.samples
                + "\nInput test: " + (r.launchPassed ? "passed" : "not passed")
                + (err != null ? "\nThe result could not be saved: " + err : r.launchPassed
                        ? "\nSaved to the Compatibility Center as VERIFIED."
                        : "\nSaved to the Compatibility Center as EXPERIMENTAL (the input test did not pass).");
        Ui.explain(a, "Benchmark result", text, detail)
                .setPositiveButton("OK", null)
                .setNeutralButton("Compatibility Center", (d, w) -> CompatibilityUi.open(a, r.gameKey)).show();
    }

    /** Settings › Help › Performance Center: pick a game, then see its runs and the chosen setting */
    static void openCenter(MainActivity a) {
        final List<Game> games = Game.load(a);
        if (games.isEmpty()) {
            Ui.explain(a, "Performance Center", "No games yet. Add a game, then run a benchmark from its Storage tab.", "")
                    .setPositiveButton("OK", null).show();
            return;
        }
        String[] labels = new String[games.size() + 1];
        for (int i = 0; i < games.size(); i++) labels[i] = games.get(i).name;
        labels[games.size()] = "All measured runs";
        new Sheet(a).setTitle("Performance Center")
                .setSingleChoiceItems(labels, -1, (d, w) -> {
                    d.dismiss();
                    if (w == games.size()) CompatibilityUi.open(a, "");
                    else runsFor(a, games.get(w));
                })
                .setNegativeButton("Close", null).show();
    }

    private static void runsFor(MainActivity a, Game g) {
        String key = GameIdentity.switchGame(g.titleId, g.name, "").key();
        List<Benchmark.Result> results;
        try {
            results = Benchmark.load(runsFile(a), key);
        } catch (IOException e) {
            a.error("The benchmark list cannot be read: " + e.getMessage());
            return;
        }
        List<PerfLab.Run> runs = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        for (int i = results.size() - 1; i >= 0; i--) {
            Benchmark.Result r = results.get(i);
            runs.add(r.toRun());
            b.append(r.toRun().settingsText()).append(r.launchPassed ? " · input test passed" : "").append("\n  ")
                    .append(String.format(Locale.ROOT, "%.1f fps, median %.1f ms, slowest second %.1f ms", r.avgFps, r.medianMs, r.p99Ms)).append("\n");
        }
        if (results.isEmpty()) b.append("No measured run yet.\n");
        boolean waiting = plan != null && planGame != null && planGame.titleId.equalsIgnoreCase(g.titleId);
        if (waiting) b.append("\nA benchmark plan waits for run ").append(planIndex + 1).append(" of ").append(plan.size()).append(": ").append(plan.get(planIndex).label()).append(".\n");
        b.append("\n").append(PerfLab.advice(runs));
        android.app.AlertDialog.Builder d = Ui.explain(a, "Performance · " + g.name, b.toString(),
                        "A benchmark runs for " + Benchmark.DEFAULT_SECONDS + " seconds with the game's current settings and stops the game by itself. "
                                + "A setting is chosen only from measured runs; a record is verified only when the run's input test passed.")
                .setPositiveButton("Run benchmark", (x, w) -> run(a, g))
                .setNegativeButton("Close", null);
        if (waiting) d.setNeutralButton("Stop plan", (x, w) -> { cancelPlan(a); runsFor(a, g); });
        d.show();
    }
}
