# PC (Windows) games in Axiso: study and plan

Status: study only. Nothing in this file is built yet. Axiso today runs Switch 1 games only.
Date: 2026-12-25.

This file records how other open-source projects run PC games (or port console games) on ARM64 Android,
what parts can be reused, what must be written, and the steps for Axiso.

## 1. Why PC games are a different job from Switch games

A Switch game is ARM64 code. Axiso already has a Switch layer (the upstream Peanuts engine): it loads the
user's own dump, runs the game's ARM64 code and reimplements the Switch system calls.

A PC game is x86 or x86_64 code and calls Windows DLLs (`kernel32.dll`, `d3d11.dll`, ...). An ARM64 phone
cannot run either of those as they are. PC support needs three new layers that the Switch engine does not have:

1. **CPU layer**: translate x86 / x86_64 instructions to ARM64.
2. **Windows layer**: answer Windows API calls with Android/Linux calls. This is Wine.
3. **Graphics layer**: turn Direct3D into Vulkan (DXVK, VKD3D) or OpenGL (WineD3D), plus a Vulkan driver
   that works well on the phone's GPU (Mesa Turnip on Adreno).

The Switch engine gives none of these. So PC support is "Axiso plus a second engine", not a small patch.

## 2. What others do (studied 2026-12-25)

### A. Dynamic translation + Wine container: Winlator (the common route)

- Project: `brunodev85/winlator`, LGPL-2.1. Latest release v11.3.0 (Dec 2026), APK about 150 MB.
  On first start it unpacks about 400 MB of system files.
- Parts it bundles: Wine (Windows API), Box64 and Box86/Box64 (x86_64 and x86 to ARM64), DXVK (Direct3D
  9/10/11 to Vulkan), VKD3D (Direct3D 12 to Vulkan), D8VK (Direct3D 8), CNC DDraw (old DirectDraw games),
  WineD3D, Mesa Turnip / Zink / VirGL / Vortek / Gladio (graphics drivers over the phone's GPU), PRoot
  (a Linux root filesystem without root), ALSA audio, glibc patches.
- How it works: each game runs in a "container" (a Wine prefix). PRoot starts the container, Box64 runs
  the x86_64 game `.exe`, Wine loads the Windows DLLs, DXVK translates game graphics to Vulkan calls on the
  phone's driver, a small ALSA layer sends sound to Android audio. Touch input is mapped to keyboard, mouse
  and XInput gamepad.
- Strengths: one engine runs many games; per-game settings (DLL overrides, Box64 settings, resolution,
  DXVK version, driver choice).
- Limits: it is a translation, not native speed. Games that use anti-cheat (kernel drivers), heavy DRM,
  or some launchers do not work. 32-bit games need 32-bit support (Box86 or Wine WOW64). Support differs by
  GPU: Turnip is strong on Adreno (Qualcomm); Mali and others are weaker.
- Source: <https://github.com/brunodev85/winlator>, <https://www.phoronix.com/news/Hangover-10.11-Released>.

### B. Wine built for ARM64 + emulator DLLs: Hangover

- Project: `AndreRH/hangover`, LGPL-2.1. Runs Win64 and Win32 programs on ARM64 Linux.
- Key idea: only the game's own code is emulated. It uses "ARM64EC" Wine with FEX emulator DLLs
  (`libarm64ecfex.dll` for x86_64, `libwow64fex.dll` for 32-bit x86 inside Wine's WOW64), and Box64 as an
  option. Wine itself runs natively on ARM64, which is faster than running all of Wine under Box64.
- On Android it is usable only through Termux today (X11), because it is a Linux tool. FEX-Emu's own FAQ
  says Android is not a target for FEX; the useful piece for an Android app is FEXCore as an in-process JIT
  library, which some Android ports already embed.
- Source: <https://github.com/AndreRH/hangover>, <https://wiki.fex-emu.com/index.php/FAQ>,
  <https://www.phoronix.com/news/Hangover-11.0-Released>.

### C. Static recompiler (ahead-of-time port): N64Recomp, Xrecomp

- N64Recomp (MIT) reads a game binary, splits it into functions and translates each instruction into C once,
  before play. A normal C compiler then builds a native program for the phone. Nothing is translated while
  playing, and the result can be much faster than a runtime translator. N64 games (Zelda 64: Recompiled)
  and Xbox 360 tools (XenonRecomp, ReXGlue) use this.
- Xrecomp (`Venom4454/Xrecomp`) does it on the phone for six console CPUs (MIPS, PowerPC, x86 Xbox, ARM),
  then builds a native Android app. That is close to the Axiso idea: "point the app at your own dump,
  press Prepare once, press Play". Its x86 lifter (original Xbox, Pentium III) is the nearest open-source
  example of static x86 translation to ARM64 for a game.
- For PC games the static route still needs the Windows API layer (Wine) and the graphics layer (DXVK).
  It also needs one Prepare pass per game, and code that is only found at run time must be compiled later
  or run in an interpreter. So static recompiling *PC* games is a research project, not the short path.
- Source: <https://github.com/N64Recomp/N64Recomp>, <https://github.com/Venom4454/Xrecomp>.

### What is the practical route for Axiso

Route A (Wine + Box64 + DXVK, like Winlator) with the CPU part swapped to a stronger one later (FEXCore
or a static pass for hot code). It is the only route that runs many different PC games with one engine.

## 3. Game types and what each one needs

| Game type | Needs | State in the open-source stack |
|---|---|---|
| Direct3D 9, 10, 11 | DXVK on Vulkan | Works on many games; needs good Vulkan driver (Turnip on Adreno) |
| Direct3D 12 | VKD3D-Proton | Works on some games; needs Vulkan 1.3 features |
| Direct3D 8 and older DirectDraw | D8VK, CNC DDraw, WineD3D | Partial; old 2D games often work |
| OpenGL games | Wine's opengl32 over the phone's GLES (Gladio) or Zink | Partial |
| Native Vulkan games | Windows `vulkan-1.dll` to the phone's Vulkan | Limited |
| 32-bit x86 games | Box86 / Wine WOW64 + FEX 32-bit DLL | Works, slower |
| 64-bit x86_64 games | Box64 / FEX | Works, best supported |
| .NET / XNA games | Wine Mono or real .NET in the prefix | Some work |
| Launchers (Steam, Epic), DRM | Windows services, network, CEF | Mostly fail or need manual work |
| Anti-cheat (EAC, BattlEye), kernel drivers | Ring-0 access | Do not work |
| Engines: Unreal, Unity, custom | `d3dcompiler_47.dll`, `vcrun` DLLs, per-game settings | Depends on the game |

This is why "different types of games" needs per-game settings (a profile per `.exe`) — the same idea as
Axiso's Switch profiles, but for Windows: DLL overrides, Box64 environment, DXVK version, resolution, input map.

## 4. What Axiso would need to add (plan)

### Phase 0 — study (this file)
Done. No app change.

### Phase 1 — feasibility check on a device
- A "device report" screen: Android version, CPU cores, RAM, free storage, Vulkan version, GPU model
  (Adreno / Mali / other), whether 16 KB pages are supported. This decides what can run at all.
- Small, honest, useful alone; no game promise.

### Phase 2 — one container, one `.exe`
- Bundle: PRoot, a root filesystem (Wine ARM64 + x86_64/x86 Box64, DXVK, VKD3D), an ALSA-to-Android audio
  bridge, a Vulkan bridge. The APK grows by about 120-160 MB; the first start unpacks about 400 MB.
- The app picks a game folder with an `.exe`, makes a Wine prefix (container) per game, runs the `.exe`
  inside it, shows the game's window on the screen.
- This phase is the big one: Wine for Android ARM64 must be built and patched (Winlator's patches and
  glibc patches are the reference; license LGPL-2.1, so changes to Wine stay public).

### Phase 3 — graphics and input
- Graphics driver choice (system driver, Turnip, Vortek) and wrapper choice (DXVK, VKD3D, D8VK, WineD3D).
- Touch controls (on-screen buttons, sticks, mouse mode) and physical gamepad to XInput.

### Phase 4 — per-game profiles ("PC kits")
- A profile file per game: required DLLs, Box64 flags (`BOX64_DYNAREC_BIGBLOCK`, `BOX64_DYNAREC_SAFEFLAGS`,
  ...), DXVK version, resolution, env vars, known launch arguments.
- A "Prepare" step like Axiso's Switch build: check files, set the prefix, write the profile.

### Phase 5 — library and UX
- PC games on the same Home screen as Switch games, marked "PC". A game page with Build / Files / Help
  (the layout already exists), settings and a "not supported because ..." line with the real reason.

### Licenses to respect
- Axiso is GPL-3.0-or-later. Reusable parts: Wine (LGPL-2.1-or-later), Box64/Box86 (MIT), DXVK (zlib),
  VKD3D (LGPL-2.1), Mesa (MIT), FEX (MIT), PRoot (GPL-2.0). Check the exact license text and keep credits
  and source links. Do not bundle game files, Windows DLLs from a Windows install, or keys.

### Honest size
- Not days. Phase 2 alone is weeks to months of work by someone who can build and test on a real phone,
  and each step must be tested on a device (the assistant has no Android device).
- APK size: about 250-300 MB with both Switch and PC layers.

## 5. What this study says about "just rebrand"

Axiso is a fork of Peanuts Native. The Switch engine is upstream's. Adding PC games does not change that:
the new layers would mostly be other people's open-source projects (Wine, Box64, DXVK, Mesa), packaged and
connected by Axiso. That is how Winlator itself is made. The honest Axiso part is the packaging, the
profiles, the UI and the glue code. That work is real, but it starts at Phase 1, not today with a button.
