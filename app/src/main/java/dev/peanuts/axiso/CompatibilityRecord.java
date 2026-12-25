package dev.peanuts.axiso;

/**
 * One compatibility report: how one game version ran on one device with one driver and one settings set (Axiso 2.0,
 * Compatibility Network). Numbers that were not measured stay 0. {@link #status} is what the report claims, and
 * {@link CompatibilityBook#add} refuses VERIFIED without the evidence below.
 */
public final class CompatibilityRecord {
    /** {@link GameIdentity#key()} of the game the report is about */
    public String gameKey = "";
    public String gameVersion = "";
    /** {@link Platform#tag} of the execution method */
    public String platform = "";
    public String deviceModel = "";
    public String soc = "";
    public String gpu = "";
    public String driver = "";
    /** The graphics settings in player words, e.g. "720p, 30 fps cap, system driver" */
    public String graphics = "";
    /** Who tested; empty when unknown */
    public String tester = "";
    /** Known issues in player words; empty when none */
    public String issues = "";

    public int androidApi;
    public int ramMb;
    /** Average FPS; 0 when not measured */
    public int avgFps;
    /** 99th percentile frame time in milliseconds (the slow frames), 0 when not measured */
    public float frameTimeP99Ms;
    /** Highest temperature seen, in degrees C; 0 when not measured */
    public float tempC;
    /** Whether a launch test passed: the game reached play, drew the picture and took input */
    public boolean launchPassed;
    public Confidence status = Confidence.UNTESTED;

    /** The evidence a VERIFIED record must carry */
    public boolean hasEvidence() { return launchPassed && avgFps > 0 && frameTimeP99Ms > 0f; }

    /** One report per game, device and driver on a platform */
    public String key() { return gameKey + "|" + deviceModel + "|" + driver + "|" + platform; }

    @Override public String toString() { return gameKey + " on " + deviceModel + ": " + status.label; }
}
