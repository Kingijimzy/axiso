# Axiso

**Axiso** runs Nintendo Switch 1 games that you dumped from your own console directly on an Android phone or handheld.
It is not an emulator: the game's own ARM64 code runs on the phone's CPU, and its graphics are replayed on Vulkan.

Axiso is a fork of [Peanuts Native](https://github.com/igawa6/peanuts-native) (GPL-3.0-or-later) with:

- its own name, package (`dev.axiso.native`), launcher icon and build tag;
- its own look: the **Axiso** theme (an ink-violet ground, two crossing axes of lime and cyan light, a violet lattice) is the default.
  Twelve more themes are in Settings › App › Look › Theme, and Custom takes your own picture or colour;
- **Questions and answers inside the app**: the FAQ button and the Settings row open a short guide on the phone, with no browser;
- a **larger game library**: 282 Switch 1 profiles instead of the 198 on Peanuts Native's release list.
  The extra 84 titles are in-progress profiles from the upstream repository ("in progress" on the Peanuts games page).
  They are untested; some may not start yet.

## What games it runs

## Supported games

- **Full list**: [Supported games](peanuts-docs/players/supported-games.md).
- **Switch 1 games**: yes, from your own dump (NSP/XCI/NSZ/XCZ or a `.nup`). Axiso is a porting app, not an emulator: the game's own code runs on the phone and its graphics run on Vulkan (the same method as the Witcher 3 – Native [Ghost Edition] port).
- **PC (Windows) games**: no, not yet. A PC game port turns one game's x86 `.exe` into native C with a static recompiler (pcrecomp and similar tools), then runs it with a Windows host and Direct3D on Vulkan. It is one port per game, so it needs its own project.
  No PC port is in this APK, and the app has no PC-game button, because there is nothing behind it yet. Study and plan: [peanuts-docs/development/PC-GAMES.md](peanuts-docs/development/PC-GAMES.md).
  How Peanuts Native, the Witcher 3 Ghost Edition, the PES 2018 port and other real ports work: [peanuts-docs/development/PORT-STUDY.md](peanuts-docs/development/PORT-STUDY.md).

The repository contains no game code, keys or firmware.

## Get the APK (GitHub Actions)

1. Push this repository to your GitHub account (or use the existing fork).
2. Open **Actions -> Build APK -> Run workflow** on `main`.
3. When the run finishes, download **axiso-native-apk** from the run's **Artifacts**.
4. Copy the APK to the phone and install it (allow "install unknown apps").

The APK is signed with the Android debug key. It installs beside other apps and needs no signing secrets.
The first build takes a long time (about 1 to 2 hours: Android NDK, CPython, Rust, .NET translator, SPIRV-Tools, then Gradle).

Build settings used by the workflow (all read by `app/build.gradle`):

| Property | Value | Meaning |
|---|---|---|
| `nxPackStage` | `$RUNNER_TEMP/pnwork/stage` | native packer made by `packer/android/build.sh` |
| `nxApp` / `nxAppId` | `peanuts` / `axiso` | the Peanuts launcher code path, this fork's data folder |
| `nxPackage` | `dev.axiso.native` | the app's package name |
| `nxLabel` | `Axiso` | the name on the home screen |
| `nxVersion` | `0.2.3-axiso.1` | version name (0.2.3 = the upstream version this fork is based on) |
| `nxExtraGames` | 84 title IDs in `app/gradle.properties` | the added games; clear the line to build only the 198 upstream release games |

## Play

### What you need

- Your own dump of a Switch 1 game (NSP/XCI/NSZ/XCZ, a dump folder, or a `.nup`).
- Your own `prod.keys`.
- Your own firmware dump.
- An arm64 (64-bit ARM) Android phone or handheld.

### Getting started

1. Make a dump of a Switch 1 game you own and put the folder (or the `.nup`) on the phone.
2. Open Axiso, tap **+**, pick the dump.
3. Tap **Build**. The phone rewrites the game's code and translates its shaders (5 to 40 minutes).
4. Tap **Play**. Use the on-screen controller, a gamepad, or touch.

### Saves

A game's saves are in its page: **Save data**. The saves folder is a normal folder on the phone. If a sync or backup app copies it,
tell that app to leave out the working files Axiso makes: `*.lock`, `*.work`, `*.new`, `*.pend1`, `.*.copying`.

## Legal

### Your keys and games

- Use only games you dumped from your own console. Whether dumping is allowed depends on where you live.
- This repository contains no games, no keys, no firmware and no links to them.

### License terms

- The project is licensed GPL-3.0-or-later.
- The APK is a GPL-3.0 work as a whole (see [NOTICE](NOTICE) and [app/NOTICE.md](app/NOTICE.md)).
  If you share the APK, share this repository and the commit it was built from.
- Not affiliated with Nintendo. "Nintendo Switch" is a trademark of Nintendo.

## FAQ

The FAQ button on the main screen and **Settings › Help › Questions and answers** open answers on the phone, with no browser.

## Credits and license

All engine, tool and profile work is from [Peanuts Native](https://github.com/igawa6/peanuts-native) by igawa6, davdxpx and its contributors,
built on nxnative (seedds) and other open-source projects listed in [NOTICE](NOTICE). This fork adds only the name, the Axiso look, the in-app FAQ,
the build workflow and the extra-games list.
Upstream documentation is in [peanuts-docs](peanuts-docs) and [app/README.md](app/README.md).
Upstream credits are in [peanuts-docs/project/CONTRIBUTORS.md](peanuts-docs/project/CONTRIBUTORS.md), and what each person brought is in its [features table](peanuts-docs/project/CONTRIBUTORS.md#features).
