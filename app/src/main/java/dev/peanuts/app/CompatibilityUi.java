package dev.peanuts.app;

import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Locale;

import dev.peanuts.axiso.Benchmark;
import dev.peanuts.axiso.CompatibilityBook;
import dev.peanuts.axiso.CompatibilityRecord;
import dev.peanuts.axiso.Confidence;
import dev.peanuts.axiso.DeviceCapability;
import dev.peanuts.axiso.GameIdentity;
import dev.peanuts.axiso.PerfLab;
import dev.peanuts.axiso.Platform;
import dev.peanuts.ui.Sheet;

/**
 * Compatibility Center: the records of measured runs (CompatibilityBook), searched by game, best status first. A record
 * from an automatic benchmark is EXPERIMENTAL, because the run did not test the controls.
 */
final class CompatibilityUi {
    private CompatibilityUi() {}

    /** The book file under the app's storage: axiso/compatibility.tsv */
    static File bookFile(Context c) { return new File(new File(AppStorage.root(c), "axiso"), "compatibility.tsv"); }

    static CompatibilityBook load(Context c) throws IOException { return CompatibilityBook.load(bookFile(c).toPath()); }

    /** The Compatibility Center for one game key (empty: every game) */
    static void open(MainActivity a, String gameKey) {
        CompatibilityBook book;
        try {
            book = load(a);
        } catch (IOException e) {
            a.error("The compatibility list cannot be read: " + e.getMessage());
            return;
        }
        String key = gameKey == null ? "" : gameKey;
        final List<CompatibilityRecord> list = book.search(key, "");
        if (list.isEmpty()) {
            Ui.explain(a, "Compatibility Center",
                    key.isEmpty() ? "No measured runs are recorded yet. Run a benchmark on a game's page to add the first one."
                            : "No measured run of this game is recorded yet. Run a benchmark on its page to add one.", bookFile(a).getPath())
                    .setPositiveButton("OK", null).show();
            return;
        }
        String[] labels = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            CompatibilityRecord r = list.get(i);
            labels[i] = statusWord(r.status) + " · " + r.deviceModel + "\n" + r.gameKey + " · " + r.avgFps + " fps · " + r.graphics;
        }
        new Sheet(a).setTitle(key.isEmpty() ? "Compatibility Center" : "Compatibility · " + key)
                .setItems(labels, (d, w) -> detail(a, list.get(w)))
                .setNegativeButton("Close", null).show();
    }

    /** The records of one game of the library */
    static void openForGame(MainActivity a, Game g) {
        open(a, GameIdentity.switchGame(g.titleId, g.name, "").key());
    }

    private static void detail(MainActivity a, CompatibilityRecord r) {
        StringBuilder b = new StringBuilder();
        b.append("Game: ").append(r.gameKey).append(r.gameVersion == null || r.gameVersion.isEmpty() ? "" : " " + r.gameVersion).append("\n");
        b.append("Device: ").append(r.deviceModel).append(r.soc == null || r.soc.isEmpty() ? "" : " · " + r.soc)
                .append(r.gpu == null || r.gpu.isEmpty() ? "" : " · " + r.gpu).append("\n");
        b.append("Android API: ").append(r.androidApi).append(" · RAM ").append(r.ramMb).append(" MB\n");
        b.append("Driver: ").append(r.driver == null || r.driver.isEmpty() ? "system driver" : r.driver).append("\n");
        b.append("Settings: ").append(r.graphics).append("\n");
        b.append(String.format(Locale.ROOT, "Measured: %d fps, slowest second %.1f ms", r.avgFps, r.frameTimeP99Ms));
        if (r.tempC > 0) b.append(String.format(Locale.ROOT, ", %.1f °C", r.tempC));
        b.append("\nInput test passed: ").append(r.launchPassed ? "yes" : "no");
        if (r.tester != null && !r.tester.isEmpty()) b.append("\nRecorded by: ").append(r.tester);
        if (r.issues != null && !r.issues.isEmpty()) b.append("\nNotes: ").append(r.issues);
        Ui.explain(a, "Run report", statusWord(r.status) + " for this game and device.", b.toString())
                .setPositiveButton("OK", null).show();
    }

    /** Adds the record of one benchmark result (EXPERIMENTAL) to the book; reads and writes the TSV file */
    static void addResult(Context c, Benchmark.Result r) throws IOException {
        GameIdentity game = new GameIdentity(Platform.SWITCH_NATIVE, r.titleId, r.gameName, "");
        DeviceCapability d = DeviceReader.read(c);
        CompatibilityRecord rec = PerfLab.record(r.toRun(), game, d, "Axiso benchmark");
        CompatibilityBook book = load(c);
        book.add(rec);
        book.save(bookFile(c).toPath());
    }

    private static String statusWord(Confidence c) {
        switch (c) {
            case VERIFIED: return "Verified";
            case COMMUNITY_TESTED: return "Community tested";
            case EXPERIMENTAL: return "Experimental";
            case UNTESTED: return "Untested";
            default: return "Incompatible";
        }
    }
}
