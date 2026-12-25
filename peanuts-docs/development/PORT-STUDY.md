# How real native ports are built: Peanuts Native, Witcher 3 Ghost Edition, PES 2018, and others

Status: study. Date: 2026-12-25. No app change.
This file answers one question: what makes each "native port" work, what is upstream, and what could be ours.

## 1. Four ways a game reaches Android without an emulator

Every project below says the same thing: "not an emulator". They get there in four different ways.
In all four, the game's own copy stays with the player, and the project ships no game data.

| Way | What runs on the phone | What the project must supply | Examples |
|---|---|---|---|
| Source port | An engine built from source code (official release, open-source engine, or fan reverse-engineering), compiled for Android | The ported engine; the player adds their own game data | Xash3D FWGS (Half-Life), nillerusr's Source engine (Half-Life 2, Portal), reVC / re3 (GTA Vice City, GTA III), d3d4a (idTech games), Unreal / UT99 |
| Static recompilation | The game's original machine code, translated ahead of time to C or C++ and compiled for ARM64. A host answers the OS calls; a GPU layer translates the graphics | The tools and the host for one game's build; the player adds their own `.exe` or disc image | NFSU2 Recompiled (PC `.exe`), UT3 and Batman: Arkham City (PC `.exe`), PES 2018 (Xbox 360), GTA San Andreas (PS2), Fable II and Resident Evil 5 (Xbox 360) |
| Switch ARM64 rewrite | The Switch game's own ARM64 code, after an offline rewrite of the parts tied to the Switch OS; a host replaces Horizon services; NVN graphics are replayed on Vulkan (Android) or Metal (Apple) | A rewriter, a host, per-game profiles; the player adds their own dump, keys and firmware | d2r-mobile, nxnative, Banana Native, Peanuts Native, Doom 2016 and Doom Eternal ports, Witcher 3 – Native [Ghost Edition] |
| Engine rebuild | A game built with an engine that already runs on Android (mostly Unity), rebuilt for the Android player | Extracted data and clean Android-side code; the player owns the PC game | Bomb Rush Cyberfunk port (cyberhead-dev), UNative (Hollow Knight: Silksong and other Unity games) |

No account is needed to play locally in the ports found here. No port ships game files.

## 2. Peanuts Native: the engine inside Axiso

Line of work:

- **d2r-mobile** (jhaizhou-ops, MIT) made the approach for Diablo II: Resurrected: rewrite the Switch NSO, stand in for Horizon OS, replay NVN on another GPU API.
- **nxnative** (seedds, MIT) is Apple-only (iPhone, iPad, Mac, Metal). Its README: "It is not an emulator: the game's own code runs directly on the Apple chip, with Switch graphics rebuilt on Metal."
- **Banana Native** is the Android port of nxnative.
- **Peanuts Native** (igawa6, with davdxpx and contributors, GPL-3.0-or-later; the APK as a whole is GPL-3.0) is built on Banana Native. Its README: "turns a dump of a Switch 1 game you own into an Android app on your phone. It is not an emulator."

How it works:

- The **packer** rewrites the game's modules (`packer/patch_nso.py`), keeping the game's ARM64 code and changing only the parts that depend on the Switch system. Per-game tables and profile rows hold each game's fixes.
- The **host** (`engine/host/`) answers the Switch system calls and services with the phone's own kernel, memory, threads and audio.
- The **graphics** layer (`engine/gfx/`) replays the Switch NVN API on Vulkan. Shaders are translated to SPIR-V by Ryujinx's translator (`third_party/ryujinx`).
- On the phone: **Build** does the rewrite and shader translation for one game; **Play** starts it.
- The player needs their own `prod.keys`, their own firmware dump and their own game dump.
- Local play and local wireless ("Peanuts Local") need no account. Only online play ("Peanuts Online", through the Nextendo network) uses an account.

Forks exist: peanuts-native-odyssey, Nube-native, peanuts-optimized-fork, SwitchUNative, Tundra, and the nxnative-derived droidplay-core.

**Axiso's part, in full:** the name, package, theme, icon, in-app FAQ, 84 extra Switch profiles, the build workflow, and docs. The engine, packer, host, graphics, and all 282 profiles' content are upstream Peanuts Native. That is a fork with a new look, not a new engine.

## 3. The Witcher 3 – Native [Ghost Edition]

- Maker: **REALGHO5TLY**. Public release announced around 20–21 December 2026; the public build is v0.2.0 Build 746.
- Source: the **Switch Complete Edition** (The Witcher 3: Wild Hunt + Hearts of Stone + Blood and Wine), game version **4.04b**, not the PC release.
- How it runs: the game's code runs natively on the phone, graphics on Vulkan. The maker says "No emulator, no translation layer."
- Files: the player uses their own NSP files (base, update 4.04b, DLC) and own saves. No game files are included. Reports say the app reads the user's folder with the game files and encryption keys.
- Distribution: Discord only. No public source repository found.
- Link to Peanuts Native: **none found**. Both use the same idea (Switch game code run natively on Android with Vulkan), but no source says one is built on the other.
- Tested on: Galaxy S23 Ultra, Snapdragon 8 Elite, Poco F6, Galaxy S24 (Exynos 2400), Infinix Note 30 5G. No official minimum spec was published.
- No account requirement was found for local play.

**What Axiso has for this game:** upstream's own profile for The Witcher 3 (`games/01003D100E9C6000/`, EU edition, update 4.04b, DLC in the base game's RomFS). Upstream's note says it plays on an AYN Thor (Snapdragon 8 Gen 2, Android 13) at 60 fps on the Turnip driver, tested 2026-11-24, from the player's own dump. It is the same method as Ghost Edition, made by the Peanuts team, in the same app as the other games.
Not tested by me. Open issues in the upstream note: a rare crash on save load, and dark shadows right after a load.

## 4. PES 2018 on Android

Two community projects, the second building on the first line of work:

- **sharifhidayatulloh/pes2018-recomp**: based on dzakyraf's PES 2017 recompilation pipeline. Target: PES 2018, **Xbox 360, Europe** (`default.xex`, title ID `0x4A3007D3`, about 7.3 GB of game data). The PowerPC code is translated to C++ with **XenonRecomp**; a host runtime handles the console kernel, Vulkan graphics and audio. ARM64, Android 8.0+.
- **UnknuwProjects/PES2018-Port-Android**: also the European Xbox 360 version, static recompilation with XenonRecomp. It reads the game from the player's Xbox 360 ISO. Releases offer a standard APK and a compatibility APK for older phones.

Both need the player's own Xbox 360 game files; no game data in the APK or repo. No account requirement found. This is not the PC game and not Konami's mobile game.

So PES 2018 is a **static recompiler port from an Xbox 360 disc**, the same family as NFSU2 Recompiled on the PC side.

## 5. More working ports on Android (checked 2026-12-25)

| Project | Game, source | Way | License | Own files |
|---|---|---|---|---|
| codepdbh/nfsu2-recompiled | NFS Underground 2, PC `SPEED2.EXE` | Static recompiler (pcrecomp fork), DXVK Native, AAudio | MIT (its own code) | Yes |
| phys-winner/pc_decomp_ut3 | Unreal Tournament 3, PC 2007 | Static recompiler, Win32/D3D9 host, DXVK | GPL-3.0 | Yes |
| Plastiquewind/BatmanArkhamCityRecomp | Batman: Arkham City GOTY, Steam PC | Static recompiler, DXVK / Turnip | GPL-3.0 | Yes |
| batinium/gta-sa-ps2-recompiled | GTA San Andreas, PS2 disc | PS2Recomp | GPL-3.0 | Yes |
| hardsilinder/FableDroid | Fable II, Xbox 360 | ReXGlue (PowerPC to C++) | MIT | Yes |
| Rinto02/re5-recompiled | Resident Evil 5, Xbox 360 | ReXGlue | GPL-3.0 | Yes |
| Desm0nt/doom-port | DOOM 2016, Switch | Switch ARM64 rewrite, NVN on Vulkan | GPL-3.0-or-later | Yes |
| Desm0nt/doom-eternal-port | DOOM Eternal, Switch | Switch ARM64 rewrite, own Vulkan renderer | GPL-3.0 | Yes |
| mrxenginner/reVC, codepdbh/revc-android-port-evolved | GTA Vice City, PC | Source port (reverse-engineered engine) | MIT-PoU | Yes |
| FWGS/xash3d-fwgs | Half-Life, PC | Source port (open engine) | GPL-3.0-or-later | Yes |
| nillerusr/source-engine | Half-Life 2, Portal, PC | Source port; code based on a leaked SDK | Not for commercial use | Yes |
| cyberhead-dev/brc-android-port | Bomb Rush Cyberfunk, GOG PC (Unity) | Engine rebuild | PolyForm Noncommercial | Yes |
| jakobkhansen/UNative | Unity PC games (Silksong and more) | Engine rebuild on the phone | MIT | Yes |

Also: sp00nznet/pcrecomp (MIT) is the static-recompiler toolbox for x86 PC games; rexglue/rexglue-sdk (GPL-2.0-or-later CLI) for Xbox 360; veritr1x/recomp-kit (MIT) for 32-bit Windows games (no public Android game found yet). The community index abduznik/awesome-android-native-ports listed 210 ports on 2026-10-21, many young or experimental.

## 6. What this means for Axiso

1. **Today:** Axiso runs Switch 1 ports with the Peanuts engine. Upstream tested The Witcher 3 profile on a handheld; I did not. The APK is a fork of Peanuts Native, with the changes listed in [FORK.md](../project/FORK.md).
2. **A port is one project per game.** Every project above picked one game, one build of that game, and the player's own files. No project is a universal "run any game" button.
3. **Accounts:** no local port needs one. A store copy tied to a launcher account (for example Assassin's Creed Revelations on Steam or Ubisoft Connect, which needs Ubisoft Connect and a one-time online activation) is not a port source. A port starts from files that run without a launcher.
4. **What would be ours:**
   - **A PC port:** pick one DRM-free 32-bit DirectX 9 game; lift its `.exe` with pcrecomp; host Win32; DXVK Native on Vulkan. Plan in [PC-GAMES.md](PC-GAMES.md). Needs the game file, a PC toolchain and a phone to test.
   - **An Xbox 360 port:** the PES 2018 route (XenonRecomp / ReXGlue). One game from the player's own disc.
   - **Engine work:** fix or add a game in the Peanuts engine and send it upstream. That is the only way the engine part stops being only upstream's.
5. **Assassin's Creed Revelations, honestly:** the PC copy needs Ubisoft Connect; the Switch Ezio Collection has no profile in this repo; no Xbox 360 recompilation project for it was found. None of these is a quick win. PES 2018 got a port because someone made one project for it.

## 7. Next step: pick one

- **A. Switch:** install the latest Axiso APK, import the Witcher 3 kit, **Build**, **Play**. Send me the exact error if it fails.
- **B. One PC port:** name one DRM-free 32-bit game you own and your phone model. I write the lift plan and code.
- **C. One engine fix or game profile** for the Peanuts engine, sent upstream.

## Sources

- Peanuts Native: https://github.com/igawa6/peanuts-native (README, NOTICE, `peanuts-docs/`), https://peanuts-native.dev/
- nxnative: https://github.com/seedds/nxnative ; d2r-mobile: https://github.com/jhaizhou-ops/d2r-mobile
- Other Switch ports: https://github.com/Desm0nt/doom-port , https://github.com/Desm0nt/doom-eternal-port , https://github.com/enjoyerofslop/droidplay-core
- Witcher 3 Ghost Edition: https://www.reddit.com/r/AndroidNativePorts/comments/1ypvwue/witcher_3_native_ghost_edition_out_now_the , https://overclockedhq.com/news/witcher-3-android-port-public-release , https://vgtimes.com/gaming-news/178451-the-witcher-3-gets-an-unofficial-android-port-with-mods-and-frame-generation.html
- PES 2018: https://github.com/sharifhidayatulloh/pes2018-recomp , https://github.com/UnknuwProjects/PES2018-Port-Android , https://droidports.com/games/pro-evolution-soccer-2018
- PC static recompilation: https://github.com/codepdbh/nfsu2-recompiled , https://github.com/phys-winner/pc_decomp_ut3 , https://github.com/Plastiquewind/BatmanArkhamCityRecomp , https://github.com/sp00nznet/pcrecomp
- Xbox 360 / PS2: https://github.com/rexglue/rexglue-sdk , https://github.com/hardsilinder/FableDroid , https://github.com/Rinto02/re5-recompiled , https://github.com/batinium/gta-sa-ps2-recompiled
- Source ports and engine rebuilds: https://github.com/mrxenginner/reVC , https://github.com/FWGS/xash3d-fwgs , https://github.com/nillerusr/source-engine , https://github.com/cyberhead-dev/brc-android-port , https://github.com/jakobkhansen/UNative
- Assassin's Creed Revelations DRM: https://store.steampowered.com/app/201870 , https://www.pcgamingwiki.com/wiki/Assassin%27s_Creed:_Revelations
