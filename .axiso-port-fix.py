import pathlib


def patch(path, old, new):
    p = pathlib.Path(path)
    s = p.read_text(encoding='utf-8')
    if new in s:
        print('already patched:', path)
        return
    assert s.count(old) == 1, path + ': expected one: ' + old[:60]
    p.write_text(s.replace(old, new), encoding='utf-8')
    print('patched:', path)


# 1. The Axiso core test compiles and runs PortProbeJvmTest too
T = 'tests/test_axiso_core.py'
patch(T, "PERF_TEST = REPO / 'app/src/jvmtest/java/dev/peanuts/axiso/PerfLabJvmTest.java'",
      "PERF_TEST = REPO / 'app/src/jvmtest/java/dev/peanuts/axiso/PerfLabJvmTest.java'\nPORT_TEST = REPO / 'app/src/jvmtest/java/dev/peanuts/axiso/PortProbeJvmTest.java'")
patch(T, "+ [str(s) for s in srcs] + [str(TEST), str(ROUTER_TEST), str(PERF_TEST)], capture_output=True, text=True)",
      "+ [str(s) for s in srcs] + [str(TEST), str(ROUTER_TEST), str(PERF_TEST), str(PORT_TEST)], capture_output=True, text=True)")
patch(T, "            for main in ('dev.peanuts.axiso.AxisoCoreJvmTest', 'dev.peanuts.axiso.EngineRouterJvmTest', 'dev.peanuts.axiso.PerfLabJvmTest'):",
      "            for main in ('dev.peanuts.axiso.AxisoCoreJvmTest', 'dev.peanuts.axiso.EngineRouterJvmTest', 'dev.peanuts.axiso.PerfLabJvmTest',\n                         'dev.peanuts.axiso.PortProbeJvmTest'):")

# 2. A refused start opens the Game Doctor report
M = 'app/src/main/java/dev/peanuts/app/MainActivity.java'
patch(M, "        if (!route.canRun()) { error(route.text()); return; }",
      "        if (!route.canRun()) { doctor(route, g); return; }")
patch(M, '    void error(String msg) { new dev.peanuts.ui.Sheet(this).setMessage(msg).setPositiveButton("OK", null).show(); }',
      '    void error(String msg) { new dev.peanuts.ui.Sheet(this).setMessage(msg).setPositiveButton("OK", null).show(); }\n\n'
      '    /** The Game Doctor report for a start that the engine route refused: the engine reason and the device notes (Axiso 2.0, GameDoctor) */\n'
      '    private void doctor(dev.peanuts.axiso.EngineRouter.Route route, Game g) {\n'
      '        dev.peanuts.axiso.DeviceCapability cap = DeviceReader.read(this, g.titleId);\n'
      '        dev.peanuts.axiso.GameDoctor.Report r = dev.peanuts.axiso.GameDoctor.check(route, dev.peanuts.axiso.DeviceAdvisor.recommend(cap), null, null, null);\n'
      '        Ui.explain(this, "Game Doctor", "This game cannot start in this build. Here is the report.", r.text()).setPositiveButton("OK", null).show();\n'
      '    }')

# 3. Status log entry
patch('peanuts-docs/project/status-log.md', "Round 64's follow-up.\n",
      "Round 64's follow-up.\n"
      "- 2026-12-26 (Axiso 2.0, port importer core and phone readers): `PortProbe` reads a port's facts from its files (zip test of the base APK, its splits and data, "
      "ABIs from `lib/<abi>/*.so`, OBB and game-data folders, SHA-256 only when a recipe expects one); `PortInstaller` copies base APK, splits and OBB into "
      "`ports/<package>/{apk,obb}` through a staging folder, and a failed import keeps the earlier copy. Android readers: `PortReader` (`getPackageArchiveInfo`) and "
      "`DeviceReader` (Build, ActivityManager, StatFs, GpuGl, kept Vulkan facts, thermal zones, gamepad). When `EngineRouter` refuses a start, the Game Doctor report "
      "(`GameDoctor`, `DeviceAdvisor`) shows the reason and the device notes. Adapters stay honest: `ANDROID_PORT` is still `NOT_BUILT` (no import screen, no launch, "
      "no phone test). JVM test: `PortProbeJvmTest`; the APK compiles in GitHub Actions only. Not run on a phone yet.\n")

# 4. AXISO-2.0.md: start from the text in the repository, unescape its old \\" and apply the updates
D = 'peanuts-docs/development/AXISO-2.0.md'
p = pathlib.Path(D)
s = p.read_text(encoding='utf-8').replace('\\"', '"')
pairs = [
    ("Status: Phase 1 foundation and start routing done. Date: 2026-12-26.",
     "Status: Phase 1 foundation, start routing and port importer core done. Date: 2026-12-26."),
    ("| Android port importer (APK, split APK, OBB, game data, launch) | Not built. No code in the app imports or starts an existing Android port |",
     "| Android port importer (APK, split APK, OBB, game data, launch) | **Core added** (`PortProbe`, `PortInstaller`, Android `PortReader`): reads package details, tests the zips, finds ABIs, splits, OBB, game data and checksum, and copies the files into `ports/<package>/`. No import screen yet and no port is started; the adapter stays `NOT_BUILT` until a phone test |"),
    ("| Port Doctor | Rules added (`PortFacts`, `Finding`, `PortDoctor`); the Android fact reader (PackageManager, zip test, hashing, OBB folders) and its screen are not built yet |",
     "| Port Doctor | **Rules and fact reader added** (`PortFacts`, `Finding`, `PortDoctor`, `PortProbe`, Android `PortReader`); its screen is not built yet |"),
    ("| Device capability model and advice | Core added (`DeviceCapability`, `DeviceAdvisor`); the Android reader is not built yet |",
     "| Device capability model and advice | **Core and phone reader added** (`DeviceCapability`, `DeviceAdvisor`, Android `DeviceReader`); shown in the Game Doctor report when a start is refused |"),
    ("| Adaptive performance engine, automatic benchmark | Not built. Existing pieces are the overlay, `ingame/Doctor`, driver selection and per-game settings; there is no benchmark loop that compares configurations |",
     "| Adaptive performance engine, automatic benchmark | **Rules added** (`PerfLab`: picks a setting only from measured runs, makes a `CompatibilityRecord`); no benchmark loop runs a game yet, and no screen |"),
    ('| Diagnostics | `ingame/Doctor`, `app/FixFinder`, `app/FixOffer`, `app/BuildCheck`, `app/Errors`, `packer/log_digest.py`, `ui/BuildLogUi`, `ui/BuildsPage` | Log digest, exit verdict, "Try this setting" proposals, build-readiness checks |',
     '| Diagnostics | `ingame/Doctor`, `app/FixFinder`, `app/FixOffer`, `app/BuildCheck`, `app/Errors`, `packer/log_digest.py`, `ui/BuildLogUi`, `ui/BuildsPage` | Log digest, exit verdict, "Try this setting" proposals, build-readiness checks |\n| Game Doctor report (Axiso 2.0) | `dev.peanuts.axiso.GameDoctor` | One ordered report from the engine route, the device advice, Port Doctor findings and the save vault; shown when a start is refused |'),
    ("| `app/AxisoEngine` (Android, added 2026-12-26) | The launcher's side of the registry: `route(Game, built)` makes the Switch 1 identity and asks `EngineRouter`; `summary()` is the engine line in Settings › About |",
     "| `app/AxisoEngine` (Android, added 2026-12-26) | The launcher's side of the registry: `route(Game, built)` makes the Switch 1 identity and asks `EngineRouter`; `summary()` is the engine line in Settings › About |\n| `PerfLab` (added 2026-12-26) | Picks a setting only from measured runs (smooth run with the highest average FPS, else the lowest p99); makes a `CompatibilityRecord`: VERIFIED only with a passed launch test and measured numbers |\n| `GameDoctor` (added 2026-12-26) | One ordered report per game from the engine route, the device advice, Port Doctor findings and the newest save checkpoint; reads only |\n| `PortProbe`, `PortInstaller` (added 2026-12-26) | Android port facts from the files (zip test, ABIs in `lib/<abi>/*.so`, splits, OBB, game data, SHA-256 when a checksum is expected) and the managed copy into `ports/<package>/` (staging, replaced only by a complete copy) |\n| `app/DeviceReader`, `app/PortReader` (Android, added 2026-12-26) | Fill `DeviceCapability` from Build, ActivityManager, StatFs, GpuGl, Prefs facts and thermal zones; read package details of a port APK from PackageManager |"),
    ("Tests: `app/src/jvmtest/java/dev/peanuts/axiso/AxisoCoreJvmTest.java`, `EngineRouterJvmTest.java` and `tests/test_axiso_core.py`.\nChecked on 2026-12-26 with JDK 17: `javac -Xlint:all,-serial -Werror` clean; both JVM tests printed `ok`; all five Python\ntests passed.",
     "Tests: `app/src/jvmtest/java/dev/peanuts/axiso/AxisoCoreJvmTest.java`, `EngineRouterJvmTest.java`, `PerfLabJvmTest.java`,\n`PortProbeJvmTest.java` and `tests/test_axiso_core.py`.\nChecked on 2026-12-26 with JDK 17: `javac -Xlint:all,-serial -Werror` clean; all four JVM tests printed `ok`; all five Python\ntests passed."),
    ("any other answer\nshows its reason and the next step, and the start stops.",
     "any other answer\nopens the Game Doctor report (the reason, the next step and the device notes from `GameDoctor`, `DeviceAdvisor`\nand `DeviceReader`), and the start stops."),
    ("What this change does **not** do: no Android port is imported or launched; no PC game runs; no benchmark runs. The",
     "What this change does **not** do: no Android port is imported through a screen or launched; no PC game runs; no benchmark runs. The"),
    ("Phase 1 (foundation): identity, adapters, device model, file formats, tests. **Core done; start routing done; Android readers and UI next.**\n- A `DeviceReader` (Android) fills `DeviceCapability` from `Build`, `ActivityManager`, Vulkan and the existing `DeviceStats`.\n- The library stores each game as a `GameIdentity`; a Switch title keeps its title ID; an Android port uses its package name.",
     "Phase 1 (foundation): identity, adapters, device model, file formats, tests. **Core, start routing and `DeviceReader` done; library identity and UI next.**\n- `DeviceReader` fills `DeviceCapability` from `Build`, `ActivityManager`, `StatFs`, `GpuGl`, the kept Vulkan facts and the thermal zones.\n- The library stores each game as a `GameIdentity`; a Switch title keeps its title ID; an Android port uses its package name. (Not built yet.)"),
    ("- Android port importer: `PackageManager.getPackageArchiveInfo` for package, version, ABIs and minSdk; zip test; SHA-256;\n  OBB from `Android/obb/<package>/`; split sets; a managed install folder; launch through the port's own launcher intent.\n  All of it feeds `PortFacts` → `PortDoctor`.\n- Wire `SaveGuardian` into `SaveStore`: one checkpoint before a restore and before a game update/copy.\n- A Port Doctor screen under a game page area and the import flow. Errors show the `Finding` message and fix.",
     "- Android port importer: **facts and managed copy done** (`PortReader` with `getPackageArchiveInfo`, `PortProbe`, `PortInstaller`);\n  **not built**: the import screen, launching through the port's own launcher intent, and the phone test that would let\n  the `ANDROID_PORT` adapter leave `NOT_BUILT`.\n- Wire `SaveGuardian` into `SaveStore`: one checkpoint before a restore and before a game update/copy. **Not built**;\n  `SaveStore` already makes a verified `<stamp>-before-restore` backup and keeps its journal, so this needs a decision on\n  whether the vault replaces that or adds to it.\n- A Port Doctor screen under a game page area and the import flow. **Not built.** Errors show the `Finding` message and fix."),
    ("  setting better without its measurement.\n- Use the existing `ingame/Doctor`, `FrameStats`, `Power` and `SocTemp` readings; do not add a second HUD.",
     "  setting better without its measurement. **Selection and record rules done (`PerfLab`); the benchmark loop is not built.**\n- Use the existing `ingame/Doctor`, `FrameStats`, `Power` and `SocTemp` readings; do not add a second HUD."),
    ("- No port importer exists until Phase 2. The `ANDROID_PORT` and `PC_*` adapters say `NOT_BUILT` or `UNAVAILABLE` on\n  purpose, and a test keeps them saying so until the code behind them exists.",
     "- The port importer's facts and managed copy exist, but no screen imports a port and none is launched or tested on a\n  phone yet. The `ANDROID_PORT` and `PC_*` adapters say `NOT_BUILT` or `UNAVAILABLE` on purpose, and a test keeps them\n  saying so until the code behind them runs on a device."),
]
for old, new in pairs:
    if new in s:
        continue
    assert s.count(old) == 1, D + ': expected one: ' + old[:60]
    s = s.replace(old, new)
p.write_text(s, encoding='utf-8')
print('doc updated')
