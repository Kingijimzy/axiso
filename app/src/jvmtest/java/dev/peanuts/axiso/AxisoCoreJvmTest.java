package dev.peanuts.axiso;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The Axiso 2.0 core, on a plain JVM: unified game identity, execution adapters, device advice, the compatibility book,
 * the Port Doctor and Save Guardian. No Android classes; tests/test_axiso_core.py compiles the package and runs this.
 * Prints "ok" (and nothing else) on success.
 */
public final class AxisoCoreJvmTest {
    private AxisoCoreJvmTest() {}

    public static void main(String[] args) throws Exception {
        identities();
        adapters();
        advisor();
        compatibility();
        doctor();
        saves();
        System.out.println("ok");
    }

    private static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    private static final String FAKE_TITLE = "0100AAAA0000B000";

    private static void identities() {
        GameIdentity sw = GameIdentity.switchGame(FAKE_TITLE, "Sample Game", "1.0.0");
        check(sw.key().equals("switch:" + FAKE_TITLE), "switch key");
        check(sw.storageKey().equals("switch_0100aaaa0000b000"), "switch storage key: " + sw.storageKey());
        check(sw.platform == Platform.SWITCH_NATIVE, "switch platform");
        GameIdentity port = GameIdentity.androidPort(FAKE_TITLE, "Same raw id", "1.0.0");
        check(!sw.equals(port), "same raw id on two platforms is two games");
        check(!sw.storageKey().equals(port.storageKey()), "same raw id on two platforms has two save folders");
        check(sw.equals(GameIdentity.switchGame(FAKE_TITLE, "Other name", "")), "same platform and id is equal");
        check(sw.hashCode() == GameIdentity.switchGame(FAKE_TITLE, "", "").hashCode(), "hash by key");
        GameIdentity odd = GameIdentity.androidPort("com.example/a b", "", null);
        check(odd.key().equals("port:com.example/a b"), "port key keeps the raw id");
        check(odd.storageKey().equals("port_com.example_a_b"), "storage key is a safe folder name: " + odd.storageKey());
        check(odd.version.isEmpty() && odd.name.isEmpty(), "null name and version are empty");
        Platform back = Platform.fromTag("pccompat");
        check(back == Platform.PC_COMPAT, "platform from tag");
        check(Platform.fromTag("nope") == null, "unknown tag is null");
        boolean threw = false;
        try { GameIdentity.androidPort("", "x", "1"); } catch (IllegalArgumentException e) { threw = true; }
        check(threw, "empty id is refused");
    }

    private static void adapters() {
        ExecutionAdapters d = ExecutionAdapters.defaults();
        check(d.all().size() == 4, "four adapters");
        check(d.get(Platform.SWITCH_NATIVE).state() == ExecutionAdapter.State.READY, "switch engine is ready");
        check(d.get(Platform.ANDROID_PORT).state() == ExecutionAdapter.State.NOT_BUILT, "port importer is not built yet");
        check(d.get(Platform.PC_COMPAT).state() == ExecutionAdapter.State.UNAVAILABLE, "no PC runtime is bundled");
        check(d.get(Platform.PC_RECOMPILED).state() == ExecutionAdapter.State.NOT_BUILT, "no PC recompiler runtime yet");
        check(d.launchable(GameIdentity.switchGame(FAKE_TITLE, "", "")), "switch game is launchable");
        check(!d.launchable(GameIdentity.androidPort("com.example.port", "", "")), "port game is not launchable yet");
        for (ExecutionAdapter a : d.all()) {
            check(!a.detail().isEmpty(), "adapter has a detail: " + a.platform().tag);
            check(!a.requirements().isEmpty(), "adapter lists its requirements: " + a.platform().tag);
        }
        boolean threw = false;
        try {
            List<ExecutionAdapter> two = new ArrayList<>();
            two.add(d.get(Platform.SWITCH_NATIVE));
            two.add(d.get(Platform.SWITCH_NATIVE));
            new ExecutionAdapters(two);
        } catch (IllegalArgumentException e) { threw = true; }
        check(threw, "two adapters for one platform are refused");
    }

    private static void advisor() {
        // A POCO F3-shaped device: Snapdragon 870, Adreno 650, Android 13, 8 GB
        DeviceCapability f3 = new DeviceCapability();
        f3.model = "POCO F3";
        f3.soc = "Snapdragon 870";
        f3.gpu = "Adreno (TM) 650";
        f3.abi = "arm64-v8a";
        f3.androidApi = 33;
        f3.cores = 8;
        f3.ramMb = 8192;
        f3.vulkanMajor = 1;
        f3.vulkanMinor = 1;
        f3.freeStorageMb = 20000;
        f3.thermal = true;
        DeviceAdvisor.Recommendation a = DeviceAdvisor.recommend(f3);
        check(a.profile == PerformanceProfile.BALANCED, "8 GB starts at Balanced");
        check(a.confidence == Confidence.UNTESTED, "device-only advice is never verified");
        check(a.notes.size() == 1 && a.notes.get(0).contains("Balanced"), "one note, the profile: " + a.notes);
        check(f3.ramGb() == 8 && f3.vulkan() && f3.arm64(), "device helpers");

        // A small, full, Vulkan-less 32-bit-only device
        DeviceCapability low = new DeviceCapability();
        low.ramMb = 3072;
        low.freeStorageMb = 500;
        low.abi = "armeabi-v7a";
        low.vulkanMajor = 0;
        DeviceAdvisor.Recommendation b = DeviceAdvisor.recommend(low);
        check(b.profile == PerformanceProfile.BATTERY_SAVER, "under 4 GB starts at Battery Saver");
        check(b.confidence == Confidence.UNTESTED, "still untested");
        check(b.notes.size() == 5, "five notes: " + b.notes);
        check(notes(b).contains("storage") && notes(b).contains("Vulkan") && notes(b).contains("arm64") && notes(b).contains("thermal"), "notes name storage, Vulkan, ABI and thermal");
        DeviceCapability mid = new DeviceCapability();
        mid.ramMb = 5120;
        check(DeviceAdvisor.recommend(mid).profile == PerformanceProfile.BALANCED, "under 6 GB starts at Balanced");
        // Never a stronger profile on its own, whatever the hardware
        f3.ramMb = 16384;
        f3.freeStorageMb = 100000;
        DeviceAdvisor.Recommendation top = DeviceAdvisor.recommend(f3);
        check(top.profile == PerformanceProfile.BALANCED, "the advisor never picks Performance by itself");
    }

    private static String notes(DeviceAdvisor.Recommendation r) {
        StringBuilder b = new StringBuilder();
        for (String s : r.notes) b.append(s).append('\n');
        return b.toString();
    }

    private static void compatibility() throws IOException {
        String game = "switch:" + FAKE_TITLE;
        CompatibilityBook book = new CompatibilityBook();
        CompatibilityRecord bad = new CompatibilityRecord();
        bad.gameKey = game;
        bad.status = Confidence.VERIFIED;
        bad.launchPassed = true;
        bad.avgFps = 60;
        boolean threw = false;
        try { book.add(bad); } catch (IllegalArgumentException e) { threw = true; }
        check(threw, "VERIFIED without frame-time evidence is refused");
        check(book.size() == 0, "refused record is not stored");

        CompatibilityRecord good = new CompatibilityRecord();
        good.gameKey = game;
        good.gameVersion = "1.0.0";
        good.platform = Platform.SWITCH_NATIVE.tag;
        good.deviceModel = "POCO F3";
        good.soc = "Snapdragon 870";
        good.gpu = "Adreno 650";
        good.driver = "Turnip 27.0.0";
        good.androidApi = 33;
        good.ramMb = 8192;
        good.graphics = "720p, 30 fps cap";
        good.avgFps = 30;
        good.frameTimeP99Ms = 34.5f;
        good.tempC = 41.5f;
        good.launchPassed = true;
        good.status = Confidence.VERIFIED;
        good.tester = "tester";
        good.issues = "line one\nline two\twith tab \\ and backslash";
        book.add(good);

        CompatibilityRecord exp = new CompatibilityRecord();
        exp.gameKey = game;
        exp.deviceModel = "POCO F3";
        exp.driver = "system";
        exp.avgFps = 38;
        exp.status = Confidence.EXPERIMENTAL;
        book.add(exp);

        CompatibilityRecord other = new CompatibilityRecord();
        other.gameKey = "port:com.example.port";
        other.deviceModel = "Pixel 8";
        other.status = Confidence.COMMUNITY_TESTED;
        other.avgFps = 45;
        book.add(other);

        check(book.size() == 3, "three records");
        List<CompatibilityRecord> poco = book.search(game, "poco");
        check(poco.size() == 2, "two records for the game on a POCO");
        check(poco.get(0).status == Confidence.VERIFIED, "the verified record is first");
        check(book.search(game, "POCO").size() == 2, "device search ignores letter case");
        check(book.search(null, "POCO").size() == 2, "no game filter");
        check(book.search(game, "Pixel").isEmpty(), "no record for that device");
        check(book.status(game, "POCO F3") == Confidence.VERIFIED, "best status");
        check(book.reportedWorking(game, "POCO F3"), "reported working");
        check(!book.reportedWorking(game, "Unknown Phone"), "no record is not working");
        check(book.status(game, "Unknown Phone") == Confidence.UNTESTED, "no record is UNTESTED");

        Path dir = Files.createTempDirectory("axiso-book");
        try {
            Path file = dir.resolve("compatibility.tsv");
            book.save(file);
            CompatibilityBook again = CompatibilityBook.load(file);
            check(again.size() == 3, "round trip keeps three records");
            CompatibilityRecord r = again.search(game, "POCO").get(0);
            check(r.status == Confidence.VERIFIED && r.launchPassed && r.avgFps == 30, "round trip keeps status and numbers");
            check(r.frameTimeP99Ms == 34.5f && r.tempC == 41.5f, "round trip keeps floats");
            check(r.driver.equals("Turnip 27.0.0") && r.graphics.equals("720p, 30 fps cap"), "round trip keeps text");
            check(r.issues.equals("line one\nline two\twith tab \\ and backslash"), "round trip keeps escapes: " + r.issues);
            check(CompatibilityBook.load(dir.resolve("absent.tsv")).size() == 0, "missing file is an empty book");
            Files.write(file, "not a book\n".getBytes(StandardCharsets.UTF_8));
            threw = false;
            try { CompatibilityBook.load(file); } catch (IOException e) { threw = true; }
            check(threw, "damaged header is refused");
        } finally {
            deleteTree(dir.toFile());
        }
    }

    private static void doctor() {
        PortFacts good = new PortFacts();
        good.packageName = "com.example.port";
        good.versionName = "1.2.3";
        good.versionCode = 7;
        good.minSdk = 31;
        good.androidApi = 33;
        good.freeStorageMb = 20000;
        good.apkBytes = 2500L * 1024 * 1024;
        good.obbRequired = true;
        good.obbPresent = true;
        good.dataFolderPresent = true;
        good.expectedHash = "ABC123";
        good.actualHash = "abc123";
        good.apkAbis.add("arm64-v8a");
        good.splits.add("split_config.en.apk");
        good.requiredSplits.add("split_config.en.apk");
        List<Finding> okList = PortDoctor.diagnose(good);
        check(PortDoctor.ok(okList), "a complete port is OK: " + okList);
        check(PortDoctor.errors(okList).isEmpty(), "no error finding");

        PortFacts noObb = copy(good);
        noObb.obbPresent = false;
        check(codes(PortDoctor.diagnose(noObb)).contains("MISSING_OBB"), "missing OBB");
        check(!PortDoctor.ok(PortDoctor.diagnose(noObb)), "missing OBB is not OK");

        PortFacts notArm = copy(good);
        notArm.apkAbis.clear();
        notArm.apkAbis.add("armeabi-v7a");
        notArm.apkAbis.add("x86");
        check(codes(PortDoctor.diagnose(notArm)).contains("NO_ARM64"), "32-bit APK is refused");
        notArm.apkAbis.clear();
        check(!codes(PortDoctor.diagnose(notArm)).contains("NO_ARM64"), "no ABI list is not an ABI error");

        PortFacts split = copy(good);
        split.requiredSplits.add("split_config.arm64_v8a.apk");
        List<Finding> splitFindings = PortDoctor.diagnose(split);
        check(codes(splitFindings).contains("MISSING_SPLIT"), "missing split");
        check(message(splitFindings, "MISSING_SPLIT").contains("split_config.arm64_v8a.apk"), "the missing split is named");

        PortFacts hash = copy(good);
        hash.actualHash = "def456";
        check(codes(PortDoctor.diagnose(hash)).contains("HASH_MISMATCH"), "checksum mismatch");
        PortFacts noHash = copy(good);
        noHash.expectedHash = "";
        List<Finding> noHashFindings = PortDoctor.diagnose(noHash);
        check(codes(noHashFindings).equals(java.util.Collections.singletonList("NO_HASH")), "no hash is only an INFO: " + noHashFindings);
        check(PortDoctor.ok(noHashFindings), "an unknown checksum does not fail the port");

        PortFacts storage = copy(good);
        storage.freeStorageMb = 300;
        List<Finding> storageFindings = PortDoctor.diagnose(storage);
        check(codes(storageFindings).contains("LOW_STORAGE"), "low storage");
        String low = message(storageFindings, "LOW_STORAGE");
        check(low.contains("3012") && low.contains("300") && low.contains("2712"), "storage message gives need, free and short: " + low);

        PortFacts broken = copy(good);
        broken.archiveReadable = false;
        check(codes(PortDoctor.diagnose(broken)).contains("CORRUPT_ARCHIVE"), "corrupt archive");

        PortFacts old = copy(good);
        old.minSdk = 34;
        check(codes(PortDoctor.diagnose(old)).contains("ANDROID_TOO_OLD"), "Android too old");

        PortFacts none = copy(good);
        none.packageName = "";
        check(codes(PortDoctor.diagnose(none)).contains("NOT_A_PORT_APK"), "not a package");

        PortFacts noData = copy(good);
        noData.dataFolderPresent = false;
        List<Finding> noDataFindings = PortDoctor.diagnose(noData);
        check(codes(noDataFindings).equals(java.util.Collections.singletonList("NO_DATA_FOLDER")), "no data folder is only an INFO");
        check(PortDoctor.ok(noDataFindings), "no data folder yet does not fail the port");
    }

    private static PortFacts copy(PortFacts f) {
        PortFacts c = new PortFacts();
        c.packageName = f.packageName;
        c.versionName = f.versionName;
        c.versionCode = f.versionCode;
        c.minSdk = f.minSdk;
        c.androidApi = f.androidApi;
        c.freeStorageMb = f.freeStorageMb;
        c.expectedHash = f.expectedHash;
        c.actualHash = f.actualHash;
        c.apkBytes = f.apkBytes;
        c.obbBytes = f.obbBytes;
        c.dataBytes = f.dataBytes;
        c.archiveReadable = f.archiveReadable;
        c.obbRequired = f.obbRequired;
        c.obbPresent = f.obbPresent;
        c.dataFolderPresent = f.dataFolderPresent;
        c.apkAbis.addAll(f.apkAbis);
        c.splits.addAll(f.splits);
        c.requiredSplits.addAll(f.requiredSplits);
        return c;
    }

    private static List<String> codes(List<Finding> findings) {
        List<String> out = new ArrayList<>();
        for (Finding f : findings) out.add(f.code);
        return out;
    }

    private static String message(List<Finding> findings, String code) {
        for (Finding f : findings) if (f.code.equals(code)) return f.message;
        return "";
    }

    private static void saves() throws Exception {
        Path tmp = Files.createTempDirectory("axiso-saves");
        try {
            File save = tmp.resolve("save").toFile();
            check(save.mkdirs(), "save folder");
            write(new File(save, "slot1.bin"), "old save data");
            write(new File(save, "sub/map.sav"), "old map");
            SaveGuardian g = new SaveGuardian(tmp.resolve("vault").toFile());
            String key = "switch_0100aaaa0000b000";
            String other = "port_com.example.port";

            File cp = g.checkpoint(key, save, "before boss");
            check(cp.isDirectory() && new File(cp, SaveGuardian.MANIFEST).isFile(), "checkpoint has a manifest");
            check(g.verify(cp), "fresh checkpoint verifies");
            check(read(new File(save, "slot1.bin")).equals("old save data"), "the save folder is only read");
            check(g.list(key).size() == 1 && g.list(key).get(0).equals(cp), "listed as the only checkpoint");
            check(g.list(other).isEmpty(), "another game sees none of it");

            // The game moves on: different data, one file gone, one new file
            write(new File(save, "slot1.bin"), "new save data, longer");
            check(new File(save, "sub/map.sav").delete(), "map removed by the game");
            write(new File(save, "extra.tmp"), "junk");

            File safety = g.restore(key, cp, save);
            check(safety != null && g.verify(safety), "the working save was kept before the restore");
            check(read(new File(save, "slot1.bin")).equals("old save data"), "slot1 restored");
            check(read(new File(save, "sub/map.sav")).equals("old map"), "nested file restored");
            check(!new File(save, "extra.tmp").exists(), "extra file removed from the save folder");
            check(read(new File(safety, "slot1.bin")).equals("new save data, longer"), "the pre-restore copy holds the newer save");
            check(g.list(key).size() == 2, "checkpoint and before-restore copy are listed");

            // A damaged checkpoint is refused and the save folder is not touched
            File newest = g.list(key).get(0);
            write(new File(newest, "slot1.bin"), "tampered");
            check(!g.verify(newest), "tampered checkpoint fails verification");
            write(new File(save, "slot1.bin"), "working save");
            boolean threw = false;
            try { g.restore(key, newest, save); } catch (IOException e) { threw = true; }
            check(threw, "restoring a damaged checkpoint is refused");
            check(read(new File(save, "slot1.bin")).equals("working save"), "the save folder is unchanged after the refusal");
            check(g.list(key).size() == 2, "the refusal made no new checkpoint");

            // A manifest that points outside the checkpoint
            File bad = tmp.resolve("vault/bad").toFile();
            check(bad.mkdirs(), "bad checkpoint folder");
            write(new File(bad, SaveGuardian.MANIFEST), "axiso-save-checkpoint\t1\nfile\t3\tdeadbeef\t../escape\n");
            check(!g.verify(bad), "a path leaving the checkpoint is refused");
            check(!g.verify(tmp.resolve("nope").toFile()), "a folder without a manifest is refused");

            // Prune keeps the newest checkpoints of that game only
            Thread.sleep(5);
            File third = g.checkpoint(key, save, "later");
            check(third.isDirectory(), "third checkpoint");
            int removed = g.prune(key, 1);
            check(removed == 2, "prune removed two: " + removed);
            check(g.list(key).size() == 1 && g.list(key).get(0).equals(third), "the newest checkpoint stays");
            check(g.prune(key, 0) == 0, "keep below 1 removes nothing");
            check(g.list(key).size() == 1, "still one checkpoint");
        } finally {
            deleteTree(tmp.toFile());
        }
    }

    private static void write(File f, String text) throws IOException {
        File parent = f.getParentFile();
        if (parent != null && !parent.isDirectory()) check(parent.mkdirs(), "mkdirs " + parent);
        Files.write(f.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    private static String read(File f) throws IOException {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    private static void deleteTree(File f) {
        if (f == null) return;
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteTree(k);
        }
        f.delete();
    }
}
