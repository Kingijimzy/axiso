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
 * The imported Android ports, as a small tab-separated list under the library root
 * ({@code ports/ports.tsv}) (Axiso 2.0, Android port importer). One row per package: its name, version, the time it was
 * imported, whether the last Port Doctor check passed and the size of its files. The managed copies stay in
 * {@code ports/&lt;package&gt;/} (PortInstaller); forgetting a row never deletes a file. Pure Java: Axiso2JvmTest drives it.
 */
public final class PortRegistry {
    private static final String MAGIC = "axiso-ports";
    private static final int FORMAT = 1;
    private static final int FIELDS = 8;

    private PortRegistry() {}

    /** One imported port */
    public static final class Entry {
        public String packageName = "";
        public String label = "";
        public String versionName = "";
        public int versionCode;
        /** When the import finished, in milliseconds since 1970 */
        public long importedAt;
        /** Whether the last Port Doctor check had no ERROR finding */
        public boolean ok;
        public long apkBytes;
        public long obbBytes;

        public Entry() {}

        public Entry(String packageName, String label, String versionName, int versionCode, long importedAt, boolean ok,
                     long apkBytes, long obbBytes) {
            this.packageName = packageName == null ? "" : packageName;
            this.label = label == null ? "" : label;
            this.versionName = versionName == null ? "" : versionName;
            this.versionCode = versionCode;
            this.importedAt = importedAt;
            this.ok = ok;
            this.apkBytes = apkBytes;
            this.obbBytes = obbBytes;
        }

        String line() {
            return Tsv.esc(packageName) + "\t" + Tsv.esc(label) + "\t" + Tsv.esc(versionName) + "\t" + versionCode + "\t"
                    + importedAt + "\t" + (ok ? "1" : "0") + "\t" + apkBytes + "\t" + obbBytes;
        }

        static Entry parse(String line, int n) throws IOException {
            String[] f = line.split("\t", -1);
            if (f.length != FIELDS) throw new IOException("bad port row " + n + ": " + f.length + " fields");
            Entry e = new Entry();
            e.packageName = Tsv.unesc(f[0]);
            if (!PortProbe.validPackage(e.packageName)) throw new IOException("bad package name on port row " + n);
            e.label = Tsv.unesc(f[1]);
            e.versionName = Tsv.unesc(f[2]);
            e.versionCode = (int) number(f[3], n);
            e.importedAt = number(f[4], n);
            e.ok = "1".equals(f[5]);
            e.apkBytes = number(f[6], n);
            e.obbBytes = number(f[7], n);
            return e;
        }

        private static long number(String s, int n) throws IOException {
            try {
                return Long.parseLong(s);
            } catch (NumberFormatException e) {
                throw new IOException("bad number on port row " + n);
            }
        }
    }

    /** The list file under the library root: {@code ports/ports.tsv} */
    public static File file(File root) {
        return new File(new File(root, PortInstaller.PORTS_DIR), "ports.tsv");
    }

    /** Every imported port; a missing file is an empty list, a damaged file is an IOException */
    public static List<Entry> load(File root) throws IOException {
        List<Entry> out = new ArrayList<>();
        Path p = file(root).toPath();
        if (!Files.exists(p)) return out;
        List<String> lines = Files.readAllLines(p, StandardCharsets.UTF_8);
        if (lines.isEmpty()) return out;
        String[] head = lines.get(0).split("\t", -1);
        if (head.length != 2 || !MAGIC.equals(head[0]) || !String.valueOf(FORMAT).equals(head[1])) {
            throw new IOException("not an Axiso port list: " + p);
        }
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isEmpty()) continue;
            out.add(Entry.parse(line, i + 1));
        }
        return out;
    }

    /** Adds the entry, or replaces the row of the same package; the file is written beside itself and moved into place */
    public static void add(File root, Entry entry) throws IOException {
        if (entry == null) throw new IllegalArgumentException("entry is null");
        if (!PortProbe.validPackage(entry.packageName)) throw new IllegalArgumentException("package name is missing or not valid");
        List<Entry> all = load(root);
        boolean found = false;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).packageName.equals(entry.packageName)) {
                all.set(i, entry);
                found = true;
                break;
            }
        }
        if (!found) all.add(entry);
        save(root, all);
    }

    /** The entry of a package, or null when it is not in the list */
    public static Entry get(File root, String packageName) throws IOException {
        for (Entry e : load(root)) if (e.packageName.equals(packageName)) return e;
        return null;
    }

    /** Removes the row of a package; true when a row went. Files stay where they are */
    public static boolean remove(File root, String packageName) throws IOException {
        List<Entry> all = load(root);
        boolean went = false;
        for (int i = all.size() - 1; i >= 0; i--) {
            if (all.get(i).packageName.equals(packageName)) {
                all.remove(i);
                went = true;
            }
        }
        if (went) save(root, all);
        return went;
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
