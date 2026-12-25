package dev.peanuts.axiso;

/**
 * How much a compatibility claim is worth. A configuration is never shown as VERIFIED without a passed launch test on that
 * configuration (see {@link CompatibilityBook#add}); nothing upgrades a record on its own.
 */
public enum Confidence {
    VERIFIED("Verified", "A launch test passed on this configuration: the game reached play, drew the picture and took input."),
    COMMUNITY_TESTED("Community tested", "Players reported that it runs; no full launch test is recorded."),
    EXPERIMENTAL("Experimental", "A reported setting that is not confirmed on this device."),
    UNTESTED("Untested", "No report for this configuration."),
    INCOMPATIBLE("Incompatible", "A report says this game does not run on this device.");

    public final String label;
    public final String meaning;

    Confidence(String label, String meaning) { this.label = label; this.meaning = meaning; }

    public boolean verified() { return this == VERIFIED; }
}
