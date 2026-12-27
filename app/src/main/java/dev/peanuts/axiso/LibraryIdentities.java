package dev.peanuts.axiso;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * The library's game identities (Axiso 2.0, unified game identity): one row per game whatever runs it, kept in
 * {@code library/identities.tsv} under the library root. A Switch title keeps its title ID; an Android port keeps its
 * package name. The key is the identity's {@link GameIdentity#key()}, so the same raw id on two platforms stays two
 * rows. Adding a game never removes another row; {@link #sync} only adds the identities the list does not hold yet.
 * Pure Java: Axiso3JvmTest drives it.
 */
public final class LibraryIdentities {
    private static final String MAGIC = "axiso-identities";
    private static final int FORMAT = 1;
    private static final int FIELDS = 5;

    private LibraryIdentities() {}

    /** One row: a game identity and when the library first held it */
    public static final class Entry {
        public String platform = "";
        public String id = "";
        public String name = "";
        public String version = "";
        /** When the identity was first added, in milliseconds since 1970 */
        public long added;

        Entry() {}

        Entry(GameIdentity g, long added) {
            this.platform = g.platform.tag;
            this.id = g.id;
            this.name = g.name;
            this.version = g.version;
            this.added = added;
        }

        /** The identity this row names, or null when its platform tag is not known */
        public GameIdentity identity() {
            Platform p = Platform.fromTag(platform);
            if (p == null || id == null || id.isEmpty()) return null;
            return new GameIdentity(p, id, name, version);
        }

        /** The identity's key, e.g. "switch:" then the title ID, or "port:" then the package name */
        public String key() { return platform + ":" + id; }

        String line() {
            return Tsv.esc(platform) + "\t" + Tsv.esc(id) + "\t" + Tsv.esc(name) + "\t" + Tsv.esc(version) + "\t" + added;
        }

        static Entry parse(String line, int n) throws IOException {
            String[] f = line.split("\t", -1);
            if (f.length != FIELDS) throw new IOException("bad identity row " + n + ": " + f.length + " fields");
            Entry e = new Entry();
            e.platform = Tsv.unesc(f[0]);
            e.id = Tsv.unesc(f[1]);
            if (Platform.fromTag(e.platform) == null) throw new IOException("unknown platform on identity row " + n);
            if (e.id.isEmpty()) throw new IOException("empty id on identity row " + n);
            e.name = Tsv.unesc(f[2]);
            e.version = Tsv.unesc(f[3]);
            try {
                e.added = Long.parseLong(f[4]);
            } catch (NumberFormatException ex) {
                throw new IOException("bad number on identity row " + n);
            }
            return e;
        }
    }

    /** The list file under the library root: {@code library/identities.tsv} */
    public static File file(File root) {
        return new File(new File(root, "library"), "identities.tsv");
    }

    /** Every identity; a missing file is an empty list, a damaged file an IOException */
    public static List<Entry> load(File root) throws IOException {
        List<Entry> out = new ArrayList<>();
        if (root == null) return out;
        Path p = file(root).toPath();
        if (!Files.exists(p)) return out;
        List<String> lines = Files.readAllLines(p, StandardCharsets.UTF_8);
        if (lines.isEmpty()) return out;
        String[] head = lines.get(0).split("\t", -1);
        if (head.length != 2 || !MAGIC.equals(head[0]) || !String.valueOf(FORMAT).equals(head[1])) {
            throw new IOException("not an Axiso identity list: " + p);
        }
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isEmpty()) continue;
            out.add(Entry.parse(line, i + 1));
        }
        return out;
    }

    /** The row of one identity key, or null when the library does not hold it */
    public static Entry get(File root, String key) throws IOException {
        if (key == null) return null;
        for (Entry e : load(root)) if (e.key().equals(key)) return e;
        return null;
    }

    /** Adds the identity, or updates the name and version of its row; true when the row is new. The added time of a row stays. */
    public static boolean put(File root, GameIdentity g, long now) throws IOException {
        if (root == null) throw new IllegalArgumentException("root is null");
        if (g == null) throw new IllegalArgumentException("identity is null");
        List<Entry> all = load(root);
        for (int i = 0; i < all.size(); i++) {
            Entry e = all.get(i);
            if (e.key().equals(g.key())) {
                if (e.name.equals(g.name) && e.version.equals(g.version)) return false;
                all.set(i, new Entry(g, e.added));
                save(root, all);
                return false;
            }
        }
        all.add(new Entry(g, now));
        save(root, all);
        return true;
    }

    /** Removes the row of one key; true when a row went. Nothing the row names is deleted. */
    public static boolean remove(File root, String key) throws IOException {
        if (root == null || key == null) return false;
        List<Entry> all = load(root);
        boolean went = false;
        for (int i = all.size() - 1; i >= 0; i--) {
            if (all.get(i).key().equals(key)) {
                all.remove(i);
                went = true;
            }
        }
        if (went) save(root, all);
        return went;
    }

    /**
     * Adds every identity the list does not hold yet, and a shorter name or version is not taken over a known one.
     * Never removes a row. Returns how many rows were added.
     */
    public static int sync(File root, List<GameIdentity> identities, long now) throws IOException {
        if (root == null) throw new IllegalArgumentException("root is null");
        if (identities == null) return 0;
        List<Entry> all = load(root);
        List<Entry> out = new ArrayList<>(all);
        boolean changed = false;
        int added = 0;
        for (GameIdentity g : identities) {
            if (g == null) continue;
            Entry found = null;
            for (Entry e : out) if (e.key().equals(g.key())) { found = e; break; }
            if (found == null) {
                out.add(new Entry(g, now));
                added++;
                changed = true;
            } else if ((found.name.isEmpty() && !g.name.isEmpty()) || (found.version.isEmpty() && !g.version.isEmpty())) {
                out.set(out.indexOf(found), new Entry(new GameIdentity(g.platform, g.id,
                        found.name.isEmpty() ? g.name : found.name, found.version.isEmpty() ? g.version : found.version), found.added));
                changed = true;
            }
        }
        if (changed) save(root, out);
        return added;
    }

    /** Every identity in the list, in stored order */
    public static List<GameIdentity> all(File root) throws IOException {
        List<GameIdentity> out = new ArrayList<>();
        for (Entry e : load(root)) {
            GameIdentity g = e.identity();
            if (g != null) out.add(g);
        }
        return out;
    }

    private static void save(File root, List<Entry> all) throws IOException {
        StringBuilder b = new StringBuilder();
        b.append(MAGIC).append('\t').append(FORMAT).append('\n');
        for (Entry e : all) b.append(e.line()).append('\n');
        Path p = file(root).toPath().toAbsolutePath();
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
}
