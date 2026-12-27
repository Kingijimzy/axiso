package dev.peanuts.axiso;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Imported PC (Windows) games, as a small tab-separated list under the library root ({@code pc/pc.tsv}) (Axiso 2.0, PC
 * import). One row per .exe: its id (from the .exe SHA-256), the game folder, the .exe path inside it, and what
 * {@link PcProbe} read from the .exe header. Import only lists a game; it does not run it. Running a PC game needs a
 * PC engine in this build (the PC runtime or a recompiled port), and the execution adapters say when one is present.
 * Forgetting a row never deletes a file. Pure Java: PcImportJvmTest drives it.
 */
public final class PcLibrary {
    public static final String DIR = "pc";
    private static final String MAGIC = "axiso-pc";
    private static final int FORMAT = 1;
    private static final int FIELDS = 13;
    private static final int MAX_DEPTH = 5;
    private static final long MIN_EXE_BYTES = 64 * 1024;
    private static final int MAX_LISTED = 50;
    private static final String[] SKIP_EXE = {
            "unins", "vcredist", "dxsetup", "dxwebsetup", "dotnetfx", "physx", "oalinst", "crashreport", "crashhandler",
            "setup", "install", "redist", "ue4prereq", "ueprereq"
    };
    private static final String[] SKIP_DIRS = {"_commonredist", "redist", "directx", "dotnet"};

    private PcLibrary() {}

    /** One imported PC game */
    public static final class Entry {
        public String id = "";
        public String name = "";
        /** The game folder, as an absolute path */
        public String folder = "";
        /** The .exe path inside the folder, with '/' between folders */
        public String exe = "";
        public long exeBytes;
        /** SHA-256 of the .exe, lower-case hex */
        public String sha256 = "";
        public String machine = "";
        public int bits;
        public int subsystem;
        /** Graphics APIs named by the .exe imports, joined by ", " */
        public String graphics = "";
        /** Launchers, stores and anti-cheat named by the .exe imports, joined by ", " */
        public String guards = "";
        /** The PcProbe advice text at import time */
        public String fit = "";
        /** When the import finished, in milliseconds since 1970 */
        public long importedAt;

        public Entry() {}

        /** The game's identity in the app's library: platform PC runtime, id from the .exe */
        public GameIdentity identity() {
            return new GameIdentity(Platform.PC_COMPAT, id, name, "");
        }

        String line() {
            return Tsv.esc(id) + "\t" + Tsv.esc(name) + "\t" + Tsv.esc(folder) + "\t" + Tsv.esc(exe) + "\t" + exeBytes
                    + "\t" + Tsv.esc(sha256) + "\t" + Tsv.esc(machine) + "\t" + bits + "\t" + subsystem + "\t"
                    + Tsv.esc(graphics) + "\t" + Tsv.esc(guards) + "\t" + Tsv.esc(fit) + "\t" + importedAt;
        }

        static Entry parse(String line, int n) throws IOException {
            String[] f = line.split("\t", -1);
            if (f.length != FIELDS) throw new IOException("bad PC row " + n + ": " + f.length + " fields");
            Entry e = new Entry();
            e.id = Tsv.unesc(f[0]);
            if (!validId(e.id)) throw new IOException("bad PC game id on row " + n);
            e.name = Tsv.unesc(f[1]);
            e.folder = Tsv.unesc(f[2]);
            e.exe = Tsv.unesc(f[3]);
            e.exeBytes = number(f[4], n);
            e.sha256 = Tsv.unesc(f[5]);
            e.machine = Tsv.unesc(f[6]);
            e.bits = (int) number(f[7], n);
            e.subsystem = (int) number(f[8], n);
            e.graphics = Tsv.unesc(f[9]);
            e.guards = Tsv.unesc(f[10]);
            e.fit = Tsv.unesc(f[11]);
            e.importedAt = number(f[12], n);
            return e;
        }

        private static long number(String s, int n) throws IOException {
            try {
                return Long.parseLong(s);
            } catch (NumberFormatException e) {
                throw new IOException("bad number on PC row " + n);
            }
        }
    }

    /** Whether a PC game id from the list is safe to store and show: letters, digits, '-' and '_', at most 64 */
    public static boolean validId(String id) {
        if (id == null || id.isEmpty() || id.length() > 64) return false;
        for (int i = 0; i < id.length(); i++) {
            char c = id.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-' || c == '_';
            if (!ok) return false;
        }
        return true;
    }

    /** The list file under the library root: {@code pc/pc.tsv} */
    public static File file(File root) {
        return new File(new File(root, DIR), "pc.tsv");
    }

    /** Every imported PC game; a missing file is an empty list, a damaged file is an IOException */
    public static List<Entry> load(File root) throws IOException {
        List<Entry> out = new ArrayList<>();
        Path p = file(root).toPath();
        if (!Files.exists(p)) return out;
        List<String> lines = Files.readAllLines(p, StandardCharsets.UTF_8);
        if (lines.isEmpty()) return out;
        String[] head = lines.get(0).split("\t", -1);
        if (head.length != 2 || !MAGIC.equals(head[0]) || !String.valueOf(FORMAT).equals(head[1])) {
            throw new IOException("not an Axiso PC game list: " + p);
        }
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isEmpty()) continue;
            out.add(Entry.parse(line, i + 1));
        }
        return out;
    }

    /** Adds the entry, or replaces the row with the same id; the file is written beside itself and moved into place */
    public static void add(File root, Entry entry) throws IOException {
        if (entry == null) throw new IllegalArgumentException("entry is null");
        if (!validId(entry.id)) throw new IllegalArgumentException("PC game id is missing or not valid");
        List<Entry> all = load(root);
        boolean found = false;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id.equals(entry.id)) {
                all.set(i, entry);
                found = true;
                break;
            }
        }
        if (!found) all.add(entry);
        save(root, all);
    }

    /** The entry of an id, or null when it is not in the list */
    public static Entry get(File root, String id) throws IOException {
        for (Entry e : load(root)) if (e.id.equals(id)) return e;
        return null;
    }

    /** Removes the row of an id; true when a row went. Files stay where they are */
    public static boolean remove(File root, String id) throws IOException {
        List<Entry> all = load(root);
        boolean went = false;
        for (int i = all.size() - 1; i >= 0; i--) {
            if (all.get(i).id.equals(id)) {
                all.remove(i);
                went = true;
            }
        }
        if (went) save(root, all);
        return went;
    }

    /**
     * Every .exe under the folder, biggest first. Hidden folders, the usual redistributable folders, helper .exe names
     * (setup, uninstaller, runtime installers) and files under 64 KB are left out. At most 50 are listed.
     */
    public static List<File> exes(File folder) {
        List<File> out = new ArrayList<>();
        if (folder == null || !folder.isDirectory()) return out;
        walk(folder, 0, out);
        Collections.sort(out, new Comparator<File>() {
            @Override public int compare(File a, File b) {
                int c = Long.compare(b.length(), a.length());
                return c != 0 ? c : a.getAbsolutePath().compareTo(b.getAbsolutePath());
            }
        });
        if (out.size() > MAX_LISTED) out = new ArrayList<>(out.subList(0, MAX_LISTED));
        return out;
    }

    /** The .exe the import takes as the game's start program: the biggest one, or null when there is none */
    public static File pick(File folder) {
        List<File> all = exes(folder);
        return all.isEmpty() ? null : all.get(0);
    }

    /**
     * Imports one game folder: picks the start .exe, reads its header, hashes it, and adds the row. A folder with no
     * suitable .exe, or an .exe that is not a 32- or 64-bit Windows program, is an IOException.
     */
    public static Entry importGame(File root, File folder) throws IOException {
        if (root == null) throw new IllegalArgumentException("root is null");
        if (folder == null || !folder.isDirectory()) throw new IOException("not a folder: " + folder);
        File exe = pick(folder);
        if (exe == null) throw new IOException("no .exe of 64 KB or more found in " + folder.getName());
        PcProbe.Info info = PcProbe.read(exe);
        String sha = sha256(exe);
        Entry e = new Entry();
        e.id = idFor(sha);
        String fileName = exe.getName();
        e.name = fileName.toLowerCase(Locale.ROOT).endsWith(".exe") ? fileName.substring(0, fileName.length() - 4) : fileName;
        e.folder = folder.getAbsolutePath();
        e.exe = relative(folder, exe);
        e.exeBytes = exe.length();
        e.sha256 = sha;
        e.machine = info.machine.label;
        e.bits = info.bits;
        e.subsystem = info.subsystem;
        e.graphics = join(info.graphics);
        e.guards = join(info.guards);
        e.fit = info.fit();
        e.importedAt = System.currentTimeMillis();
        add(root, e);
        return e;
    }

    /** The id a .exe gets in the list: "pc-" and the first 16 hex figures of its SHA-256 */
    public static String idFor(String sha256) {
        String s = sha256 == null ? "" : sha256.toLowerCase(Locale.ROOT);
        if (s.length() < 16) throw new IllegalArgumentException("sha256 is too short");
        return "pc-" + s.substring(0, 16);
    }

    /** SHA-256 of a file, lower-case hex */
    public static String sha256(File file) throws IOException {
        MessageDigest md;
        try {
            md = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("no SHA-256 on this platform");
        }
        byte[] buf = new byte[64 * 1024];
        try (InputStream in = new FileInputStream(file)) {
            for (int n; (n = in.read(buf)) > 0; ) md.update(buf, 0, n);
        }
        StringBuilder b = new StringBuilder(64);
        for (byte x : md.digest()) b.append(Character.forDigit((x >> 4) & 0xf, 16)).append(Character.forDigit(x & 0xf, 16));
        return b.toString();
    }

    private static void walk(File dir, int depth, List<File> out) {
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File f : kids) {
            String name = f.getName();
            if (name.startsWith(".")) continue;
            if (f.isDirectory()) {
                if (depth >= MAX_DEPTH - 1) continue;
                if (lowerIn(name, SKIP_DIRS)) continue;
                walk(f, depth + 1, out);
            } else if (f.isFile() && lower(name).endsWith(".exe") && f.length() >= MIN_EXE_BYTES && !lowerStarts(name, SKIP_EXE)) {
                out.add(f);
            }
        }
    }

    private static boolean lowerIn(String name, String[] list) {
        String l = lower(name);
        for (String s : list) if (l.equals(s)) return true;
        return false;
    }

    private static boolean lowerStarts(String name, String[] list) {
        String l = lower(name);
        for (String s : list) if (l.startsWith(s)) return true;
        return false;
    }

    private static String lower(String s) { return s.toLowerCase(Locale.ROOT); }

    private static String relative(File folder, File exe) {
        String base = folder.getAbsolutePath();
        String full = exe.getAbsolutePath();
        if (full.startsWith(base)) {
            String rel = full.substring(base.length());
            while (rel.startsWith(File.separator)) rel = rel.substring(File.separator.length());
            return rel.replace(File.separatorChar, '/');
        }
        return exe.getName();
    }

    private static String join(List<String> items) {
        StringBuilder b = new StringBuilder();
        for (String s : items) {
            if (b.length() > 0) b.append(", ");
            b.append(s);
        }
        return b.toString();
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
