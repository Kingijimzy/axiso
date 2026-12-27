package dev.peanuts.axiso;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The execution engines of this build, one adapter per {@link Platform}. The default set states what is true today:
 * the Switch native engine is in the app (READY); the Android port importer and the PC static-recompiler runtime are not
 * built yet; no PC compatibility runtime is bundled (Winlator is a separate app). Update an adapter's state in the same
 * change that adds or removes the code behind it. Pure Java: AxisoCoreJvmTest drives it.
 */
public final class ExecutionAdapters {
    private final Map<Platform, ExecutionAdapter> byPlatform;

    public ExecutionAdapters(List<ExecutionAdapter> adapters) {
        EnumMap<Platform, ExecutionAdapter> map = new EnumMap<>(Platform.class);
        for (ExecutionAdapter a : adapters) {
            if (a == null) throw new IllegalArgumentException("adapter is null");
            if (map.put(a.platform(), a) != null) throw new IllegalArgumentException("two adapters for " + a.platform().tag);
        }
        byPlatform = map;
    }

    /** The engines of this build */
    public static ExecutionAdapters defaults() {
        return new ExecutionAdapters(Arrays.asList(
                new Fixed(Platform.SWITCH_NATIVE, ExecutionAdapter.State.READY,
                        "The Switch 1 native engine is in this build. Add your own game dump, keys and firmware, then Build.",
                        Arrays.asList("Your own game dump", "prod.keys", "Firmware dump")),
                new Fixed(Platform.ANDROID_PORT, ExecutionAdapter.State.NOT_BUILT,
                        "The Android port importer is in this build, but no port start has passed a phone test yet.",
                        Arrays.asList("A port APK", "Its game data")),
                new Fixed(Platform.PC_COMPAT, ExecutionAdapter.State.UNAVAILABLE,
                        "Axiso bundles no PC compatibility runtime. Winlator is a separate app.",
                        Arrays.asList("A PC runtime (not included)")),
                new Fixed(Platform.PC_RECOMPILED, ExecutionAdapter.State.NOT_BUILT,
                        "No PC static-recompiler runtime is in Axiso yet. Each port is its own project.",
                        Arrays.asList("A port built for this game"))));
    }

    /** The adapter for a platform, or null when this build has none */
    public ExecutionAdapter get(Platform platform) { return byPlatform.get(platform); }

    /** Whether this build can start this game (its engine is present and ready; the player's files are a separate check) */
    public boolean launchable(GameIdentity game) {
        ExecutionAdapter a = byPlatform.get(game.platform);
        return a != null && a.state() == ExecutionAdapter.State.READY;
    }

    /** Every adapter, in platform order */
    public List<ExecutionAdapter> all() {
        return Collections.unmodifiableList(new ArrayList<>(byPlatform.values()));
    }

    private static final class Fixed implements ExecutionAdapter {
        private final Platform platform;
        private final State state;
        private final String detail;
        private final List<String> requirements;

        Fixed(Platform platform, State state, String detail, List<String> requirements) {
            this.platform = platform;
            this.state = state;
            this.detail = detail;
            this.requirements = Collections.unmodifiableList(new ArrayList<>(requirements));
        }

        @Override public Platform platform() { return platform; }
        @Override public State state() { return state; }
        @Override public String detail() { return detail; }
        @Override public List<String> requirements() { return requirements; }
    }
}
