package dev.peanuts.axiso;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Save Guardian: checkpoints of one game's save folder in a vault, each with a SHA-256 manifest (Axiso 2.0, Save Guardian).
 * <ul>
 * <li>{@link #checkpoint} only reads the save folder; it writes a copy under vault/&lt;storageKey&gt;/&lt;stamp&gt;-&lt;label&gt;/.
 *     A checkpoint with no manifest (a run that ended half way) is never listed or restored.</li>
 * <li>{@link #verify} checks every file's size and SHA-256 against the manifest, and refuses a path that leaves the folder.</li>
 * <li>{@link #restore} refuses a damaged checkpoint, saves the current save folder as "before-restore" first when it holds
 *     anything, then makes the save folder match the checkpoint. A working save is never overwritten without that copy.</li>
 * <li>{@link #prune} removes only complete checkpoints older than the newest ones kept.</li>
 * </ul>
 * Pure Java: AxisoCoreJvmTest drives it.
 */
public final class SaveGuardian {
    public static final String MANIFEST = "manifest.tsv";
    private static final String MAGIC = "axiso-save-checkpoint";
    private static final int FORMAT = 1;
    private final File vault;

    public SaveGuardian(File vault) { this.vault = vault; }

    /**
     * A checkpoint of saveDir for a game: copies every file under vault/&lt;storageKey&gt;/&lt;new folder&gt;, with a manifest.
     * The save folder is only read. The new folder's name starts with the time in milliseconds, so {@link #list} sorts by age.
     */
    public File checkpoint(String storageKey, File saveDir, String label) throws IOException {
        if (saveDir == null || !saveDir.isDirectory()) throw new IOException("save folder does not exist: " + saveDir);
        File gameDir = new File(vault, checkName(storageKey));
        if (!gameDir.isDirectory() && !gameDir.mkdirs()) throw new IOException("cannot make vault folder: " + gameDir);
        long now = System.currentTimeMillis();
        String stamp = String.format(Locale.ROOT, "%013d", now);
        String name = stamp + "-" + safe(label, 24);
        File dir = new File(gameDir, name);
        for (int n = 2; dir.exists(); n++) dir = new File(gameDir, name + "-" + n);
        if (!dir.mkdirs()) throw new IOException("cannot make checkpoint folder: " + dir);
        try {
            List<String> lines = new ArrayList<>();
            lines.add(MAGIC + "\t" + FORMAT);
            lines.add("label\t" + Tsv.esc(label == null ? "" : label));
            lines.add("created\t" + now);
            copyInto(saveDir, saveDir, dir, lines);
            Files.write(new File(dir, MANIFEST).toPath(), (String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            deleteTree(dir);
            throw e;
        }
        return dir;
    }

    /** Whether the checkpoint's manifest reads and every file it names has its recorded size and SHA-256 */
    public boolean verify(File checkpointDir) {
        try {
            readManifest(checkpointDir);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Makes saveDir match the checkpoint. First, when saveDir holds anything, it becomes a checkpoint labelled
     * "before-restore" (its path is returned; null when saveDir was empty). A damaged checkpoint is refused before anything
     * in the save folder is changed. Files in the save folder that the checkpoint does not have are removed from the save
     * folder only (their copy is in the before-restore checkpoint). Nothing outside saveDir is touched.
     */
    public File restore(String storageKey, File checkpointDir, File saveDir) throws IOException {
        List<String[]> entries = readManifest(checkpointDir);
        File safety = null;
        if (saveDir.isDirectory() && !isEmpty(saveDir)) safety = checkpoint(storageKey, saveDir, "before-restore");
        if (!saveDir.isDirectory() && !saveDir.mkdirs()) throw new IOException("cannot make save folder: " + saveDir);
        List<String> keep = new ArrayList<>();
        for (String[] e : entries) keep.add(e[0]);
        for (File f : filesOf(saveDir)) {
            String rel = rel(saveDir, f);
            if (rel == null || keep.contains(rel)) continue;
            if (!f.delete()) throw new IOException("cannot remove extra file: " + f);
        }
        for (String[] e : entries) {
            String rel = e[0].replace('/', File.separatorChar);
            File from = new File(checkpointDir, rel);
            File to = new File(saveDir, rel);
            File parent = to.getParentFile();
            if (parent != null && !parent.isDirectory() && !parent.mkdirs()) throw new IOException("cannot make " + parent);
            copyFile(from, to);
            if (!sha256(to).equalsIgnoreCase(e[1])) throw new IOException("restored file did not verify: " + e[0]);
        }
        return safety;
    }

    /** Complete checkpoints of a game, newest first */
    public List<File> list(String storageKey) {
        File[] kids = new File(vault, checkName(storageKey)).listFiles();
        List<File> out = new ArrayList<>();
        if (kids != null) {
            for (File d : kids) {
                if (d.isDirectory() && new File(d, MANIFEST).isFile()) out.add(d);
            }
        }
        out.sort((a, b) -> b.getName().compareTo(a.getName()));
        return out;
    }

    /** Removes complete checkpoints older than the newest keep of a game; returns how many were removed. A keep below 1 removes none. */
    public int prune(String storageKey, int keep) {
        List<File> all = list(storageKey);
        int removed = 0;
        for (int i = Math.max(1, keep); i < all.size(); i++) {
            if (deleteTree(all.get(i))) removed++;
        }
        return removed;
    }

    // ---- manifest ----

    /** The entries of a checkpoint, each {relative path, sha256, size}, all checked; IOException at the first fault */
    private static List<String[]> readManifest(File checkpointDir) throws IOException {
        if (checkpointDir == null || !checkpointDir.isDirectory()) throw new IOException("checkpoint folder does not exist");
        File mf = new File(checkpointDir, MANIFEST);
        if (!mf.isFile()) throw new IOException("checkpoint has no manifest");
        List<String> lines = Files.readAllLines(mf.toPath(), StandardCharsets.UTF_8);
        if (lines.size() < 2) throw new IOException("manifest is too short");
        String[] head = lines.get(0).split("\t", -1);
        if (head.length != 2 || !MAGIC.equals(head[0]) || !String.valueOf(FORMAT).equals(head[1])) {
            throw new IOException("not an Axiso save checkpoint");
        }
        List<String[]> files = new ArrayList<>();
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isEmpty()) continue;
            int n = i + 1;
            String[] f = line.split("\t", -1);
            if (f.length == 2) continue;   // label, created
            if (f.length != 4 || !"file".equals(f[0])) throw new IOException("bad manifest line " + n);
            String rel = Tsv.unesc(f[3]);
            if (!safeRel(rel)) throw new IOException("manifest path leaves the checkpoint: " + rel);
            File file = new File(checkpointDir, rel.replace('/', File.separatorChar));
            if (!file.isFile()) throw new IOException("missing file: " + rel);
            long size;
            try {
                size = Long.parseLong(f[1]);
            } catch (NumberFormatException e) {
                throw new IOException("bad size on line " + n);
            }
            if (file.length() != size) throw new IOException("size changed: " + rel);
            if (!sha256(file).equalsIgnoreCase(f[2])) throw new IOException("checksum changed: " + rel);
            files.add(new String[] {rel, f[2], f[1]});
        }
        return files;
    }

    private static boolean safeRel(String rel) {
        if (rel == null || rel.isEmpty() || rel.startsWith("/") || rel.indexOf('\\') >= 0 || rel.indexOf(':') >= 0) return false;
        for (String seg : rel.split("/", -1)) {
            if (seg.isEmpty() || seg.equals(".") || seg.equals("..")) return false;
        }
        return true;
    }

    // ---- files ----

    /** Copies every regular file under dir into out (same relative paths), and adds its manifest line */
    private static void copyInto(File base, File dir, File out, List<String> lines) throws IOException {
        File[] kids = dir.listFiles();
        if (kids == null) return;
        Arrays.sort(kids, (a, b) -> a.getName().compareTo(b.getName()));
        for (File f : kids) {
            if (f.isDirectory()) {
                copyInto(base, f, out, lines);
                continue;
            }
            if (!f.isFile()) continue;
            String rel = rel(base, f);
            if (rel == null) continue;
            File to = new File(out, rel.replace('/', File.separatorChar));
            File parent = to.getParentFile();
            if (parent != null && !parent.isDirectory() && !parent.mkdirs()) throw new IOException("cannot make " + parent);
            copyFile(f, to);
            lines.add("file\t" + f.length() + "\t" + sha256(f) + "\t" + Tsv.esc(rel));
        }
    }

    /** Every regular file under dir, deepest folders included; empty when dir does not exist */
    private static List<File> filesOf(File dir) {
        List<File> out = new ArrayList<>();
        collectFiles(dir, out);
        return out;
    }

    private static void collectFiles(File dir, List<File> out) {
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File f : kids) {
            if (f.isDirectory()) collectFiles(f, out);
            else if (f.isFile()) out.add(f);
        }
    }

    /** The relative path of f under base with '/' separators, or null when it is not inside base */
    private static String rel(File base, File f) {
        String r;
        try {
            r = base.toPath().toAbsolutePath().normalize().relativize(f.toPath().toAbsolutePath().normalize()).toString();
        } catch (IllegalArgumentException e) {
            return null;
        }
        r = r.replace(File.separatorChar, '/');
        if (r.isEmpty() || r.startsWith("/") || r.equals("..") || r.startsWith("../")) return null;
        return r;
    }

    private static boolean isEmpty(File dir) {
        File[] kids = dir.listFiles();
        return kids == null || kids.length == 0;
    }

    private static void copyFile(File from, File to) throws IOException {
        Files.copy(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    /** Deletes a folder and all it holds; true when nothing is left of it */
    private static boolean deleteTree(File f) {
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteTree(k);
        }
        return f.delete() || !f.exists();
    }

    private static String checkName(String storageKey) {
        String s = safe(storageKey, 64);
        if (s.equals("checkpoint")) throw new IllegalArgumentException("storage key is empty");
        return s;
    }

    /** A folder-name piece: letters, digits, '-', '_' and '.' kept, anything else '_', cut to max; "checkpoint" when empty */
    private static String safe(String s, int max) {
        if (s == null) return "checkpoint";
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length() && b.length() < max; i++) {
            char c = s.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '-' || c == '_' || c == '.';
            b.append(ok ? c : '_');
        }
        String out = b.toString();
        while (out.startsWith(".")) out = "_" + out.substring(1);
        return out.isEmpty() || out.equals(".") || out.equals("..") ? "checkpoint" : out;
    }

    /** SHA-256 of a file, lower-case hex */
    private static String sha256(File f) throws IOException {
        MessageDigest md;
        try {
            md = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 is not available", e);
        }
        byte[] buf = new byte[8192];
        try (InputStream in = new FileInputStream(f)) {
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        }
        byte[] d = md.digest();
        StringBuilder b = new StringBuilder(d.length * 2);
        for (byte x : d) b.append(String.format(Locale.ROOT, "%02x", x & 0xff));
        return b.toString();
    }
}
