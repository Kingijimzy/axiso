package dev.peanuts.axiso;

/** One result of the Port Doctor: how serious it is, a code for logs, a message for the player, and the safe next step. */
public final class Finding {
    public enum Severity { INFO, WARNING, ERROR }

    public final Severity severity;
    /** A short stable code, e.g. "MISSING_OBB", for logs and tests */
    public final String code;
    /** What was found, in player words */
    public final String message;
    /** What the player can safely do about it; never "delete your game files" */
    public final String fix;

    public Finding(Severity severity, String code, String message, String fix) {
        this.severity = severity;
        this.code = code;
        this.message = message;
        this.fix = fix;
    }

    @Override public String toString() { return severity + " " + code + ": " + message; }
}
