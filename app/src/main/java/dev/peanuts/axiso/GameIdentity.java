package dev.peanuts.axiso;

import java.util.Locale;

/**
 * One game in Axiso, whatever runs it: a Switch title, an imported Android port, a PC port or a PC compatibility entry.
 * Two identities are equal when their {@link #key()} is equal (platform tag plus native id).
 * {@link #storageKey()} is the one folder name the game's saves and files use, so the same raw id on two platforms stays apart.
 * Pure Java: AxisoCoreJvmTest drives it.
 */
public final class GameIdentity {
    public final Platform platform;
    /** The platform's own id: the Switch title ID, the Android package name, or the port's id */
    public final String id;
    /** What the player sees; may be empty */
    public final String name;
    /** The game version, as far as it is known; may be empty */
    public final String version;

    public GameIdentity(Platform platform, String id, String name, String version) {
        if (platform == null) throw new IllegalArgumentException("platform is null");
        if (id == null || id.isEmpty()) throw new IllegalArgumentException("game id is empty");
        this.platform = platform;
        this.id = id;
        this.name = name == null ? "" : name;
        this.version = version == null ? "" : version;
    }

    /** A Switch 1 game: its 16-figure title ID (as the profiles use it) */
    public static GameIdentity switchGame(String titleId, String name, String version) {
        return new GameIdentity(Platform.SWITCH_NATIVE, titleId, name, version);
    }

    /** An Android port: its package name and version name */
    public static GameIdentity androidPort(String packageName, String name, String version) {
        return new GameIdentity(Platform.ANDROID_PORT, packageName, name, version);
    }

    /** The identity across the whole app: platform tag, a colon, the native id */
    public String key() { return platform.tag + ":" + id; }

    /** A safe folder name for this game alone: lower-case letters, digits, '.', '_' and '-' only */
    public String storageKey() {
        String k = key().toLowerCase(Locale.ROOT);
        StringBuilder b = new StringBuilder(k.length());
        for (int i = 0; i < k.length(); i++) {
            char c = k.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '.' || c == '_' || c == '-';
            b.append(ok ? c : '_');
        }
        return b.toString();
    }

    @Override public boolean equals(Object o) {
        return o instanceof GameIdentity && key().equals(((GameIdentity) o).key());
    }

    @Override public int hashCode() { return key().hashCode(); }

    @Override public String toString() { return key(); }
}
