# RF-8 Multi-App Migration Plan

> Status: **implementation-ready plan**
> Depends on: `RF8-PLATFORM-SPEC.md`, `FIRELINE-DESIGN.md`
> Starting point: one Android `:app` module with `free`/`pro` flavors and one
> pure-JVM `:engine` module that currently contains both RF-8 and Arena code.

This plan restructures the repository without maintaining a separate FIRELINE
branch. It is deliberately phased so each commit can build and test. A future
chat or agent should implement phases in order and stop at a failing gate rather
than carrying a broken intermediate state forward.

---

## 1. Target repository shape

The first stable multi-app layout is:

```text
robofight/
  rf8-core/                 pure JVM
    isa/
    assembler/
    disasm/
    vm/

  engine/                   pure JVM; Opcode Arena engine (name retained)
    challenge/
    world/

  fireline-engine/          pure JVM
    mission/
    world/
    ports/

  app/                      existing Opcode Arena Android application
    src/main/
    src/free/
    src/pro/

  fireline-app/             separate FIRELINE Android application
    src/main/

  RF8-PLATFORM-SPEC.md
  FIRELINE-DESIGN.md
  docs/archive/PLAN-RF8-MULTIAPP.md
```

Gradle dependencies:

```text
:rf8-core
    ^          ^
    |          |
:engine   :fireline-engine
    ^          ^
    |          |
  :app    :fireline-app
```

Retain the Gradle name `:engine` during this migration. Renaming it to
`:arena-engine` adds path churn without enabling FIRELINE. Comments and docs
should describe it as the Arena engine. A later rename is allowed only as a
separate mechanical change.

Do not create a shared Android UI module initially. The existing Activity is
Arena-specific and large; premature extraction would mix architectural work
with product design. FIRELINE should implement a small independent Activity
against the shared core and its own engine. Extract a `:rf8-android` library
later only after both apps contain proven, substantially identical code.

---

## 2. Product/build matrix

The controlled builds are:

| Gradle task | Product | Application ID |
|-------------|---------|----------------|
| `:app:assembleFreeDebug` | Opcode Arena | `robofight.android` |
| `:app:assembleProDebug` | Opcode Arena: The Circuit | `robofight.android.pro` |
| `:fireline-app:assembleDebug` | RF-8: FIRELINE | `robofight.fireline` |

FIRELINE v1 has no tier dimension. Do not generate a four-way
Arena/Fireline x free/pro flavor matrix. If FIRELINE later needs editions, that
decision belongs to its own app module and does not affect Arena's flavor
dimension.

Release signing MAY initially reuse the repository's conditional keystore
configuration, but FIRELINE must have an explicit release application ID,
version code/name, label, icon, manifest, privacy/store copy, and artifact name.

All products remain buildable from the same commit.

---

## 3. Change discipline

### 3.1 Branch policy

- Work on normal short-lived branches such as `codex/shield-duration`,
  `codex/rf8-core`, and `codex/fireline-mvp`.
- Merge each green phase to the shared main line.
- Never create a permanent branch containing the FIRELINE product.

### 3.2 Commit boundaries

Prefer these reviewable boundaries:

1. Shield behavior + Arena engine-version bump + docs/tests.
2. Port registry and numeric-port support + tests.
3. Create `:rf8-core` and move code without semantic changes.
4. Add headless `:fireline-engine` skeleton and tests.
5. Implement deterministic FIRELINE MVP world.
6. Add `:fireline-app` shell/editor/run UI.
7. Add packaging, store assets, and release tasks.

Do not combine module moves with behavior changes except for import/package
adjustments required to compile.

### 3.3 Dirty-worktree rule

Before implementation, inspect `git status`. Existing unrelated files belong
to the user. Do not reset, overwrite, stage, or reformat them. Restrict each
phase to the files listed in its scope plus necessary build imports.

---

## 4. Phase 0 — establish a green baseline

> ✅ Implemented 2026-11-05 on `codex/shield-duration`. Baseline matrix all
> green (Java 25.0.3 / Gradle 9.6.0 / AGP 9.4.1 / Kotlin 2.2.10). Fixtures:
> `FirmwareFixturesTest` (preset + MYBOT byte pins) and `LegacyEng1FixtureTest`
> (frozen `eng=1` code). Pre-existing firmware-vs-Presets source divergence
> documented there.

### Work

1. Record the current Java/Gradle/Android toolchain versions.
2. Run and record:

   ```text
   ./gradlew :engine:test
   ./gradlew :app:testFreeDebugUnitTest
   ./gradlew :app:testProDebugUnitTest
   ./gradlew :app:assembleFreeDebug
   ./gradlew :app:assembleProDebug
   ```

3. Save representative assembled-byte fixtures for all shipped preset firmware
   and `MYBOT` in a core test. These are migration parity fixtures, not new
   gameplay golden results.
4. Save a small `eng=1` Challenge Code fixture for the old-engine warning test.

### Gate

- Every available baseline task is green, or an existing failure is documented
  before touching production code.
- Preset firmware fixture hashes/bytes are committed.

---

## 5. Phase 1 — implement the approved shield

> ✅ Implemented 2026-11-05 on `codex/shield-duration`: two-tick `SHIELD`,
> `shieldTicksRemaining` window decremented after world resolution,
> `ENGINE_VERSION` 1→2, `ShieldTimingTest` suite, docs updated. Approved
> expectation changes: `Tests.kt` cost table + SHIELD heat block,
> `CodecTests` eng probes, `TierParityTest` version assert,
> `LegacyEng1FixtureTest` warning flip. No opcode numbers or firmware byte
> fixtures changed.

This phase changes Arena behavior before extraction so failures are easy to
localize in the familiar module.

### Required code changes

1. In `ISA.kt`, change `SHIELD` cost from three ticks to two.
2. Replace the transient `Bot.shielded` storage with a duration counter, e.g.
   `shieldTicksRemaining`. A derived `shielded` property may remain for
   renderer/caller compatibility.
3. Do not clear shield state at the start of each world tick.
4. On successful activation completion:
   - add `HEAT_SHIELD` once;
   - mark `heatedThisTick`;
   - set duration to five.
5. Resolve all projectiles against the active shield.
6. Decrement the duration after projectile/world resolution.
7. `IN SHIELD` returns one while the duration is positive.
8. Re-activation refreshes to five and does not stack.
9. Keep the existing heat-lock behavior: a locked activation is a one-tick
   no-op and can cool.
10. Change `ChallengeFormat.ENGINE_VERSION` from `1` to `2` in the same commit.
11. Update stale `eng=1` comments in `ChallengeRun`, `RunController`, and
    `MainActivity` to avoid claiming the current engine is version 1.
12. Update `MANUAL.md`, `DESIGN.md`, `README.md`, and relevant challenge rules.

### Required tests

- Exact seven-tick timeline from `RF8-PLATFORM-SPEC.md` section 6.1.
- A projectile on activation tick 1 damages the bot.
- A projectile on activation tick 2 is blocked.
- Projectiles on the four following ticks are blocked.
- A projectile on tick 7 damages the bot.
- Multiple projectiles in one active tick are all blocked.
- Code execution resumes on tick 3.
- `IN SHIELD` is 1 only for the active window.
- Refresh behavior and non-stacking duration.
- Heat is added once, equals +20, and cooling timing is correct.
- Lockout above 80 remains a one-tick no-op.
- Old `eng=1` code imports with `OLD ENGINE — REPLAY USES CURRENT RULES`.
- New codes emit `eng=2`.

### Gate

- All baseline tests pass with only the approved deterministic expectation
  changes.
- No opcode number or firmware byte fixture changes.

---

## 6. Phase 2 — make ports the extension mechanism

> ✅ Implemented 2026-11-06 on `codex/port-catalog`: shared `PortCatalog`
> (`isa/Ports.kt`: 30 official symbols — base 0..11 frozen, discovery
> `PROFILE`/`PROFILE_REV`/`CAPS`, FIRELINE 16..30; reserved 15/31 numeric-only),
> assembler accepts numeric ports 0..255 (unknown symbols still errors),
> disassembly prefers catalog names and falls back to the re-assemblable
> numeric form, Arena `portIn` states PROFILE/PROFILE_REV/CAPS = 0 explicitly,
> unknown ports read-zero/write-ignore with no RNG/heat side effects.
> `PortConformanceTest` covers the §9 conformance list incl. a pinned ISA v1
> opcode snapshot and MANUAL.md §8.3 ↔ catalog parity. Gate: full matrix green;
> firmware byte fixtures and base-port tests unchanged.
> Side finding: the VM dispatch routed only 0x00..0x0F to `mov()`, so defined
> opcode `NOP` (0x10) falsely faulted ("undefined opcode"); fixed in the same
> commit and now locked by a per-opcode VM-dispatch conformance check. No
> shipped firmware used NOP, so no byte fixtures or replay goldens changed.

### Required code changes

1. Add a shared, data-driven port catalog matching
   `RF8-PLATFORM-SPEC.md` sections 4-5.
2. Preserve the current base numbers `0..11` exactly.
3. Add official symbols `PROFILE`, `PROFILE_REV`, `CAPS`, and the FIRELINE
   symbols `16..30` to the catalog.
4. Modify assembler numeric-port parsing to accept `0..255`, independent of
   whether the runtime implements the port.
5. Keep unknown symbolic names as assembler errors.
6. Make disassembly prefer catalog names and fall back safely to numeric names.
7. Ensure every `Env` implementation provides read-zero/write-ignore behavior
   for unimplemented numeric ports.
8. Arena SHOULD explicitly return `PROFILE=0`; its legacy behavior is also zero.
9. Do not implement FIRELINE world behavior in this phase.
10. Generate or validate the RF-8 cheat-sheet port table from the catalog where
    practical. If generation is deferred, add a parity test between the table
    and the hand-maintained cheat sheet.

### Required tests

Use the conformance list in `RF8-PLATFORM-SPEC.md` section 9. In addition:

- Assemble, disassemble, and reassemble every named port.
- Prove `IN 200` executes without fault in the Arena environment and yields 0.
- Prove `OUT 200,A` changes no world or VM state except `PC`/normal execution.
- Prove a pinned firmware block containing `IN 200` passes opcode decode scan.
- Prove a pinned block containing an undefined opcode still fails.

### Gate

- Existing firmware byte fixtures remain identical.
- Existing base-port tests remain identical.
- Both Android flavors still build.

---

## 7. Phase 3 — extract `:rf8-core`

### 7.1 Module creation

Add to `settings.gradle.kts`:

```kotlin
include(":rf8-core")
```

Create a pure Kotlin/JVM Gradle module using the same JVM target and Kotlin
toolchain as the current engine. It MUST have no Android, UI, filesystem,
network, or game-content dependency.

### 7.2 Move ownership

Move these packages from `:engine` to `:rf8-core`:

```text
robofight.isa
robofight.assembler
robofight.disasm
robofight.vm
```

Also move their focused unit tests and all new platform/port conformance tests.
Keep package names initially; changing packages and modules simultaneously
would obscure semantic parity. Package renaming, if desired, is later work.

Keep these in `:engine`:

```text
robofight.world
robofight.challenge
```

Add:

```kotlin
implementation(project(":rf8-core"))
```

to `engine/build.gradle.kts`. The existing Android `:app` continues to depend
only on `:engine`; it receives `:rf8-core` transitively.

### 7.3 VM/environment boundary

`Vm` currently dispatches physical instructions through `Env` methods such as
`move`, `shoot`, `shield`, `turn`, and `heatLocked`. Keep this ABI in the core
for the first extraction. Both Arena and FIRELINE implement the same body
operations, so redesigning it is unnecessary migration risk.

If later profiles need generalized actions, change the boundary in a dedicated
platform revision with conformance tests. Do not replace the methods with
reflection, callbacks keyed by strings, or Android dependencies.

### 7.4 Gate

- `:rf8-core:test` is green.
- `:engine:test` is green.
- Both Arena app flavor tests and assemblies are green.
- Preset firmware bytes are identical.
- Arena headless outcomes are identical to the end of phase 2.
- `rf8-core` contains no import from `robofight.world`, `robofight.challenge`,
  or Android packages.

> ✅ DONE 2026-11-06 on `codex/rf8-core`: `:rf8-core` extracted as a pure
> Kotlin/JVM module (Kotlin 2.2.10, jvmTarget/Java 11, junit-jupiter-only test
> deps). Moved byte-identical via `git mv` (100 % rename similarity): `ISA.kt`,
> `Ports.kt`, `Assembler.kt`, `Disasm.kt`, `Vm.kt` — packages unchanged.
> `PortConformanceTest` split: machine-layer half →
> `rf8-core/src/test/.../Rf8CoreConformanceTest.kt` (15 plain JUnit 5 tests,
> local `NullEnv`; no engine-test-class dependency, no `exitProcess` facade);
> Arena half (World IN/OUT/RNG/heat purity, PROFILE reads, decode-scan
> payloads, MANUAL §8.3 parity, undefined-opcode VM fault) stays in
> `engine/.../PortConformanceTest.kt` (12 checks); `EngineTests.kt` facade
> unchanged. Deviation from §7.2's literal snippet: `:engine` declares
> `api(project(":rf8-core"))`, not `implementation` — `Bot : Env` and
> World/Bot surface core types, and `implementation` broke `:app` compiles
> (`ArenaView.kt` 'Cannot access Env', `MainActivity.kt` unresolved `robofight.vm`).
> `:app` still declares only `:engine`. Gates: `--rerun-tasks` matrix
> `:rf8-core:test :engine:test :app:testFreeDebugUnitTest :app:testProDebugUnitTest
> :app:assembleFreeDebug :app:assembleProDebug` all green (rf8-core 15/15);
> firmware byte fixtures green (preset + MYBOT pins untouched); headless
> 250-fight matrix identical before/after — KO=181, timed-out=69, output md5
> `e310bc90beaf58d4063cf5da41b5819f` both runs; purity grep
> `robofight.world|robofight.challenge|android` over `rf8-core/src/` finds
> nothing. No ISA numbers/kinds/costs changed.

---

## 8. Phase 4 — create `:fireline-engine`

### 8.1 Module

Add a pure Kotlin/JVM module:

```kotlin
include(":fireline-engine")
```

Dependencies:

```kotlin
implementation(project(":rf8-core"))
testImplementation(libs.junit.jupiter)
```

It MUST NOT depend on `:engine`. Sharing happens through `:rf8-core`, not by
making FIRELINE a special Arena mode.

### 8.2 Suggested packages/files

```text
fireline-engine/src/main/kotlin/robofight/fireline/
  FirelineRules.kt          constants and engine version
  FirelinePorts.kt          profile implementation/catalog parity
  Mission.kt                immutable mission descriptor/objectives
  Layout.kt                 terrain and authored layout decoding
  Rover.kt                  physical state + RF-8 Env
  FireCell.kt               dynamic fire state if not stored in arrays
  WaterPacket.kt            suppressant projectile
  FirelineWorld.kt          authoritative tick and resolution order
  FirelineRun.kt            descriptor -> world construction/run path
  FirelineResult.kt         deterministic outcome/statistics
  TextGrid.kt               headless ASCII renderer
```

Names may change, but ownership and separation should remain recognizable.

### 8.3 Implementation order

1. Static layout + rover + `MOVE`/`TURN`/base ports.
2. Water tank + `SHOOT` + water packets.
3. Fire intensity + extinguishing.
4. Approved shield behavior against fire exposure.
5. Civilians and contact rescue.
6. Exit and composable objectives.
7. Wind and deterministic fire spread with separate RNG streams.
8. Smoke and remaining FIRELINE ports.
9. Results, failure reasons, and headless runner.
10. Authored MVP missions.

Follow `FIRELINE-DESIGN.md` exactly for tick ordering, target selection,
sentinel values, damage, and mission completion.

### 8.4 Gate

- The engine runs to completion with no Android dependency.
- Repeating a mission with the same descriptor and firmware produces an
  identical result and final-state hash.
- `IN RAND` frequency does not alter environmental spread.
- Different seeds can alter spread but not authored static terrain.
- All port and world acceptance tests from `FIRELINE-DESIGN.md` pass.

> ✅ DONE 2026-11-07 on `codex/fireline-engine`: steps 1-10 landed as ten
> milestones; `:fireline-engine` stays pure JVM (depends only on `:rf8-core`).
> The five authored MVP missions (NOZZLE CHECK, CORRIDOR, FIRST RESPONSE,
> DOWNWIND, HOT ZONE) each carry reference firmware that wins deterministically
> plus a failing variant with an expected failure reason. 127 engine tests
> green; full 7-task gate green. Mission economics that the layouts must
> respect: a burning fuel cell grows +10 per 5-tick spread window, so any
> firmware needs a shot cadence under ~12.5 ticks to win a grind - the
> reference solutions park on refill stations with a 6-tick
> `IN FIRE_LEVEL / JZ / SHOOT / JMP` loop and exploit water packets passing
> through extinguished cells.

---

## 9. Phase 5 — create `:fireline-app`

### 9.1 Android module

Add a separate `com.android.application` module with:

- namespace/application ID `robofight.fireline`;
- `minSdk`, `targetSdk`, and `compileSdk` aligned with `:app`;
- dependency on `:fireline-engine`;
- its own `AndroidManifest.xml`, resources, icon, label, version code/name,
  preferences, and database filename;
- no product flavors for v1;
- the same no-network/privacy posture as Arena unless explicitly reconsidered.

The module MUST be installable alongside both Arena packages.

### 9.2 Minimum screens

Implement three FIRELINE-owned surfaces:

1. **FILES** — create, edit, rename, duplicate, delete, import, and export RF-8
   source files.
2. **MISSION** — choose mission and firmware, then `RUN`, `STEP`, or `RESET`.
3. **RESULT** — outcome, failure reason, ticks, civilians, HP, water, and fire
   remaining, with a route back to the editor.

The run screen includes the grid, current/next RF-8 instruction, registers,
port telemetry, and mission status. There are no real-time movement controls.

### 9.3 Reuse policy

- Reuse the RF-8 core and FIRELINE engine through Gradle dependencies.
- Do not make `fireline-app` depend on the Arena `:app` module.
- Do not copy the 3,000-line Arena `MainActivity` and rename strings.
- Small neutral utilities may be copied initially only when extraction would
  broaden the phase; mark them with a follow-up issue.
- Extract shared Android code only when both apps have concrete identical
  behavior and tests. Good later candidates are source-file persistence,
  export ZIP primitives, terminal colors/fonts, and editor line mapping.
- Arena-specific challenge UI, bot slots, arena pack gating, and migration UX
  are never candidates for FIRELINE reuse.

### 9.4 Firmware interoperability

FIRELINE must accept plain `.asm` shared through Android's normal document/share
flow. It stores its own local copy; it does not reach into Arena's private app
data. Arena source containing FIRELINE symbols assembles because the official
port catalog is shared, even though those ports read zero there.

### 9.5 Gate

- Install Arena free, The Circuit, and FIRELINE side-by-side.
- Create and run firmware entirely offline.
- `STEP` advances exactly one world tick, including multi-tick VM state.
- Background/foreground and rotation do not silently start a second simulation
  or corrupt the saved source.
- A headless result and app-driven result match for the same mission tuple.
- Accessibility labels and small-screen layout are usable at the existing
  minimum supported API.

### 9.6 Phase 5 execution notes

Milestone checklist for `codex/fireline-app` (one commit per milestone, one gate
per milestone):

- [x] 1. Module skeleton: `:fireline-app` wiring, manifest, F-palette color
      tokens, adaptive launcher icon, chrome-only `MainActivity`
      (`:fireline-app:assembleDebug` green; aapt2 badging reports package
      `robofight.fireline`, label `FIRELINE`, minSdk 24, launchable activity,
      zero permissions).
- [x] 2. Firmware source persistence: pure-Kotlin validation/naming/repository
      layer plus the FIRELINE-private SQLite store (`fireline.db`). 19 unit
      tests / 104 assertions green on plain JVM; the SQLite DDL and its
      `COLLATE NOCASE` uniqueness were additionally verified against a real
      SQLite engine (the Android SQLite class itself is compile-verified only -
      no Robolectric in the offline catalog).
- [x] 3. FILES surface and editor: file cards (bytes + instruction count from
      the shared assembler), EDIT / `[>]` / COPY / DEL, NEW FILE, the
      JetBrains Mono editor (13sp body, 1.5 line height, 4-digit gutter, four
      highlight classes, line-numbered assemble errors that jump), the
      insertable `; FIRELINE PORTS` block derived from `FirelinePorts`, and SAF
      import/export (`ACTION_OPEN_DOCUMENT` / `ACTION_CREATE_DOCUMENT`, still
      zero permissions). 26 unit tests green; `:app:assembleFreeDebug` and
      `:app:assembleProDebug` stayed UP-TO-DATE, so Arena is untouched. Editor
      behavior on a device is milestone 7 gate work.
- [x] 4. MISSION surface: mission picker (the five authored missions),
      firmware selection, grid and telemetry panel. Picker + firmware
      selection + run setup header live here; the grid and telemetry panel
      are delivered in step 5's run-control commit. 11 new unit tests
      (37 total) green; badges persisted per mission+engine version with
      the engine's §7.5 ranking as the update rule.
- [x] 5. Run control: `RUN`, `STEP` (exactly one world tick) and `RESET` over
      the headless `FirelineRun` path. `MissionSession` drives only
      `FirelineWorld.tickOnce()` (guard mirrors `runWithGuard`); a JVM test
      proves tick-by-tick sessions equal `runWithGuard` for all five authored
      missions incl. final-state hashes. Live 20x20 `FirelineGridView`
      (DESIGN 4 glyph language incl. amendments A-1/A-2/A-5), telemetry panel
      from engine ports + `Vm` flags, event panel with tap-open full-log
      overlay, heat bar with overload threshold, pinned 48dp RUN/STEP/RESET.
      5 new tests (42 total) green.
- [x] 6. RESULT surface: `ResultSurface` renders the DESIGN 5.3 wireframe from
      the stored plain-data `RunSummary` only (12.1; no world state is kept or
      resurrected): big MISSION COMPLETE / FAILURE banner with the exact
      `FailureReason` enum chip, mission id/name + tick line, objective `o`/`x`
      chips, full stat block (ticks, water used/left, shots, HP/HEAT/SHIELD,
      civilians, burning cells + total intensity, protected intact/lost,
      firmware bytes/instructions, fingerprint short form `$hex8` = top 32 bits
      of the engine 64-bit final-state hash), FIRMWARE_FAULT halt + last
      instruction addendum, WHY block with the persisted event tail tapping open
      the same scrollable log overlay, and RETRY / EDIT FIRMWARE / MISSION LIST
      routes (EDIT FIRMWARE jumps straight into the FILES editor for that file).
      8 new tests (50 total) green, incl. all five reason enums and the
      fingerprint short form against a real engine hash.
- [x] 7. Gate close-out: side-by-side install with both Arena packages,
      offline run, background/rotation resilience, headless vs app result
      equality for one mission tuple. On-device gate (emulator-5554, Medium
      Phone): `robofight.android`, `robofight.android.pro` and
      `robofight.fireline` installed side by side; FILES editor -> SAF
      export/import roundtrip for `CORRIDOR-REF.ASM` byte-identical (md5
      verified store -> export -> store); two SAF defects fixed in
      `fireline-app` (export landed as `NAME.ASM.txt` under the
      `text/plain` + extensionless-title pairing - now a `exportFileName`
      title with the generic octet-stream type; the `text/plain` open filter
      rendered exported `.ASM` items disabled in DocumentsUI - now `*/*`
      with the store validator as the gate); STEP x 30 matched the headless
      tick-30 snapshot and the mission 02 run finished at tick 102 with
      fingerprint `$47e28d84` on both the RESULT surface and the headless (engine v1 measurement, superseded 2026-11-21 by engine v2: mission 02 finishes at tick 102 with `d3ea47119fe3b101`, `docs/web/fixtures/parity_matrix.tsv`) runner;
      HOME/relaunch and rotation recreate a single clean session
      (no parallel sim, db contents unchanged); RUN/STEP/RESET measured at
      48dp with content descriptions incl. the grid's live state line, and
      the run surface stays readable at 720x1280. 51 unit tests green.
- [x] 8. Post-gate device polish (milestone 8): the shell root pads itself by the system bar insets (`setOnApplyWindowInsetsListener`; edge-to-edge is enforced from targetSdk 35, so the chrome no longer draws under the status bar and the pinned RUN/STEP/RESET bar clears the nav bar; re-dispatched onResume and after rotation), the FILES | MISSION | RESULT tabs are equal thirds of the full row (weight 1 + 4dp gutters), and chrome line spacing is raised (`FirelineTheme.chromeLineSpacingPx` 5dp extra leading, `chromeBlockGapPx` 7dp block gaps, 4dp stat/event row margins across FILES/MISSION/RESULT/run surfaces; editor gutter metrics and grid density math untouched). On-device evidence (emulator-5554): wordmark top y=89 vs the 63px status bar, tabs 31..363 / 373..706 / 716..1049, RUN/STEP/RESET bottom 2311 vs nav bar 2337, same at 720x1280 and after rotation; `testDebugUnitTest` + `assembleDebug` BUILD SUCCESSFUL, 51 tests, 0 failures.
- [x] 9. Post-gate device polish 2 (milestone 9): the MISSION instrument row is now ONE framed panel (single `panelDrawable` border) holding the RF-8 column, a 1dp vertical separator in the `fireline_border` token, and the TELEMETRY column as equal weighted children (`MissionRunSurface.instrumentRow`); both columns are MATCH_PARENT height so the panel stretches to the taller column and the RF-8 / TELEMETRY headings share one top baseline, and the per-column frames that caused the misaligned double-border look are gone. On-device evidence (emulator-5554, mission 02 CORRIDOR with CORRIDOR-REF.ASM, STEP x 10, TICK 10): panel container bounds [31,1631][1049,1952], RF-8 column [31,1631][539,1952], separator [539,1631][541,1952], TELEMETRY column [541,1631][1049,1952], headings both at y=1652; milestone 8 chrome unaffected (tabs 31..363 / 373..706 / 716..1049 at y 187..238, RUN/STEP/RESET bottom 2311 vs nav bar 2337); `testDebugUnitTest` + `assembleDebug` BUILD SUCCESSFUL, 51 tests, 0 failures.

Locked build facts (do not re-derive): AGP 9.4.1 built-in Kotlin only (no
`org.jetbrains.kotlin.android`), `jvmTarget` pinned to 11, `namespace` and
`applicationId` `robofight.fireline`, compileSdk 37 / targetSdk 36 / minSdk 24,
no flavors, no permissions, `implementation(project(":rf8-core"))` is explicit
because `:fireline-engine` declares it as `implementation`. All UI color comes
from `res/values/colors.xml` (DESIGN-FIRELINE 2.2b direction F); Kotlin reads
those resources through `FirelineTheme` instead of copying hex literals.

---

## 10. Phase 6 — packaging and release readiness

Before any FIRELINE store release:

1. Add dedicated store icon, feature graphic, screenshots, alt text, listing,
   privacy-policy coverage, and release notes.
2. Add release bundle tasks and verify signing/application ID.
3. Add FIRELINE to CI/build documentation without removing Arena tasks.
4. Run release-mode minification and verify no registry/serializer classes are
   stripped.
5. Verify the app requests no Internet permission, analytics, advertising ID,
   account, or unnecessary storage permission.
6. Add deterministic golden missions and a manual smoke-test checklist.
7. Decide whether mission sharing is in the release. If yes, create and lock a
   separate `FIRELINE-CODES.md`; do not improvise on Arena's `RF1` format.

---

## 11. Test/build matrix after migration

The normal pre-merge matrix is:

```text
./gradlew :rf8-core:test
./gradlew :engine:test
./gradlew :fireline-engine:test
./gradlew :app:testFreeDebugUnitTest
./gradlew :app:testProDebugUnitTest
./gradlew :fireline-app:testDebugUnitTest
./gradlew :app:assembleFreeDebug
./gradlew :app:assembleProDebug
./gradlew :fireline-app:assembleDebug
```

Release preparation additionally runs the three relevant bundle/release builds
and installation/signature checks.

---

## 12. Cross-phase acceptance checklist

The migration is complete only when all are true:

- [ ] One checkout builds all three installable products.
- [ ] No permanent FIRELINE branch exists.
- [ ] RF-8 opcode numbers and old firmware bytes are unchanged.
- [ ] Unknown ports read zero/write-ignore without faults.
- [ ] Official port names assemble in every product.
- [ ] Arena shield uses two-tick activation and five-tick duration.
- [ ] New Arena codes emit `eng=2`; old codes follow the documented skew path.
- [ ] RF-8 core has no world or Android dependency.
- [ ] Arena and FIRELINE engines are independently headless and deterministic.
- [ ] FIRELINE does not depend on Arena engine or app modules.
- [ ] Arena free/Pro behavior outside approved shield/port additions is intact.
- [ ] Firmware can be moved between apps as source without shared private data.
- [ ] FIRELINE missions cannot be mistaken for Arena `RF1` challenges.
- [ ] Documentation names one owner/spec for each shared rule.

---

## 13. Decisions deliberately deferred

Five-cell water range implemented (2026-11-08): FIRELINE engine 3 counts the
adjacent cell as distance 1, checks fire at distance 5 before expiring, and never
reaches distance 6. Other discharge costs, timing, and collision rules are
unchanged. See FIRELINE-DESIGN.md section 3.6.

Thin-wall follow-up implemented (2026-11-08): FIRELINE engine 2 supports Arena's
vertical/horizontal edge geometry alongside full-cell blocks. Layout authoring,
reachability validation, MOVE/AHEAD, water emission/flight, spread, canonical
hashing, headless/Android rendering, and all five authored missions are updated.
See FIRELINE-DESIGN.md sections 3.2 and 9 for geometry and compatibility rules.

FIRELINE usability backlog (2026-11-08; see FIRELINE-DESIGN.md section 15):

- [ ] Add optional commented starter firmware and a brief programming-loop
  introduction for new players. Startup behavior remains unchanged for now.
- [ ] Add evidence-based failure explanations that retain relevant earlier
  events, such as repeated blocked shots, alongside the final reason and log.
  Failure summaries remain unchanged for now.

These are not blockers for starting phases 0-5:

- FIRELINE paid/free editions.
- A shared Android UI library.
- FIRELINE mission-code wire format.
- Cloud sync, online leaderboards, or accounts.
- RF-8/64.
- New opcodes.
- Procedural mission generation beyond deterministic spread inside authored
  layouts.
- Renaming `:engine` to `:arena-engine`.
