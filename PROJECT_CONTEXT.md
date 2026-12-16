# Primordia: project context (handoff)

Last updated: 15 Dec 2026. Paste or upload this into the Claude Project's knowledge so a new chat starts with full context.

## What it is
A Minecraft Java mod inspired by Spore (no Spore names, art or sounds). Players design a creature, evolve it
with DNA earned in survival, and any body they build walks procedurally. Working title "Primordia" (placeholder).
Design doc: https://claude.ai/artifact/Fw11EbYKpyBbmWn3JuDFKi

## Target and build
- Minecraft 1.21.1, NeoForge 21.1.268, ModDevGradle 2.0.150, Gradle 9.2.1, Java 21.
- Project folder on the owner's Mac: ~/Projects/primordia. The owner tests in Prism Launcher (NeoForge 1.21.1 instance).
- Build: in the cloud workspace (build hosts are allowed in the Default environment). `./gradlew build` → build/libs/primordia-<version>.jar. Core tests: `./gradlew coreTests`.
  In-game tests (headless server): `./gradlew runGameTestServer`.
- CI: `.github/workflows/tests.yml` runs `./gradlew build` (all plain tests, incl. the lang-key check) and `runGameTestServer` on every PR and push to main. Wait for the green Tests check before merging.
- The owner prefers being handed a finished .jar; they don't want to run build scripts or give screen control.
  Chat can't deliver .jar files, so copy jars into ~/Projects (the desktop app's folder access).
- Playtesters (the owner's brother) get builds automatically: after each release, run
  `tools/play/publish-build.sh build/libs/primordia-<version>.jar "short what's-new line"`.
  It pushes the jar to the public repo fishmasterer/primordia-builds (builds/ + latest.txt);
  `tools/play/Play Primordia.command` downloads the newest one on every launch.

## Status
| Milestone | State |
| --- | --- |
| M1 walking prototype (gait, IK, terrain, crouch, spine spring, step smoothing) | Done, tested in-game by owner |
| M1b blocky box bodies (no GeckoLib) | Done, tested in-game by owner |
| M2 editor (0.2.0-m2) | Built; server logic passes in-game tests; **editor screen not yet seen in-game** |
| M3 progression (0.3.0-m3: DNA from kills/feeding/biomes, diets, Fossil blocks, Genetic Samples) | Built; passes game tests; not yet checked in-game |
| M4 (0.4.0-m4: abilities, Bone Whistle orders, wild creatures + befriending, downed/revive, pack bonus) | Built; passes game tests; not yet checked in-game |
| Rework 0.5.0-body: play as your creature | Built; tests pass; seen working in a real client |
| M5 alpha 0.6.0-m5 (34 parts, Species Cards, server config, stage/species/founder in player data) | Built; tests pass; not yet played |
| Visual polish, editor overhaul | Parked by the owner; see ROADMAP.md |

Tests: 192 core checks (plain Java) + 35 game tests, all passing. The client was also run on a virtual display
and screenshotted (body, walking, status screen, editor).

Full scope, including later stages (tide pool, tribe, civilization, space): see ROADMAP.md.

## Architecture (key decisions)
- `dev.primordia.core` has **no Minecraft imports**: genome, stats, validator, edits, gait planner, foot cycle,
  two-bone IK, rig (terrain fit, crouch, bend, bob), box mesher. Tested with `CoreTests` (main-based runner).
- `dev.primordia.neoforge`: entity, Nest block, codecs, datapack part loader, player data attachment,
  payloads, renderer, editor screen, game tests.
- Genome = spine segments + part placements + paint; stats are always recomputed server-side, never stored.
- Parts are data-driven: `data/<ns>/parts/*.json` (slot, complexity, cost, stats, abilities, reach).
  Shapes come from the slot (`BodyMesher`); per-part shapes could become an optional JSON field.
- **You play as your creature** (owner's decision, 15 Dec 2026). The player's genome is a data attachment
  (`PlayerForm`), synced with `SyncFormPayload`; the player renders as the box mesh; stats are attribute
  modifiers (`Forms`). Befriended wild creatures (`CreatureEntity`) are the pack, up to 3.
- Rendering: creatures are oriented boxes generated every frame; F3+B shows the rig.
- Rig space: +z forward, +y up, +x the creature's right; the renderer mirrors x.
- Save versioning (stage foundation): every player attachment (form, evolution, journal, nest progress) carries
  `data_version`, world files carry `DataVersion`. All upgrade chains are in `neoforge/save/SaveFormats.java`;
  to change a format, append a step and add a case to `SaveGameTests`. Genomes keep their own `format` field.
- Species registry: `SpeciesRegistry` (world data `primordia_species`) holds every species by UUID (the founder
  genome id): name, founder, founder body, current body + revision, owners, stage. Readable with players offline.
  It replaced `primordia_raid_species` (imported on first load).
- Stages: the order is `core/stage/Stage.ALL`; the current stage is `PlayerForm.stage`; finished stages and each
  stage's own progress are `EvolutionData.stages` (`StageProgress`, creature fields in `CreatureProgress`).
  `Stages.completeCurrent` is the transition step; the creature goal triggers it once. Finishing a stage whose
  next stage isn't built records it and keeps the player there; `StageFlow.catchUp` moves them on when it ships.
- World services (0.12.0): land claims (`neoforge/claim/Claims`, world data `primordia_claims`: one chunk→owner map
  for all dimensions with the single `Claims.may(player, dim, pos, action)` check) and the world clock
  (`neoforge/clock/WorldClock`, world data `primordia_clock`: game tick, day, repeating work, saved jobs, cooldowns).
  Add-on events are in `dev.primordia.api.event`; see `docs/events.md`.

## Multiplayer model
Server-authoritative. Each player owns their creatures; DNA and unlocks are per player (data attachment) and
synced only to that player. Part definitions are synced to all clients on login and /reload. Saves are checked
for ownership, distance (16 blocks), unlocks, complexity cap, size and DNA. Sends skip clients without the mod.
Open decisions (planned as server config, default off): creature-vs-creature PvP, team-shared DNA.
"Sporepedia" equivalent: export/import creature files, server gallery later.

## Commands (op level 2)
`/primordia spawn starter|biped|hexapod|crawler`, `/primordia edit`, `/primordia dna add <n>`,
`/primordia unlock all|<part>`, `/primordia parts`, `/primordia dna`, `/primordia sample <part>`. The Nest block hatches a starter or opens the editor.

## Next steps
1. Owner checks the M2 editor in-game (layout at GUI scale 2–4, preview, sliders, save).
2. Owner checks M3 in survival (fossils, feeding, kills, biome DNA, samples in desert pyramids).
3. Owner checks M4 in survival. Then M5 alpha (see ROADMAP.md and the later-stages design doc https://claude.ai/artifact/QbET4B3XxRgXYfAcUPCu4N).
4. Design rule from the owner: it must feel like Minecraft (Cobblemon-style): crafted items over commands, natural spawns, vanilla resources.
