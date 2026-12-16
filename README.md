# Primordia (working title)

A Minecraft mod where you design a creature, evolve it with DNA earned in survival, and watch any body you
build walk. Inspired by evolution games such as Spore. Not affiliated with EA or Maxis.

This is milestone **M2 (editor, 0.2.0)**, built on M1 (walking prototype) from the design doc: the creature data model, stats,
validation, gait and IK, plus a NeoForge entity that draws the rig as coloured lines.

![Creatures built from boxes](docs/creatures.gif)

![Procedural gaits](docs/gaits.gif)

## What's here and how sure it is

| Area | Files | Status |
| --- | --- | --- |
| Genome, stats, DNA pricing, validation | `src/main/java/dev/primordia/core/genome`, `core/part` | Pure Java, tested (128 checks pass in total) |
| Gait planner, foot cycle, two-bone IK, rig, terrain fit, crouch, spine spring | `core/anim` | Pure Java, tested, previewed in `docs/gaits.gif` |
| Codecs, part data loader, player data | `neoforge/data` | Written against NeoForge 1.21.1 APIs, **not yet compiled** |
| Creature entity, Nest block, dev commands | `neoforge/entity`, `Primordia.java` | **Not yet compiled** |
| Save payload (editor to server) | `neoforge/network` | **Not yet compiled**; used by the M2 editor |
| Box mesher (body, legs, slot shapes) | `core/anim/BodyMesher`, `OrientedBox` | Pure Java, tested, previewed in `docs/creatures.gif` |
| Box renderer, F3+B rig overlay, per-foot terrain raycasts | `neoforge/client` | **Not yet compiled** |
| Part definitions (8 parts) | `src/main/resources/data/primordia/parts` | Valid JSON |

The `core` package has no Minecraft imports on purpose: the gameplay maths can be tested in milliseconds,
and a Fabric port later only needs a new `neoforge`-style layer.

## Build

1. Install JDK 21.
2. Versions match the official NeoForge 1.21.1 MDK (NeoForge 21.1.268, ModDevGradle 2.0.150, Gradle 9.2.1).
   If `gradlew` is missing, copy `gradlew`, `gradlew.bat` and `gradle/` from that MDK.
3. Double-click `build_check.command` (macOS) or run `./gradlew compileJava coreTests`, then
   `run_client.command` or `./gradlew runClient`.

Expect a few small compile fixes on the first build of the `neoforge` package (method names that moved
between NeoForge versions). The design and logic don't depend on them.

Without Gradle, the core tests run with plain Java:

```
javac -d out $(find src/main/java/dev/primordia/core src/test/java -name '*.java')
java -cp out dev.primordia.core.CoreTests
```

## Try it in game

- `/primordia spawn starter|biped|hexapod|crawler`: spawns a tamed test creature, one per gait.
- `/primordia parts`: lists loaded part definitions.
- `/primordia dna add 100`: gives DNA.
- `/primordia unlock all`: unlocks every part (or `/primordia unlock <part>`).
- Right-click a Nest to hatch as your creature, then again to evolve your body. `/primordia edit` opens the editor; `/primordia hatch` and `/primordia devolve` switch your body on and off for testing.
- `./gradlew runClient -PquickPlay=<save>` opens a single-player save straight away.
- `/primordia dna`: shows your DNA, unlocked parts and biomes found.
- `/primordia sample <part>`: gives a Genetic Sample of that part.
- `/place feature primordia:fossil`: places a fossil vein where you stand, to test fossils quickly.
- Feed your creature (right-click with food it can eat) to earn DNA.
- `/summon primordia:creature`: spawns a wild creature with a design from the biome you're in.
- The Nest block (crafted from an egg on top of stick, hay block, stick) hatches the starter creature when right-clicked.
- Press F3+B to see the skeleton, foot targets and planted feet drawn over the creature.

The M1 gate is passed when every preset walks, turns and follows you without feet sliding, including up
stairs (see the TODO below).

## Regenerate the previews

```
java -cp out dev.primordia.core.GaitPreviewExport 48 > poses.csv
pip install cairocffi pillow
python3 tools/preview_gaits.py poses.csv docs/gaits.gif
java -cp out dev.primordia.core.MeshPreviewExport 48 > mesh.csv
python3 tools/preview_mesh.py mesh.csv docs/creatures.gif
```

## Next steps

**M1 motion (done in code, needs an in-game check)**
- [x] Per-foot raycasts (`LevelGround`) so feet land on stairs, slabs and slopes; flat ground beyond 32 blocks.
- [x] Body lifts and tilts to fit the ground under the feet (capped at a 0.6 slope).
- [x] Body crouches just enough for planted feet to reach down off ledges (capped at 40% of height).
- [x] Spine and tail bend into turns through a damped spring, and swing back when the turn ends.
- [x] Walking bob, idle breathing, smooth blend between the two.
- [x] Visual smoothing of Minecraft's instant step-up onto stairs.

**Still to do for M1**
- [ ] First build and in-game check of every preset on flat ground, stairs and slopes (the M1 gate).
- [x] M1b: creatures drawn as boxes generated from the genome and pose (no model files, no GeckoLib).
      Each part slot has a blocky shape; per-part shapes can become an optional JSON field later.
- [ ] Per-part custom shapes and paint patterns (stripes, spots) on the skin texture.

**M2: editor (built, not yet checked in-game)**
- [x] `EditorScreen`: parts palette, 3D preview (drag to turn), position/angle/size/mirror, body length and
      thickness, paint, live stats vs current, complexity, DNA cost, server-checked Save.
- [x] Parts synced to clients; DNA and unlocks synced to their owner.
- [x] Parse `unlock` and `diet` in part files (M3).

**M3: progression (0.3.0-m3, passes game tests, not yet checked in-game)**
- [x] DNA from your creature's kills (full), your own kills with your creature within 16 blocks (half),
      feeding your creature (less for each meal in quick succession), and each new biome you discover.
- [x] Diets from mouth parts: herbivore, carnivore, omnivore, or none. New part: grazer mouth (herbivore).
- [x] Fossil blocks underground in every Overworld biome (y -24 to 72). Mining one gives DNA or, sometimes,
      a part whose `"unlock": {"type": "fossil", "biome_tag": ...}` matches the biome.
- [x] Genetic Samples in chests named by `"unlock": {"type": "loot", "loot_table": ..., "chance": ...}`.
- [x] Editor shows the creature's diet and, on locked parts, where to find them.

**M4: abilities, orders, wild creatures (0.4.0-m4, passes game tests, not yet checked in-game)**
- [x] Abilities work: bite (1.5x on a hit into an opening or from behind), sprint (faster while chasing), glide (slow fall, no fall
      damage), swim (faster in water, never drowns), intimidate (weakens and slows hostile mobs nearby).
- [x] Bone Whistle (bone + stick + string): right-click to switch all your creatures within 24 blocks between
      follow, stay and hunt; right-click one creature to order just that one.
- [x] Pack bonus: each friendly creature attacking the same target adds 20% damage (max +60%).
- [x] Tamed creatures are knocked down instead of dying. Feed them within 60 seconds to revive them at half
      health; the owner or anyone on the owner's scoreboard team can do it.
- [x] Wild creatures spawn naturally in Overworld biomes, built from starter parts plus that biome's native
      parts. Herbivores keep away from players, carnivores sometimes hunt animals. Feed one its food to
      befriend it (it teaches you all its parts). Killing one may drop a Genetic Sample.

**Rework: you play as your creature (0.5.0-body, passes game tests, checked in a real client)**
- [x] Right-click a Nest to hatch: you become your creature. Your Nest is your respawn point and where you evolve.
- [x] Your genome replaces the player model for everyone; stats become attribute modifiers; size uses the
      vanilla scale attribute (0.5 to 2.5 blocks tall).
- [x] Abilities and diet apply to you. Keys: Z Lunge, X Roar, C Dash, B status screen. DNA shows on the HUD.
- [x] Befriended wild creatures are your pack (up to 3). Teammates can revive you when you're knocked down.

**M5: creature-stage alpha (0.6.0-m5, passes game tests, not yet played)**
- [x] 34 parts. Each is found in a biome's fossils or as a Genetic Sample in a structure's chests
      (dungeons, jungle temples, mineshafts, shipwrecks, pillager outposts, ancient cities, desert pyramids).
      New arm parts (grasper, claw, pincer) let you use tools at full strength.
- [x] Species Card (paper + ink sac): right-click to record your body; give it to a friend, who right-clicks
      it at their Nest to load the design (they pay DNA and need the parts).
- [x] Server config (`serverconfig/primordia-server.toml`): creaturePvp, teamSharedDna, maxPack, downedSeconds.
- [x] Player data keeps stage, species id and founder design for the later stages.

See `ROADMAP.md` for the full scope, including later stages.

## Licence

Code: MIT. Assets you add: pick a licence before publishing (the design doc suggests CC BY-NC-SA).
Don't use Spore names, art or sounds.
