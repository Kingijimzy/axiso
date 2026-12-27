# Axiso 2.0: architecture map and plan

Status: Phase 1 to 5 core done: start routing, port importer, Port Doctor, Game Doctor, benchmark loop with a plan and an
input test, Compatibility Center with report exchange, Save Manager, Port Workshop, Companion Manager and the library's
identity list. Date: 2026-12-27.
The mission brief calls the app "Orion Native" and describes a Kotlin app with a graphite look. This repository is
Axiso, a Java 17 fork of Peanuts Native with the Axiso look (ink-violet, lime and cyan, the default theme). This page uses
Axiso and the real files. Read it before you add anything to the app.

## 1. What the repository is

| Part | Where | Language | What it does |
|---|---|---|---|
| Android app | `app/src/main/java/dev/peanuts/` (850 files), `app/src/jvmtest/` (200 JVM tests) | Java 17, minSdk 31, compileSdk 36, arm64-v8a only | Library, game pages, build queue, drivers, controls, companion, saves, online, in-game HUD |
| Switch packer on the phone | `packer/`, `packer/android/`, `scripts/pack_android.py` | Python 3.14 (CPython on the device), Capstone 5 | Rewrites the game's NSO (`patch_nso.py`), translates shaders, packs |
| Runtime host | `engine/host/` | C | Horizon SVCs and services (files, threads, memory, audio, hid) |
| Graphics | `engine/gfx/` (`vk_android/`, `nvn/`), `third_party/ryujinx` | C, C# | NVN replayed on Vulkan; shaders to SPIR-V (Ryujinx translator) |
| Rust library | `crates/` | Rust | Build kits (`.pnk`), Android pack JNI |
| Game profiles | `games/<title ID>/` (282), `kits/`, `release/` | data (TSV) | Per-game build and host data, status notes, kits |
| Docs and tests | `peanuts-docs/`, `tests/` (Python), `packer/tests/`, `engine/*/tests/` | | Reference, player docs, source and unit tests |

There is no database and no Room/SQLite. Persistent state is tab-separated text in the app's own storage (see `BuildQueue`,
`BuildHistory`, `PlayLedger`, and Axiso 2.0's own files). There is no Kotlin. A new app-side file goes in
`app/src/main/java/dev/peanuts/<area>/`; pure Java (no `import android`) also gets a JVM test in `app/src/jvmtest/` and a
`tests/test_<name>.py` that compiles and runs it, as `tests/test_build_queue.py` does.

## 2. What already exists (do not build it again)

The brief's list overlaps heavily with code that is already in this fork from upstream Peanuts Native. These are real
implementations, not placeholders:

| Brief item | Existing code | Notes |
|---|---|---|
| Library, game page, game areas | `ui/GameCatalogPage`, `ui/GamePage`, `ui/GameAreas`, `ui/GameSheet`, `ui/GameArt`, `ui/GameCatalog` | Game page in areas: Graphics, Mods & Cheats, Saves, Game options, Controls, amiibo, Companion, Build, Files, Help, Online, Advanced |
| Build queue, recovery | `build/BuildQueue`, `build/BuildService`, `build/BuildHistory`, `build/BuildReuse`, `build/BuildWatch`, `build/BuildMemory`, `build/KitRun` | Queue in a TSV file, survives a killed app; `MAX_TRIES = 3`; a step resumes; reuse of earlier shaders and code; hang and full-disk watch |
| Build kits, updates, DLC | `build/Kits`, `build/PnkImporter`, `build/PackImport`, `build/NspDirect`, `build/PnkFeedClient` | `.pnk` kits with signatures and trust tiers; dump, update and DLC handling |
| Drivers | `ui/DriverMatch`, `ui/DriverFetch`, `ui/DriverActivity`, `ui/DriverZip`, `ui/DriverLaunch` | Matches Turnip / PanVK / driver zips to a GPU family; installs and selects |
| Performance overlay and device stats | `overlay/Hud`, `overlay/FrameStats`, `overlay/SocTemp`, `overlay/SocZones`, `overlay/Power`, `overlay/PowerPlan`, `ingame/FpsLine`, `ingame/FrameTimes`, `ingame/Session`, `ingame/LiveCard`, `ingame/Doctor`, `ui/DeviceStats`, `ui/GameStats`, `ui/StatsView` | Median and 1% low frame time, histogram, SoC temperature, clocks, GPU busy, per-process memory; "what holds the game back" |
| Saves | `app/SaveStore`, `app/DefaultSaves`, `app/DefaultSaves`, `app/UserSaves`, `app/SaveCompare`, `ingame/SaveTimeline`, `ingame/SaveNames`, `users/*` | Per-user save folders, backup, timeline, compare |
| Shaders | `packer` build step, `vk_prewarm.bin` per game, `shaders/ShaderWatch`, `shaders/HostWatch`, `build/BuildReuse`, Settings "Learn shaders while playing" | On-device translation, warm pipeline cache, reuse between builds |
| Controls | `touch/*` (`GameLayouts`, `KitLayouts`, `EditorModel`, `Presets`, `Pnc`, `SkinZip`), `app/CtlScreen`, `controllers/*`, `ctl/*` | Live layout editor, per-game layouts, presets, physical controllers, ADB control API |
| Companion | `companion/*` (`Companion`, `CompanionBeside`, `CompanionScreen`, `CompanionPage`, `Installer`), `ui/CompanionPort`, `screens/*` | Second-screen companion; "beside the game" on one screen; kit layouts |
| Local and online play | `local/*` (LAN, no account), `online/*` (Nextendo, optional account) | Local play needs no account |
| Compatibility information | `games/<title ID>/README.md` "Status" sections, `kits/`, `SiteReports`, Nextendo reports | Human-written per-game notes (169 of 282 profile notes have a Status heading); no per-device structured database |
| Diagnostics | `ingame/Doctor`, `app/FixFinder`, `app/FixOffer`, `app/BuildCheck`, `app/Errors`, `packer/log_digest.py`, `ui/BuildLogUi`, `ui/BuildsPage` | Log digest, exit verdict, "Try this setting" proposals, build-readiness checks |
| Game Doctor report (Axiso 2.0) | `dev.peanuts.axiso.GameDoctor`, Android `GameDoctorUi` | One ordered report from the engine route, the device advice, Port Doctor findings and the save vault; shown on the game's Storage tab and when a start is refused |
| Device picture | `ui/DeviceScreens`, `ui/DeviceStats`, `build/BuildMemory` | Screens, sysfs readings, memory budget |

## 3. What is missing (the real Axiso 2.0 gaps)

| Brief item | State today |
|---|---|
| Unified game identity across execution methods | **Core, library identity list and sync added** (`GameIdentity`, `LibraryIdentities`, Android `AxisoIdentities`): `library/identities.tsv` holds one row per game (a Switch title by title ID, a port by package name) and follows the library and imported ports on every Home resume. Components still ask the library for Switch games only |
| Execution adapter registry | Core added (`ExecutionAdapter`, `ExecutionAdapters`) and wired into every game start (`EngineRouter`, `AxisoEngine`); only the Switch engine is `READY` |
| Android port importer (APK, split APK, OBB, game data, launch) | **Importer screen, Port Doctor report and port start added** (`PortUi`, `PortRegistry`, `PortProbe`, `PortInstaller`, Android `PortReader`): pick the base APK, split APKs and OBB files; copy them into `ports/<package>/`; run Port Doctor; start the port through its own launcher screen, or hand the managed APKs to Android's installer. The adapter stays `NOT_BUILT` until a port start passes a phone test |
| PC compatibility engine (Winlator or similar) | Not built. Decision: not bundled; Winlator is a separate app. An adapter entry states `UNAVAILABLE` |
| PC static-recompiler engine | Not built (study: `PC-GAMES.md`) |
| Port Doctor | **Rules, fact reader and screen added** (`PortFacts`, `Finding`, `PortDoctor`, `PortProbe`, Android `PortReader`, `PortUi` report); not tried on a phone yet |
| Device capability model and advice | **Core, phone reader and Game Doctor screen added** (`DeviceCapability`, `DeviceAdvisor`, Android `DeviceReader`, `GameDoctorUi`); shown on the game's Storage tab and when a start is refused |
| Compatibility Network (structured reports, confidence) | Book, **Compatibility Center screen and report exchange added** (`CompatibilityRecord`, `Confidence`, `CompatibilityBook`, `CompatibilityExchange`, Android `CompatibilityUi`): benchmark runs add records; Share writes a report file and hands it to the share sheet, Import takes another player's file and adds its records as `COMMUNITY_TESTED` at most. No server and no automatic online sync |
| Save Guardian (checkpoints, verify, restore, prune) | Vault added and **Save Manager screen in the Saves tab** (Android `SaveManagerUi`): create, check, restore and prune checkpoints. `SaveStore`'s own verified backups stay as they are; no automatic duplicate copy is made on every backup |
| Adaptive performance engine, automatic benchmark | **Rules, benchmark loop and automatic plan added** (`PerfLab`, `Benchmark`, `BenchmarkPlan`, Android `BenchmarkUi`, `GameActivity` sampling): one benchmark runs the game with its current settings and measures 30 s after a warm-up; the plan runs up to three steps (current settings, the lowest Resolution preset, the lowest frame rate cap of a game on the frame limit list), then puts the player's settings back and picks the best measured run with `PerfLab.choose`. The GPU driver is not changed by a plan |
| Input test for VERIFIED records | **Added as a tap prompt** (`GameActivity.benchMeasured`): after the 30 s measurement the game shows "Benchmark input test · Tap here once" for up to 20 s; a tap sets the run's launch test as passed, and only then does `PerfLab.record` make a `VERIFIED` record. No tap: the record stays `EXPERIMENTAL`. It proves the game screen took a real touch; it does not inject a controller and watch the game react |
| Port Workshop | **Core and screen added** (`PortWorkshop`, in `PortUi`): a recipe of a managed port's files (role, size, SHA-256); "Make a backup package…" writes a zip of the recipe and the files into the share folder and opens the share sheet; "Restore a backup package…" checks every file against the recipe (size, SHA-256, zip-slip safe) into a staging folder and replaces the managed copy only when all verified, then runs Port Doctor. Not tried on a phone yet |
| Companion framework extensions | Base companion exists; the brief's extra content types are not built. **Companion Manager added** (`CompanionLedger`, Android `CompanionManagerUi`): lists every companion in the app's companion folders with title ID, version, size and whether its download was checked; Repair and Remove go through the existing companion installer |
| Compatibility Center, Performance Center, Save Manager, Companion Manager screens | **All four added** (`CompatibilityUi`, `BenchmarkUi`, `SaveManagerUi`, `CompanionManagerUi`) |

## 4. What this change adds

A new pure-Java package `app/src/main/java/dev/peanuts/axiso/` (no Android imports, no JSON library, Java 17):

| File | What it does |
|---|---|
| `Platform` | The four execution platforms and their tags |
| `GameIdentity` | One identity per game: `key()` (platform tag + native id) and `storageKey()` (a safe folder name); the same raw id on two platforms stays apart |
| `ExecutionAdapter`, `ExecutionAdapters` | The engine registry and the honest state of each engine in this build |
| `Confidence` | VERIFIED, COMMUNITY_TESTED, EXPERIMENTAL, UNTESTED, INCOMPATIBLE with their meanings |
| `DeviceCapability`, `DeviceAdvisor`, `PerformanceProfile` | Device data model; conservative starting profile (never stronger than Balanced, never "verified"); notes for low RAM, low storage, no Vulkan, not arm64, no thermal readings |
| `CompatibilityRecord`, `CompatibilityBook` | Structured report, search by game and device (case-insensitive part of the model), best status first; a file in the app's TSV style; **VERIFIED is refused without a passed launch test, an average FPS and a p99 frame time** |
| `CompatibilityExchange` (added 2026-12-27) | Share file and import: `forSharing` copies a book's records (one game or all); `importFile` / `merge` add another player's records, **at most COMMUNITY_TESTED** (a VERIFIED row from a file becomes COMMUNITY_TESTED when it has its evidence, else EXPERIMENTAL), skip rows already there and refuse files larger than 2 MB or of another format |
| `PortFacts`, `Finding`, `PortDoctor` | Diagnosis with exact codes and player messages: not a package, corrupt archive, no arm64, missing split, missing OBB, checksum mismatch, Android too old, low storage (with MB need / free / short), missing data folder (INFO only). The doctor reports; it never deletes or moves files |
| `PortWorkshop` (added 2026-12-27) | Recipes and backup packages: `scan` reads the managed port folder into a recipe (base, split, OBB, data parts with size and SHA-256), `pack` writes the zip, `unpack` verifies every file into a new folder, `restore` makes a verified package the managed copy (staging, old copy kept until the new one verified). Refuses changed files, missing files, wrong sizes, wrong checksums and paths that leave the folder |
| `SaveGuardian` | Checkpoints with a SHA-256 manifest, verification (size, hash, path must stay inside the checkpoint), restore that first saves the working save as "before-restore" and refuses a damaged checkpoint before touching anything, list newest first, prune keeps the newest N |
| `Tsv` | Escaping for the package's text files |
| `EngineRouter` (added 2026-12-26) | The route for one game at start: `RUN`, `NEEDS_BUILD`, `NOT_SUPPORTED`, `ENGINE_NOT_BUILT` or `ENGINE_UNAVAILABLE`, with the reason and the next step. It reads the engine registry and never says `RUN` for an engine that is not `READY` or a game this build lacks |
| `app/AxisoEngine` (Android, added 2026-12-26) | The launcher's side of the registry: `route(Game, built)` makes the Switch 1 identity and asks `EngineRouter`; `summary()` is the engine line in Settings › About |
| `PerfLab` (added 2026-12-26) | Picks a setting only from measured runs (smooth run with the highest average FPS, else the lowest p99); makes a `CompatibilityRecord`: VERIFIED only with a passed launch test and measured numbers. A `Run` carries its preset label in player words |
| `BenchmarkPlan` (added 2026-12-27) | The automatic loop's small plan: at most 3 steps — the current settings, the lowest Resolution preset (by the height in its label, else the last listed), the lowest frame rate cap that is not the current one. Never changes the driver |
| `Benchmark` (added 2026-12-27) | Summary of measured one-second windows (average FPS, median, p99 of the windows), one pending result from the game process to the launcher, and a run list per game. Format 2 keeps the Resolution preset; format 1 lists still read. Without an input test a record stays EXPERIMENTAL |
| `LibraryIdentities` (added 2026-12-27) | `library/identities.tsv`: one row per game identity (platform tag, id, name, version, first added). `put`, `get`, `remove`, `sync` (adds only missing rows, fills in an empty name or version, never removes a row) |
| `CompanionLedger` (added 2026-12-27) | Reads the companion folders: package name (folder), title ID (manifest), version and digest-checked flag (`installed.json`, "?" without it), size; skips hidden folders and `.new` / `.old` swap folders; reads only |
| `GameDoctor` (added 2026-12-26) | One ordered report per game from the engine route, the device advice, Port Doctor findings and the newest save checkpoint; reads only |
| `PortProbe`, `PortInstaller` (added 2026-12-26) | Android port facts from the files (zip test, ABIs in `lib/<abi>/*.so`, splits, OBB, game data, SHA-256 when a checksum is expected) and the managed copy into `ports/<package>/` (staging, replaced only by a complete copy) |
| `app/DeviceReader`, `app/PortReader` (Android, added 2026-12-26) | Fill `DeviceCapability` from Build, ActivityManager, StatFs, GpuGl, Prefs facts and thermal zones; read package details of a port APK from PackageManager |
| `PortRegistry` (added 2026-12-27) | The imported-port list (`ports/ports.tsv`): one row per package, replace on add, remove a row without deleting files |
| `app/PortUi` (Android, added 2026-12-27) | Import flow (base APK, split APKs, OBB), Port Doctor report, port list, start through the port's launcher screen, install the managed APKs with PackageInstaller, Port Workshop backup and restore |
| `app/GameDoctorUi`, `app/SaveManagerUi`, `app/CompatibilityUi`, `app/BenchmarkUi` (Android, added 2026-12-27) | Game Doctor screen; Save Manager over `SaveGuardian` in the Saves tab; Compatibility Center over `CompatibilityBook` with Share and Import; Performance Center and the benchmark plan with its input test |
| `app/CompanionManagerUi` (Android, added 2026-12-27) | Settings › Help › Companion Manager over `CompanionLedger`: list, Repair, Remove |
| `app/AxisoIdentities` (Android, added 2026-12-27) | Adds the library's games and imported ports to `library/identities.tsv` off the main thread on every Home resume |
| `app/AxisoShare`, `app/AxisoShareProvider` (Android, added 2026-12-27) | The share folder (`files/axiso/share`) and a read-only content provider for the files Axiso hands to other apps (compatibility report file, port backup package); only safe names, no other file of the app |

Tests: `app/src/jvmtest/java/dev/peanuts/axiso/AxisoCoreJvmTest.java`, `EngineRouterJvmTest.java`, `PerfLabJvmTest.java`,
`PortProbeJvmTest.java`, `Axiso2JvmTest.java`, `Axiso3JvmTest.java` and `tests/test_axiso_core.py`; the new look and
wiring checks in `tests/test_axiso_ui.py`.
Checked on 2026-12-27 with JDK 17: `javac -Xlint:all,-serial -Werror` clean; all six JVM tests printed `ok`; `test_axiso_core.py`,
`test_dialogs.py`, `test_user_saves.py`, `test_settings_sections.py`, `test_settings_explain.py`, `test_icons.py`,
`test_request_codes.py` and `test_axiso_ui.py` passed. The whole app source set (main, ondevice and Mistel) also compiled
with JDK 21 against an Android 16 `android-all` jar with stub `R` and `BuildConfig` classes (not a Gradle build: no resource
or manifest merge checked that way). The APK build runs in GitHub Actions; this package has no Android dependency.

What is wired now: `MainActivity.startWithDriver` asks `AxisoEngine.route(g, true)` before it makes the `GameActivity`
intent, so every start of a game goes through the engine registry. A Switch 1 game whose profile is in this build and
whose pack and shaders are present gets `RUN` and starts with the existing native engine, as before; any other answer
opens the Game Doctor report (the reason, the next step and the device notes from `GameDoctor`, `DeviceAdvisor`
and `DeviceReader`), and the start stops. Settings › About shows the engine line from the registry.

The Axiso 2.0 screens now wired: Settings › Help has **Android ports** (import, Port Doctor, start or install the port,
Port Workshop backup and restore), **Compatibility Center** (records, Share and Import), **Performance Center** and
**Companion Manager**; a game's Saves tab has **Save checkpoints** (Save Manager); a game's Storage tab has **Game
Doctor**, **Run benchmark…** and **Compatibility**. A benchmark asks before it starts and shows its plan; each run starts
the game with `axiso_benchmark` extras (cap and Resolution preset); `GameActivity` samples `Native.fps` once a second for
30 s after 5 s of warm-up, shows the input test prompt for up to 20 s, writes one pending result into `files/axiso/` and
stops the game; `MainActivity.onResume` takes it, puts the player's own settings back, adds a row to the run list and a
record to `CompatibilityBook` (VERIFIED only when the run was measured and its input test passed, else EXPERIMENTAL),
then starts the next step or shows the numbers with `PerfLab.advice`. If a run does not finish, Performance Center's
**Stop plan** puts the settings back. Save Manager keeps its own checkpoint vault in app storage (`save-guardian/`);
`SaveStore`'s verified backups and journal are unchanged. The FAQ dialog also uses `Sheet` now (the app's one dialog).

Look and words: the Axiso theme (violet lattice, lime and cyan axes) is the default theme. The new screens use the app's
one dialog (`Sheet`, through `Ui.explain` and `Ui.confirmDanger`) and the app's own words; the About count and the settings
card call the points "Axiso points" (the preference keys are unchanged). `tests/test_axiso_ui.py` keeps other products'
names out of the new screens' strings and keeps the share files behind Axiso's read-only provider.

What this change does **not** do: no phone test has run of a port import, port install, port start, a benchmark plan, the
input test prompt, Port Workshop backup or restore, the Companion Manager, report share or import, so the `ANDROID_PORT`
engine still says `NOT_BUILT`; the plan does not change the GPU driver; the input test is one tap on the game screen, not
an injected controller press with a check that the game reacted; there is no Axiso server, so report sync is a file the
player shares by another app; no PC engine exists; the 84 extra Switch profiles are not brought up per game. Running a new
class of game (an Android port, a PC port, or an in-progress Switch profile that fails on a phone) still needs a device
test for that game.

## 5. Plan, in order

Phase 1 (foundation): identity, adapters, device model, file formats, tests. **Done**: core, start routing, `DeviceReader`,
`LibraryIdentities` and the library's identity sync (a Switch title keeps its title ID; an Android port uses its package
name). Components other than the identity list still ask the library for Switch games only.

Phase 2 (game management):
- Android port importer: **facts, managed copy, import screen, Port Doctor screen, launcher-intent start and PackageInstaller hand-off done** (`PortReader`, `PortProbe`, `PortInstaller`, `PortRegistry`, `PortUi`); **not built**: the phone test that would let the `ANDROID_PORT` adapter leave `NOT_BUILT`.
- Save Guardian: **Save Manager screen and the checkpoint vault are wired into the Saves tab** (`SaveManagerUi`). Decision: `SaveStore`'s verified `<stamp>-before-restore` backup and journal stay as the restore/delete safety copy; Save Guardian adds a separate checked vault in app storage, made on demand and before a Save Manager restore. **Not built**: an automatic checkpoint on every game update/copy.
- Port Doctor screen: **built** inside the Android ports screen (`PortUi`). Errors show the `Finding` message and fix.

Phase 3 (performance):
- **The automatic benchmark plan is built** (`BenchmarkPlan`, `BenchmarkUi`, `GameActivity`): current settings, the lowest Resolution preset, the lowest frame rate cap; settings restored after each run; `PerfLab` picks from the measured runs. **Not built**: an automatic driver change (driver choice stays the player's), and the benchmark does not yet read temperature or the in-game doctor into its record (the fields exist; `GameActivity` leaves them 0).
- **Input test built as a tap prompt** (`GameActivity.benchMeasured`): a real tap on the game screen inside 20 s lets a measured run be VERIFIED. **Not built**: an injected controller or touch sequence with proof from the game itself.
- Use the existing `ingame/Doctor`, `FrameStats`, `Power` and `SocTemp` readings; do not add a second HUD.

Phase 4 (advanced): PC compatibility adapter (external app, no bundling), companion additions (the Companion Manager lists, repairs and removes what is installed; no new content types), control profiles export/import.

Phase 5 (ecosystem): **Compatibility Center built** over `CompatibilityBook` (`CompatibilityUi`) with a file-based report exchange (`CompatibilityExchange`, `AxisoShare`); **Port Workshop built** (`PortWorkshop`, in `PortUi`). **Not built**: an Axiso server for online report sync, and a signed/shared recipe catalog.

## 6. Blockers and limits

- No Android device, emulator or Android SDK in the agent sandbox used for this change. Pure-Java code was compiled
  and tested with a downloaded JDK 17; the app source set was compiled with JDK 21 against an Android 16 `android-all`
  jar and stub `R`/`BuildConfig`; the APK is compiled only by GitHub Actions.
- The brief's "Kotlin", "graphite identity", "database", "Winlator integration" do not match this repository. Winlator is
  another app with its own license; Axiso does not bundle it and no adapter claims otherwise. The look is Axiso's own
  theme (the default), not a copy of another emulator's.
- The port importer, Port Doctor, port start, PackageInstaller install, Port Workshop, the benchmark plan, the input test
  prompt, report share and import and the Companion Manager exist, but none has run on a phone yet. The `ANDROID_PORT`
  and `PC_*` adapters say `NOT_BUILT` or `UNAVAILABLE` on purpose, and a test keeps them saying so until the code behind
  them runs on a device.
- A Switch 1 game runs only when its profile is in the APK and its pack and shaders are in place. The 84 extra profiles
  this fork adds are in-progress bring-ups: some may not start on a phone. That is a per-game bring-up with a device,
  not a router change.
