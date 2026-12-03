# Testing Stature

Stature has four layers of tests, the same shape as Tenet's: game-free JUnit tests, per-loader
wiring tests, headless in-game gametests on both loaders, and a Fabric client tour that walks a
real client through the scenario table below, photographs it and checks what can be measured. The
manual rows are what is left once the tour has run: judging the pictures, the feel of an ease, and
two real clients in the same world. The last-verified column stays blank until a person has run
the row.

## Prerequisites

- JDK 25. The wrapper's daemon JVM criteria (`gradle/gradle-daemon-jvm.properties`) selects it, so
  no machine path is committed.
- Windows: `.\gradlew.bat`. Unix: `./gradlew` (`git update-index --chmod=+x gradlew` if the
  executable bit was lost).
- The Fabric gametest run accepts the Minecraft EULA for its own run directory. The NeoForge
  gametest run needs `neoforge/run/eula.txt` with `eula=true` once on a fresh checkout. Both run
  directories are generated and ignored.

## Unit tests

```
.\gradlew.bat :api:test :common:test
```

The game-free suite is 258 tests: 45 in `:api` and 213 in `:common`, including the docs coverage
test. `.\gradlew.bat build` runs the same tests plus the wiring tests below, and on Fabric it also
runs the server gametests because Loom wires `check` to `runGameTest`.

The tests are game-free: math, serialization, mixin contracts, and the markdown coverage check.
Anything that needs a level, a registry or a spawned entity belongs in a gametest.

## Wiring tests

`fabric/src/test` (5 tests) and `neoforge/src/test` (4 tests) check each loader's packaging without
starting the game: the entrypoints implement the right initialisers, the network backend honours
Armature's seam, the built `fabric.mod.json` or `neoforge.mods.toml` matches the build's versions,
and every shared gametest body is registered on that loader. A body added to `StatureGameTests`
and forgotten in one loader's list fails here, before any game starts.

## In-game gametests

The bodies live in
`common/src/main/java/dev/ellipog/stature/common/gametest/StatureGameTests.java` and are shared by
both loaders, so the two runs cannot drift apart. They ship in the jar (a few KB) but are inert
unless a loader registers them.

### Fabric

```
.\gradlew.bat :fabric:runGameTest
```

Run directory: `fabric/build/run/gameTest`. The run is headless and exits non-zero when a required
test fails. `fabric/build.gradle` sets `eula = true`, and the build writes the accepted EULA into
the headless run directory because Loom writes only the client run directory itself.

Fabric finds the tests through the `fabric-gametest` entrypoint in
`fabric/src/gametest/resources/fabric.mod.json`; the entrypoint class needs a public no-argument
constructor, because the loader instantiates it before reflecting over the `@GameTest` methods.

### NeoForge

```
.\gradlew.bat :neoforge:runGameTestServer
```

Run directory: `neoforge/run`. The run is headless and exits non-zero when a required test fails.
The `gameTestServer` run sets `-Dstature.gametest=true`, and only then does
`NeoForgeStatureGameTests` attach its `DeferredRegister` and its `RegisterGameTestsEvent` listener.
Every other run, and the shipped jar, registers nothing.

On a fresh checkout, create `neoforge/run/eula.txt` once with `eula=true` (the run directory is
gitignored).

A green run reports 33 tests on either loader: the 32 Stature bodies below plus vanilla's
`minecraft:always_pass`.

### Current coverage

| Test | Pins |
|---|---|
| `scaleDefaultsLeavePhysicsVanilla` | M1: at 0.0625x and 16x with no channel set, gravity, attack, health, follow range, friction, air drag and camera distance stay vanilla, while motion, jump, step and reach follow the scale |
| `partsOnlySurviveSave` | M2-1: an entity shaped only by `/stature part` keeps its factors through a `ValueOutput`/`ValueInput` round trip |
| `eyeInsideBoxForEveryPose` | M2-4: a frame eye override stays inside the box in every pose and is exact at standing |
| `framedThresholdsResolvedPerEntity` | M2-3, server half: a frame-less entity resolves nothing, a resolved answer wins, and dropping it returns the entity to the file values |
| `uniformScaleSurvivesSave` | M2: the uniform scale and the axes survive a save and load |
| `trampleRespectsMobGriefing` | M5: a 16x zombie breaks no leaves with `mob_griefing` false and a capped handful with it true |
| `trampleCappedPerScan` | M5: one trample scan destroys at most the default cap of 8 |
| `growInTunnelEndsInAir` | M5: growing 1x to 16x in a 3-high tunnel ends outside it, with at most one compression hit |
| `dangerousModelResetOnPlainSet` | M5: `100 --dangerous` then a plain `1` gives a 1x model, not a leftover 100x channel |
| `resetClearsEverything` | M5: `/stature reset` clears scale, shape, frame, channels and parts |
| `foreignScaleModifierNoDrift` | M5: a foreign `minecraft:scale` modifier multiplies on top and is not folded into Stature's base |
| `apiGrowsZombieAndFiresScaleChanged` | M9: a zombie grown through `StatureApi` alone reports `SCALE_CHANGED` with the right from, to and cause, and the stored state agrees with `/stature get` |
| `projectileScaleInheritsShooter` | M10: an arrow from a 4x shooter inherits a 4x hitbox, 4x direct damage and a sqrt-curve launch speed |
| `projectileScaleSurvivesReload` | M10: that arrow saved and loaded into a fresh entity keeps its owner, its 4x factor and its box, and its speed is not multiplied a second time |
| `midEaseSaveLandsOnTarget` | A save a quarter of the way into a 40-tick ease to 4x and a deep shape loads at the target, not the in-between value |
| `projectileScaleDisabledIsVanilla` | M10: with the channel disabled, the same arrow keeps the vanilla hitbox, damage and speed |
| `pickupRangeScales` | M10: a 4x pickup channel reaches an item three blocks away |
| `pickupRangeDisabledIsVanilla` | M10: with the channel disabled, that item stays on the ground |
| `scaleSelectorOptionFiltersByScale` | M10: `@e[stature:scale=0.5..2]` and an open-ended range match the right entities; colon syntax parses on both loaders |
| `ridingOffsetFollowsScaleAndDisables` | M10: a mount's seat scale follows and clamps `riding_offset`, and is vanilla when disabled |
| `explosionScaleReachesFurther` | M10: a 16x source's explosion reaches a block outside the vanilla radius |
| `explosionScaleDisabledIsVanilla` | M10: with the channel disabled, that block survives |
| `dropsScaleMultipliesLootCounts` | M10: a fixed two-item loot table yields six items at the 3x clamp |
| `dropsScaleDisabledIsVanilla` | M10: the same table yields exactly two when disabled |
| `nearOneWithFrameTierStillRuns` | M10 performance: the near-1x skip still runs a mechanic when the entity's resolved macro edge is 0.9 |
| `frameCacheAndChannelsStayConsistent` | M10: the per-tick frame cache invalidates on a frame change, and frame channels are applied and removed with the frame |
| `builtInPresetsApply` | A built-in size preset applies 4x, a shape preset applies three multipliers without moving the scale, a size preset keeps the shape, and an unknown name changes nothing |
| `configPresetsAddAndOverride` | A config-defined size preset, a custom override of a built-in, and a preset carrying both scale and shape |
| `disabledPresetsAreUnavailable` | `presets_enabled` off refuses apply and list; `presets_builtin` off hides built-ins while a custom preset still runs |
| `selfShortcutsUseTheCommandEntity` | `set --self`, `preset --self`, target-less `get`, target-less `grow`, `shrink --self` and `reset` act on the source player; the old target forms still work; a console self form fails cleanly; a lowered self permission level opens the self forms but not the target forms |
| `growAndShrinkClampToTheNormalEnvelope` | Grow doubles, a factor multiplies, both ends clamp, and a grow clears a dangerous model |
| `oldCommandSyntaxStillWorks` | `set` (plain, eased and both `--dangerous` spellings), `size`, `channel`, `part`, `frame apply`, `frame clear`, `get` and `reset` still parse and run |

### Structures

The tests use `minecraft:empty` with padding and build their fixture in code: the M5 bodies clear
a volume first, because the gametest level is a real world with terrain and an uncleared spawn can
be displaced before the test measures anything. The leaf field is 13x13 and the tunnel is 5 blocks
long with a six-layer roof, both inside the padding the loader registrations give them. A shipped
`data/stature/structure/arena_32.nbt` is still the cleaner long-term answer; it is not needed while
these fixtures fit.

## Fabric client gametests and screenshots

```
.\gradlew.bat :fabric:runClientGameTest
```

This starts a real client, so it needs a logged-in session locally and a virtual display
(`xvfb-run`) on headless CI. It is not part of `build` and is not run by the headless server
checks. Each run starts fresh: the task deletes the previous saves, screenshots and
`config/stature.json` from `fabric/build/run/clientGameTest` first. Screenshots land under
`fabric/build/run/clientGameTest/screenshots/`. It takes about six minutes.

Two client gametests run:

- `StatureFabricClientGameTests` grows the joined player to 16x and takes `inventory_16x`, fires an
  arrow from the 16x player (the config clamps the inherited factor to 4) and spawns an ownerless
  arrow carrying a hand-set 3x factor, both checked on the client entity, then saves and reopens a
  shaped 16x player, which covers the connection-at-load regression.
- `StatureTour` walks the scenario rows below as a script. In singleplayer: R1 to R12, R14, R15
  and R17, then R16, M5-1 and M5-7 with a 16x husk standing in for the second client, and M5-2.
  Then R13 and M5-3 on an in-process dedicated server the client joins over the network, where
  spawn protection, a non-op player and real client prediction live. It photographs every row, and it checks what a picture
  cannot show: the eye inside the box on both sides, state that must survive death, a dimension
  change and a relog, client and server positions agreeing after a walk, a tiny sprint stopping
  like a 1x one, trample counts inside and outside protection, the camera shake from a 16x husk at
  10, 40, 50 and 200 blocks with the Screen Effect slider and every shake key, and the M5-2 tick
  times.

The tour logs one `TOUR:` line per step. A failed check is logged as `TOUR: CHECK FAIL`, the run
carries on so every picture is still taken, and the test fails at the end with the list. The
script is plain text at the top of `StatureTour.java`; to run a different one without rebuilding,
point the `STATURE_TOUR` environment variable at a script file. The command list is in the class
javadoc.

The tour cannot judge a picture, so the screenshots still need a person: compare each one with the
row's "Look for" column. Name a manual F2 screenshot `<loader>-<ID>.png` (for example
`neoforge-R1.png`) and keep it outside git or attach it to a release; the repository holds the
checklist, not the images.

## Manual scenario table

Every row is one screenshot or check, run on both loaders unless the row says otherwise. Fill the
last column only after a person has run the row, and name the date, the loader and the commit.

The tour photographs and checks every row on Fabric, so on Fabric a row needs a person only to
look at its pictures. What it cannot stand in for: NeoForge (the tour is Fabric's client gametest
API), the feel of R1 in motion, and a real second client for R16. Its husk shows the shake a
second player would feel, but not their screen.

Two limits of the gametest client shape its rows. It does not draw F3+B hitboxes, so R2's pictures
show the model and the tour's `dump` line gives the box to compare it with. It pins the render
distance to 5 chunks, so an entity much past 80 blocks is never sent to it, and R10 is shot from 30
blocks, turned until the 16x box is out of view while the 100x model is not.

| ID | Setup | Look for | Last verified (date, loader, commit) |
|---|---|---|---|
| R1 | `/stature set @s 4 40 elastic`, F5 | smooth growth, no 20 Hz stepping (record a 3 s clip) | |
| R2 | `/stature size @s 0.5 1.2 2.0`, F5 front and side | model matches the F3+B hitbox on every axis | |
| R3 | R2, then `E` | paperdoll at normal size, shaped | |
| R4 | `/stature set @s 16`, `E` | paperdoll at normal size | |
| R5 | `/stature part @s arm.right 1 2 1`, first person, holding a sword | longer arm, sword at the hand | |
| R6 | R5 with a frame `vanilla_first_person_arms: true` | vanilla arm in first person, the long arm still in F5 | |
| R7 | `/stature part @s head 2 2 2`, carved pumpkin on head, F5 | pumpkin follows the head | |
| R8 | elytra equipped plus `part @s torso 2 1 1` | both wings drawn at the uniform-scale size: a torso factor does not reach the elytra (documented in parts and regions) | |
| R9 | `/summon zombie ~ ~ ~ {CustomName:"Bob",CustomNameVisible:1b}`, then `/stature set @e[type=zombie,limit=1,sort=nearest] 8` | name tag at the top of the head, where vanilla's own 8x puts it; shadow scaled, and still there from 30 blocks | |
| R10 | `/stature set @e[type=zombie,limit=1,sort=nearest] 100 --dangerous`, look up and away | no popping when the box leaves the frustum | |
| R11 | `/stature set @s 0.0625`, walk into a wall, look at it from 0.1 blocks | no clipping through the wall (near plane) | |
| R12 | `/stature set @s 0.0625`, sprint on stone then release | stops like vanilla, no ice sliding (M1) | |
| R13 | framed micro player (micro override) against stone, iron bars, bamboo on a **dedicated** server | climbs and passes, no rubber-banding (M2) | |
| R14 | framed player: swim, crawl under a trapdoor, sleep in a **straw bed** (new in 26.3), sit on a **cushion** (new in 26.3) | camera inside the box; seated offset plausible | |
| R15 | 16× player walking through a forest including Poplar leaves (26.3) | trample limited, no lag spike, claims respected | |
| R16 | two clients, 16× footsteps at 10 / 50 / 200 blocks | B feels a capped shake near and nothing far; B's shake scales with the Screen Effect slider; A's own camera wobbles only gently while walking | |
| R17 | relog, die and respawn, change dimension with parts-only and framed states | everything persists as designed | |

## M5 manual checks

These are the multiplayer acceptance checks M5 added. They are separate from R1-R17, and they use
the same last-verified column.

| ID | Setup | Look for | Last verified (date, loader, commit) |
|---|---|---|---|
| M5-1 | Two clients: A at 16×, B at 200 blocks. Walk A at 10, 40, 50 and 200 blocks from B | B hears and feels the steps at 10 and 40 (the shake reaches 48 blocks), hears but does not feel them at 50, and neither hears nor feels them at 200; B's shake follows the Screen Effect slider; B receives no footstep packet at 200 blocks | |
| M5-2 | NeoForge dedicated server, 20 zombies at 16× walking for 60 s, then the same pen at vanilla `minecraft:scale` 16 | average MSPT within ±5% of the vanilla 16× run (see the performance procedure) | |
| M5-3 | Non-op player at 16× walking through leaves and crops inside spawn protection, then inside a claim | nothing breaks in the protected area; a claim mod's cancellation is respected; a non-op cannot trample | |
| M5-4 | Grow 1× to 16× inside a 3-high tunnel, then inside a sealed pocket | the tunnel ends in open air with at most one compression hit and no death at full health; a truly encased giant takes compression once per second, and armour does not stop it | |
| M5-5 | `/stature set @s --dangerous 100`, then `/stature set @s 1` | the first reports the box at 16× with the model at 100×; the second gives a vanilla-size model, not a leftover 100× channel | |
| M5-6 | A vanilla client joins a Stature server: Fabric first, then NeoForge | Fabric refuses after about 10 s with "This server requires the Stature mod"; NeoForge refuses at login because its required channels are not registered. The server stays up and no wrong-size entity is drawn. A client with Stature still joins, and a handshake that cannot be sent logs a warning and lets the join through (fail-open) | |
| M5-7 | Two clients: A at 16×, B standing 12 blocks away. Walk A continuously, then set `camera_shake_strength=0` and reload | B's shake is noticeable but capped and does not grow from 4× to 16×; A's own camera is much gentler than B's and stays gentle at 16×; the zero multiplier and `seismic_footsteps=false` both silence all shake, and `camera_shake_self_strength=0` silences only A's own camera | |

## Peers matrix

| Client | Server | Expected |
|---|---|---|
| Stature, same loader | Stature | joins; size, channels, parts and thresholds sync |
| Stature | no Stature | joins; Stature sends nothing and the world stays vanilla-sized |
| no Stature | Fabric with Stature | refused after about 10 s (200 ticks); the server stays up |
| no Stature | NeoForge with Stature | refused during login by the required payload registration; the server stays up |

A Fabric client needs Fabric API either way. NeoForge has no companion API mod.

## Performance check procedure

The tour measures M5-2 on every run: twenty husks in a barrier pen, 600 server ticks each at 1x,
at 16x through Stature, at 16x with trampling off, and at 16x through vanilla's own
`minecraft:scale` attribute with no Stature size at all. The last is the comparison that isolates
Stature: the same 16x box costs vanilla several times a 1x one (collision, fluid and block-inside
checks and pathfinding all scale with the box), whatever mod made it that big. Measured
2026-10-31 on Fabric, singleplayer, one client:

| Run | Mean tick | Median | p90 |
|---|---|---|---|
| 1x | 0.77 ms | 0.73 ms | 0.95 ms |
| 16x, Stature | 3.95 ms | 3.89 ms | 4.16 ms |
| 16x, Stature, trampling off | 3.62 ms | 3.55 ms | 3.84 ms |
| 16x, vanilla `minecraft:scale` | 3.86 ms | 3.80 ms | 4.05 ms |

Stature at 16x is within about 2% of vanilla's own 16x, and trampling is about a third of a
millisecond of the whole pen. The husks wander, so two runs of the same setup differ by a few
percent; read the table as "same order", not to the last digit. The client frame time is flat
across all four: the median stayed between 0.69 and 0.77 ms in every setup over three runs, which
is the spread between two runs of the same setup.

The manual procedure below is the dedicated-server version, for a release check on NeoForge. The
original M5 acceptance target was no measurable tick-time regression from 20 macro zombies walking
for 60 seconds; compare the 16x run with a vanilla `minecraft:scale` 16 run, not with 1x. Use a
NeoForge dedicated server and the same world for every run.

1. Start the server with no other mods, a fixed view distance and simulation distance, clear
   weather, and the chunks around the pen force-loaded.
2. Build a fenced pen large enough for 20 zombies to walk, spawn them, and leave them at 1× for the
   baseline.
3. Let them walk for 60 seconds. Run `/debug start`, wait 60 seconds, then `/debug stop` and read
   the MSPT report. `spark` is an acceptable substitute: `/spark profiler start --timeout 60`.
4. Apply `/stature set @e[type=minecraft:zombie] 16` to the same pen and repeat the same 60-second
   run with the same player count and view distance.
5. `/stature reset @e[type=minecraft:zombie]`, then
   `/execute as @e[type=minecraft:zombie] run attribute @s minecraft:scale base set 16`, and repeat
   the run once more. This is the vanilla cost of the same box.
6. Compare the average MSPT of steps 4 and 5. The Stature run passes when it is within ±5% of the
   vanilla 16x run. Record the loader, commit, hardware, player count and all three averages.

Stature's own share is mostly the trample scan: every fourth tick, over the lower third of the
box plus the foot layer, capped at `trample_max_per_scan`. Leave the threshold flags at their
defaults for the comparison, and do not kill or replace the zombies between the runs.
