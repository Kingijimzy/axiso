package dev.peanuts.axiso;

/** Tab-separated text helpers shared by this package's small files: one line a row, tabs, line ends and backslashes escaped. */
final class Tsv {
    private Tsv() {}

    /** A value as it goes into a cell: backslash, tab, newline and carriage return are escaped; null is empty */
    static String esc(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\': b.append("\\\\"); break;
                case '\t': b.append("\\t"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                default: b.append(c);
            }
        }
        return b.toString();
    }

    /** The value of a cell written by {@link #esc}; a raw tab or line end inside the text is dropped */
    static String unesc(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                switch (n) {
                    case 't': b.append('\t'); break;
                    case 'n': b.append('\n'); break;
                    case 'r': b.append('\r'); break;
                    case '\\': b.append('\\'); break;
                    default: b.append('\\').append(n);
                }
            } else if (c != '\t' && c != '\n' && c != '\r') {
                b.append(c);
            }
        }
        return b.toString();
    }
}
