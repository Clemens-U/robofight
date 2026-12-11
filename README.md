# Opcode Arena

> **An 8-bit combat-programming game for Android.** You are a combat-programmer:
> you write *firmware* in a tiny assembly language for a robot on a 20×20 grid,
> then pit it against preset bots and watch your **code** fight as the simulation
> advances one tick at a time in chunky ASCII.
>
> **The skill is programming, not reflexes.** Read the sensor ports, branch, fire,
> manage heat. That's the whole game, and that's the fun.

```
+------------------------------+
|  OPCODE ARENA     RF-8 ONLINE|
+------------------------------+
|                              |
|       . . . . . . . .        |
|       . . H > * * * . T < .  |
|       . . . . . . . .        |
|                              |
+------------------------------+
| >  face:  MOVE               |
|     SHOOT                    |
|     JMP    top               |
|  A00 X02 Y00 SP0BF PC0008 Z  |
+------------------------------+
| T:14  HUNTER HP90 SH4 HIT2   |
+------------------------------+
```

Opcode Arena is a small, self-contained game. There is no sprite pipeline, no asset
factory, no network — just a **pure-Kotlin CPU** (the "RF-8"), a deterministic
turn-based world, and a native Android front-end that draws the arena as a grid of
glyphs and gives you a green-screen terminal to write and run firmware.

---

## Opcode FIRELINE

FIRELINE uses the same RF-8 assembly language to program a firefighting rover.
Its six missions challenge you to suppress fires, navigate thin walls, and rescue
civilians. [Get FIRELINE for Android on Google Play](https://play.google.com/store/apps/details?id=robofight.fireline).

**FIRELINE Web** runs the same deterministic Kotlin engine as the Android app,
compiled to WebAssembly. Choose a mission, edit and assemble firmware, and
inspect the rover's state on a 20×20 grid. Missions open paused. **RUN** starts
playback at the selected speed, **STEP** advances exactly one tick and pauses,
and **RESET** stops playback and restores tick 0. Save firmware in the browser,
import or export `.ASM` files, and share a mission and firmware with a link.
[Play FIRELINE in your browser](https://opcode-fireline.appsystems.at/play/).

---

## Opcode Arena features

- **RF-8 CPU** — a small 8-bit-class machine: 3 registers (`A`, `X`, `Y`), a
  stack, ~40 mnemonics, and robot state exposed as **memory-mapped I/O ports**
  (`HP`, `DIR`, `DIST`, `ANGLE`, `FIRE`, `HEAT`, …) — like a real embedded target.
- **Assembler with real errors** — `line 5: unknown opcode 'SHOOTX'`,
  `line 9: undefined label 'idle'`, `immediate 300 out of range 0..255`.
- **Deterministic arena** — 20×20 grid, moving projectiles, heat management,
  shields, and knockout or timed match rules.
- **5 preset bots** with distinct personalities — `HUNTER`, `TURTLE`, `SNAKE`,
  `CHAOS`, `WALKER` — plus **`MYBOT`**, your code.
- **Three screens** in the Android app:
  - **SHELL** — a file terminal (`DIR` / `EDIT` / `NEW` / `DEL`) + a full-height
    line-based editor, all kept above the Android soft keyboard.
  - **RUN** — bot selection, `RUN` / `STEP` / `RESET`, live telemetry, and an
    **execution monitor**: both bots' source code side by side, a `>` marker on the
    next or currently running opcode, and a live register line (`A X Y`, `SP`, `PC`, flags).
  - **CODES** — build, import, play, and share challenge codes.
- **Opcode Arena: The Circuit** adds Arena Pack 1 and can import libraries
  exported from the free app.

The game brain (ISA, assembler, VM, world, simulator, presets) is **pure Kotlin
with zero Android or framework dependencies**, so it is unit-testable and can run
headless on the JVM — the Android app is just a front-end on top.

---

## Quick start

**Play it.** Install the debug/release APK on an Android device (API 24+):
it starts in the shell with `MYBOT` already loaded. Tap the file to open the
editor, edit if you like (or don't), then tap **RUN** — set one slot to `MYBOT`
so your code is actually in the fight — and press **RUN** again. Watch
the `>` marker walk through your code in the monitor as the CPU registers
update. `STEP` advances one tick. `RESET` clears the board.

**Run the Arena engine tests headlessly.** The suite covers the engine, arena
rules, firmware fixtures, and challenge codes.

```bash
./gradlew :engine:test
```

> Full user manual: **[MANUAL.md](MANUAL.md)**. The complete RF-8 language cheat
> sheet, combat rules, and troubleshooting all live there.

---

## Repository layout

```
robofight/
  app/                  native Android front-end (Kotlin)
    src/main/kotlin/robofight/android/
      MainActivity.kt     single-activity shell, SHELL/RUN modes
      RunController.kt    fight state machine over the engine
      ArenaView.kt        the 20×20 glyph arena renderer
      BotFiles.kt         firmware file store (SQLite)
      Firmware.kt         assembler wrapper + error surfacing
      BotSlot.kt          A/B bot selection (presets + files)
    src/main/assets/      MYBOT.asm starter + Press Start 2P font
  engine/               Opcode Arena world and combat simulation
    src/main/kotlin/robofight/
      world/      World.kt    grid, bots, projectiles
                Simulator.kt  per-tick step
                TextGrid.kt   shared ASCII renderer
                Presets.kt    the 5 bots
    src/test/kotlin/    Tests.kt (self-test) + Demo.kt (headless fight)
  rf8-core/             shared RF-8 ISA, assembler, disassembler, and VM
  fireline-engine/      shared FIRELINE simulation and mission session
  fireline-app/         FIRELINE Android app
  fireline-web/         FIRELINE WebAssembly console
  firmware/             the 5 presets + MYBOT, as .asm sources
  build-android.sh      offline Gradle build for the signed Free APK
  DESIGN.md             locked design spec (the source of truth)
  MANUAL.md             user manual (v1)
  docs/archive/         past build plans, handoffs, and mockups
```

Arena dependencies run from `:app` through `:engine` to `:rf8-core`.
The FIRELINE Android app and web console share `:fireline-engine` and `:rf8-core`.

---

## Build

**Standard (Android Studio / Gradle).** This is the path we want you to use.
`settings.gradle.kts` points at `google()` + `mavenCentral()`. Open the repo in
Android Studio, or:

```bash
./gradlew :engine:test :app:testFreeDebugUnitTest :app:testProDebugUnitTest
./gradlew :app:assembleFreeDebug :app:assembleProDebug
./gradlew :fireline-app:assembleDebug :fireline-app:assembleRelease
./gradlew :fireline-web:wasmJsNodeTest :fireline-web:wasmJsNodeDevelopmentLibraryDistribution
./gradlew :app:bundleFreeRelease :app:bundleProRelease  # signed store AABs when the local keystore is present
```

Toolchain: **AGP 9.4.1** (with built-in Kotlin), **Kotlin 2.2.10**,
`compileSdk 37`, `minSdk 24`, `targetSdk 36`. The engine is a plain
`kotlin("jvm")` library; the app is a `com.android.application` module.

For a local FIRELINE Web preview, run the development distribution task above,
then serve the console with the repository's MIME-aware HTTP server.

```bash
python docs/web/w3/serve_mjs.py 8765 fireline-web
```

Open [the local console](http://127.0.0.1:8765/console.html). The optimized build
and IIS package are documented in [FIRELINE Web deployment](docs/DEPLOY-IIS-WASM.md).

**Offline.** Once the Gradle wrapper, dependencies, JDK and Android SDK are
available locally, `bash build-android.sh` builds the signed Free release as
`opcode-arena.apk`. It uses the local keystore and password file by default.
`bash run-headless-tests.sh` runs the Arena, FIRELINE and RF-8 JVM suites
from the same Gradle cache. FIRELINE's WebAssembly tasks use Node.js and npm
from `PATH`.

---

## The RF-8 language (60-second tour)

Every line is `[label:]  MNEMONIC  [operand]`; `;` starts a comment. The classic
`HUNTER` bot is the whole idea in a few lines:

```asm
; face the nearest enemy, step in, fire
top:   IN     DIST        ; distance to nearest enemy -> A
       JZ     idle        ; none? go idle
       IN     ANGLE       ; how many cw turns to face it
loop:  JZ     face        ; already facing?
       TURN   R           ; one step clockwise
       DEC    A
       JMP    loop
face:  MOVE              ; step toward the enemy
       SHOOT             ; fire (if heat allows)
       JMP    top
idle:  WAIT
       JMP    top
```

Read it as: *every tick — if there's an enemy, rotate to face it, walk one cell,
shoot.* Sense (`IN`) → decide (`JZ`/`CMP`) → act (`MOVE`/`SHOOT`).

Key facts:

| | |
|---|---|
| **Registers** | `A` (accumulator), `X` (index/scratch), `Y` (scratch) |
| **Sensors** (`IN`/`OUT`) | `HP` `DIR` `RX` `RY` `DIST` `ANGLE` `ENEMY_HP` `HEAT` `SHIELD` `RAND` `FIRE` `AHEAD` |
| **Memory (current)** | 1 KiB address space: data RAM `$010–$7F` + **system zero-page** `$000–$00F`, stack/I/O, and program `$100–$3FF`. The world writes a 24-bit tick counter to `$000–$002` (little-endian) every tick — read it with `MOV A,[0]`…`MOV A,[2]`, no 256-wrap. A shared RF-8/64 profile (up to 32 KiB RAM + 32 KiB ROM) is planned; its first 1 KiB stays unchanged. |
| **Robot** | `MOVE` `TURN L`/`TURN R`/`TURN #n` `SHOOT` `SHIELD` `WAIT` `NOP` |
| **Branch** | `JMP` `JZ` `JNZ` `JC` `JNC` `JN` `JNN` `JG` `JGE` `JL` `JLE` `JE` `JNE` |
| **Subroutines** | `CALL` `RET`, with a stack (`PUSH`/`POP`) |
| **Combat** | 100 HP, 10 dmg/hit, heat 0–100 (+20 per SHOOT/SHIELD, −2 per idle tick; 5 ops = max, locked until 80); heat > 80 burns 2 HP/sec; `SHIELD` 2-tick activation guards the 5 following world-resolves; win by KO or HP @ tick 200 |

`ANGLE` is the star sensor: it reads back a *delta* (0–3) — `0` = already facing the
enemy, `N` = turn right `N` steps to face it, `255` = no enemy. `IN ANGLE` → `JZ` if
already facing, else count down `TURN R` steps. That's how `HUNTER` aims. The full
cheat sheet, error formats, and worked examples are in **[MANUAL.md §7–§9](MANUAL.md)**.

---

## How this was built (the honest version)

**Opcode Arena was fully vibe-coded / agentic-coded.** It was built conversationally
with an AI coding agent: a person set the direction and the design spec, and the
agent drove the implementation — writing the ISA, the VM, the world model, the
Android UI, the tests, and even the offline build pipeline — and iterated against
real test runs and build output until things actually worked.

We're being straight about it for a couple of reasons:

- **It's a feature, not a caveat.** The whole point of the game is that
  *programming* is the fun loop — and this repo is a live example of code
  produced the same way, in the open, with the design docs and the messy build
  history all committed so you can see how it got here.
- **It's meant to be forked and shaped.** If you'd steer it somewhere — a new
  preset, a step-debugger, hot-seat PvP, a different CPU, a port — that's exactly
  the kind of thing this setup is good at. The cleanest path into the codebase is
  `engine/`, which has no framework dependencies and a test harness you can run in
  seconds.

The design spec ([DESIGN.md](DESIGN.md)) was written *first*, as the locked source
of truth, and the agent worked to it. Where the implementation and the design
diverge (the shipped RF-8 is a trimmed, simpler ISA than the original 7-register
draft), the code and [MANUAL.md](MANUAL.md) are what you should trust.

---

## Contributing

The bar is low on purpose. This is a small, readable codebase and there's a lot of
room.

- **Good first issues:** a new preset bot (`engine/world/Presets.kt` + a `firmware/*.asm`),
  a new sensor or instruction, or a bug in the assembler's error messages.
- **Larger, planned:** RF-8/64 (up to 32 KiB RAM followed by 32 KiB ROM, with
  the current first 1 KiB preserved), step-debugger (single-step, watch
  registers/memory, breakpoints), campaign-vs-AI difficulty ladder, PvP
  hot-seat, tournaments, chiptune audio + CRT overlay.
- **Rules of the road:**
  - Keep `engine/` dependency-free (no Android, no LibGDX). That's the whole reason
    the game brain is testable headlessly.
  - The combat model must stay **deterministic** (one instruction per alive bot, fixed
    order). No hidden randomness in the core step.
  - Add regressions to the affected module's test suite. The RF-8 core and FIRELINE
    engine run their shared tests on the JVM and WebAssembly.
  - The 16-color palette and glyph set live in [DESIGN.md §3](DESIGN.md) — keep the
    aesthetic if you're touching rendering.

PRs, forks, and "I built a bot and it's weird but cool" are all welcome.

---

## Docs

| File | What it is |
|------|-----------|
| **[DESIGN.md](DESIGN.md)** | The locked design spec — fantasy, CPU, combat model, palette, milestones. Source of truth. |
| **[CHALLENGE-CODES.md](CHALLENGE-CODES.md)** | Challenge-code spec (v1, locked) — shareable fight codes: wire format, the five free arenas, rule knobs, free/Pro gating. |
| **[GAMEPLAY-IDEAS.md](GAMEPLAY-IDEAS.md)** | Ideas backlog — candidate sensors, terrain, weapons, modes, ranked by impact/effort, plus anti-goals. Not a spec. |
| **[PLAN-PRO.md](PLAN-PRO.md)** | Paid-tier roadmap — free tier frozen at 0.6-codes, separate PRO app, shared mechanics, Arena Pack 1, milestones P0–P4. |
| **[RF8-PLATFORM-SPEC.md](RF8-PLATFORM-SPEC.md)** | Shared RF-8 contract — frozen ISA v1, extensible port registry, compatibility rules, and approved shield timing. |
| **[PLAN-RF8-MULTIAPP.md](docs/archive/PLAN-RF8-MULTIAPP.md)** | Archived implementation plan for extracting the RF-8 core and adding FIRELINE. |
| **[FIRELINE-DESIGN.md](FIRELINE-DESIGN.md)** | RF-8: FIRELINE game specification — deterministic fire model, missions, ports, UI, tests, and MVP acceptance criteria. |
| **[FIRELINE-WEB.md](docs/FIRELINE-WEB.md)** | Browser console behavior, shared engine, firmware storage, and share links. |
| **[DEPLOY-IIS-WASM.md](docs/DEPLOY-IIS-WASM.md)** | Optimized WebAssembly build and IIS deployment package. |
| **[MANUAL.md](MANUAL.md)** | User manual — the two modes, the shell, the RF-8 language, combat rules, troubleshooting. |
| **[PLAN-M3-ANDROID.md](docs/archive/PLAN-M3-ANDROID.md)** | The plan that moved us from LibGDX to a pure native-Android app. |
| **[IDEA.md](docs/archive/IDEA.md)** | The one-line seed it all started from. |

---

## License & status

**Versions in this checkout.** Opcode Arena 0.8, The Circuit 1.1, and
Opcode FIRELINE 0.1 for Android. FIRELINE Web is available in the browser.
This remains a learning and experimentation project. No warranty.

**License:** [MIT](LICENSE) — short and permissive. Use it, fork it, ship it; just
keep the copyright notice in the source.
