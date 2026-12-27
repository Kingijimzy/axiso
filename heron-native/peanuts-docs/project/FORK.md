# Fork notes: Axiso vs Peanuts Native

Base: `igawa6/peanuts-native` `main`, VERSION 0.2.3 (commit 7e40b77, 2026-12-25).

## Changes in this fork

| File | Change |
|---|---|
| `app/build.gradle` | default label "Peanuts Native" -> "Axiso"; build tag `peanuts-native-` -> `axiso-native-`; new `-PnxPackage` property for `applicationId`; `nxGames` now appends `nxExtraGames` |
| `app/gradle.properties` | new `nxExtraGames` line with 84 title IDs |
| `app/src/main/java`, `app/src/ondevice/java` | user-visible text "Peanuts Native" -> "Axiso" |
| `app/src/main/java/dev/peanuts/ui/Themes.java`, `Backdrop.java`, `ThemeRing.java`, `PeanutsPrefs.java` | new **Axiso** theme (key `axiso`); it is the default theme |
| `app/src/main/res/values/peanuts_themes.xml` | `PeanutsColors.Axiso`: ink-violet ground, electric lime buttons, cyan focus |
| `app/src/main/res/drawable/pn_icon_axiso.xml` | the app's mark in the Axiso theme: two axes of light (lime and cyan) crossing at a node |
| `app/src/main/res/drawable/ic_launcher_axiso*.xml`, `ic_launcher_foreground.xml`, `ic_launcher_monochrome.xml`, `values/colors.xml` | new launcher icon: the two axes of light on an ink-violet background |
| `app/src/main/java/dev/peanuts/app/MainActivity.java` | in-app FAQ dialog (`showFaq`): the FAQ button and the Settings row show answers on the phone, not in a browser |
| `app/src/main/AndroidManifest.xml` | "Peanuts Native storage" -> "Axiso storage" |
| `app/src/main/java/dev/peanuts/axiso` | new pure-Java core for Axiso 2.0 (Phase 1): unified game identity, execution adapter registry, device advice, compatibility book, Port Doctor, Save Guardian; tests in `app/src/jvmtest/java/dev/peanuts/axiso` and `tests/test_axiso_core.py`. Not wired into a screen yet: see [peanuts-docs/development/AXISO-2.0.md](../development/AXISO-2.0.md) |
| `.github/workflows/build-apk.yml` | new: builds the debug-signed APK on GitHub Actions and uploads it as an artifact |
| `README.md` | rewritten for this fork |

Everything else (engine, packer, profiles, docs, licenses) is upstream, unchanged.

Not done: PC (Windows) game engines. Axiso runs Switch 1 game ports only. PC import started (`PcProbe`, `PcLibrary`: read the `.exe`, scan the folder, store the entry); no PC runtime and no recompiler are in the APK. Study and plan, both routes: [peanuts-docs/development/PC-GAMES.md](../development/PC-GAMES.md).
How real ports are built (Peanuts Native, Witcher 3 Ghost Edition, PES 2018, PC and Xbox 360 recompilations), and what would be ours: [peanuts-docs/development/PORT-STUDY.md](../development/PORT-STUDY.md).
Axiso 2.0 (unified platform): architecture map, existing features, gaps and plan: [peanuts-docs/development/AXISO-2.0.md](../development/AXISO-2.0.md).
Also not changed: the in-app update check (it does nothing, because the package is no longer `dev.nxnative.android.peanuts`),
and the online/site features (off by default upstream).

## Games

`nxGames` (198 titles, upstream release list) + `nxExtraGames` (84 titles) = **282 Switch 1 games**.
The 84 added profiles exist in `games/` upstream but are not on the upstream release list.
Peanuts Native calls them "in progress". Each has a `game.tsv` with at least one `build` row; none has been tested on Android by upstream.
If one does not run, remove its title ID from `nxExtraGames` and rebuild.

Upstream 0.2.3 ships its profiles as **build kits**. A remote-kit APK downloads each game's kit from Peanuts' own GitHub releases and checks Peanuts' signature.
This fork builds with the default **bundled** kits, so it never downloads anything from Peanuts' releases and needs no kit key.

## Keeping up with upstream

```sh
git remote add upstream https://github.com/igawa6/peanuts-native.git
git fetch upstream
git rebase upstream/main
```

Conflicts will appear in the changed files above; re-apply the same small changes.

## License

GPL-3.0-or-later as a whole (APKs: GPL-3.0 only, because of the bundled `pnk` crates). Keep this repository public when you share an APK.
