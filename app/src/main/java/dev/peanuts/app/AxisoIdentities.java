package dev.peanuts.app;

import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

import dev.peanuts.axiso.GameIdentity;
import dev.peanuts.axiso.LibraryIdentities;
import dev.peanuts.axiso.PortRegistry;

/**
 * Keeps the library's game identities in step with the library and the imported ports (Axiso 2.0, unified game
 * identity). A Switch title keeps its title ID; an Android port keeps its package name. Runs off the main thread on
 * a single worker; a failure is logged and nothing else changes.
 */
final class AxisoIdentities {
    private static final Executor BG = Executors.newSingleThreadExecutor(r -> new Thread(r, "axiso-identities"));

    private AxisoIdentities() {}

    /** Adds the library's games and the imported ports to library/identities.tsv; rows already there stay */
    static void sync(final Context c) {
        final List<Game> games = Game.load(c);
        final File root = AppStorage.root(c);
        BG.execute(() -> {
            try {
                List<GameIdentity> ids = new ArrayList<>();
                for (Game g : games) ids.add(GameIdentity.switchGame(g.titleId, g.name, ""));
                for (PortRegistry.Entry e : PortRegistry.load(root)) {
                    ids.add(GameIdentity.androidPort(e.packageName, e.label.isEmpty() ? e.packageName : e.label, e.versionName));
                }
                LibraryIdentities.sync(root, ids, System.currentTimeMillis());
            } catch (IOException | RuntimeException e) {
                android.util.Log.w("axiso", "identities: " + e);
            }
        });
    }
}
