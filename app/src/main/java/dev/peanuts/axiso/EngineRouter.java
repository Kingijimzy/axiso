package dev.peanuts.axiso;

import java.util.ArrayList;
import java.util.List;

/**
 * Routes one game to the engine that runs it (Axiso 2.0, execution routing). The launcher asks this class at every start:
 * the verdict says whether the game starts now, must be built on the phone first, or has no engine in this build. The
 * router only decides; the engine itself does the run. Pure Java: EngineRouterJvmTest drives it.
 */
public final class EngineRouter {
    public enum Verdict {
        /** The game's engine is in this build and the game can start now */
        RUN,
        /** The engine is in this build; the game must be built (prepared) on the phone first */
        NEEDS_BUILD,
        /** No engine in this build runs this game (the build lacks its profile, or the platform has no engine) */
        NOT_SUPPORTED,
        /** The engine for this platform is planned and is not in this build yet */
        ENGINE_NOT_BUILT,
        /** The engine cannot be in this app (another app supplies it) */
        ENGINE_UNAVAILABLE
    }

    /** The router's answer for one game; {@link #verdict} says what happens, the text says why and what to do next */
    public static final class Route {
        public final Verdict verdict;
        public final Platform platform;
        /** The engine that runs the game, as the player reads it; empty when none */
        public final String engine;
        public final String reason;
        public final String nextStep;

        Route(Verdict verdict, Platform platform, String engine, String reason, String nextStep) {
            this.verdict = verdict;
            this.platform = platform;
            this.engine = engine;
            this.reason = reason;
            this.nextStep = nextStep;
        }

        /** Whether the start goes on to the engine now */
        public boolean canRun() { return verdict == Verdict.RUN; }

        /** The reason and the next step as one text; the reason alone when there is no next step */
        public String text() { return nextStep.isEmpty() ? reason : reason + " " + nextStep; }

        @Override public String toString() { return verdict + " " + platform.tag + ": " + text(); }
    }

    private EngineRouter() {}

    /**
     * The route for one game.
     * @param engines this build's engines
     * @param game the game, with its platform and its own id
     * @param inBuild the engine has this game (for the Switch engine: the profile is in this APK)
     * @param built the game's pack is made and can start (for the Switch engine: Prepare ran and the shaders are present)
     */
    public static Route route(ExecutionAdapters engines, GameIdentity game, boolean inBuild, boolean built) {
        if (engines == null) throw new IllegalArgumentException("engines is null");
        if (game == null) throw new IllegalArgumentException("game is null");
        ExecutionAdapter a = engines.get(game.platform);
        String who = game.name == null || game.name.isEmpty() ? game.id : game.name;
        if (a == null) {
            return new Route(Verdict.NOT_SUPPORTED, game.platform, "",
                    "No engine in this build is registered for " + game.platform.label + ".",
                    "Install an app version that has one.");
        }
        switch (a.state()) {
            case NOT_BUILT:
                return new Route(Verdict.ENGINE_NOT_BUILT, game.platform, game.platform.label, a.detail(),
                        "It needs: " + join(a.requirements()) + ".");
            case UNAVAILABLE:
                return new Route(Verdict.ENGINE_UNAVAILABLE, game.platform, game.platform.label, a.detail(),
                        "Use the separate app it needs; Axiso does not start it.");
            case READY:
            case NEEDS_SETUP:
            default:
                break;
        }
        if (game.platform == Platform.SWITCH_NATIVE && !inBuild) {
            return new Route(Verdict.NOT_SUPPORTED, game.platform, game.platform.label,
                    "This app version does not include " + who + ".",
                    "Install an app version that includes it.");
        }
        if (a.state() == ExecutionAdapter.State.NEEDS_SETUP || !built) {
            return new Route(Verdict.NEEDS_BUILD, game.platform, game.platform.label,
                    "The " + game.platform.label + " engine is in this build, but " + who + " must be built on this phone first.",
                    "Open the game and tap Build. Then tap Play.");
        }
        return new Route(Verdict.RUN, game.platform, game.platform.label,
                "Runs in Axiso with the " + game.platform.label + " engine.", "");
    }

    private static String join(List<String> items) {
        List<String> out = new ArrayList<>();
        for (String s : items) if (s != null && !s.isEmpty()) out.add(s);
        return String.join(", ", out);
    }
}
