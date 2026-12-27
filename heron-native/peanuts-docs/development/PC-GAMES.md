# PC (Windows) games in Axiso: the port route

Status: study and plan, plus the PC import layer in the core (`PcProbe`, `PcLibrary`, 2026-12-27). No PC engine is in the APK yet. Axiso runs Switch 1 game ports only.
Date: 2026-12-25 (import layer 2026-12-27).

Axiso is a **porting app**, not an emulator. A game port is a native Android app: the game's own code runs
on the phone's ARM64 CPU, its graphics run on Vulkan, and no console or Windows system is imitated at run time.
The Witcher 3 – Native [Ghost Edition] port is the reference: it is built from the Switch Complete Edition,
runs the game's code natively on the phone, rebuilds the graphics on Vulkan, and is one app for one game.

This file says how Axiso ports Switch 1 games today, and what a PC (Windows) game port needs.

## 1. Axiso already does this for Switch 1 games

Peanuts Native (the upstream engine in this fork) has the three parts of a port:

| Part | What it is | Where |
|---|---|---|
| Code | The game's own ARM64 code runs natively. The rewriter (`packer/patch_nso.py`) changes the code the phone cannot run as it is (system calls, atomics, jump tables) and adds hooks. | `packer/` |
| System | A host that answers the Switch's system calls and services with the phone's own kernel, memory, threads and audio. | `engine/host/` |
| Graphics | The game's shaders are translated to SPIR-V and its graphics replayed on Vulkan. | `engine/gfx/`, `third_party/ryujinx` |

On the phone, **Build** runs the rewriter and the shader translation for one game, and **Play** starts that
packed game. A profile per game (`games/<title ID>/`, `profiles/<title ID>.profile.bin`) holds what the
rewriter and the host need for that game. That is why the APK carries a profile for The Witcher 3: Wild Hunt:
it is a Switch 1 port, like the Ghost Edition, made by the Peanuts engine.

## 1a. Two routes for a PC (Windows) game

| Route | What it is | Shape | In Axiso today |
|---|---|---|---|
| Import and play (PC runtime) | Wine (Windows calls) + Box64 (x86/x64 to ARM64) + DXVK/VKD3D (Direct3D to Vulkan) + a virtual display and audio, bundled in the APK. This is the Winlator / GameNative shape. | The player imports a game folder and picks the `.exe`; each game runs in its own container. Works for x86 and x64 games that start without a launcher. | Not in the build. It is a large native stack (hundreds of MB of `.so` files) built with the Android NDK, and it needs a phone test. The `PC_COMPAT` adapter stays `UNAVAILABLE` until then. |
| Static recompiler | Lift the `.exe` to C once, compile that C to ARM64, answer Win32 calls with a host, draw with DXVK Native. | One app per game and `.exe` build; the player adds their own copy. Section 2 and 4. | Not in the build. The `PC_RECOMPILED` adapter states `NOT_BUILT`. |

Both routes share the same first step: import the game folder and record what the `.exe` is. That step is now in
Axiso's core, with no phone UI yet:

- `PcProbe` reads the `.exe` header (PE32 / PE32+): CPU type, 32- or 64-bit, window or console program, every imported
  DLL, the graphics API those imports name (DirectDraw, Direct3D 8 to 12, DXGI, OpenGL, Vulkan), launcher, store and
  anti-cheat guards (Steam, GOG Galaxy, Ubisoft Connect, EA app, Easy Anti-Cheat, BattlEye), and .NET. It gives a
  route hint: a guard blocks both routes; a plain 32-bit Direct3D 9 game is the first recompiler target; a 64-bit game
  fits the runtime route. A game that loads its graphics DLL at run time shows no graphics line.
- `PcLibrary` scans a folder (depth 5, hidden and redistributable folders left out, helper `.exe` names and files under
  64 KB left out), takes the biggest `.exe` as the start program, hashes it (SHA-256), and stores one row per game in
  `pc/pc.tsv` (`axiso-pc` v1). The id is `pc-` plus 16 hex figures of the hash; its library identity is
  `pccompat:pc-…`. Forget removes the row and keeps the files.
- Import only lists a game. It does not run one, and the app gives no "Play" for a PC game until an engine is in the
  build.

## 2. What a PC (Windows) game port needs

A PC game is x86 or x86_64 code in a `.exe`, and it calls Windows DLLs (`kernel32.dll`, `d3d9.dll`,
`d3d11.dll`, ...). To port it, three parts take the place of the Switch parts:

1. **Code: static recompiler.** Read the `.exe`, find its functions, translate each x86 instruction to C once,
   before play. A normal C compiler then builds that C for ARM64. No translation runs while playing.
2. **System: a Windows host.** The lifted C calls Windows functions. A host implements those functions on
   Android/Linux (files, threads, timers, registry, window) instead of loading Windows DLLs.
3. **Graphics: Direct3D to Vulkan.** DXVK Native turns Direct3D 9/10/11 calls into Vulkan. The phone's Vulkan
   driver draws the game. Direct3D 8 and older need extra work.

### The open-source pieces that already exist

| Piece | What it gives | License |
|---|---|---|
| [pcrecomp](https://github.com/sp00nznet/pcrecomp) | Tools to read a PE, find functions, lift x86-16/32/64 to C, and runtimes: `recomp32`, `recomp64_cpu` (CPU state, threads, memory), `win32hle` (a Win32 implementation on POSIX/SDL2: PE loader, window, GDI, DirectDraw, DirectSound, COM, registry), `recomp16` (DOS) | MIT |
| [NFSU2 Recompiled](https://github.com/codepdbh/nfsu2-recompiled) | A working example of the whole route on Android: `SPEED2.EXE` (x86-32) lifted to 27,742 C functions, Android ARM64 host, DXVK Native on Vulkan, AAudio sound, touch controls; 35 to 51 FPS on a Snapdragon 8 Gen 3 | MIT (tooling) |
| [Don't Starve recomp](https://github.com/fernandoalves25/dontstarve-recomp) | A second `pcrecomp` example: a 32-bit Windows `.exe` lifted to native ARM64 C for a handheld | see repo |
| [recomp-kit](https://github.com/veritr1x/recomp-kit) | A reusable kit: 32-bit x86 Windows games to native apps for Android, iOS, macOS, Linux, Windows, with no JIT | see repo |
| [NocturneRecomp](https://github.com/birabittoh/NocturneRecomp) | Static recompilation with an Android build (Xbox 360 PowerPC to arm64), on the ReXGlue SDK | MIT |
| [redalert2-recomp](https://github.com/sp00nznet/redalert2-recomp) | `pcrecomp` on a Win32 game (Red Alert 2 + Yuri's Revenge): 48,000+ functions, playable | MIT |
| [DXVK Native](https://github.com/K0bin/dxvknative) | Direct3D 9/10/11 to Vulkan as a native library, with an Android build | zlib |
| [Remill](https://github.com/lifting-bits/remill) / [McSema](https://github.com/lifting-bits/mcsema) | x86/x86_64 (and more) to LLVM IR, then LLVM compiles to ARM64; McSema reads PE too. AGPL-3.0. An alternative lifter for later | AGPL-3.0 |

Sources checked on 2026-12-25.

## 3. Which PC games can be ported this way

A PC port is **one port per game**: the lifted code is tied to that game's `.exe` and build. This is the same
as Ghost Edition being one app for The Witcher 3.

| Game type | Fit for a static port |
|---|---|
| Single-player, no launcher, DRM-free (GOG, retail disc) | Best. Start here. |
| 32-bit x86 `.exe` (2000 to 2012 era), Direct3D 8 / 9 / 11 | Best supported: `lift32` is the mature path; DXVK Native covers D3D 9 to 11 |
| 64-bit x86_64 `.exe`, Direct3D 11 | Newer path (`generate64`, `lift64_cpu`); works on some games, more work per game |
| OpenGL games | Needs a GL host beside DXVK; extra work |
| Direct3D 12 / Vulkan games | Not covered by DXVK Native today; very hard |
| Games with .NET, XNA, Java, or a scripting VM | The VM itself must be ported or rebuilt; most are out of reach |
| Steam, Epic, Ubisoft launchers | No. The launcher is another program; the port starts the game's `.exe` directly |
| Anti-cheat (EAC, BattlEye), kernel drivers, heavy DRM (Denuvo, SecuROM, SafeDisc) | No. The code must be unpacked and free of kernel parts before lifting |
| Online multiplayer services, CEF web views | Mostly out of reach |

So the honest answer to "run different types of PC game" is: each port starts with one game, and the game
type decides if it is a good first target.

## 4. What Axiso would add (plan)

### Phase 0: study (this file)
Done. Import layer added 2026-12-27 (`PcProbe`, `PcLibrary`, `PcImportJvmTest`): pure Java, no Android UI yet.

### Phase 1: one PC port, proved outside the app
- Pick one game: single-player, DRM-free, 32-bit x86, Direct3D 9. The player brings their own copy.
- On a PC: `pcrecomp` tools lift the `.exe` to C; a small Windows host answers its imports; DXVK Native
  draws it on Vulkan; compile for ARM64 with the Android NDK; run on a phone.
- This is the `NFSU2 Recompiled` shape. It is a project of its own, and it needs the game file and a phone
  to test. Without both, this phase cannot start in this chat.

### Phase 2: put the PC runtime in Axiso
- The PC host (Win32 functions on Android: files, threads, window, input, AAudio sound) and DXVK Native
  become a second native library in the APK, beside the Switch engine.
- Each port is a module the app can list and start: the game's lifted C (built as a native library or packed
  data), its config, its touch layout, its save folder. A port is built for one game and one `.exe` build.
- The Home screen lists PC ports beside Switch ports, marked **PC**. The game page keeps Build / Files / Help.

### Phase 3: a second and a third port, then a pattern
- A second game proves the host is reusable. Each further game is checked against the game-type table in
  section 3, and only games with a free, legal, DRM-free `.exe` are good targets.

### Size, honestly
- Phase 1 is weeks of work per game for someone with the game file, a PC toolchain and a phone. It is not
  a button.
- Phase 2 is glue, launcher and runtime work of its own, tested on a phone.
- Axiso can list and start a PC port only when that port exists. The app must not offer a "PC game" button
  that does nothing.

### Licenses
- Axiso is GPL-3.0-or-later. Reusable parts: pcrecomp, NFSU2 Recompiled tooling and recomp-kit (MIT), DXVK
  Native and DXVK (zlib). McSema and Remill are AGPL-3.0: use them as separate tools, or not at all in the
  app. Keep credits and source links. Do not bundle game files, game code, Windows DLLs or keys. The lifted
  code is a derivative of the game's `.exe`: it is made on the player's own machine, from the player's own
  copy, and is not in the repository.
