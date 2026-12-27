package dev.peanuts.app;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;

import dev.peanuts.axiso.Benchmark;
import dev.peanuts.axiso.CompatibilityBook;
import dev.peanuts.axiso.CompatibilityExchange;
import dev.peanuts.axiso.CompatibilityRecord;
import dev.peanuts.axiso.Confidence;
import dev.peanuts.axiso.DeviceCapability;
import dev.peanuts.axiso.GameIdentity;
import dev.peanuts.axiso.PerfLab;
import dev.peanuts.axiso.Platform;
import dev.peanuts.ui.Sheet;

/**
 * Compatibility Center: the records of measured runs (CompatibilityBook), searched by game, best status first.
 * <ul>
 * <li>A record from a benchmark is VERIFIED when the run was measured and its input test passed; otherwise
 * EXPERIMENTAL.</li>
 * <li>Share writes the reports (one game, or all) into a file and hands it to the share sheet; Import takes another
 * player's report file and adds its records as COMMUNITY_TESTED at most. There is no Axiso server.</li>
 * </ul>
 */
final class CompatibilityUi {
    /** MainActivity's file picker for an imported report file */
    static final int PICK_IMPORT = 47;

    private CompatibilityUi() {}

    /** The book file under the app's storage: axiso/compatibility.tsv */
    static File bookFile(Context c) { return new File(new File(AppStorage.root(c), "axiso"), "compatibility.tsv"); }

    static CompatibilityBook load(Context c) throws IOException { return CompatibilityBook.load(bookFile(c).toPath()); }

    /** The Compatibility Center for one game key (empty: every game) */
    static void open(final MainActivity a, String gameKey) {
        CompatibilityBook book;
        try {
            book = load(a);
        } catch (IOException e) {
            a.error("The compatibility list cannot be read: " + e.getMessage());
            return;
        }
        final String key = gameKey == null ? "" : gameKey;
        final List<CompatibilityRecord> list = book.search(key, "");
        if (list.isEmpty()) {
            Ui.explain(a, "Compatibility Center",
                            (key.isEmpty() ? "No measured runs are recorded yet. Run a benchmark on a game's page to add the first one."
                                    : "No measured run of this game is recorded yet. Run a benchmark on its page to add one.")
                                    + " You can also import a report file from another player.",
                            bookFile(a).getPath())
                    .setPositiveButton("Import file…", (d, w) -> importPick(a))
                    .setNegativeButton("Close", null).show();
            return;
        }
        String[] labels = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            CompatibilityRecord r = list.get(i);
            labels[i] = statusWord(r.status) + " · " + r.deviceModel + "\n" + r.gameKey + " · " + r.avgFps + " fps · " + r.graphics;
        }
        new Sheet(a).setTitle(key.isEmpty() ? "Compatibility Center" : "Compatibility · " + key)
                .setItems(labels, (d, w) -> detail(a, list.get(w)))
                .setPositiveButton("Import file…", (d, w) -> importPick(a))
                .setNeutralButton("Share…", (d, w) -> share(a, key))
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

    /** Writes the reports of one game (empty: all games) into a share file and opens the share sheet */
    private static void share(MainActivity a, String key) {
        File out = new File(AxisoShare.dir(a), AxisoShare.name("axiso-reports-", key, ".tsv"));
        try {
            CompatibilityBook part = CompatibilityExchange.forSharing(load(a), key);
            if (part.size() == 0) {
                a.error("No measured run to share yet.");
                return;
            }
            out.getParentFile().mkdirs();
            part.save(out.toPath());
        } catch (IOException | RuntimeException e) {
            a.error("The report file could not be made: " + SaveManagerUi.msg(e));
            return;
        }
        AxisoShare.send(a, out, "text/tab-separated-values", "Axiso compatibility report", "Share the report file");
    }

    private static void importPick(MainActivity a) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        a.startActivityForResult(i, PICK_IMPORT);
    }

    /** MainActivity.onActivityResult: the picked report file; true when this answered the request */
    static boolean documentResult(final MainActivity a, int request, Intent data) {
        if (request != PICK_IMPORT) return false;
        if (data == null || data.getData() == null) return true;
        final Uri u = data.getData();
        new Thread(() -> {
            String err = null;
            int added = 0;
            final File tmp = new File(a.getCacheDir(), "axiso-report-import-" + System.nanoTime() + ".tsv");
            try (InputStream in = a.getContentResolver().openInputStream(u); FileOutputStream out = new FileOutputStream(tmp)) {
                if (in == null) throw new IOException("cannot open the picked file");
                byte[] b = new byte[1 << 16];
                int k;
                long total = 0;
                while ((k = in.read(b)) > 0) {
                    total += k;
                    if (total > CompatibilityExchange.MAX_BYTES) throw new IOException("the file is too large to be a compatibility report");
                    out.write(b, 0, k);
                }
                CompatibilityBook book = load(a);
                added = CompatibilityExchange.importFile(tmp.toPath(), book);
                book.save(bookFile(a).toPath());
            } catch (IOException | RuntimeException e) {
                err = SaveManagerUi.msg(e);
            } finally {
                try {
                    java.nio.file.Files.deleteIfExists(tmp.toPath());
                } catch (IOException ignored) { /* the cache copy stays */ }
            }
            final String fe = err;
            final int fn = added;
            a.runOnUiThread(() -> {
                if (a.isFinishing()) return;
                if (fe != null) {
                    a.error("The report file was not imported: " + fe);
                } else {
                    Ui.explain(a, "Reports imported",
                                    fn == 0 ? "The file held no report this phone did not have already."
                                            : fn + (fn == 1 ? " report was added as community tested." : " reports were added as community tested."),
                                    "A report from a file is community tested at most. Only a benchmark on this phone makes a verified record.")
                            .setPositiveButton("Compatibility Center", (d, w) -> open(a, ""))
                            .setNegativeButton("Close", null).show();
                }
            });
        }, "axiso-report-import").start();
        return true;
    }

    /** Adds the record of one benchmark result to the book; reads and writes the TSV file. VERIFIED only with the input test */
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
