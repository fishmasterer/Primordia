# Primordia roadmap (full scope)

Last updated: 15 Dec 2026, after 0.7.0 (body gaps).

The detailed design for the later stages (milestones M6 to M14) is in the later evolution stages design doc:
https://claude.ai/artifact/QbET4B3XxRgXYfAcUPCu4N. This file is the short version.

Primordia is an evolution game inside Minecraft, inspired by Spore but with original names, art and
mechanics. Stages build on each other, and each one plugs into Minecraft's own systems instead of being a
separate minigame. Everything is multiplayer-safe: the server checks every change, and each player owns
their own creatures and progress.

## Design rule: it must still feel like Minecraft

Like Cobblemon, Primordia is built around Minecraft's essentials instead of on top of them:
- **Survival first.** Everything is reached by playing: crafting, mining, exploring, fighting, farming.
  Commands are only for testing and server admins.
- **Crafted items and blocks, not menus.** The Nest is crafted (egg, sticks, hay block). Later tools follow
  the same pattern, e.g. a craftable whistle or staff for creature orders, a DNA journal item instead of a
  stats command.
- **Natural spawns.** Wild creatures of varied designs spawn in fitting biomes like vanilla mobs, and you
  meet, fight, feed or befriend them. Nothing appears out of thin air.
- **Vanilla materials and loot.** Parts come from fossils, chests, mobs and biomes; food is vanilla food.
- **Familiar look.** Blocky shapes, vanilla-style textures and sounds, Minecraft UI conventions.
- **Plays nicely with vanilla systems:** villages, raids, the End, redstone, datapacks.

Each later stage is judged against this rule. For example the tribe stage builds on villages and the
space stage on dimensions, rather than replacing Minecraft with a separate game.

## Core decision: you are the creature

You play as your creature, not as a trainer. Your design is your body: other players see it, its stats
replace yours, and its parts give you abilities and a diet. Because this is Minecraft, every body can still
mine, place, craft, eat, wear armour and carry an inventory; parts make you better or worse at those
things but never lock you out. Befriended wild creatures follow you as your pack (up to 3).

Ideas borrowed from Tensura-style race mods (ideas only, nothing copied): a status screen on a key, keybinds
for active abilities with cooldowns, a small HUD, and evolution as a deliberate step at your Nest.

| System | How it works now |
| --- | --- |
| Becoming your creature | Right-click a Nest: you hatch as the starter body. Until then you are a normal player. |
| Body | Your genome is drawn instead of the player model. Size uses the vanilla scale attribute, kept to 0.5 to 2.5 blocks tall. |
| Stats | Health, speed, attack, armour and jump become attribute modifiers on you. |
| Evolving | Right-click your Nest to open the editor for your own body; saving costs DNA and only works at a Nest. A body needs a mouth. |
| Respawn | Your Nest is your respawn point. You come back as your species, with vanilla item drops. |
| Diet | Right food feeds fully and earns DNA; omnivores get a little less; wrong food gives a quarter and nausea. |
| Passive abilities | Glide (slow fall, no fall damage), swim (fast, never drown), bite (harder hits), sprint (faster sprinting), intimidate (weakens mobs on you). |
| Active abilities | Z Lunge (needs bite), X Roar (needs intimidate), C Dash (needs sprint), each with a cooldown. |
| Status and HUD | B opens your status screen; DNA and ability cooldowns show top left. |
| Hands | Arm parts use tools at full strength; without them held tools work at 70%, while strong jaws dig faster bare-handed. |
| Pack | Wild creatures you befriend with food follow you (Bone Whistle orders), up to 3. |
| Co-op | With a teammate within 64 blocks, you're knocked down instead of dying; they feed you within 30 s to revive you. Same for pack creatures. |

Done in 0.7.0 (following the similar-mods research, "first person" and "armour" sections,
https://claude.ai/artifact/M1sw9GoLgDoAiLsUNXWB3q): your forelimb or jaw in first person, armour as plates 1/16
block over the matching body boxes with the vanilla armour texture (helmet on the head end, chestplate on the
body, leggings on thighs, boots on shins and feet), held items in your claw or mouth for other players, name tags,
step height from leg length, claws that dig soft blocks at shovel speed, and client settings to hide armour or the
first-person limb. Arms now have real shapes (claw, pincer, grasping hand) that swing when walking, sway when
idle, and strike on attack or mining.

Still to do for the body: show the rest of your body when you look down in first person (skip head boxes near
the camera), armour trims, elytra and capes on the back.

## Balance targets (M5)

About an hour of normal survival should earn 400 to 700 DNA: roughly 10 new biomes (150), 40 kills (250),
20 meals (60) and 10 fossils (140). A full 100-complexity body costs about 300 to 450 DNA in parts, so a
player can rebuild their body once or twice an hour. Starter DNA (100) buys one or two parts straight away.

Checked by a DNA-per-hour model in the core tests (`DnaPerHourSim`, run with `./gradlew coreTests`): about 540
DNA in hour 1, falling to about 450 later as new biomes run out, and the 23 fossil parts take about 9 hours to
collect. Anti-farming: kills of the same mob type pay less after 4 in a row (a mob farm earns about 100 DNA an
hour), meals pay half their nutrition, and complex bodies burn extra hunger (`DietRules.upkeepExhaustionPerSecond`).
The social path's befriend reward (3x a kill) is added on top of these numbers.

## Visual polish (planned, not now)

**Quality target: Book of Dragons.** Its creatures read as their original species and as Minecraft at once. Ours
should read as a designed creature and as Minecraft. How it gets there (creatures and editor research, "How Book
of Dragons reaches its art bar", https://claude.ai/artifact/91BjhH8miJgbqowS5JFJC9): hand-made shapes plus
generated colouring, strong silhouettes, vanilla pixel density, and lively idle animation.

Planned order, from that research:
1. Hand-modelled part library: each part a small Blockbench bone group (exported as Bedrock geometry JSON and
   read by our own loader), snapped to sockets on the procedural body and stretched only in whole pixels. The
   0.7.0 arms already expose joints (shoulder, elbow, wrist) that a modelled claw or hand can attach to.
2. Grayscale part textures with a colour-region mask, recoloured by the genome's paint on hue-shifted ramps.
3. Generated per-creature textures and body patterns (stripes, spots, countershading) in body space.
4. Joint caps, tapering and more spine segments at 1/16-block steps.
5. Per-part animation clips layered on the gait (jaw open on bite, wing fold, crest flare), plus spring bones.
6. An art bible first, so every part follows the same shape language.

The owner finds the creatures ugly; this is parked until the planned gameplay milestones are in. Earlier
research: https://claude.ai/artifact/M1sw9GoLgDoAiLsUNXWB3q. The pass also covers:
- Pixel textures at vanilla mob scale (16 px per block) instead of flat tinted boxes.
- Small joint cubes so limbs and spine segments connect without gaps.
- Face shading and paint patterns (stripes, spots, belly, gradient) baked into the texture.
- Per-part shapes (an optional shape in each part's JSON) instead of one shape per slot.
- Level of detail: fewer boxes and no foot raycasts for far-away creatures.

## Editor overhaul (planned, not now)

The owner finds the editor basic (buttons and sliders). Planned, drawing on the editor plan in the creatures and
editor research (https://claude.ai/artifact/91BjhH8miJgbqowS5JFJC9: ray-picking, drag on the body surface,
handles, spine editing, paint tab, test pen, no GUI library needed) and the similar-mods doc:
- Drag and drop: drag a part from the palette onto the rotating 3D preview; it snaps to the body surface
  where you drop it, and dragging a placed part moves it.
- Symmetry on by default: a part placed on one side appears mirrored on the other; a toggle turns it off.
- Handles on the selected part for size and angle instead of sliders; drag the spine to reshape the body.
- Parts palette with icons (a small render of each part), grouped by slot, with locked parts greyed out
  and their unlock hint on hover.
- Live stat preview: hovering a part shows how each stat would change before you place it.
- Paint mode: pick colours and patterns and see them on the model at once.
- Test pen: a play button that lets the draft walk, turn and use its abilities in a small preview area.
- Undo and redo, and a reset to the saved body.

## Where things stand

| Version | Milestone | State |
| --- | --- | --- |
| 0.1.0 | M1 walking prototype: procedural gaits, leg IK, terrain, body tilt, spine bend | Done, checked in-game |
| 0.1.x | M1b blocky bodies generated from the design | Done, checked in-game |
| 0.2.0 | M2 creature editor: parts, placement, body shape, paint, live stats, DNA cost | Built, screen not yet checked in-game |
| 0.3.0 | M3 progression: DNA from kills, feeding and biomes; diets; fossils; samples | Built, passes game tests, not yet checked in-game |
| 0.4.0 | M4 abilities, Bone Whistle orders, wild creatures, befriending, downed and revive | Built, passes game tests; now the pack and wild-creature layer |
| 0.5.0-body | Rework: you play as your creature (body, stats, abilities, diet, Nest, status screen, ability keys, co-op revive) | Built, passes game tests, checked in a real game client |
| 0.6.0-m5 | M5 creature-stage alpha: 34 parts, Species Cards, server config, player data for later stages | Built, passes game tests, not yet played |
| 0.7.0 | Body gaps: first-person limb or jaw, armour on your body, held items, name tags, step height, claws dig; animated claw, pincer and hand arms | Built, passes game tests, checked in a real game client |
| 0.8.0 | Social path: impress and charm wild creatures | Next |
| 0.9.0 | Creature-stage goal: species reputation, alphas, apex creatures, nest migration | Planned |
| 0.10.0 | Long-play balance pass, then M6 Tide Pool | Planned |

## Stage 2: Creature (current focus)

The creature stage needs depth before any new stage starts (owner's decision, 15 Dec). Order:

1. **Social path (0.8.0).** Research: Spore mechanics doc, creature stage, "Fix: make social play richer than a
   rhythm copy" (https://claude.ai/artifact/VEEPRZCQadL7JKSZPv2bVe), and similar-mods doc, "non-lethal DNA from
   feeding or sampling". Original mechanic: social parts (crests, frills, voice sacs) unlock calls and displays
   on the ability keys. A wild creature shows a mood and wants one of a few things: a matching display, a food it
   likes, or a block it likes nearby. Meeting it fills an "impressed" meter; three successes befriend it (more for
   alphas). Befriending gives the same DNA as hunting, so both routes pay equally.
2. **Creature-stage goal (0.9.0).** Same research doc: species-wide reputation (hunting one lowers your standing
   with its whole species, befriending raises it), an alpha in each herd that drops a part, rare apex creatures in
   deep biomes as mini-bosses to defeat or calm for a rare part, and nest migration (your Nest herd moves to a new
   biome as you grow; following it gives bonus DNA). A stage-end result (predator, social or adaptable) is tracked
   from how you played and gives one ability with an original name, carried into later stages.
3. **Long-play balance pass (0.10.0).** Check the balance targets below over several hours of real play, and the
   similar-mods "no frustration" list for wild creatures (readable wind-ups, one hook per part).
4. Then M6 Tide Pool and the later stages.

- **M4 abilities, AI and wild creatures (built).** Part abilities do something: bite, sprint, glide, swim,
  intimidate. Orders for your pack (follow, stay, hunt, gather) given with a crafted item, not
  commands. Wild creatures of generated designs spawn naturally by biome and behave by diet (herbivores
  flee, carnivores hunt); befriend one with food to adopt its design.
- **M4 follow-ups:** teammates' companions defending any team member, call abilities that befriend faster
  when used together, wild creatures scaling to the nearest player's stage.
- **M5 alpha (built).** Player data has stage, species id and founder design. 34 parts, paint patterns (stripes, spots), per-part shapes, balance pass, creature
  files you can export and import, server config (creature PvP, shared team DNA), public alpha.
- Later polish: breeding and mutations, nests that spawn a small herd, social abilities (calls, dances) to
  befriend wild creatures instead of fighting them.

## Stage 1: Tide pool (planned)

An early water stage before the creature walks. Original mechanics:
- Start as a tiny swimmer in a special pool or ocean area, scaled down so blocks feel huge.
- Eat food particles (plant or meat bits) to grow and earn DNA; the choice sets your starting diet.
- A simple tide-pool editor for fins, mouths and spikes; reaching full size crawls you onto land and hands
  you the matching creature-stage starter.
- Could be skippable for players who want to start on land.

## Stage 3: Tribe (planned)

Your species becomes a group living in a village you build.
- Your creature design becomes a tribe of NPCs of that species, tied to a Totem block.
- Tribe members gather food, build huts and fight; you direct them with simple orders.
- Meet other tribes (other players' species, or generated ones): trade, ally or raid, building on
  Minecraft villages and raids.
- Tools and clothing as a new editor category that changes tribe abilities.

## Stage 4: Civilization (planned)

Tribes grow into towns that compete for territory.
- Building and vehicle editors (land, sea, air) reusing the box-mesh approach.
- Resource nodes to claim, three ways to win neighbours over (military, trade, culture).
- In multiplayer, each player's civilization shares the world, which Spore never had.

## Stage 5: Space (planned)

- A ship editor and travel to other dimensions as "planets", each with its own biomes, life and
  resources, possibly through the End and custom dimensions.
- Terraforming, colonies and trade routes; planting your own species on other worlds.
- A long-term goal at the centre of the galaxy, with an original name and story.

## Open questions

- Should stages be one mod or separate add-ons that depend on the core?
- How does a player move between stages on a shared server where others are at other stages?
- How far should the space stage go given Minecraft's dimension limits?

## Rules for every stage

- No Spore or EA names, logos, art, sounds or recognisable creatures.
- Data-driven content (parts, tools, buildings) so datapacks can add to it.
- The core logic stays free of Minecraft code where possible, with tests.
