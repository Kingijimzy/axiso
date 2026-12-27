package dev.peanuts.axiso;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Reads one Windows .exe (a PE file) and reports what it is (Axiso 2.0, PC import): CPU type, 32- or 64-bit, window or
 * console program, the DLLs it imports, the graphics API those imports name, and launcher, store or anti-cheat guards.
 * The facts show which PC route fits: the PC runtime (Wine + Box64 + DXVK, the Winlator shape) or the static recompiler
 * (one port per game). Nothing here runs the game, and an import list is not the whole story: a game that loads
 * Direct3D at run time names no graphics DLL here. Pure Java: PcImportJvmTest drives it.
 */
public final class PcProbe {
    public enum Machine {
        X86("x86"), X64("x64"), ARM64("arm64"), ARM("arm"), OTHER("other");

        public final String label;

        Machine(String label) { this.label = label; }

        static Machine of(int code) {
            switch (code) {
                case 0x014c: return X86;
                case 0x8664: return X64;
                case 0xaa64: return ARM64;
                case 0x01c0:
                case 0x01c2:
                case 0x01c4: return ARM;
                default: return OTHER;
            }
        }
    }

    /** What the .exe itself says */
    public static final class Info {
        public final Machine machine;
        /** 32 or 64 */
        public final int bits;
        /** Windows subsystem number: 2 is a window program, 3 is a console program */
        public final int subsystem;
        /** Every imported DLL, lower case, in file order */
        public final List<String> imports;
        /** Graphics APIs named by the imports, in file order, each once */
        public final List<String> graphics;
        /** Launchers, stores and anti-cheat named by the imports, each once */
        public final List<String> guards;
        /** The .exe has a .NET runtime header */
        public final boolean dotNet;

        Info(Machine machine, int bits, int subsystem, List<String> imports, List<String> graphics, List<String> guards,
             boolean dotNet) {
            this.machine = machine;
            this.bits = bits;
            this.subsystem = subsystem;
            this.imports = Collections.unmodifiableList(imports);
            this.graphics = Collections.unmodifiableList(graphics);
            this.guards = Collections.unmodifiableList(guards);
            this.dotNet = dotNet;
        }

        /** Whether it is a window program (the normal shape of a game) */
        public boolean windowProgram() { return subsystem == 2; }

        /** The subsystem as the player reads it */
        public String subsystemLabel() {
            if (subsystem == 2) return "window program";
            if (subsystem == 3) return "console program";
            return "subsystem " + subsystem;
        }

        /**
         * The PC route that fits these facts, in one or two short sentences. This is advice from the .exe header only;
         * it does not promise that the game runs.
         */
        public String fit() {
            if (machine != Machine.X86 && machine != Machine.X64) {
                return "Not an x86 or x64 .exe. Both PC routes need one.";
            }
            if (!guards.isEmpty()) {
                return "Uses " + join(guards) + ". A launcher, store or anti-cheat usually blocks a port and a runtime run.";
            }
            if (dotNet) return "Uses .NET. Most PC routes do not cover .NET games.";
            if (machine == Machine.X86 && (graphics.contains("Direct3D 9") || graphics.contains("Direct3D 8"))) {
                return "Good first target for the PC recompiler route: 32-bit x86 and Direct3D 9.";
            }
            if (machine == Machine.X86) {
                return "32-bit x86. The recompiler route covers it when it uses Direct3D 9 or 11; the runtime route handles it too.";
            }
            return "64-bit x64. The PC runtime route (Wine + Box64 + DXVK) is the fit for it. The recompiler route for x64 is newer.";
        }
    }

    private static final long MAX_IMPORT_DESCRIPTORS = 512;
    private static final int MAX_DLL_NAME = 96;

    private PcProbe() {}

    /** Reads the .exe; a file that is not a 32- or 64-bit Windows .exe is an IOException */
    public static Info read(File exe) throws IOException {
        if (exe == null) throw new IllegalArgumentException("exe is null");
        try (RandomAccessFile f = new RandomAccessFile(exe, "r")) {
            long len = f.length();
            if (len < 0x40) throw new IOException("too short to be a Windows .exe: " + exe.getName());
            byte[] head = new byte[0x40];
            f.seek(0);
            f.readFully(head);
            if (head[0] != 'M' || head[1] != 'Z') throw new IOException("no MZ header: " + exe.getName());
            long pe = u32(head, 0x3c);
            if (pe < 0x40 || pe + 24 > len) throw new IOException("bad PE header offset: " + exe.getName());
            byte[] coff = new byte[24];
            f.seek(pe);
            f.readFully(coff);
            if (coff[0] != 'P' || coff[1] != 'E' || coff[2] != 0 || coff[3] != 0) {
                throw new IOException("no PE signature: " + exe.getName());
            }
            Machine machine = Machine.of(u16(coff, 4));
            int sections = u16(coff, 6);
            int optSize = u16(coff, 20);
            long opt = pe + 24;
            if (optSize < 96 || opt + optSize > len) throw new IOException("bad optional header: " + exe.getName());
            byte[] oh = new byte[Math.min(optSize, 256)];
            f.seek(opt);
            f.readFully(oh);
            int magic = u16(oh, 0);
            int bits;
            if (magic == 0x10b) bits = 32;
            else if (magic == 0x20b) bits = 64;
            else throw new IOException("not a PE32 or PE32+ image: " + exe.getName());
            int subsystem = u16(oh, 68);
            int dirBase = bits == 64 ? 112 : 96;
            long dirCount = oh.length >= dirBase - 4 ? u32(oh, bits == 64 ? 108 : 92) : 0;
            long importRva = dirCount > 1 && oh.length >= dirBase + 16 ? u32(oh, dirBase + 8) : 0;
            long clrRva = dirCount > 14 && oh.length >= dirBase + 14 * 8 + 8 ? u32(oh, dirBase + 14 * 8) : 0;
            long clrSize = dirCount > 14 && oh.length >= dirBase + 14 * 8 + 8 ? u32(oh, dirBase + 14 * 8 + 4) : 0;

            List<long[]> secs = new ArrayList<>();
            long secTable = opt + optSize;
            if (sections < 0 || sections > 96 || secTable + (long) sections * 40 > len) {
                throw new IOException("bad section table: " + exe.getName());
            }
            for (int i = 0; i < sections; i++) {
                byte[] s = new byte[40];
                f.seek(secTable + (long) i * 40);
                f.readFully(s);
                secs.add(new long[] { u32(s, 12), Math.max(u32(s, 8), u32(s, 16)), u32(s, 20) });
            }

            List<String> imports = new ArrayList<>();
            if (importRva != 0) {
                long desc = rvaToOffset(secs, importRva, len);
                if (desc >= 0) {
                    byte[] d = new byte[20];
                    for (long n = 0; n < MAX_IMPORT_DESCRIPTORS; n++) {
                        long at = desc + n * 20;
                        if (at + 20 > len) break;
                        f.seek(at);
                        f.readFully(d);
                        long nameRva = u32(d, 12);
                        long oft = u32(d, 0);
                        long ft = u32(d, 16);
                        if (nameRva == 0 && oft == 0 && ft == 0) break;
                        if (nameRva == 0) continue;
                        long no = rvaToOffset(secs, nameRva, len);
                        if (no < 0) continue;
                        String name = readName(f, no, len);
                        if (!name.isEmpty()) imports.add(name.toLowerCase(Locale.ROOT));
                    }
                }
            }
            Set<String> graphics = new LinkedHashSet<>();
            Set<String> guards = new LinkedHashSet<>();
            for (String dll : imports) {
                String g = graphicsOf(dll);
                if (g != null) graphics.add(g);
                String u = guardOf(dll);
                if (u != null) guards.add(u);
            }
            boolean dotNet = (clrRva != 0 && clrSize != 0) || imports.contains("mscoree.dll");
            return new Info(machine, bits, subsystem, imports, new ArrayList<>(graphics), new ArrayList<>(guards), dotNet);
        }
    }

    private static String graphicsOf(String dll) {
        switch (dll) {
            case "ddraw.dll": return "DirectDraw";
            case "d3d8.dll": return "Direct3D 8";
            case "d3d9.dll": return "Direct3D 9";
            case "d3d10.dll":
            case "d3d10_1.dll": return "Direct3D 10";
            case "d3d11.dll": return "Direct3D 11";
            case "d3d12.dll": return "Direct3D 12";
            case "dxgi.dll": return "DXGI";
            case "opengl32.dll": return "OpenGL";
            case "vulkan-1.dll": return "Vulkan";
            default: return null;
        }
    }

    private static String guardOf(String dll) {
        if (dll.equals("steam_api.dll") || dll.equals("steam_api64.dll")) return "Steam";
        if (dll.equals("galaxy.dll") || dll.equals("galaxy64.dll")) return "GOG Galaxy";
        if (dll.startsWith("uplay") || dll.startsWith("upc_r") || dll.startsWith("ubiorbitapi")) return "Ubisoft Connect";
        if (dll.equals("origincore.dll") || dll.startsWith("eossdk")) return "EA app";
        if (dll.startsWith("easyanticheat") || dll.startsWith("eac_")) return "Easy Anti-Cheat";
        if (dll.startsWith("becclient") || dll.startsWith("battleye")) return "BattlEye";
        return null;
    }

    private static long rvaToOffset(List<long[]> secs, long rva, long len) {
        for (long[] s : secs) {
            long va = s[0];
            long span = s[1];
            long raw = s[2];
            if (rva >= va && rva < va + span) {
                long off = raw + (rva - va);
                return off >= 0 && off < len ? off : -1;
            }
        }
        return -1;
    }

    private static String readName(RandomAccessFile f, long off, long len) throws IOException {
        StringBuilder b = new StringBuilder();
        f.seek(off);
        for (int i = 0; i < MAX_DLL_NAME && off + i < len; i++) {
            int c = f.read();
            if (c <= 0) break;
            b.append((char) c);
        }
        return b.toString().trim();
    }

    private static int u16(byte[] b, int off) {
        return (b[off] & 0xff) | (b[off + 1] & 0xff) << 8;
    }

    private static long u32(byte[] b, int off) {
        return (b[off] & 0xffL) | (b[off + 1] & 0xffL) << 8 | (b[off + 2] & 0xffL) << 16 | (b[off + 3] & 0xffL) << 24;
    }

    private static String join(List<String> items) {
        StringBuilder b = new StringBuilder();
        for (String s : items) {
            if (b.length() > 0) b.append(", ");
            b.append(s);
        }
        return b.toString();
    }
}
