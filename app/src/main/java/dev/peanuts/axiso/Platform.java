package dev.peanuts.axiso;

/**
 * How a game runs in Axiso. Every game has one identity on one platform (Axiso 2.0, unified game identity).
 * The tag is part of the game's key, so the same raw id on two platforms never share a save folder or a profile.
 */
public enum Platform {
    /** Switch 1 game run by the native engine (the code already in the app) */
    SWITCH_NATIVE("switch", "Switch native"),
    /** An existing Android port: port APK plus its game data */
    ANDROID_PORT("port", "Android port"),
    /** A PC game in a separate PC compatibility app (no such runtime is bundled in Axiso) */
    PC_COMPAT("pccompat", "PC runtime"),
    /** A PC game built for Android by a static recompiler (one project per game) */
    PC_RECOMPILED("pcrecomp", "PC recompiled");

    public final String tag;
    public final String label;

    Platform(String tag, String label) { this.tag = tag; this.label = label; }

    /** The platform for a stored tag, or null when the tag is not known */
    public static Platform fromTag(String tag) {
        for (Platform p : values()) if (p.tag.equals(tag)) return p;
        return null;
    }
}
