# Axiso 2.0: architecture map and plan

Status: Phase 1 foundation, start routing, port importer, Port Doctor, Game Doctor, benchmark loop, Compatibility Center and Save Manager done. Date: 2026-12-27.
The mission brief calls the app "Orion Native" and describes a Kotlin app with a graphite look. This repository is
Axiso, a Java 17 fork of Peanuts Native with the Axiso look (ink-violet, lime and cyan). This page uses Axiso and the real
files. Read it before you add anything to the app.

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
`BuildHistory`, `PlayLedger`). There is no Kotlin. A new app-side file goes in `app/src/main/java/dev/peanuts/<area>/`; pure
Java (no `import android`) also gets a JVM test in `app/src/jvmtest/` and a `tests/test_<name>.py` that compiles and runs it,
as `tests/test_build_queue.py` does.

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
| Unified game identity across execution methods | Core added in `dev.peanuts.axiso`, not wired into the library UI yet |
| Execution adapter registry | Core added (`ExecutionAdapter`, `ExecutionAdapters`) and wired into every game start (`EngineRouter`, `AxisoEngine`); only the Switch engine is `READY` |
| Android port importer (APK, split APK, OBB, game data, launch) | **Importer screen, Port Doctor report and port start added** (`PortUi`, `PortRegistry`, `PortProbe`, `PortInstaller`, Android `PortReader`): pick the base APK, split APKs and OBB files; copy them into `ports/<package>/`; run Port Doctor; start the port through its own launcher screen, or hand the managed APKs to Android's installer. The adapter stays `NOT_BUILT` until a port start passes a phone test |
| PC compatibility engine (Winlator or similar) | Not built. Decision: not bundled; Winlator is a separate app. An adapter entry states `UNAVAILABLE` |
| PC static-recompiler engine | Not built (study: `PC-GAMES.md`) |
| Port Doctor | **Rules, fact reader and screen added** (`PortFacts`, `Finding`, `PortDoctor`, `PortProbe`, Android `PortReader`, `PortUi` report); not tried on a phone yet |
| Device capability model and advice | **Core, phone reader and Game Doctor screen added** (`DeviceCapability`, `DeviceAdvisor`, Android `DeviceReader`, `GameDoctorUi`); shown on the game's Storage tab and when a start is refused |
| Compatibility Network (structured reports, confidence) | Book and **Compatibility Center screen added** (`CompatibilityRecord`, `Confidence`, `CompatibilityBook`, Android `CompatibilityUi`); benchmark runs add EXPERIMENTAL records; no sync and no community reports yet |
| Save Guardian (checkpoints, verify, restore, prune) | Vault added and **Save Manager screen in the Saves tab** (Android `SaveManagerUi`): create, check, restore and prune checkpoints. `SaveStore`'s own verified backups stay as they are; no automatic duplicate copy is made on every backup |
| Adaptive performance engine, automatic benchmark | **Rules and benchmark loop added** (`PerfLab`, `Benchmark`, Android `BenchmarkUi`, `GameActivity` sampling): one benchmark starts the game with its current settings, measures 30 s after a warm-up, stops the game and records the result; no automatic loop over driver/resolution/cap combinations yet |
| Port Workshop | Not built |
| Companion framework extensions | Base companion exists; the brief's extra content types are not built |
| Compatibility Center, Performance Center, Save Manager, Companion Manager screens | Compatibility Center, Performance Center and Save Manager screens added (`CompatibilityUi`, `BenchmarkUi`, `SaveManagerUi`); Companion Manager not built |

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
| `PortFacts`, `Finding`, `PortDoctor` | Diagnosis with exact codes and player messages: not a package, corrupt archive, no arm64, missing split, missing OBB, checksum mismatch, Android too old, low storage (with MB need / free / short), missing data folder (INFO only). The doctor reports; it never deletes or moves files |
| `SaveGuardian` | Checkpoints with a SHA-256 manifest, verification (size, hash, path must stay inside the checkpoint), restore that first saves the working save as "before-restore" and refuses a damaged checkpoint before touching anything, list newest first, prune keeps the newest N |
| `Tsv` | Escaping for the package's text files |
| `EngineRouter` (added 2026-12-26) | The route for one game at start: `RUN`, `NEEDS_BUILD`, `NOT_SUPPORTED`, `ENGINE_NOT_BUILT` or `ENGINE_UNAVAILABLE`, with the reason and the next step. It reads the engine registry and never says `RUN` for an engine that is not `READY` or a game this build lacks |
| `app/AxisoEngine` (Android, added 2026-12-26) | The launcher's side of the registry: `route(Game, built)` makes the Switch 1 identity and asks `EngineRouter`; `summary()` is the engine line in Settings › About |
| `PerfLab` (added 2026-12-26) | Picks a setting only from measured runs (smooth run with the highest average FPS, else the lowest p99); makes a `CompatibilityRecord`: VERIFIED only with a passed launch test and measured numbers |
| `GameDoctor` (added 2026-12-26) | One ordered report per game from the engine route, the device advice, Port Doctor findings and the newest save checkpoint; reads only |
| `PortProbe`, `PortInstaller` (added 2026-12-26) | Android port facts from the files (zip test, ABIs in `lib/<abi>/*.so`, splits, OBB, game data, SHA-256 when a checksum is expected) and the managed copy into `ports/<package>/` (staging, replaced only by a complete copy) |
| `app/DeviceReader`, `app/PortReader` (Android, added 2026-12-26) | Fill `DeviceCapability` from Build, ActivityManager, StatFs, GpuGl, Prefs facts and thermal zones; read package details of a port APK from PackageManager |
| `PortRegistry` (added 2026-12-27) | The imported-port list (`ports/ports.tsv`): one row per package, replace on add, remove a row without deleting files |
| `Benchmark` (added 2026-12-27) | Summary of measured one-second windows (average FPS, median, p99 of the windows), one pending result from the game process to the launcher, and a run list per game; an automatic run does not test input, so its record stays EXPERIMENTAL |
| `app/PortUi` (Android, added 2026-12-27) | Import flow (base APK, split APKs, OBB), Port Doctor report, port list, start through the port's launcher screen, install the managed APKs with PackageInstaller |
| `app/GameDoctorUi`, `app/SaveManagerUi`, `app/CompatibilityUi`, `app/BenchmarkUi` (Android, added 2026-12-27) | Game Doctor screen; Save Manager over `SaveGuardian` in the Saves tab; Compatibility Center over `CompatibilityBook`; Performance Center and the benchmark start/result flow |

Tests: `app/src/jvmtest/java/dev/peanuts/axiso/AxisoCoreJvmTest.java`, `EngineRouterJvmTest.java`, `PerfLabJvmTest.java`,
`PortProbeJvmTest.java`, `Axiso2JvmTest.java` and `tests/test_axiso_core.py`.
Checked on 2026-12-27 with JDK 17: `javac -Xlint:all,-serial -Werror` clean; all five JVM tests printed `ok`; `test_axiso_core.py`,
`test_dialogs.py`, `test_user_saves.py`, `test_settings_sections.py` and `test_icons.py` passed. The APK build runs in GitHub Actions;
this package has no Android dependency.

What is wired now: `MainActivity.startWithDriver` asks `AxisoEngine.route(g, true)` before it makes the `GameActivity`
intent, so every start of a game goes through the engine registry. A Switch 1 game whose profile is in this build and
whose pack and shaders are present gets `RUN` and starts with the existing native engine, as before; any other answer
opens the Game Doctor report (the reason, the next step and the device notes from `GameDoctor`, `DeviceAdvisor`
and `DeviceReader`), and the start stops. Settings › About shows the engine line from the registry.

The Axiso 2.0 screens now wired: Settings › Help has **Android ports** (import, Port Doctor, start or install the port),
**Compatibility Center** and **Performance Center**; a game's Saves tab has **Save checkpoints** (Save Manager); a game's
Storage tab has **Game Doctor**, **Run benchmark…** and **Compatibility**. A benchmark starts the game with
`axiso_benchmark` extras; `GameActivity` samples `Native.fps` once a second for 30 s after 5 s of warm-up, writes one
pending result into `files/axiso/` and stops the game; `MainActivity.onResume` takes it, adds a row to the run list and an
EXPERIMENTAL record to `CompatibilityBook`, and shows the numbers with `PerfLab.advice`. Save Manager keeps its own
checkpoint vault in app storage (`save-guardian/`); `SaveStore`'s verified backups and journal are unchanged.
The FAQ dialog also uses `Sheet` now (the app's one dialog component).

What this change does **not** do: no phone test of a port import, port install or port start has run, so the `ANDROID_PORT`
engine still says `NOT_BUILT`; the benchmark runs one setting set at a time (no automatic loop over drivers, resolutions
and caps); a benchmark does not test the controls, so its records are EXPERIMENTAL; no PC engine exists; no community
reports or sync exist for the Compatibility Center; the 84 extra Switch profiles are not brought up per game. Running a new
class of game (an Android port, a PC port, or an in-progress Switch profile that fails on a phone) still needs a device
test for that game.

## 5. Plan, in order

Phase 1 (foundation): identity, adapters, device model, file formats, tests. **Core, start routing and `DeviceReader` done; library identity not built yet.**
- `DeviceReader` fills `DeviceCapability` from `Build`, `ActivityManager`, `StatFs`, `GpuGl`, the kept Vulkan facts and the thermal zones.
- The library stores each game as a `GameIdentity`; a Switch title keeps its title ID; an Android port uses its package name. (Not built yet.)

Phase 2 (game management):
- Android port importer: **facts, managed copy, import screen, Port Doctor screen, launcher-intent start and PackageInstaller hand-off done** (`PortReader`, `PortProbe`, `PortInstaller`, `PortRegistry`, `PortUi`); **not built**: the phone test that would let the `ANDROID_PORT` adapter leave `NOT_BUILT`.
- Save Guardian: **Save Manager screen and the checkpoint vault are wired into the Saves tab** (`SaveManagerUi`). Decision: `SaveStore`'s verified `<stamp>-before-restore` backup and journal stay as the restore/delete safety copy; Save Guardian adds a separate checked vault in app storage, made on demand and before a Save Manager restore. **Not built**: an automatic checkpoint on every game update/copy.
- Port Doctor screen: **built** inside the Android ports screen (`PortUi`). Errors show the `Finding` message and fix.

Phase 3 (performance):
- **One benchmark loop is built** (`BenchmarkUi`, `GameActivity` sampling): it runs one game with its current settings, records the average FPS and the median and p99 of the 1-second windows, writes a `CompatibilityRecord` (EXPERIMENTAL, because the run does not test input) and shows `PerfLab.advice` from the measured runs. **Not built**: an automatic loop over a small set of driver / resolution / cap combinations; an input test that would allow a VERIFIED record.
- Use the existing `ingame/Doctor`, `FrameStats`, `Power` and `SocTemp` readings; do not add a second HUD. **Not done yet**: the benchmark does not yet read temperature or the in-game doctor.

Phase 4 (advanced): PC compatibility adapter (external app, no bundling), companion additions, control profiles export/import.

Phase 5 (ecosystem): **Compatibility Center built** over `CompatibilityBook` (`CompatibilityUi`); **not built**: Port Workshop (recipes, backup packages) over the port importer; community reports and sync through the existing reporting code, with the confidence rule kept.

## 6. Blockers and limits

- No Android device, emulator, JDK or Android SDK in the agent sandbox used for this change. Pure-Java code was compiled
  and tested with a downloaded JDK 17; the APK is compiled only by GitHub Actions.
- The brief's "Kotlin", "graphite identity", "database", "Winlator integration" do not match this repository. Winlator is
  another app with its own license; Axiso does not bundle it and no adapter claims otherwise.
- The port importer, Port Doctor, port start and PackageInstaller install exist, but none has run on a phone yet. The
  `ANDROID_PORT` and `PC_*` adapters say `NOT_BUILT` or `UNAVAILABLE` on purpose, and a test keeps them saying so until
  the code behind them runs on a device.
- A Switch 1 game runs only when its profile is in the APK and its pack and shaders are in place. The 84 extra profiles
  this fork adds are in-progress bring-ups: some may not start on a phone. That is a per-game bring-up with a device,
  not a router change.
