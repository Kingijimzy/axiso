package dev.peanuts.app;

import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import dev.peanuts.axiso.Benchmark;
import dev.peanuts.axiso.GameIdentity;
import dev.peanuts.axiso.PerfLab;
import dev.peanuts.ui.Sheet;

/**
 * Performance Center and the benchmark loop (Axiso 2.0, Adaptive Performance Engine). A benchmark starts the game with
 * its current settings and extra "axiso_benchmark"; GameActivity samples the host's frame rate once a second for 30
 * seconds after a 5 second warm-up, writes one pending result into files/axiso/ and stops the game. The launcher takes
 * the result on its next resume, adds it to the game's run list and to the Compatibility Center (EXPERIMENTAL), and
 * shows the best measured setting that PerfLab chooses from the game's runs.
 */
final class BenchmarkUi {
    private BenchmarkUi() {}

    /** The app's Axiso 2.0 files: pending benchmark, run list */
    static File dir(Context c) { return new File(AppStorage.root(c), "axiso"); }

    static File runsFile(Context c) { return new File(dir(c), Benchmark.RUNS); }

    /** Asks, then starts one benchmark of this game through the normal start path */
    static void run(MainActivity a, Game g) {
        if (Profile.of(g.titleId) == null) { a.error(g.name + " has no profile in this app: there is nothing to benchmark."); return; }
        Ui.explain(a, "Run benchmark · " + g.name,
                        "Axiso starts " + g.name + " with its current settings and measures " + Benchmark.DEFAULT_SECONDS + " seconds of frame rate after "
                                + Benchmark.WARMUP_SECONDS + " seconds of warm-up. The game stops by itself when the run is done. Do not use the controls during the run.",
                        "The run does not test the controls, so a record made from it is EXPERIMENTAL.\nSettings used: the game's current GPU driver, resolution and frame rate cap.")
                .setPositiveButton("Start", (d, w) -> a.benchmark(g))
                .setNegativeButton("Cancel", null).show();
    }

    /** MainActivity.onResume: takes a finished benchmark's pending result, saves it and shows the numbers */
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
                + (err != null ? "\nThe result could not be saved: " + err : "\nSaved to the Compatibility Center as EXPERIMENTAL (the controls were not tested).");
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
            b.append(r.toRun().settingsText()).append("\n  ")
                    .append(String.format(Locale.ROOT, "%.1f fps, median %.1f ms, slowest second %.1f ms", r.avgFps, r.medianMs, r.p99Ms)).append("\n");
        }
        if (results.isEmpty()) b.append("No measured run yet.\n");
        b.append("\n").append(PerfLab.advice(runs));
        Ui.explain(a, "Performance · " + g.name, b.toString(),
                        "A benchmark runs for " + Benchmark.DEFAULT_SECONDS + " seconds with the game's current settings and stops the game by itself. "
                                + "A setting is chosen only from measured runs; without an input test a record is EXPERIMENTAL.")
                .setPositiveButton("Run benchmark", (d, w) -> run(a, g))
                .setNegativeButton("Close", null).show();
    }
}
