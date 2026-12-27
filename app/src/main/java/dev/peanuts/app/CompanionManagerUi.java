package dev.peanuts.app;

import android.content.Context;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import dev.peanuts.axiso.CompanionLedger;
import dev.peanuts.settings.CompanionSection;
import dev.peanuts.ui.Sheet;

/**
 * Companion Manager (Axiso 2.0, Companion Manager): every companion installed in the app's companion folders, read by
 * CompanionLedger. Repair completes or rolls back a half-made update; Remove deletes one companion's files through the
 * existing companion installer, which refuses while its game runs. The list itself only reads the folders.
 */
final class CompanionManagerUi {
    private CompanionManagerUi() {}

    /** The companion roots of the library's games: the "peanuts" folder beside each pack, and the shared one */
    static List<File> roots(Context c) {
        Set<String> seen = new LinkedHashSet<>();
        List<File> out = new ArrayList<>();
        for (Game g : Game.load(c)) {
            File r = CompanionSection.root(g.packDir);
            if (r != null && seen.add(r.getAbsolutePath())) out.add(r);
        }
        File shared = new File(AppStorage.packs(c), "peanuts");
        if (seen.add(shared.getAbsolutePath())) out.add(shared);
        return out;
    }

    private static List<Game> games = new ArrayList<>();   // the library's games, for the companion's title names

    /** Settings › Help › Companion Manager */
    static void open(final MainActivity a) {
        final List<File> roots = roots(a);
        games = Game.load(a);
        new Thread(() -> {
            final List<CompanionLedger.Entry> list = CompanionLedger.scan(roots);
            a.runOnUiThread(() -> {
                if (a.isFinishing() || a.isDestroyed()) return;
                show(a, roots, list);
            });
        }, "axiso-companions").start();
    }

    private static void show(MainActivity a, List<File> roots, List<CompanionLedger.Entry> list) {
        if (list.isEmpty()) {
            StringBuilder where = new StringBuilder();
            for (File r : roots) {
                if (where.length() > 0) where.append("\n");
                where.append(r.getAbsolutePath());
            }
            Ui.explain(a, "Companion Manager", "No companion is installed in the app's companion folders yet. "
                                    + "Get one from a game's page, Game tab, Companion.",
                            "Folders checked:\n" + where)
                    .setPositiveButton("OK", null).show();
            return;
        }
        String[] labels = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            CompanionLedger.Entry e = list.get(i);
            labels[i] = title(e) + "\n" + e.folder + " · version " + e.version + (e.verified ? " · download checked" : " · download not checked");
        }
        final List<CompanionLedger.Entry> entries = list;
        new Sheet(a).setTitle("Companion Manager")
                .setItems(labels, (d, w) -> detail(a, entries.get(w)))
                .setNegativeButton("Close", null).show();
    }

    /** The game's name when the library has it, else the title ID */
    private static String title(CompanionLedger.Entry e) {
        for (Game g : games) {
            if (g.titleId.equalsIgnoreCase(e.titleId)) return g.name + " · " + e.titleId;
        }
        return e.titleId;
    }

    private static void detail(final MainActivity a, final CompanionLedger.Entry e) {
        String[] actions = {"Repair", "Remove companion…"};
        new Sheet(a).setTitle("Companion · " + e.titleId)
                .setMessage("Package: " + e.folder + "\nVersion: " + e.version + (e.verified ? " (download checked)" : " (download not checked)")
                        + "\nSize: " + SaveStore.size(e.bytes) + "\nFolder: " + e.dir.getAbsolutePath())
                .setItems(actions, (d, w) -> {
                    if (w == 0) repair(a, e);
                    else confirmRemove(a, e);
                })
                .setNegativeButton("Close", null).show();
    }

    private static void repair(final MainActivity a, final CompanionLedger.Entry e) {
        try {
            dev.peanuts.ui.CompanionPort.repair(e.root, e.folder, a);
        } catch (RuntimeException ex) {
            a.error("The companion could not be repaired: " + SaveManagerUi.msg(ex));
            return;
        }
        dev.peanuts.ui.Toasts.makeText(a, "Companion " + e.folder + ": a half-made update is put back.", Toast.LENGTH_LONG).show();
        open(a);
    }

    private static void confirmRemove(final MainActivity a, final CompanionLedger.Entry e) {
        Ui.confirmDanger(a, "Remove " + e.folder + "?",
                "The companion's files are deleted from " + e.root.getAbsolutePath() + ". The game and its saves stay. "
                        + "A game that is running keeps its companion until it stops.",
                "Remove", () -> {
                    try {
                        dev.peanuts.ui.CompanionPort.remove(e.root, e.folder, a);
                    } catch (IOException | RuntimeException ex) {
                        a.error("The companion was not removed: " + SaveManagerUi.msg(ex));
                        return;
                    }
                    dev.peanuts.ui.Toasts.makeText(a, e.folder + " removed.", Toast.LENGTH_LONG).show();
                    open(a);
                });
    }
}
