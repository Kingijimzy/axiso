package dev.peanuts.app;

import dev.peanuts.axiso.EngineRouter;
import dev.peanuts.axiso.ExecutionAdapter;
import dev.peanuts.axiso.ExecutionAdapters;
import dev.peanuts.axiso.GameIdentity;

/**
 * The execution engines of this build, as the launcher sees them (Axiso 2.0, execution routing). Every start asks
 * {@link #route} first, so a game goes to the engine that is in this build or gets the reason it cannot start.
 * The engines themselves are the code already in the app: the Switch 1 native engine (host, packer, shaders).
 */
final class AxisoEngine {
    private static final ExecutionAdapters ENGINES = ExecutionAdapters.defaults();

    private AxisoEngine() {}

    /**
     * How this build can start this game now. The library holds Switch 1 games only; built is true when the game's
     * pack and shaders are present (the launcher checked them before the start).
     */
    static EngineRouter.Route route(Game g, boolean built) {
        Profile p = Profile.of(g.titleId);   // the profile this APK has, null when the build has none
        return EngineRouter.route(ENGINES, GameIdentity.switchGame(g.titleId, g.name, ""), p != null, built);
    }

    /** One line for Settings › About: each engine and its state in this build */
    static String summary() {
        StringBuilder b = new StringBuilder("Engines: ");
        boolean first = true;
        for (ExecutionAdapter a : ENGINES.all()) {
            if (!first) b.append(" · ");
            first = false;
            b.append(a.platform().label).append(": ").append(stateWord(a.state()));
        }
        return b.toString();
    }

    private static String stateWord(ExecutionAdapter.State s) {
        switch (s) {
            case READY: return "in this build";
            case NEEDS_SETUP: return "needs the game built first";
            case NOT_BUILT: return "not in this build yet";
            case UNAVAILABLE: return "not included";
            default: return "unknown";
        }
    }
}
