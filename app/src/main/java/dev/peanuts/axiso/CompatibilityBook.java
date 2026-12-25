package dev.peanuts.axiso;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The compatibility book: records of how games ran, searched by game and by device (Axiso 2.0, Compatibility Network).
 * <ul>
 * <li>A record is added with its own {@link Confidence}. VERIFIED is refused unless the record carries the evidence
 *     ({@link CompatibilityRecord#hasEvidence()}); nothing promotes a record on its own.</li>
 * <li>{@link #search} returns the best status first, then the higher average FPS.</li>
 * <li>{@link #status} is the best status known for a game on a device, or UNTESTED when there is no record.</li>
 * <li>The file: a header line, then one tab-separated record a line, written beside itself and moved into place.</li>
 * </ul>
 * Pure Java: AxisoCoreJvmTest drives it.
 */
public final class CompatibilityBook {
    private static final String MAGIC = "axiso-compatibility";
    private static final int FORMAT = 1;
    private static final int FIELDS = 17;
    private final List<CompatibilityRecord> records = new ArrayList<>();

    public void add(CompatibilityRecord r) {
        if (r == null) throw new IllegalArgumentException("record is null");
        if (r.gameKey == null || r.gameKey.isEmpty()) throw new IllegalArgumentException("record has no game key");
        if (r.status == null) r.status = Confidence.UNTESTED;
        if (r.status == Confidence.VERIFIED && !r.hasEvidence()) {
            throw new IllegalArgumentException("A verified record needs a passed launch test, an average FPS and a frame-time figure.");
        }
        records.add(r);
    }

    public List<CompatibilityRecord> all() { return Collections.unmodifiableList(records); }

    public int size() { return records.size(); }

    /**
     * The records for one game (null or empty: every game) on one device (null or empty: every device; otherwise a part of
     * the model name, in any letter case), the best status first, then the higher average FPS.
     */
    public List<CompatibilityRecord> search(String gameKey, String device) {
        String g = gameKey == null ? "" : gameKey;
        String d = device == null ? "" : device.toLowerCase(Locale.ROOT);
        List<CompatibilityRecord> out = new ArrayList<>();
        for (CompatibilityRecord r : records) {
            if (!g.isEmpty() && !g.equals(r.gameKey)) continue;
            if (!d.isEmpty() && (r.deviceModel == null || !r.deviceModel.toLowerCase(Locale.ROOT).contains(d))) continue;
            out.add(r);
        }
        out.sort(new Comparator<CompatibilityRecord>() {
            @Override public int compare(CompatibilityRecord a, CompatibilityRecord b) {
                int s = Integer.compare(rank(b.status), rank(a.status));
                return s != 0 ? s : Integer.compare(b.avgFps, a.avgFps);
            }
        });
        return out;
    }

    /** The best status known for a game on a device (part of the model name, any letter case), UNTESTED when there is none */
    public Confidence status(String gameKey, String device) {
        for (CompatibilityRecord r : search(gameKey, device)) return r.status;
        return Confidence.UNTESTED;
    }

    /** Whether a record says the game runs (VERIFIED or COMMUNITY_TESTED) on this device */
    public boolean reportedWorking(String gameKey, String device) {
        Confidence c = status(gameKey, device);
        return c == Confidence.VERIFIED || c == Confidence.COMMUNITY_TESTED;
    }

    private static int rank(Confidence c) {
        switch (c) {
            case VERIFIED: return 4;
            case COMMUNITY_TESTED: return 3;
            case EXPERIMENTAL: return 2;
            case UNTESTED: return 1;
            default: return 0;
        }
    }

    /** Writes the book to a file: a temporary file beside it, then moved into place */
    public void save(Path file) throws IOException {
        StringBuilder b = new StringBuilder();
        b.append(MAGIC).append('\t').append(FORMAT).append('\n');
        for (CompatibilityRecord r : records) {
            b.append(Tsv.esc(r.gameKey)).append('\t').append(Tsv.esc(r.gameVersion)).append('\t').append(Tsv.esc(r.platform)).append('\t')
                    .append(Tsv.esc(r.deviceModel)).append('\t').append(Tsv.esc(r.soc)).append('\t').append(Tsv.esc(r.gpu)).append('\t')
                    .append(Tsv.esc(r.driver)).append('\t').append(r.androidApi).append('\t').append(r.ramMb).append('\t')
                    .append(Tsv.esc(r.graphics)).append('\t').append(r.avgFps).append('\t').append(Float.toString(r.frameTimeP99Ms)).append('\t')
                    .append(Float.toString(r.tempC)).append('\t').append(r.status.name()).append('\t').append(r.launchPassed ? "1" : "0").append('\t')
                    .append(Tsv.esc(r.tester)).append('\t').append(Tsv.esc(r.issues)).append('\n');
        }
        Path p = file.toAbsolutePath();
        Path dir = p.getParent();
        if (dir != null && !Files.isDirectory(dir)) Files.createDirectories(dir);
        Path tmp = p.resolveSibling(p.getFileName().toString() + ".tmp");
        Files.write(tmp, b.toString().getBytes(StandardCharsets.UTF_8));
        try {
            Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** Reads a book; a file that does not exist is an empty book, and a damaged file is an IOException */
    public static CompatibilityBook load(Path file) throws IOException {
        CompatibilityBook book = new CompatibilityBook();
        if (!Files.exists(file)) return book;
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        if (lines.isEmpty()) throw new IOException("compatibility file is empty: " + file);
        String[] head = lines.get(0).split("\t", -1);
        if (head.length != 2 || !MAGIC.equals(head[0]) || !String.valueOf(FORMAT).equals(head[1])) {
            throw new IOException("not an Axiso compatibility file: " + file);
        }
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isEmpty()) continue;
            int n = i + 1;
            String[] f = line.split("\t", -1);
            if (f.length != FIELDS) throw new IOException("bad record on line " + n + ": " + f.length + " fields");
            CompatibilityRecord r = new CompatibilityRecord();
            r.gameKey = Tsv.unesc(f[0]);
            r.gameVersion = Tsv.unesc(f[1]);
            r.platform = Tsv.unesc(f[2]);
            r.deviceModel = Tsv.unesc(f[3]);
            r.soc = Tsv.unesc(f[4]);
            r.gpu = Tsv.unesc(f[5]);
            r.driver = Tsv.unesc(f[6]);
            r.androidApi = parseInt(f[7], n);
            r.ramMb = parseInt(f[8], n);
            r.graphics = Tsv.unesc(f[9]);
            r.avgFps = parseInt(f[10], n);
            r.frameTimeP99Ms = parseFloat(f[11], n);
            r.tempC = parseFloat(f[12], n);
            try {
                r.status = Confidence.valueOf(f[13]);
            } catch (IllegalArgumentException e) {
                throw new IOException("unknown status on line " + n);
            }
            r.launchPassed = "1".equals(f[14]);
            r.tester = Tsv.unesc(f[15]);
            r.issues = Tsv.unesc(f[16]);
            try {
                book.add(r);
            } catch (IllegalArgumentException e) {
                throw new IOException("bad record on line " + n + ": " + e.getMessage());
            }
        }
        return book;
    }

    private static int parseInt(String s, int line) throws IOException {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { throw new IOException("bad number on line " + line); }
    }

    private static float parseFloat(String s, int line) throws IOException {
        try { return Float.parseFloat(s); } catch (NumberFormatException e) { throw new IOException("bad number on line " + line); }
    }
}
