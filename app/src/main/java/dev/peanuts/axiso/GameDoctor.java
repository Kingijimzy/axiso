package dev.peanuts.axiso;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Game Doctor: one ordered report for one game, built from the parts that already exist (Axiso 2.0, Diagnostics).
 * It only reads and reports; it never starts a game, deletes a file or changes a setting.
 * <ul>
 * <li>The engine route: RUN is OK; NEEDS_BUILD is a warning with the next step; any other verdict is an error.</li>
 * <li>The device advice notes from {@link DeviceAdvisor} as INFO lines.</li>
 * <li>Port findings from {@link PortDoctor} when facts were given: each finding keeps its severity and its fix.</li>
 * <li>Save Guardian: the newest checkpoint of the game is checked; a damaged newest checkpoint is an error, and an
 *     empty vault is only an INFO. The save folder itself is never touched.</li>
 * </ul>
 * The report is OK only when it has no ERROR line. Pure Java: PerfLabJvmTest drives it.
 */
public final class GameDoctor {
    private GameDoctor() {}

    /** One line of the report: how serious it is and the words the player reads */
    public static final class Line {
        public final Finding.Severity severity;
        public final String text;

        Line(Finding.Severity severity, String text) {
            this.severity = severity;
            this.text = text;
        }

        @Override public String toString() { return severity + ": " + text; }
    }

    /** The report: ordered lines (errors first, then warnings, OK results, info) and whether anything is an error */
    public static final class Report {
        public final List<Line> lines;
        public final boolean ok;

        Report(List<Line> lines, boolean ok) {
            this.lines = Collections.unmodifiableList(lines);
            this.ok = ok;
        }

        /** The lines as one text, one a line */
        public String text() {
            StringBuilder b = new StringBuilder();
            for (Line l : lines) {
                if (b.length() > 0) b.append('\n');
                b.append(l);
            }
            return b.toString();
        }

        /** The lines of one severity, in order */
        public List<Line> of(Finding.Severity s) {
            List<Line> out = new ArrayList<>();
            for (Line l : lines) if (l.severity == s) out.add(l);
            return out;
        }
    }

    /**
     * The report for one game.
     * @param route the engine route for this game now, or null when no game is chosen
     * @param advice the device advice, or null when the device is not known
     * @param portFindings the Port Doctor findings for an imported port, or null when the game is not a port
     * @param guardian the save vault, or null when the game has none
     * @param storageKey the game's folder name in the vault (GameIdentity.storageKey()), ignored when guardian is null
     */
    public static Report check(EngineRouter.Route route, DeviceAdvisor.Recommendation advice, List<Finding> portFindings,
                               SaveGuardian guardian, String storageKey) {
        List<Line> errors = new ArrayList<>(), warnings = new ArrayList<>(), infos = new ArrayList<>(), oks = new ArrayList<>();
        if (route != null) {
            switch (route.verdict) {
                case RUN:
                    oks.add(new Line(Finding.Severity.INFO, "The engine can start this game. " + route.reason));
                    break;
                case NEEDS_BUILD:
                    warnings.add(new Line(Finding.Severity.WARNING, route.text()));
                    break;
                default:
                    errors.add(new Line(Finding.Severity.ERROR, route.text()));
                    break;
            }
        }
        if (advice != null) {
            for (String note : advice.notes) infos.add(new Line(Finding.Severity.INFO, note));
        }
        if (portFindings != null) {
            for (Finding f : portFindings) {
                String text = f.fix == null || f.fix.isEmpty() ? f.message : f.message + " " + f.fix;
                Line line = new Line(f.severity, text);
                if (f.severity == Finding.Severity.ERROR) errors.add(line);
                else if (f.severity == Finding.Severity.WARNING) warnings.add(line);
                else infos.add(line);
            }
        }
        if (guardian != null && storageKey != null && !storageKey.isEmpty()) {
            List<File> checks = guardian.list(storageKey);
            if (checks.isEmpty()) {
                infos.add(new Line(Finding.Severity.INFO, "No save checkpoint yet. A checkpoint keeps a copy of the save folder before a restore."));
            } else if (guardian.verify(checks.get(0))) {
                oks.add(new Line(Finding.Severity.INFO, "The newest save checkpoint verifies. " + checks.size()
                        + (checks.size() == 1 ? " checkpoint is kept." : " checkpoints are kept.")));
            } else {
                errors.add(new Line(Finding.Severity.ERROR, "The newest save checkpoint is damaged and will not be restored. "
                        + "Restore an older checkpoint; the save folder was not changed."));
            }
        }
        List<Line> all = new ArrayList<>();
        all.addAll(errors);
        all.addAll(warnings);
        all.addAll(oks);
        all.addAll(infos);
        return new Report(all, errors.isEmpty());
    }
}
