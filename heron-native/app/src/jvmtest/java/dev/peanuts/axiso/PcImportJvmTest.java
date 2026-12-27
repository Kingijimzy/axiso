package dev.peanuts.axiso;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/**
 * PcProbe and PcLibrary on a plain JVM with made-up .exe files: PE header facts, graphics and guard detection, the
 * folder scan, the registry round trip, forget and the damaged-list error. tests/test_axiso_core.py compiles the
 * package and runs this. Prints "ok" (and nothing else) on success.
 */
public final class PcImportJvmTest {
    private PcImportJvmTest() {}

    public static void main(String[] args) throws Exception {
        File tmp = Files.createTempDirectory("axiso-pc").toFile();
        try {
            run(tmp);
        } finally {
            deleteTree(tmp);
        }
        System.out.println("ok");
    }

    private static void run(File tmp) throws Exception {
        File root = new File(tmp, "library");
        File game = new File(tmp, "GameFolder");
        File bin = new File(game, "bin");
        if (!bin.mkdirs()) throw new AssertionError("mkdirs failed");
        File exe = new File(bin, "Game.exe");
        writePe(exe, 0x014c, 0x10b, 2, "KERNEL32.dll", "D3D9.dll", "STEAM_API.dll");
        writeBytes(new File(game, "readme.txt"), "hello".getBytes(StandardCharsets.UTF_8));
        writePe(new File(game, "vcredist_x86.exe"), 0x014c, 0x10b, 2, "KERNEL32.dll");
        File small = new File(game, "tiny.exe");
        writeBytes(small, new byte[2000]);

        // The probe reads the header: x86, 32-bit, window program, D3D9 and Steam
        PcProbe.Info info = PcProbe.read(exe);
        check(info.machine == PcProbe.Machine.X86, "machine");
        check(info.bits == 32, "bits");
        check(info.subsystem == 2 && info.windowProgram(), "subsystem");
        check(info.subsystemLabel().equals("window program"), "subsystem label");
        check(info.imports.size() == 3, "imports");
        check(info.imports.get(0).equals("kernel32.dll") && info.imports.get(1).equals("d3d9.dll")
                && info.imports.get(2).equals("steam_api.dll"), "import names");
        check(info.graphics.size() == 1 && info.graphics.get(0).equals("Direct3D 9"), "graphics");
        check(info.guards.size() == 1 && info.guards.get(0).equals("Steam"), "guards");
        check(!info.dotNet, "dotNet");
        check(info.fit().contains("Steam"), "fit: " + info.fit());
        // A plain 32-bit Direct3D 9 game, with no guard: the recompiler advice
        File plain = new File(tmp, "Plain");
        if (!plain.mkdirs()) throw new AssertionError("mkdirs failed");
        writePe(new File(plain, "Plain.exe"), 0x014c, 0x10b, 2, "KERNEL32.dll", "D3D9.dll");
        PcProbe.Info pinfo = PcProbe.read(new File(plain, "Plain.exe"));
        check(pinfo.guards.isEmpty(), "plain guards");
        check(pinfo.fit().contains("recompiler"), "plain fit: " + pinfo.fit());

        // Scan: only the big game .exe; the helper name and the tiny file are left out
        List<File> exes = PcLibrary.exes(game);
        check(exes.size() == 1 && exes.get(0).getName().equals("Game.exe"), "scan: " + exes);
        check(PcLibrary.pick(game).equals(exe), "pick");

        // Import, then import again: one row
        PcLibrary.Entry e = PcLibrary.importGame(root, game);
        check(e.id.startsWith("pc-") && PcLibrary.validId(e.id), "id: " + e.id);
        check(e.name.equals("Game"), "name: " + e.name);
        check(e.folder.equals(game.getAbsolutePath()), "folder");
        check(e.exe.equals("bin/Game.exe"), "exe: " + e.exe);
        check(e.exeBytes == exe.length(), "exe bytes");
        check(e.sha256.length() == 64 && e.sha256.equals(PcLibrary.sha256(exe)), "sha256");
        check(e.id.equals(PcLibrary.idFor(e.sha256)), "id from sha");
        check(e.machine.equals("x86") && e.bits == 32 && e.subsystem == 2, "stored header facts");
        check(e.graphics.equals("Direct3D 9") && e.guards.equals("Steam"), "stored graphics and guards");
        check(e.fit.contains("Steam"), "stored fit");
        check(e.identity().platform == Platform.PC_COMPAT, "identity platform");
        check(e.identity().key().equals("pccompat:" + e.id), "identity key: " + e.identity().key());
        PcLibrary.Entry again = PcLibrary.importGame(root, game);
        check(again.id.equals(e.id), "same id");
        List<PcLibrary.Entry> all = PcLibrary.load(root);
        check(all.size() == 1 && all.get(0).id.equals(e.id), "one row");
        check(PcLibrary.get(root, e.id) != null && PcLibrary.get(root, "pc-nope") == null, "get");
        check(PcLibrary.file(root).getPath().endsWith("pc" + File.separator + "pc.tsv"), "file path");

        // A 64-bit Direct3D 11 game: x64 and the runtime route
        File game64 = new File(tmp, "Game64");
        if (!game64.mkdirs()) throw new AssertionError("mkdirs failed");
        writePe(new File(game64, "WitcherPC.exe"), 0x8664, 0x20b, 2, "KERNEL32.dll", "D3D11.dll", "DXGI.dll");
        PcProbe.Info i64 = PcProbe.read(new File(game64, "WitcherPC.exe"));
        check(i64.machine == PcProbe.Machine.X64 && i64.bits == 64, "x64");
        check(i64.graphics.size() == 2 && i64.graphics.get(0).equals("Direct3D 11") && i64.graphics.get(1).equals("DXGI"),
                "64-bit graphics");
        check(i64.guards.isEmpty(), "64-bit guards");
        check(i64.fit().contains("runtime"), "64-bit fit: " + i64.fit());
        PcLibrary.Entry e2 = PcLibrary.importGame(root, game64);
        check(PcLibrary.load(root).size() == 2, "two rows");
        check(!e2.id.equals(e.id), "two ids");

        // A .NET console program
        File netDir = new File(tmp, "NetGame");
        if (!netDir.mkdirs()) throw new AssertionError("mkdirs failed");
        writePe(new File(netDir, "NetGame.exe"), 0x014c, 0x10b, 3, "MSCOREE.dll", "KERNEL32.dll");
        PcProbe.Info net = PcProbe.read(new File(netDir, "NetGame.exe"));
        check(net.dotNet, ".NET flag");
        check(net.subsystemLabel().equals("console program"), "console label");
        check(net.fit().contains(".NET"), ".NET fit: " + net.fit());

        // Not a Windows program, and a folder with no good .exe
        File badDir = new File(tmp, "BadGame");
        if (!badDir.mkdirs()) throw new AssertionError("mkdirs failed");
        writeBytes(new File(badDir, "Game.exe"), new byte[100000]);
        check(throwsIo(new File(badDir, "Game.exe")), "read of a non-PE file must fail");
        check(!PcLibrary.exes(badDir).isEmpty() && PcLibrary.pick(badDir) != null, "scan sees the file");
        boolean threw = false;
        try {
            PcLibrary.importGame(root, badDir);
        } catch (IOException expected) {
            threw = true;
        }
        check(threw, "import of a non-PE .exe must fail");
        check(PcLibrary.exes(new File(tmp, "NoSuchFolder")).isEmpty(), "missing folder");
        check(PcLibrary.exes(tmp).stream().noneMatch(f -> f.getName().equals("tiny.exe")), "tiny skipped");

        // Forget: the row goes, the game file stays
        check(PcLibrary.remove(root, e.id), "remove");
        check(!PcLibrary.remove(root, e.id), "second remove");
        check(PcLibrary.load(root).size() == 1, "one row left");
        check(exe.isFile(), "forget keeps the exe");

        // A damaged list is an error, not an empty library
        File root2 = new File(tmp, "Broken");
        File listDir = PcLibrary.file(root2).getParentFile();
        if (!listDir.mkdirs()) throw new AssertionError("mkdirs failed");
        writeBytes(PcLibrary.file(root2), "not an axiso list\n".getBytes(StandardCharsets.UTF_8));
        boolean broke = false;
        try {
            PcLibrary.load(root2);
        } catch (IOException expected) {
            broke = true;
        }
        check(broke, "damaged list must fail");
    }

    private static boolean throwsIo(File f) {
        try {
            PcProbe.read(f);
            return false;
        } catch (IOException e) {
            return true;
        }
    }

    /** A small but valid PE32/PE32+ file: one section, import descriptors for the given DLLs, 128 KB on disk */
    private static void writePe(File f, int machine, int magic, int subsystem, String... dlls) throws IOException {
        byte[] b = new byte[0x20000];
        b[0] = 'M';
        b[1] = 'Z';
        u32(b, 0x3c, 0x80);
        b[0x80] = 'P';
        b[0x81] = 'E';
        u16(b, 0x84, machine);
        u16(b, 0x86, 1);
        u16(b, 0x94, 224);
        int opt = 0x98;
        u16(b, opt, magic);
        u16(b, opt + 68, subsystem);
        boolean plus = magic == 0x20b;
        int dir = opt + (plus ? 112 : 96);
        u32(b, opt + (plus ? 108 : 92), 16);
        u32(b, dir + 8, 0x2000);
        u32(b, dir + 12, 0x100);
        int sec = opt + 224;
        byte[] name = ".idata".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(name, 0, b, sec, name.length);
        u32(b, sec + 8, 0x1000);
        u32(b, sec + 12, 0x2000);
        u32(b, sec + 16, 0x1000);
        u32(b, sec + 20, 0x400);
        int nameOff = 0x500;
        for (int i = 0; i < dlls.length; i++) {
            int d = 0x400 + i * 20;
            u32(b, d + 12, 0x2000 + (nameOff - 0x400));
            u32(b, d, 1);
            byte[] n = (dlls[i] + "\0").getBytes(StandardCharsets.US_ASCII);
            System.arraycopy(n, 0, b, nameOff, n.length);
            nameOff += n.length;
        }
        writeBytes(f, b);
    }

    private static void u16(byte[] b, int off, int v) {
        b[off] = (byte) (v & 0xff);
        b[off + 1] = (byte) ((v >>> 8) & 0xff);
    }

    private static void u32(byte[] b, int off, int v) {
        b[off] = (byte) (v & 0xff);
        b[off + 1] = (byte) ((v >>> 8) & 0xff);
        b[off + 2] = (byte) ((v >>> 16) & 0xff);
        b[off + 3] = (byte) ((v >>> 24) & 0xff);
    }

    private static void writeBytes(File f, byte[] b) throws IOException {
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(b);
        }
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    private static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }
}
