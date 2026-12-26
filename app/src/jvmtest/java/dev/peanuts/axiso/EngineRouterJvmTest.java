package dev.peanuts.axiso;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * EngineRouter on a plain JVM: a game runs only on an engine that is READY in this build; an unbuilt game says Build
 * first; a platform without an engine says so with its requirements. tests/test_axiso_core.py compiles the package and
 * runs this. Prints "ok" (and nothing else) on success.
 */
public final class EngineRouterJvmTest {
    private EngineRouterJvmTest() {}

    private static final String FAKE_TITLE = "0100AAAA0000B000";

    public static void main(String[] args) {
        ExecutionAdapters d = ExecutionAdapters.defaults();
        GameIdentity sw = GameIdentity.switchGame(FAKE_TITLE, "Sample Game", "1.0.0");

        // A Switch 1 game in this build, built: the native engine starts it now
        EngineRouter.Route run = EngineRouter.route(d, sw, true, true);
        check(run.verdict == EngineRouter.Verdict.RUN, "built Switch game runs: " + run);
        check(run.canRun() && run.nextStep.isEmpty(), "a run has no next step");
        check(run.engine.equals("Switch native"), "the engine is named: " + run.engine);
        check(run.text().contains("Switch native"), "the reason names the engine: " + run.text());

        // In this build, not built yet: the launcher says Build first
        EngineRouter.Route build = EngineRouter.route(d, sw, true, false);
        check(build.verdict == EngineRouter.Verdict.NEEDS_BUILD, "unbuilt Switch game needs a build: " + build);
        check(!build.canRun() && build.text().contains("Build") && build.text().contains("Play"), "the next step names Build and Play: " + build.text());

        // No profile in this build: never called runnable
        EngineRouter.Route absent = EngineRouter.route(d, sw, false, true);
        check(absent.verdict == EngineRouter.Verdict.NOT_SUPPORTED, "no profile is not supported: " + absent);
        check(absent.text().contains("does not include") && absent.text().contains("Sample Game"), "the reason names the game: " + absent.text());

        // The other platforms say the truth of this build
        EngineRouter.Route port = EngineRouter.route(d, GameIdentity.androidPort("com.example.port", "Port", "1"), true, true);
        check(port.verdict == EngineRouter.Verdict.ENGINE_NOT_BUILT, "a port has no engine yet: " + port);
        check(port.text().contains("A port APK") && port.text().contains("Its game data"), "a missing engine lists its requirements: " + port.text());
        EngineRouter.Route compat = EngineRouter.route(d, new GameIdentity(Platform.PC_COMPAT, "compat-1", "PC game", ""), true, true);
        check(compat.verdict == EngineRouter.Verdict.ENGINE_UNAVAILABLE, "a PC runtime is not bundled: " + compat);
        check(compat.text().contains("Winlator"), "the reason names the separate app: " + compat.text());
        check(EngineRouter.route(d, new GameIdentity(Platform.PC_RECOMPILED, "recomp-1", "PC port", ""), true, true).verdict == EngineRouter.Verdict.ENGINE_NOT_BUILT, "no PC recompiler runtime yet");

        // A future engine that is READY routes by the same rule: build first, then run
        ExecutionAdapter readyPort = new ExecutionAdapter() {
            @Override public Platform platform() { return Platform.ANDROID_PORT; }
            @Override public State state() { return State.READY; }
            @Override public String detail() { return "Port engine"; }
            @Override public List<String> requirements() { return Collections.emptyList(); }
        };
        List<ExecutionAdapter> list = new ArrayList<>();
        list.add(readyPort);
        ExecutionAdapters onlyPort = new ExecutionAdapters(list);
        GameIdentity pg = GameIdentity.androidPort("com.example.port", "Port", "1");
        check(EngineRouter.route(onlyPort, pg, true, false).verdict == EngineRouter.Verdict.NEEDS_BUILD, "a ready port engine still needs the game built first");
        check(EngineRouter.route(onlyPort, pg, true, true).verdict == EngineRouter.Verdict.RUN, "a built port runs on a ready port engine");
        check(EngineRouter.route(onlyPort, sw, true, true).verdict == EngineRouter.Verdict.NOT_SUPPORTED, "no adapter for the platform is not supported");

        boolean threw = false;
        try { EngineRouter.route(null, sw, true, true); } catch (IllegalArgumentException e) { threw = true; }
        check(threw, "null engines is refused");
        threw = false;
        try { EngineRouter.route(d, null, true, true); } catch (IllegalArgumentException e) { threw = true; }
        check(threw, "null game is refused");

        System.out.println("ok");
    }

    private static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
}
