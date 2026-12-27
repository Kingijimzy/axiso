package dev.peanuts.axiso;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Companion ledger: what companions are installed on this phone, read from the companion folders the app keeps
 * (Axiso 2.0, Companion Manager). It reads the folders only; it never installs, moves or deletes a file.
 * <ul>
 * <li>A companion package is a folder that is not hidden and does not end in {@code .new} or {@code .old}, with a
 *     {@code dualscreen/manifest.json} that names a title ID. The folder name is the package name.</li>
 * <li>The version comes from {@code installed.json}; "?" when that file is absent or unreadable and
 *     {@code package.json} is there (an install from an older app version).</li>
 * <li>{@link Entry#verified} is true only when {@code installed.json} says the digest was checked against the
 *     publisher's: {"verified": true}.</li>
 * </ul>
 * Pure Java: Axiso3JvmTest drives it.
 */
public final class CompanionLedger {
    private static final int HEAD = 4096;

    private CompanionLedger() {}

    /** One installed companion */
    public static final class Entry {
        /** The companion root folder that holds it */
        public File root;
        /** The package folder: root/&lt;package name&gt; */
        public File dir;
        /** The package name (the folder's name) */
        public String folder = "";
        /** The title ID the manifest names, 16 upper-case hex digits; empty when it names none */
        public String titleId = "";
        /** The installed version, or "?" when installed.json is absent or unreadable */
        public String version = "?";
        /** Whether installed.json says the digest was checked against the publisher's */
        public boolean verified;
        /** The size of every file in the package folder, in bytes */
        public long bytes;
    }

    /** Every companion in the given roots, ordered by title ID then package name; a missing root adds nothing */
    public static List<Entry> scan(List<File> roots) {
        List<Entry> out = new ArrayList<>();
        if (roots == null) return out;
        for (File root : roots) {
            if (root == null) continue;
            String[] names = root.list();
            if (names == null) continue;
            Arrays.sort(names);
            for (String n : names) {
                if (n.startsWith(".") || n.endsWith(".new") || n.endsWith(".old")) continue;
                File dir = new File(root, n);
                if (!dir.isDirectory()) continue;
                Entry e = read(root, dir, n);
                if (e != null) out.add(e);
            }
        }
        out.sort((a, b) -> {
            int c = a.titleId.compareTo(b.titleId);
            return c != 0 ? c : a.folder.compareTo(b.folder);
        });
        return out;
    }

    /** One package folder, or null when it is not a companion package (no manifest.json with a title ID) */
    static Entry read(File root, File dir, String folder) {
        File manifest = new File(dir, "dualscreen/manifest.json");
        if (!manifest.isFile()) return null;
        String title = titleId(head(manifest));
        if (title.isEmpty()) return null;
        Entry e = new Entry();
        e.root = root;
        e.dir = dir;
        e.folder = folder;
        e.titleId = title;
        File installed = new File(dir, "installed.json");
        String json = installed.isFile() ? head(installed) : null;
        if (json != null) {
            String v = stringValue(json, "version");
            if (!v.isEmpty()) e.version = v;
            e.verified = "true".equalsIgnoreCase(value(json, "verified"));
        } else if (new File(dir, "package.json").isFile()) {
            e.version = "?";
        } else {
            return null;   // neither file: not a package the app installed
        }
        e.bytes = size(dir);
        return e;
    }

    /**
     * The title ID a manifest names, as 16 upper-case hex digits, or "" when it names none. The manifest's first
     * {@code "title_id"} is read as a hex string, a 0x number or a decimal number (the same value the companion
     * runtime reads).
     */
    static String titleId(String json) {
        String v = value(json, "title_id");
        if (v.isEmpty()) return "";
        boolean hex = true;
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            boolean ok = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
            if (!ok) {
                hex = false;
                break;
            }
        }
        String digits;
        if (v.startsWith("0x") || v.startsWith("0X")) digits = hexDigits(v.substring(2));
        else if (hex) digits = v.toUpperCase(java.util.Locale.ROOT);
        else if (v.matches("[0-9]+")) {
            try {
                digits = String.format(java.util.Locale.ROOT, "%016X", Long.parseUnsignedLong(v));
            } catch (NumberFormatException e) {
                return "";
            }
        } else digits = hexDigits(v);
        if (digits.length() < 8 || digits.length() > 16) return "";
        StringBuilder b = new StringBuilder();
        for (int i = digits.length(); i < 16; i++) b.append('0');
        return b.append(digits).toString();
    }

    private static String hexDigits(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F')) b.append(Character.toUpperCase(c));
        }
        return b.toString();
    }

    /** The value after the first "key": as a string (quotes off) or a word (true, numbers); "" when there is none */
    static String value(String json, String key) {
        if (json == null) return "";
        int at = json.indexOf("\"" + key + "\"");
        if (at < 0) return "";
        int i = at + key.length() + 2;
        while (i < json.length() && (json.charAt(i) == ' ' || json.charAt(i) == '\t' || json.charAt(i) == '\n' || json.charAt(i) == '\r')) i++;
        if (i >= json.length() || json.charAt(i) != ':') return "";
        i++;
        while (i < json.length() && (json.charAt(i) == ' ' || json.charAt(i) == '\t' || json.charAt(i) == '\n' || json.charAt(i) == '\r')) i++;
        if (i >= json.length()) return "";
        if (json.charAt(i) == '"') {
            int end = json.indexOf('"', i + 1);
            return end < 0 ? "" : json.substring(i + 1, end);
        }
        int j = i;
        while (j < json.length()) {
            char c = json.charAt(j);
            if (c == ',' || c == '}' || c == ']' || c == ' ' || c == '\n' || c == '\r' || c == '\t') break;
            j++;
        }
        return json.substring(i, j);
    }

    private static String stringValue(String json, String key) { return value(json, key); }

    /** The first bytes of a file as text; "" when it cannot be read */
    static String head(File f) {
        byte[] b = new byte[HEAD];
        int n = 0;
        try (InputStream in = new FileInputStream(f)) {
            for (int k; n < b.length && (k = in.read(b, n, b.length - n)) > 0; ) n += k;
        } catch (IOException e) {
            return "";
        }
        return new String(b, 0, n, StandardCharsets.ISO_8859_1);
    }

    private static long size(File dir) {
        long total = 0;
        File[] kids = dir.listFiles();
        if (kids != null) {
            for (File f : kids) {
                if (f.isDirectory()) total += size(f);
                else if (f.isFile()) total += f.length();
            }
        }
        return total;
    }
}
