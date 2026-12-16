# Tide Pool stage

The optional first stage. A player who picks **Begin in the sea** at a crafted Nest hatches as a **Spawnling**, a
swimmer about 0.18 blocks long, in the water by that Nest. They eat Drift Food, grow through five steps, evolve in
the Swim Editor, and at full size crawl onto land as their first creature body. **Begin on land** skips it.

## Rules (in `dev.primordia.core.tidepool` and `dev.primordia.core.stage.StageRules`)

| Rule | Value |
| --- | --- |
| Growth | 5 steps, 40 / 60 / 90 / 130 / 180 growth (500 in all) |
| Size | 0.18, 0.24, 0.30, 0.36, 0.43, 0.50 blocks tall; full size is the smallest land body |
| Food | Plant morsel: 3 growth, 1 DNA. Meat morsel: 5 growth, 2 DNA |
| DNA | 20 / 25 / 30 / 35 / 40 per step, 60 for crawling out. A run pays about 400, like 45 minutes on land |
| Diet | 65% or more meat: carnivore. 35% or less: herbivore. Otherwise omnivore |
| Swim parts | Step 0: tail fin, basic mouth, basic eyes. 1: side fins, filter mouth. 2: fangs, stalk eyes. 3: back spikes, dorsal fin. 4: compound eyes, quills |
| Drying out | 10 seconds out of water, then 1 damage a second |
| Sea start | Needs 24 water blocks within 12 blocks of the Nest |

## How it plays

- **Hatching.** The first use of a Nest offers Begin in the Sea or Begin on Land. The sea needs a pool by the Nest.
- **The Spawnling body.** 3 hearts at hatching, 8 at full size. Fast in water and slow on land, it dries out after
  10 seconds out of water (rain keeps it damp). Armour does nothing, and its bite is its own size whatever it holds.
  It respawns in its pool, or hatches on land if the pool is gone.
- **Drift Food.** Plant bits drift off kelp, seagrass and sea pickles (plankton in open water), at most 10 around
  you. Fish and squid shed meat when hurt or killed nearby. Swim into a bit to eat it, if your mouth allows.
- **Micro-swimmers.** Glimmerfry grazers race you for plant bits and flee you. Needlemaw hunters chase Spawnlings
  below growth step 4 and grazers. Killing one pays hunt DNA (3 or 6) and meat. They exist only around Spawnlings.
- **Giants.** Cod and salmon brushing past a Spawnling below step 4 sometimes snap at it (1 heart). Pufferfish,
  drowned and guardians hit twice as hard.
- **The Swim Editor.** The status key (B) opens it anywhere in water. It offers swim parts reached by growth, at
  the usual DNA cost.
- **HUD.** A growth meter (step pips, progress, food log and the diet it points to) replaces the pack roster,
  ability strip and goals.

## Crawling out

At full size, two seconds on dry ground crawls you ashore. Side fins become paddle legs; a body without side fins grows a pair of stout legs. The mouth follows what the
Spawnling ate: a swim mouth of that diet is kept, otherwise it becomes the grazer, fangs or basic mouth. Everything
else carries over. The land body becomes the species' founder body, and the stage moves to creature.

## A new generation

A creature-stage player can go back to the sea. The Nest screen's **New Generation** card (click twice to confirm)
lays their body as an egg in the pool by their own Nest, and they hatch as a fed Spawnling of the same species, one
generation on, with the species' colours. They grow up through the Tide Pool as usual and, at full size, crawl ashore
back into their own body. If what they ate points to a different diet, its mouth becomes the plain mouth of that diet
(and is unlocked). They keep their level, goals, DNA and unlocks, and earn the usual Tide Pool DNA. Their pack waits
in the Nest (or stays put if the Nest is full), since Spawnlings can't lead one. If the pool is gone when they
respawn, they go straight back to their own body. The species record stays a land species with its land body
throughout. Server config `newGenerations` (default on) turns it off.

| Rule | From |
| --- | --- |
| Starting a new generation at your Nest, hatching fed as offspring, the pack staying yours | Spore, creature stage: mating at the nest leads to the editor, offspring hatch with a full hunger bar, and the pack still follows after you hatch ([Spore wiki](https://spore.fandom.com/wiki/Creature_Stage)) |
| What the young eat sets the diet | The Isle (Evrima): hatchlings inherit the diet of whoever feeds them ([nesting guide](https://www.theisle-game.com/en/info/nesting-guide)) |
| Only the Nest's owner starts one there | The Isle and Path of Titans: the nest owner accepts or invites who hatches ([Path of Titans nesting](https://pathoftitans.com/blog/nesting-released)) |

The pack waiting in the Nest differs from Spore on purpose: Spawnlings have no pack here (`StageRules`).

## Sharing the world with other stages

- `StageRules.allows(stage, feature)` is the one place that says which systems a stage has. Spawnlings get the
  Swim Editor, Drift Food and revive only: no raids, migrations, ability keys, social stance, pack, land editor,
  gear bonuses, creature goals or land DNA.
- `StageRules.canHurt`: Spawnlings and land players (and what they own) never damage each other.
- A species record never moves back a stage, and a late-joining Spawnling never replaces a shared species' body.

## Looks, voices and the mate call (0.15.2)

- **Every Spawnling hatches as its own creature.** The starter body is seeded from the player: one of five shapes
  (tadpole, blob, eel, big head, dart), its own proportions, part sizes and bright sea colours. It still uses only
  the step 0 parts, so nobody starts stronger. The same player always hatches looking like themselves.
- **Micro-swimmers are many small species, not one copied fish.** Grazers are round and pastel (minnow, puffball,
  ribbon, disc); hunters are long or all jaw, in warm or murky colours, so danger reads at a glance.
- **Sea voices.** Land voices were built for big bodies; at Spawnling size they all hit the top pitch, so fox and wolf
  mouths came out as the same puppy yip. Tiny sea bodies now use water-life sounds by mouth (basic: axolotl and
  tadpole squeaks; filter: bubbles and squid; fangs: frog croaks and pufferfish), pitch falls as they grow, and each
  body has its own fixed pitch offset.
- **Evolving takes a mate**, as in the original cell stage. With 20 DNA, press the call key (V) in water: a mate in
  your partner colours appears 6 to 10 blocks away, glowing and calling, and waits. It can't be hurt or hunted.
  Swim up to it (or to a teammate's Spawnling) and the Swim Editor opens; the next save hatches your new body from
  an egg. B still opens the editor to look around, but saving needs a mate.

## Water guardrails (0.15.2, from the Fable review)

- **Moisture meter, not drying damage.** Out of water a Spawnling's moisture drains over 30 seconds (boats and
  mounts too). Rain and shallow water (a puddle, a stream, a bucket splash) only pause it; it refills only in real
  water (12 or more water blocks around). At zero the Spawnling is washed back to its pool: no damage, no death.
  That closes the rain, Peaceful, food, puddle and teammate-revive escapes. Moisture is saved, so logging out
  doesn't refill it. The HUD shows a Moisture bar once it starts draining, red when low.
- **Beached means helpless.** On land a Spawnling loses its protection from land players and pets, and can't use
  items, eat, open blocks, interact with entities or break blocks.
- **Crawling ashore takes a choice.** A full-grown Spawnling crawls out only by holding sneak for 2 seconds on solid
  land in its pool's world: not in a boat or on a mount, not on a lily pad or ice.
- **Lost pool spot:** if the saved pool block isn't water at respawn, it looks for water within 6 blocks first.
- **The bite cap covers arrows and tridents** a Spawnling shoots or throws.
- **Small ones:** returning from the End puts a Spawnling back in its pool; dying costs 20 growth (never a step).
