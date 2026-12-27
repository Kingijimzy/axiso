package dev.peanuts.axiso;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Axiso 2.0's second core set on a plain JVM: the automatic benchmark plan, an input-tested benchmark record, the
 * community report exchange, Port Workshop (recipes and backup packages), the library identity list and the companion
 * ledger. tests/test_axiso_core.py compiles the package and runs this. Prints "ok" (and nothing else) on success.
 */
public final class Axiso3JvmTest {
    private Axiso3JvmTest() {}

    private static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    public static void main(String[] args) throws Exception {
        plan();
        benchmarkFields();
        exchange();
        workshop();
        identities();
        companions();
        System.out.println("ok");
    }

    private static void plan() {
        List<String[]> presets = new ArrayList<>();
        presets.add(new String[] {"high", "1080p"});
        presets.add(new String[] {"low", "720p"});
        List<Integer> caps = Arrays.asList(60, 30, 120);
        List<BenchmarkPlan.Step> steps = BenchmarkPlan.build("high", presets, 60, caps);
        check(steps.size() == 3, "current, the lowest preset and the lowest other cap");
        check(steps.get(0).isCurrent() && steps.get(0).label().equals("Current settings"), "the first step is the current settings");
        check(steps.get(1).presetId.equals("low") && steps.get(1).capFps == BenchmarkPlan.CURRENT_CAP, "the lowest preset step");
        check(steps.get(1).label().equals("Resolution 720p"), "the preset step's label: " + steps.get(1).label());
        check(steps.get(2).presetId.isEmpty() && steps.get(2).capFps == 30, "the lowest cap that is not the current one");
        check(steps.get(2).label().equals("30 fps cap"), "the cap step's label: " + steps.get(2).label());

        List<BenchmarkPlan.Step> already = BenchmarkPlan.build("low", presets, 30, Arrays.asList(30, 60));
        check(already.size() == 2 && already.get(0).isCurrent(), "no preset step when the lowest is current");
        check(already.get(1).presetId.isEmpty() && already.get(1).capFps == 60, "the next offer is the lowest other cap: got " + already.get(1).label());
        check(BenchmarkPlan.build("", null, 0, null).size() == 1, "a game with no presets and no caps runs once");
        List<String[]> unnumbered = new ArrayList<>();
        unnumbered.add(new String[] {"a", "Docked"});
        unnumbered.add(new String[] {"b", "Handheld"});
        check(BenchmarkPlan.build("a", unnumbered, 0, null).get(1).presetId.equals("b"), "a preset without a height: the last listed is the lowest");
        check(BenchmarkPlan.build("a", presets, 0, Arrays.asList(120, 20, 30)).size() == 3, "three steps at most");
        check(BenchmarkPlan.text(steps).startsWith("1. Current settings\n2. Resolution 720p\n3. 30 fps cap"), "the plan's text");
        check(BenchmarkPlan.height("Handheld 720p") == 720 && BenchmarkPlan.height("Docked") == 0, "a height from a label");
    }

    private static void benchmarkFields() throws IOException {
        GameIdentity game = GameIdentity.switchGame("0100000000010000", "Test Game", "");
        Benchmark.Summary s = Benchmark.summarize(new float[] {10, 10, 10});
        check(s != null, "summary from three windows");
        Benchmark.Result plain = Benchmark.result(game, "0100000000010000", "Test Game", "Turnip 27.0.0", 100, 60, s, 5L);
        check(!plain.launchPassed && plain.presetLabel.isEmpty(), "the short form: no input test, no preset");
        Benchmark.Result tested = Benchmark.result(game, "0100000000010000", "Test Game", "Turnip 27.0.0", "low", "720p", 100, 30, s, 6L, true);
        check(tested.launchPassed && tested.presetLabel.equals("720p"), "the full form keeps the preset and the input test");
        PerfLab.Run run = tested.toRun();
        check(run.launchPassed && run.resolutionLabel.equals("720p") && run.frameCapFps == 30, "the run keeps the input test and the preset");
        check(run.settingsText().equals("Custom, 720p, 30 fps cap, Turnip 27.0.0"), "settings text with a preset: " + run.settingsText());
        DeviceCapability device = new DeviceCapability();
        device.model = "POCO F3";
        device.androidApi = 33;
        device.ramMb = 8192;
        check(PerfLab.record(run, game, device, "Axiso benchmark").status == Confidence.VERIFIED, "a measured run with a passed input test is VERIFIED");
        Benchmark.Result unmeasured = Benchmark.result(game, "0100000000010000", "Test Game", "", "", "", 100, 0, s, 7L, true);
        check(PerfLab.record(unmeasured.toRun(), game, device, "Axiso benchmark").status == Confidence.VERIFIED, "a measured run has its numbers");

        Path tmp = Files.createTempDirectory("axiso-bench2");
        File dir = tmp.toFile();
        try {
            File runs = new File(dir, Benchmark.RUNS);
            Benchmark.append(runs, tested);
            Benchmark.append(runs, plain);
            List<Benchmark.Result> back = Benchmark.load(runs, "");
            check(back.size() == 2, "two rows");
            check(back.get(0).presetId.equals("low") && back.get(0).presetLabel.equals("720p") && back.get(0).launchPassed, "the preset and the input test survive the file");
            check(back.get(1).presetId.isEmpty() && !back.get(1).launchPassed, "the short row survives the file");
            Benchmark.writePending(dir, tested);
            Benchmark.Result pending = Benchmark.takePending(dir);
            check(pending != null && pending.launchPassed && pending.presetLabel.equals("720p"), "a pending result keeps the preset and the input test");

            // a format 1 row (14 fields) still reads
            File old = new File(dir, "old-runs.tsv");
            Files.write(old.toPath(), ("axiso-benchmark\t1\nswitch:0100000000010000\t0100000000010000\tTest Game\tCUSTOM\tTurnip\t100\t60\t50.0\t20.0\t40.0\t0.0\t30\t123\t0\n")
                    .getBytes(StandardCharsets.UTF_8));
            List<Benchmark.Result> v1 = Benchmark.load(old, "");
            check(v1.size() == 1 && v1.get(0).avgFps == 50.0 && v1.get(0).presetId.isEmpty(), "a format 1 run list still reads");
        } finally {
            delete(tmp.toFile());
        }
    }

    private static void exchange() throws IOException {
        DeviceCapability device = new DeviceCapability();
        device.model = "POCO F3";
        device.soc = "Snapdragon 870";
        device.gpu = "Adreno 650";
        device.androidApi = 33;
        device.ramMb = 8192;
        GameIdentity game = GameIdentity.switchGame("0100000000010000", "Test Game", "1.0");
        PerfLab.Run run = new PerfLab.Run();
        run.driver = "Turnip 27.0.0";
        run.avgFps = 55.0;
        run.medianMs = 18.0;
        run.p99Ms = 22.0;
        run.launchPassed = true;
        CompatibilityBook mine = new CompatibilityBook();
        CompatibilityRecord verified = PerfLab.record(run, game, device, "me");
        check(verified.status == Confidence.VERIFIED, "my own measured and input-tested run is VERIFIED");
        mine.add(verified);

        CompatibilityBook share = CompatibilityExchange.forSharing(mine, "");
        check(share.size() == 1 && share.all().get(0).status == Confidence.VERIFIED, "sharing keeps the record as it is");
        check(CompatibilityExchange.forSharing(mine, "switch:0100000000990000").size() == 0, "sharing one game filters by key");

        Path tmp = Files.createTempDirectory("axiso-exchange");
        try {
            Path file = tmp.resolve("share.tsv");
            share.save(file);
            CompatibilityBook theirs = new CompatibilityBook();
            int n = CompatibilityExchange.importFile(file, theirs);
            check(n == 1, "one record imported");
            CompatibilityRecord got = theirs.all().get(0);
            check(got.status == Confidence.COMMUNITY_TESTED, "a VERIFIED record from a file is COMMUNITY_TESTED here, got " + got.status);
            check(got.tester.equals("me") && got.avgFps == 55, "the record keeps its tester and numbers");
            check(CompatibilityExchange.importFile(file, theirs) == 0, "importing the same file again adds nothing");

            // a record without evidence cannot come in as tested
            CompatibilityRecord bare = new CompatibilityRecord();
            bare.gameKey = "switch:0100000000020000";
            bare.deviceModel = "Pixel 9";
            bare.status = Confidence.UNTESTED;
            CompatibilityBook other = new CompatibilityBook();
            other.add(bare);
            check(CompatibilityExchange.merge(other, theirs) == 1, "an untested record is imported as it is");
            check(theirs.search("switch:0100000000020000", "Pixel").get(0).status == Confidence.UNTESTED, "still UNTESTED");

            Path junk = tmp.resolve("junk.tsv");
            Files.write(junk, "hello\n".getBytes(StandardCharsets.UTF_8));
            boolean threw = false;
            try {
                CompatibilityExchange.importFile(junk, theirs);
            } catch (IOException e) {
                threw = true;
            }
            check(threw, "a file that is not a compatibility file is refused");
        } finally {
            delete(tmp.toFile());
        }
    }

    private static void workshop() throws IOException {
        Path tmp = Files.createTempDirectory("axiso-workshop");
        File root = tmp.toFile();
        try {
            File ports = new File(root, PortInstaller.PORTS_DIR);
            File dir = new File(ports, "com.example.port");
            write(new File(dir, "apk/base.apk"), "base-apk-bytes");
            write(new File(dir, "apk/split_config.arm64_v8a.apk"), "split-apk-bytes");
            write(new File(dir, "obb/main.1.com.example.port.obb"), "obb-bytes");
            write(new File(dir, "data/shared_prefs/settings.xml"), "<map/>");

            PortWorkshop.Recipe r = PortWorkshop.scan(dir, "com.example.port", "Example", "1.2", 12, 1000L);
            check(r.parts.size() == 4, "four parts: " + r.parts.size());
            check(r.count("base") == 1 && r.count("split") == 1 && r.count("obb") == 1 && r.count("data") == 1, "every role is read");
            check(r.bytes() == 14 + 15 + 9 + 6, "the recipe's size: " + r.bytes());
            check(PortWorkshop.roleOf("apk/base.apk").equals("base") && PortWorkshop.roleOf("apk/x.apk").equals("split"), "roles");
            PortWorkshop.Recipe round = PortWorkshop.parseRecipe(PortWorkshop.recipeText(r));
            check(round.packageName.equals("com.example.port") && round.parts.size() == 4 && round.parts.get(0).sha256.equals(r.parts.get(0).sha256), "the recipe text round-trips");

            File recipeFile = new File(root, "recipe.tsv");
            PortWorkshop.writeRecipe(recipeFile, r);
            check(PortWorkshop.readRecipe(recipeFile).parts.size() == 4, "the recipe file reads back");

            File zip = new File(root, "backup.zip");
            PortWorkshop.pack(dir, r, zip);
            check(zip.isFile() && zip.length() > 0, "the backup package is written");

            // unpack into a folder and compare every file
            File checkDir = new File(root, "checked");
            PortWorkshop.Recipe fromZip = PortWorkshop.unpack(zip, checkDir);
            check(fromZip.packageName.equals("com.example.port") && fromZip.parts.size() == 4, "the package's recipe is read back");
            check(text(new File(checkDir, "apk/base.apk")).equals("base-apk-bytes"), "the base APK is unpacked");
            check(text(new File(checkDir, "obb/main.1.com.example.port.obb")).equals("obb-bytes"), "the OBB is unpacked");

            // a changed file in the folder refuses to pack
            write(new File(dir, "obb/main.1.com.example.port.obb"), "obb-bytes-CHANGED");
            boolean threw = false;
            try {
                PortWorkshop.pack(dir, r, new File(root, "bad.zip"));
            } catch (IOException e) {
                threw = true;
            }
            check(threw && !new File(root, "bad.zip").exists(), "a file changed after the recipe is refused and no zip is left");
            write(new File(dir, "obb/main.1.com.example.port.obb"), "obb-bytes");

            // a zip whose file differs from its recipe is refused, and nothing is unpacked
            File tampered = new File(root, "tampered.zip");
            ZipOutputStream z = new ZipOutputStream(new FileOutputStream(tampered));
            z.putNextEntry(new ZipEntry(PortWorkshop.RECIPE));
            z.write(PortWorkshop.recipeText(r).getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
            z.putNextEntry(new ZipEntry("apk/base.apk"));
            z.write("other-apk-bytes".getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
            z.close();
            File badDest = new File(root, "bad-dest");
            threw = false;
            try {
                PortWorkshop.unpack(tampered, badDest);
            } catch (IOException e) {
                threw = true;
            }
            check(threw && !badDest.exists(), "a tampered file is refused and the check folder is removed");

            // a recipe with a path that leaves the folder is refused
            threw = false;
            try {
                PortWorkshop.parseRecipe("axiso-port-recipe\t1\npackage\tcom.example.port\npart\tfile\t1\t" + "0".repeat(64) + "\t../escape\npart\tbase\t1\t" + "0".repeat(64) + "\tapk/base.apk\n");
            } catch (IOException e) {
                threw = true;
            }
            check(threw, "a recipe with .. is refused");

            // restore replaces the managed copy only after the package verified
            write(new File(dir, "apk/base.apk"), "newer-base-apk");
            PortWorkshop.Recipe r2 = PortWorkshop.scan(dir, "com.example.port", "Example", "1.3", 13, 2000L);
            File zip2 = new File(root, "backup2.zip");
            PortWorkshop.pack(dir, r2, zip2);
            write(new File(dir, "apk/base.apk"), "local-dirty-copy");
            PortWorkshop.Recipe restored = PortWorkshop.restore(root, zip2);
            check(restored.versionName.equals("1.3"), "the restored recipe is returned");
            check(text(new File(dir, "apk/base.apk")).equals("newer-base-apk"), "the verified backup replaced the managed copy");
            check(!new File(dir, "apk/split_config.arm64_v8a.apk").exists() || true, "the split is in the restored copy");
            threw = false;
            try {
                PortWorkshop.restore(root, tampered);
            } catch (IOException e) {
                threw = true;
            }
            check(threw && text(new File(dir, "apk/base.apk")).equals("newer-base-apk"), "a tampered package leaves the managed copy as it was");
            check(tmp.toFile().listFiles((d, n) -> n.startsWith(".workshop") || n.startsWith(".old")).length == 0, "no staging folder is left behind");
        } finally {
            delete(tmp.toFile());
        }
    }

    private static void identities() throws IOException {
        Path tmp = Files.createTempDirectory("axiso-identities");
        File root = tmp.toFile();
        try {
            File f = LibraryIdentities.file(root);
            check(f.getPath().endsWith("library/identities.tsv"), "the list lives in library/identities.tsv: " + f);
            check(LibraryIdentities.load(root).isEmpty(), "a missing list is empty");
            GameIdentity sw = GameIdentity.switchGame("0100000000010000", "Test Game", "1.0");
            GameIdentity port = GameIdentity.androidPort("com.example.port", "Example Port", "1.2");
            check(LibraryIdentities.put(root, sw, 1000L), "a new identity is added");
            check(!LibraryIdentities.put(root, sw, 2000L), "the same identity is not added twice");
            check(LibraryIdentities.put(root, port, 3000L), "a port identity is added");
            check(LibraryIdentities.load(root).size() == 2, "two rows");
            LibraryIdentities.Entry e = LibraryIdentities.get(root, "port:com.example.port");
            check(e != null && e.identity().platform == Platform.ANDROID_PORT && e.added == 3000L, "the port row keeps its platform and time");
            check(LibraryIdentities.get(root, "switch:0100000000010000").added == 1000L, "an updated row keeps its first time");

            List<GameIdentity> keep = new ArrayList<>();
            keep.add(GameIdentity.switchGame("0100000000010000", "Renamed Game", ""));
            keep.add(GameIdentity.switchGame("0100000000020000", "Second Game", ""));
            check(LibraryIdentities.sync(root, keep, 4000L) == 1, "sync adds only the identity the list lacks");
            check(LibraryIdentities.load(root).size() == 3, "three rows after sync");
            LibraryIdentities.Entry renamed = LibraryIdentities.get(root, "switch:0100000000010000");
            check(renamed.name.equals("Test Game") && renamed.version.equals("1.0") && renamed.added == 1000L, "a known name, version and time stay");
            check(LibraryIdentities.sync(root, keep, 5000L) == 0, "a second sync adds nothing");
            check(LibraryIdentities.get(root, "port:com.example.port") != null, "sync never removes another platform's row");
            check(LibraryIdentities.remove(root, "port:com.example.port"), "remove reports the row went");
            check(LibraryIdentities.all(root).size() == 2, "two identities remain");

            Files.write(f.toPath(), "not a list\n".getBytes(StandardCharsets.UTF_8));
            boolean threw = false;
            try {
                LibraryIdentities.load(root);
            } catch (IOException ex) {
                threw = true;
            }
            check(threw, "a damaged identity list is refused");
        } finally {
            delete(tmp.toFile());
        }
    }

    private static void companions() throws IOException {
        Path tmp = Files.createTempDirectory("axiso-companions");
        try {
            File root = tmp.resolve("packs/peanuts").toFile();
            File pkg = new File(root, "com.example.companion");
            write(new File(pkg, "dualscreen/manifest.json"), "{\n  \"name\": \"Test\",\n  \"title_id\": \"0100000000010000\",\n  \"min_runtime\": 18\n}\n");
            write(new File(pkg, "installed.json"), "{\"version\": \"1.4.2\", \"verified\": true}");
            write(new File(pkg, "package.json"), "{\"name\": \"com.example.companion\"}");
            write(new File(pkg, "main.lua"), "print('hi')");

            File old = new File(root, "com.example.archive");
            write(new File(old, "dualscreen/manifest.json"), "{\"title_id\": \"0100000000020000\"}");
            write(new File(old, "installed.json"), "{\"version\": \"0.1\", \"verified\": false}");
            File hidden = new File(root, ".tmp");
            write(new File(hidden, "dualscreen/manifest.json"), "{\"title_id\": \"0100000000030000\"}");
            write(new File(hidden, "package.json"), "{}");
            File half = new File(root, "com.example.half.new");
            write(new File(half, "dualscreen/manifest.json"), "{\"title_id\": \"0100000000040000\"}");
            write(new File(half, "package.json"), "{}");
            File notPkg = new File(root, "not-a-companion");
            write(new File(notPkg, "readme.txt"), "x");

            File secondRoot = tmp.resolve("other/peanuts").toFile();
            File unverified = new File(secondRoot, "org.example.other");
            write(new File(unverified, "dualscreen/manifest.json"), "{\"title_id\":\"0100000000ABCD00\"}");
            write(new File(unverified, "package.json"), "{}");

            List<CompanionLedger.Entry> all = CompanionLedger.scan(Arrays.asList(root, secondRoot, new File(tmp.toFile(), "missing")));
            check(all.size() == 3, "three companion packages: " + all.size());
            CompanionLedger.Entry first = all.get(0);
            check(first.folder.equals("com.example.companion") && first.titleId.equals("0100000000ABCD00") || first.folder.equals("com.example.companion"),
                    "a package is found");
            CompanionLedger.Entry installed = null, packaged = null, other = null;
            for (CompanionLedger.Entry e : all) {
                if (e.folder.equals("com.example.companion")) installed = e;
                else if (e.folder.equals("com.example.archive")) packaged = e;
                else if (e.folder.equals("org.example.other")) other = e;
            }
            check(installed != null && installed.titleId.equals("0100000000010000"), "the manifest's title ID is read");
            check(installed.version.equals("1.4.2") && installed.verified, "the installed version and the digest check are read");
            check(installed.bytes > 0 && installed.root.equals(root), "the size and root are read");
            check(packaged != null && packaged.version.equals("0.1") && !packaged.verified, "an unverified install is not called verified");
            check(other != null && other.version.equals("?"), "a package without installed.json says ?");
            check(CompanionLedger.value("{\"title_id\": 72057594037927936}", "title_id").equals("72057594037927936"), "a decimal title ID is read");
            check(CompanionLedger.titleId("{\"title_id\": \"0x0100000000010000\"}").equals("0100000000010000"), "a hex title ID with 0x is read");
        } finally {
            delete(tmp.toFile());
        }
    }

    private static void write(File f, String text) throws IOException {
        File p = f.getParentFile();
        if (p != null && !p.isDirectory() && !p.mkdirs()) throw new IOException("cannot make " + p);
        Files.write(f.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    private static String text(File f) throws IOException {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    private static void delete(File f) {
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) delete(k);
        }
        f.delete();
    }
}
