package dev.peanuts.axiso;

/** The five performance presets (Axiso 2.0, Adaptive Performance Engine). */
public enum PerformanceProfile {
    BATTERY_SAVER("Battery Saver"),
    BALANCED("Balanced"),
    PERFORMANCE("Performance"),
    MAXIMUM_GRAPHICS("Maximum Graphics"),
    CUSTOM("Custom");

    public final String label;

    PerformanceProfile(String label) { this.label = label; }
}
