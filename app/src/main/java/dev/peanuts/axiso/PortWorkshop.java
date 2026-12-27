package dev.peanuts.axiso;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Port Workshop: recipes and backup packages for imported Android ports (Axiso 2.0, Port Workshop).
 * <ul>
 * <li>A {@link Recipe} lists the managed port's files with their role (base APK, split APK, OBB, game data), size
 *     and SHA-256, under the port's package name, label and version.</li>
 * <li>{@link #scan} reads a managed port folder into a recipe; {@link #pack} writes a zip with {@code recipe.tsv}
 *     and every file of the folder.</li>
 * <li>{@link #unpack} checks every file of a zip against its recipe (size and SHA-256) into a new folder; a zip
 *     with a missing or changed file, or a path that leaves the folder, is refused and the new folder is removed.</li>
 * <li>{@link #restore} unpacks a backup package and makes it the managed copy of its port, replacing an earlier copy
 *     only after every file verified.</li>
 * </ul>
 * It moves only files the player made into backup packages; it never uploads or downloads anything. Pure Java:
 * Axiso3JvmTest drives it.
 */
public final class PortWorkshop {
    /** The recipe's file name in a backup package */
    public static final String RECIPE = "recipe.tsv";
    private static final String MAGIC = "axiso-port-recipe";
    private static final int FORMAT = 1;
    private static final int MAX_FILES = 512;
    private static final int MAX_RECIPE_BYTES = 1 << 20;

    private PortWorkshop() {}

    /** One file of a port: its path in the managed folder, its role, its size and its SHA-256 */
    public static final class Part {
        /** Relative path inside the port folder with '/' separators, e.g. "apk/base.apk" */
        public String rel = "";
        /** "base", "split", "obb", "data" or "file" */
        public String role = "";
        public long bytes;
        public String sha256 = "";
    }

    /** What a port's managed folder holds, under its package name and version */
    public static final class Recipe {
        public String packageName = "";
        public String label = "";
        public String versionName = "";
        public int versionCode;
        /** When the recipe was made, in milliseconds since 1970 */
        public long created;
        public final List<Part> parts = new ArrayList<>();

        /** The total size of every part, in bytes */
        public long bytes() {
            long n = 0;
            for (Part p : parts) n += p.bytes;
            return n;
        }

        /** How many parts have a role: "1 APK, 2 splits, 1 OBB" style counts */
        public int count(String role) {
            int n = 0;
            for (Part p : parts) if (p.role.equals(role)) n++;
            return n;
        }
    }

    /** The role of a relative path in the managed port folder */
    public static String roleOf(String rel) {
        if (rel == null) return "file";
        if (rel.equals("apk/" + PortInstaller.BASE_NAME)) return "base";
        if (rel.startsWith("apk/")) return rel.toLowerCase(Locale.ROOT).endsWith(".apk") ? "split" : "file";
        if (rel.startsWith("obb/")) return "obb";
        if (rel.startsWith("data/")) return "data";
        return "file";
    }

    /** One player sentence about a recipe, e.g. "2 files, 1.2 GB, made 2026-12-27" */
    public static String describe(Recipe r) {
        if (r == null) return "";
        int n = r.parts.size();
        return n + (n == 1 ? " file, " : " files, ") + sizeText(r.bytes());
    }

    /** A byte count in player words */
    public static String sizeText(long bytes) {
        if (bytes < 1024) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024) return String.format(Locale.ROOT, "%.1f KB", kb);
        double mb = kb / 1024.0;
        if (mb < 1024) return String.format(Locale.ROOT, "%.1f MB", mb);
        return String.format(Locale.ROOT, "%.2f GB", mb / 1024.0);
    }

    /**
     * Reads the managed folder of a port into a recipe. Every regular file under apk/, obb/ and data/ is included,
     * with its SHA-256. The folder is only read.
     */
    public static Recipe scan(File portDir, String packageName, String label, String versionName, int versionCode, long now) throws IOException {
        if (portDir == null || !portDir.isDirectory()) throw new IOException("the port folder does not exist: " + portDir);
        if (!PortProbe.validPackage(packageName)) throw new IllegalArgumentException("package name is missing or not valid: " + packageName);
        if (!new File(portDir, PortInstaller.APK_DIR + "/" + PortInstaller.BASE_NAME).isFile()) {
            throw new IOException("the port folder has no base APK at apk/" + PortInstaller.BASE_NAME);
        }
        Recipe r = new Recipe();
        r.packageName = packageName;
        r.label = label == null ? "" : label;
        r.versionName = versionName == null ? "" : versionName;
        r.versionCode = versionCode;
        r.created = now;
        List<String> rels = new ArrayList<>();
        for (String sub : new String[] {PortInstaller.APK_DIR, PortInstaller.OBB_DIR, PortInstaller.DATA_DIR}) {
            collect(new File(portDir, sub), sub, rels);
        }
        rels.sort(String::compareTo);
        if (rels.size() > MAX_FILES) throw new IOException("the port folder holds more than " + MAX_FILES + " files");
        for (String rel : rels) {
            if (!safeRel(rel)) throw new IOException("the port folder holds a path that is not safe: " + rel);
            File f = new File(portDir, rel.replace('/', File.separatorChar));
            Part p = new Part();
            p.rel = rel;
            p.role = roleOf(rel);
            p.bytes = f.length();
            p.sha256 = sha256(f);
            r.parts.add(p);
        }
        return r;
    }

    private static void collect(File dir, String rel, List<String> out) {
        File[] kids = dir.listFiles();
        if (kids == null) return;
        Arrays.sort(kids, (a, b) -> a.getName().compareTo(b.getName()));
        for (File f : kids) {
            if (java.nio.file.Files.isSymbolicLink(f.toPath())) continue;
            String r = rel + "/" + f.getName();
            if (f.isDirectory()) collect(f, r, out);
            else if (f.isFile()) out.add(r);
        }
    }

    /** Writes a recipe as a small text file; the file is written beside itself and moved into place */
    public static void writeRecipe(File file, Recipe r) throws IOException {
        if (file == null) throw new IllegalArgumentException("file is null");
        if (r == null) throw new IllegalArgumentException("recipe is null");
        Path p = file.toPath().toAbsolutePath();
        Path dir = p.getParent();
        if (dir != null && !Files.isDirectory(dir)) Files.createDirectories(dir);
        Path tmp = p.resolveSibling(p.getFileName().toString() + ".tmp");
        Files.write(tmp, recipeText(r).getBytes(StandardCharsets.UTF_8));
        try {
            Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** Reads a recipe file; a file that is not an Axiso port recipe is an IOException */
    public static Recipe readRecipe(File file) throws IOException {
        if (file == null || !file.isFile()) throw new IOException("the recipe file does not exist: " + file);
        if (file.length() > MAX_RECIPE_BYTES) throw new IOException("the recipe file is too large");
        return parseRecipe(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
    }

    static String recipeText(Recipe r) {
        StringBuilder b = new StringBuilder();
        b.append(MAGIC).append('\t').append(FORMAT).append('\n');
        b.append("package\t").append(Tsv.esc(r.packageName)).append('\n');
        b.append("label\t").append(Tsv.esc(r.label)).append('\n');
        b.append("version\t").append(Tsv.esc(r.versionName)).append('\t').append(r.versionCode).append('\n');
        b.append("created\t").append(r.created).append('\n');
        for (Part p : r.parts) {
            b.append("part\t").append(Tsv.esc(p.role)).append('\t').append(p.bytes).append('\t').append(Tsv.esc(p.sha256)).append('\t')
                    .append(Tsv.esc(p.rel)).append('\n');
        }
        return b.toString();
    }

    static Recipe parseRecipe(String text) throws IOException {
        if (text == null) throw new IOException("the recipe is empty");
        String[] lines = text.split("\n", -1);
        if (lines.length < 1) throw new IOException("the recipe is empty");
        String[] head = lines[0].split("\t", -1);
        if (head.length != 2 || !MAGIC.equals(head[0]) || !String.valueOf(FORMAT).equals(head[1])) {
            throw new IOException("not an Axiso port recipe");
        }
        Recipe r = new Recipe();
        Set<String> seen = new HashSet<>();
        for (int i = 1; i < lines.length; i++) {
            String line = lines[i];
            if (line.isEmpty()) continue;
            int n = i + 1;
            String[] f = line.split("\t", -1);
            switch (f[0]) {
                case "package":
                    if (f.length != 2) throw new IOException("bad package line " + n);
                    r.packageName = Tsv.unesc(f[1]);
                    break;
                case "label":
                    if (f.length != 2) throw new IOException("bad label line " + n);
                    r.label = Tsv.unesc(f[1]);
                    break;
                case "version":
                    if (f.length != 3) throw new IOException("bad version line " + n);
                    r.versionName = Tsv.unesc(f[1]);
                    r.versionCode = intOf(f[2], n);
                    break;
                case "created":
                    if (f.length != 2) throw new IOException("bad created line " + n);
                    r.created = longOf(f[1], n);
                    break;
                case "part":
                    if (f.length != 5) throw new IOException("bad part line " + n);
                    Part p = new Part();
                    p.role = Tsv.unesc(f[1]);
                    p.bytes = longOf(f[2], n);
                    p.sha256 = Tsv.unesc(f[3]).toLowerCase(Locale.ROOT);
                    p.rel = Tsv.unesc(f[4]);
                    if (p.bytes < 0) throw new IOException("bad size on part line " + n);
                    if (!p.sha256.matches("[0-9a-f]{64}")) throw new IOException("bad checksum on part line " + n);
                    if (!safeRel(p.rel)) throw new IOException("a part path leaves the folder: " + p.rel);
                    if (!seen.add(p.rel)) throw new IOException("two parts name the same file: " + p.rel);
                    if (r.parts.size() >= MAX_FILES) throw new IOException("the recipe names too many files");
                    r.parts.add(p);
                    break;
                default:
                    throw new IOException("unknown line in the recipe: " + n);
            }
        }
        if (!PortProbe.validPackage(r.packageName)) throw new IOException("the recipe has no valid package name");
        boolean base = false;
        for (Part p : r.parts) if (p.rel.equals(PortInstaller.APK_DIR + "/" + PortInstaller.BASE_NAME)) base = true;
        if (!base) throw new IOException("the recipe has no base APK");
        return r;
    }

    /**
     * Writes a backup package: a zip with {@code recipe.tsv} and every file of the port folder. The port folder is
     * only read. The zip is written beside itself and moved into place.
     */
    public static void pack(File portDir, Recipe r, File zip) throws IOException {
        if (portDir == null || !portDir.isDirectory()) throw new IOException("the port folder does not exist: " + portDir);
        if (r == null) throw new IllegalArgumentException("recipe is null");
        if (zip == null) throw new IllegalArgumentException("zip is null");
        Path p = zip.toPath().toAbsolutePath();
        Path dir = p.getParent();
        if (dir != null && !Files.isDirectory(dir)) Files.createDirectories(dir);
        Path tmp = p.resolveSibling(p.getFileName().toString() + ".tmp");
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(tmp.toFile()))) {
            z.putNextEntry(new ZipEntry(RECIPE));
            z.write(recipeText(r).getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
            for (Part part : r.parts) {
                File f = new File(portDir, part.rel.replace('/', File.separatorChar));
                if (!f.isFile()) throw new IOException("the port folder lacks " + part.rel);
                if (f.length() != part.bytes || !sha256(f).equalsIgnoreCase(part.sha256)) {
                    throw new IOException("the file changed since the recipe was made: " + part.rel);
                }
                z.putNextEntry(new ZipEntry(part.rel));
                try (InputStream in = new FileInputStream(f)) {
                    byte[] b = new byte[1 << 16];
                    int k;
                    while ((k = in.read(b)) > 0) z.write(b, 0, k);
                }
                z.closeEntry();
            }
        } catch (IOException | RuntimeException e) {
            try {
                Files.deleteIfExists(tmp);
            } catch (IOException ignored) { /* the temp file is not a backup package */ }
            throw e;
        }
        try {
            Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /**
     * Checks a backup package into a new folder: every part of its recipe must be in the zip with its recorded size
     * and SHA-256. On any fault the new folder is removed and an IOException says why.
     */
    public static Recipe unpack(File zip, File dest) throws IOException {
        if (zip == null || !zip.isFile()) throw new IOException("the backup package does not exist: " + zip);
        if (dest == null) throw new IllegalArgumentException("dest is null");
        if (dest.exists()) throw new IOException("the check folder already exists: " + dest);
        boolean made = false;
        try (ZipFile zf = new ZipFile(zip)) {
            ZipEntry re = zf.getEntry(RECIPE);
            if (re == null) throw new IOException("the backup package has no " + RECIPE);
            Recipe r = parseRecipe(new String(readLimited(zf, re, MAX_RECIPE_BYTES), StandardCharsets.UTF_8));
            if (!dest.mkdirs()) throw new IOException("cannot make " + dest);
            made = true;
            for (Part part : r.parts) {
                ZipEntry e = zf.getEntry(part.rel);
                if (e == null) throw new IOException("the backup package lacks " + part.rel);
                File out = new File(dest, part.rel.replace('/', File.separatorChar));
                File parent = out.getParentFile();
                if (parent != null && !parent.isDirectory() && !parent.mkdirs()) throw new IOException("cannot make " + parent);
                MessageDigest md = digest();
                long total = 0;
                try (InputStream in = zf.getInputStream(e); OutputStream o = new FileOutputStream(out)) {
                    byte[] b = new byte[1 << 16];
                    int k;
                    while ((k = in.read(b)) > 0) {
                        o.write(b, 0, k);
                        md.update(b, 0, k);
                        total += k;
                        if (total > part.bytes) throw new IOException("the file is larger than the recipe says: " + part.rel);
                    }
                }
                if (total != part.bytes) throw new IOException("the file has the wrong size: " + part.rel);
                if (!hex(md.digest()).equalsIgnoreCase(part.sha256)) throw new IOException("the checksum does not match: " + part.rel);
            }
            return r;
        } catch (IOException | RuntimeException e) {
            if (made) deleteTree(dest);
            throw e instanceof IOException ? (IOException) e : new IOException(e.getMessage() == null ? e.toString() : e.getMessage(), e);
        }
    }

    /**
     * Restores a backup package into the app's managed ports folder (PortInstaller's layout). The package is
     * checked into a staging folder first; an earlier copy of the same package is replaced only when every file
     * verified. Returns the verified recipe; the caller registers the port and runs Port Doctor.
     */
    public static Recipe restore(File root, File zip) throws IOException {
        if (root == null) throw new IllegalArgumentException("root is null");
        File ports = new File(root, PortInstaller.PORTS_DIR);
        if (!ports.isDirectory() && !ports.mkdirs()) throw new IOException("cannot make " + ports);
        File stage = new File(ports, ".workshop-" + System.nanoTime());
        Recipe r = unpack(zip, stage);
        File dest = PortInstaller.portDir(root, r.packageName);
        if (dest == null) {
            deleteTree(stage);
            throw new IOException("the backup package names a package that is not valid");
        }
        File old = null;
        if (dest.exists()) {
            old = new File(ports, ".old-" + r.packageName + "-" + System.nanoTime());
            if (!dest.renameTo(old)) {
                deleteTree(stage);
                throw new IOException("cannot replace the earlier import: " + dest);
            }
        }
        if (!stage.renameTo(dest)) {
            if (old != null) old.renameTo(dest);
            deleteTree(stage);
            throw new IOException("cannot move the restored port into place: " + dest);
        }
        if (old != null) deleteTree(old);
        return r;
    }

    /** Whether a relative path is safe inside a folder: no absolute path, no drive or backslash, no '.' or '..' segment */
    static boolean safeRel(String rel) {
        if (rel == null || rel.isEmpty() || rel.startsWith("/") || rel.indexOf('\\') >= 0 || rel.indexOf(':') >= 0 || rel.indexOf('\0') >= 0) return false;
        for (String seg : rel.split("/", -1)) {
            if (seg.isEmpty() || seg.equals(".") || seg.equals("..")) return false;
        }
        return true;
    }

    private static byte[] readLimited(ZipFile zf, ZipEntry e, int max) throws IOException {
        try (InputStream in = zf.getInputStream(e)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int k;
            while ((k = in.read(b)) > 0) {
                out.write(b, 0, k);
                if (out.size() > max) throw new IOException("the recipe in the backup package is too large");
            }
            return out.toByteArray();
        }
    }

    private static int intOf(String s, int n) throws IOException {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            throw new IOException("bad number on recipe line " + n);
        }
    }

    private static long longOf(String s, int n) throws IOException {
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            throw new IOException("bad number on recipe line " + n);
        }
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    private static String hex(byte[] d) {
        StringBuilder b = new StringBuilder(d.length * 2);
        for (byte x : d) b.append(String.format(Locale.ROOT, "%02x", x & 0xff));
        return b.toString();
    }

    /** SHA-256 of a file, lower-case hex */
    static String sha256(File f) throws IOException {
        MessageDigest md = digest();
        byte[] buf = new byte[8192];
        try (InputStream in = new FileInputStream(f)) {
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        }
        return hex(md.digest());
    }

    /** Deletes a folder and all it holds; true when nothing is left of it */
    private static boolean deleteTree(File f) {
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteTree(k);
        }
        return f.delete() || !f.exists();
    }
}
