# Habitat files

Wild creatures come from **habitat files** in `data/<namespace>/habitats/*.json`. They load with the other
content (parts, slots, abilities), so `/reload`, validation and `/primordia content` work the same way.
Check what can spawn where you stand with `/primordia spawns here`.

A habitat lists the biomes it covers and the **niches** that live there. With the biome and world seed, a niche
fixes which generated species fills it.

```json
{
  "biomes": ["#minecraft:is_forest"],
  "density": 1.0,
  "niches": [
    { "id": "night_stalker", "context": "land", "bucket": "uncommon", "weight": 3, "herd": [1, 2],
      "time": ["dusk", "night"], "where": { "sky": true, "max_light": 7 }, "rhythm": "nocturnal",
      "body": { "diet": ["carnivore"] } }
  ]
}
```

| Field | Values | Notes |
| --- | --- | --- |
| `biomes` | ids or `#tags` | Required |
| `density` | default 1.0 | Scales the local herd cap |
| `merge` | default false | Add niches to the biome's habitat instead of replacing it |
| `fallback` | default false | Dimension-wide default, used only when nothing else matches |
| `ground` | ids or `#tags` | Ground for land niches that set no `where.on` |
| `closed` | default false | Merge files add nothing to these biomes |
| niche `id` | text | Same id in a merge file replaces the niche |
| niche `slot` | 0 to 3 | Keeps one of the biome's four original species |
| niche `context` | `land`, `water`, `surface`, `air`, `cave` | Where the spawn point is looked for |
| niche `bucket` | `common`, `uncommon`, `rare`, `very_rare` | Rolled first (60, 30, 8.5, 1.5 percent), falling to more common buckets when empty |
| niche `weight` | default 1 | Choice inside the bucket |
| niche `herd` | `[min, max]` | Default `[2, 4]` |
| niche `time` | `dawn`, `day`, `dusk`, `night` | Left out means any time. Never fits in the Nether |
| niche `weather` | `clear`, `rain`, `thunder` | `rain` also fits a thunderstorm |
| niche `where` | `sky`, `min_y`, `max_y`, `min_light`, `max_light`, `on`, `near_blocks`, `near_fluid`, `min_depth`, `perch` | Blocks are ids or `#tags`; fluids are `water` or `lava` |
| niche `rhythm` | `diurnal`, `nocturnal`, `crepuscular`, `restless` | How the herd spends its day |
| niche `since` | default 0 | A newcomer's niche: see [Newcomers](#newcomers-new-species-for-old-worlds) |
| niche `body` | `diet`, `plans`, `abilities`, `move`, `scale`, `parts` | Limits on the generated body. `parts` are always worn; a mouth among them replaces its own |

Which file wins: a file naming the biome's id beats one matching by tag, which beats a fallback. Shared `c:` biome
tags (such as `#c:is_snowy`) let biomes from other mods find a habitat; name a vanilla biome by id when a new tag
would otherwise move it. Every matching
`"merge": true` file adds its niches on top, unless the base file is `"closed": true` (the mushroom island and
the deep dark). A file with no niches keeps a biome empty on purpose.

The four species a biome had before habitat files are matched to the land niches of its base habitat by body
plan and diet, so worlds keep their species and reputations; extra niches get species of their own. The journal's
species page shows each one's rarity, time of day and herd size.

## The spawner

Primordia places wild herds itself; vanilla never spawns a Primordia creature (they are in the `misc` mob group,
so they don't share the cap with cows and sheep). Once a second per player it:

1. Counts wild herds around the player (by herd, not by animal; land, water, air and caves apart), out to 96 blocks so
   herds that wander off still count until they are gone. Caps: 4 herds
   in the layer the player is in (land, water or caves) and 2 in each other, land times the habitat's density, 1 air group, and at most 24 spawner creatures. `wildDensity` in
   the server config scales all of these (0 turns wild spawning off).
2. Picks a column 24 to 64 blocks away, not within 24 blocks of another player or an existing herd, and looks for
   spawn points within 48 blocks of the player's height. Each point uses the habitat of its own biome.
3. Rolls a niche that fits the column and places the herd. The third member leads it as the alpha. For variety,
   each herd of a niche already around the player cuts that niche's weight (weight / (1 + 3 per herd)), and when
   every fitting common niche already has a herd nearby, a common roll goes to the uncommon bucket instead (never
   further, so rare stays rare). Over many spawns the two most common species of a biome are about a third of its
   herds; before 0.46 they were about 60%. `wanderers.json` adds roaming foragers, drifting browsers and a rare night prowler to every
   overworld habitat (except closed ones), each with its own species per biome.

A spawner creature is removed when nobody has been within 96 blocks for 30 seconds, or when it is over a day old
and nobody is within 48 blocks. Never removed: owned creatures, nest herds, giants and apexes, name-tagged,
ridden or leashed creatures, anything fighting, downed or mid-Impress, and for three days anything someone fed,
handled or impressed. Taming or joining a tribe clears the mark for good. Wild creatures from worlds saved before the
spawner drain away the same way (with a day's grace), except nest herds, ranked, persistent and impressed ones.

## Daily rhythm

Wild herds follow their niche's `rhythm` instead of wandering at random:

| Rhythm | Forage | Drink | Gather | Sleep |
| --- | --- | --- | --- | --- |
| `diurnal` | morning and afternoon | around noon | dusk | night |
| `nocturnal` | night | dusk | dawn (to cover) | day, out of the sky |
| `crepuscular` | dawn and dusk | before the midday rest | late dusk | midday and midnight |
| `restless` | three minutes at a time | | | 40 seconds at a time |

Plant-eaters stop to graze. A herd drinks at water within 32 blocks. Nest herds go home at dusk. One member of
a sleeping herd stays up as a sentry. Sleepers notice a walking player within 8 blocks and never a crouching one,
while the sentry notices anyone within 16. Its call wakes the herd for two calm minutes. Rain sends foragers under
trees, and thunder wakes sleepers. Fights, fleeing, Impress and nest defence always come first. Owned creatures
keep their orders.

## Swimmers

A niche with `"context": "water"` or `"surface"`, or `"body": {"move": "amphibious"}`, moves on land and in water
in one, like an axolotl. Its creatures use amphibious pathfinding and swim freely without sinking. Water niches
get a species built on the `swimmer` plan with at least one swim part. Schools stay in the water and swim loosely
after their leader. Surface schools keep to the top two blocks, others swim below the surface and settle near
the bottom at night. A school member washed ashore walks back in. Amphibious land niches (waders) follow the
daily rhythm and cross rivers instead of walking around them.

## Life in the sea

`more_sea.json` and `more_shore.json` add eight kinds. How seven of them live goes by the niche's id (`core/wild/SeaLife`):

| Niche | Eats | How it lives |
| --- | --- | --- |
| `kelp_grazers` | plants | Big slow schools among weed, the staple prey |
| `reef_pickers` | plants | Small, quick, into coral or weed when chased |
| `shellers` | plants | Armoured, on the floor. The first bite closes them, and then they take a third of a blow |
| `lurkers` | meat | Lie on the bottom and lunge at what comes within 7 blocks |
| `sea_pack` | meat | Three together. They go round a school, which balls up between them, and then strike |
| `glow_hunters` | meat | Only in dark water, with a Lure Light |
| `drifters` | filter | Harmless, but they sting who touches them. Nothing hunts them |
| `tide_waders` | either | On the shore with gills and lungs: a land player can tame them and take them into the sea |

Sea life is part of the [food chain](food-chain.md). What a player eats there is in `neoforge/wild/SeaMeals`, all with an
empty hand: a plant-eater bites off kelp, seagrass and sea pickles, and a mouth that bites cracks **Shell Beds** on the
seabed, which fill again after a day. A Reef Nest's Gatherers open them too. Beds are laid in ocean that is new; land that
was made before keeps its bare floor.

### Reefs

Every sea of the home world has reefs (`core/wild/Reefs`, laid by the feature `primordia:reefs` in `neoforge/worldgen/ReefsFeature`):
an arch, a mound with a cave through it and some leaning pillars, about one to every 100 blocks of open water at least 8 deep.

| Sea | Its reefs |
| --- | --- |
| Warm, lukewarm | Coral in five colours, sea fans, sea pickles, and anemones in four |
| Mild (plain ocean) | Mossy rock under thick kelp, gold sponges, a little horn and brain coral |
| Cold, frozen | Dark rock with pale crusts and blue coral, and the most anemones |

A reef follows from the seed and the place alone, so each chunk lays its own part. It is laid before the sea's buildings and its
weed, keeps 3 blocks clear of wrecks, ruins and monuments, and leaves 3 blocks of water over it. Only sea nobody has been to yet
gets one. The server setting `reefs` turns them off.

Two things on it are ours (`neoforge/wild/ReefLife`): **anemones**, whose tips shine in the dark and light the water round them (light 9,
which daylight drowns), and **tube sponges**. Their models and textures come from `tools/art/make_reef_life.py`.

## Currents

A band of water runs along every coast, from about 20 to 36 blocks out and down to 14 below the surface, always with the
land on its left (`core/wild/Currents`, `neoforge/wild/SeaCurrents`). Where it runs follows from the biomes, so server and
client find the same one and nothing is saved or sent. It adds about half to a swimmer's speed that way. Crouch to hold
your place. Pale streaks show it. Boats and mounts go by themselves, and a companion that follows you is carried as you are.

At dawn and dusk kelp grazers and plain schools near one ride it. Whoever goes along within 16 blocks of a school for 20
seconds has made a migration, for the Nest's goals too; once each dawn and each dusk.

Far out, shoals live where far herds would graze on land (`core/wild/FarHerds`, slot `SHOAL`). They are under water and not drawn
most of the time: each member comes up about every 40 seconds to show its back, and one time in five it leaps.

## The giant and the apex of the sea

A roaming giant that would come where there is open sea, 10 blocks deep and with room round it, is a **Drifting Giant**
(`Giants.spawnInSea`, numbers in `core/progress/GiantRules`). It swims a loop 24 blocks wide and blows every 15 seconds.
It never attacks first and its size scares nothing. Hurt, it surges, and sweeps its tail where a giant on land would
stomp; from half health that sends two waves with a gap between them. It throws nothing at shooters, but surges at them.
The wave is a wall,
4 blocks over and under it too. Someone who climbs out is left for whoever still swims; after 20 seconds with nobody it
fights in the water the fight is over, and it is whole again. It has 270 health where a giant on land has 300.

The **Tidecrown Elder** (`apex/reef.json`, a kin of the Tide Pool's Old One) is the apex of every ocean but the frozen
ones. A lair map leads there only somebody who can breathe under water, and only somebody who can breathe air is sent
ashore. Its lair is a reef (`ReefArena`): a ring of coral and bone 14 blocks out, up to the surface, with four gaps, water
4 deep inside and four sandbars. Columns that are claimed or built on stay as they are. It has the numbers of every other
apex, and moves of its own (`ElderMoves`), each of which is left upward or downward as well as aside: a **riptide** that draws
everyone in a line 14 blocks long to its mouth and bites whoever comes all the way; a **dive** from up to 5 blocks over
whom it fights, down on where they were, which leaves it stunned if that was dry ground; and three **rings** that run out at
its own depth, 4, 7.5 and 11 blocks, and pass over or under whoever is more than 1.6 blocks off it. It also has its surge,
which a sandbar stops, and, below a third of its health, a pull, a wave off its tail and a surge in a row.
That pull takes people off a sandbar, braced or not. Once a sandbar has stranded it, it neither surges nor dives at anybody on
dry ground until it has struck someone, and draws them off with its riptide instead.

It swims at any depth, as no other apex does (`CreatureEntity.dives`): it goes down after whom it fights and comes level with
them between two moves. A companion with a swim part goes under after a boss that has been under water, and holds its breath
for that fight. Whoever it fights, or the Miremother or the Wreckback fights, moves through the water as with Depth Strider
(`Wading`): over its bed as over land, and half as well swimming.

## Caves

A niche with `"context": "cave"` spawns on a floor at least 8 blocks under the ground where no daylight comes. Its herds
count apart from those on the surface, and don't wander out under the sky. A flooded cave is a `water` spot with
`"sky": false`; a sea or a lake has `"sky": true`, however deep. `caves.json` adds pale crawlers, a rare lone cave lurker and
blind swimmers in flooded caves to the Overworld's biomes. Where a creature is at home is its dwelling:
[dwellings.md](dwellings.md).

### Gardens

Three kinds of garden grow on a cave's own rock (`core/wild/CaveGardens`, laid by `worldgen/CaveGardensFeature` out of the
game's own blocks): a glowcap grove in lush and wet caves, a pale mat on plain stone and a root tangle within 28 blocks of the
top of a forest. About one chunk in five has one, and every chunk of a lush cave. None is laid where anything is built.
They come with land that is new; with the server setting `caveGardensInOldLand` a chunk from before gets its own when it next
loads, once, unless it is claimed.

`neoforge/wild/CaveMeals` has what is eaten there, all with an empty hand. A plant-eater bites a garden down to **Grazed
Ground**, which is green again in two days. A mouth that bites or a body that digs opens a **Grub Nest**, which fills
again in one. A Den's Gatherers do both. Wild herds do too, with `mobGriefing` on and never on claimed land.

### Life in the caves

`more_caves.json` adds five kinds. How they live goes by the niche's id, as in the sea (`core/wild/DeepLife`,
`neoforge/wild/DeepLives`). In the cave context `min_depth` is how high the room over the floor is.

| Niche | Eats | How it lives |
| --- | --- | --- |
| `mat_grazers` | plants | Herds that eat a garden bare, then walk to the next one within 64 blocks |
| `grub_diggers` | meat | Dig at Grub Nests, hunt nobody, and flee into cracks, where what chases them gives up |
| `ceiling_droppers` | meat | Hang from the roof (`RoofGoal`). When something walks under, grit falls for half a second and then they do |
| `blind_hunters` | meat | No eyes. They hear a sprint from 16 blocks, a walk from 8, and neither a crouch nor someone who stands still (`HerdRhythm.notices`), and lose whoever they are after when it has been quiet for 3 seconds |
| `roof_gliders` | either | In halls 8 high or more. They hang, glide down across the hall, and flap up to another place |

Meat-eaters of the caves are as bold as others are at night, at any hour. Those with eyes notice a player who glows, or
who stands in light of 8 or more, from twice as far. Monsters go only by a glow, as they do everywhere.

### The giant and the apex of the caves

A roaming giant that would come where the player is in a cave comes up as a **Burrowing Giant** in a hall 8 high, 20 to 56
blocks away and within 16 up or down (`Giants.spawnInCave`, `Giants.hall`, numbers in `core/progress/GiantRules`). Every 25
seconds or so it sinks into the floor, and a mound and a rumble run to another hall within 40 blocks, where it comes up
(`Giants.UnderGoal`). From half health it goes under in a fight too, where a giant on land throws earth: it follows whoever
stays far off and comes up beneath them, after the ground there has shaken for 16 ticks. It digs through anything the ground
made, and stops at anything people have laid: then it comes up beside that and shakes everyone within 12 blocks off what was
laid. Stopped twice in a row, it stays above ground and throws earth until it has struck someone. It has 230 health where a giant on land has 300.

The **Nightbellow** (`apex/caves.json`) is the apex of the lush and the dripstone caves. A lair map leads there whoever was
born underground before any other land, and others only if they see in the dark. The map marks the spot, and a message gives
the height of the floor, which follows from the biomes. Its lair is a hall hollowed out of the rock (`HallArena`): 14 blocks
out, 6 to 9 high, dry, with six pillars up to the roof, four ways in, and a crack across the floor 2 wide and 3 deep, which
people can hide in and walk out of. Columns that are claimed or built on stay as they are. It has the numbers of every other
apex. It rakes, crunches, brings stones down off the roof and charges, and a pillar stuns it. Below a third of its health its roar comes
first: everyone within 24 blocks gets Minecraft's Darkness for 5 seconds, and then it charges and brings down the roof. While
anyone has Darkness, from whatever source, a body's own glow lifts nothing and Echo is quiet. Eyes made for the dark see on.
Whoever can't see it goes by its eyes, which stay lit through the Darkness and turn red as its aim locks, and by a bellow that
rises until then. The drawn signs of a boss's moves show through any Darkness too (`ApexFxClient`).

### Burrowing

A body with claws that dig (the Dig ability) tunnels through soft ground while its player holds the Burrow key, B
(`core/dwell/BurrowRules`, `neoforge/dwell/Burrowing`): earth, sand, gravel, clay, mud and moss (block tag
`primordia:burrows`), a block each half second. Looking up or down more than 30 degrees slopes the tunnel, and looking at your
feet digs straight down. It is as wide and as tall as its digger, or as the largest of the pack close behind, up to 2 wide and 3
high. Nothing drops, and sand or gravel over it is packed so that it holds. As with the boring wagon it stops at stone, at
water and lava, 3 blocks short of anything built, and at somebody else's land.

## Gliders

A niche with `"context": "air"` spawns on perches: leaves, or a ledge with an 8-block drop beside it (add
`"perch": true` to its `where`). Its species always has a gliding part (a wing membrane is added if the body
lacks one). Every one to two minutes a glider takes a bout. From a perch it glides down to a lower landing up to
40 blocks away; from the ground it flaps back up to the nearest perch within 12 blocks. In the Nether, a glider
near lava rides the heat 8 blocks up, circles for 15 seconds and then glides down. A plant-eating glider that
sees a player within 10 blocks takes off early, away from the player. Gliders still sleep and gather with the
daily rhythm. The shipped gliders: cliff gliders in plains, savanna, desert and badlands, canopy gliders in
forests, taiga and jungle, peak gliders on snowy mountains above y 120, and thermal gliders in the Nether
wastes and the soul sand and basalt biomes.

## Species variety

A niche with no original species gets a species of its own in each biome, built on one of its `plans`. Its
`diet` and `abilities` are honoured too: up to 24 designs are tried for one that fits, and failing that its mouths
are swapped for a wild mouth of the right diet. The `more_<habitat>.json` merge files add 19 such niches across
the overworld and Nether habitats (diggers, striders, scavengers, bark crawlers, den stalkers, river brutes,
snow hoppers, mud tanks, shell tanks, ember skitters and more).

### Newcomers: new species for old worlds

A world's species are drawn from its seed each time, from the parts there were when it was begun (`WildPool`, `WildLooks`), so a new
part can't go to the species a world has. Sky, 1 Jan 2027, asked for the new mouths and wings in old worlds all the same. They come on
**newcomers**: whole new species beside the old ones, which stay as they were. The eight `newcomers_<land>.json` files add one niche to each
land whose fossils hold a new part, the same lands where the species of new worlds wear it:

| Land | Newcomers | Part |
| --- | --- | --- |
| River | Bill dabblers | Duck bill |
| Beach | Sand probers | Long bill |
| Swamp | Wide gapers | Wide gape |
| Desert | Horn bills | Horned beak |
| Jungle | Stag jaws | Stag jaws |
| Birch forest | Bark sippers | Tube snout |
| Windswept hills | Great wings | Great wings |
| Flowers | Flower wings | Insect wings |

The four `newshapes_<land>.json` files do the same for the body shapes of 0.50.0 (`BodyPlan`, `docs/creature-graphics.md`), with `"since": 3` and
one plan each, so worlds begun before it meet them too:

| Land | Newcomers | Shape |
| --- | --- | --- |
| Desert and badlands | Tail raisers | Stinger |
| Jungle | Tall standers | Rearer |
| Plains and savanna | Hump backs | Humpback |
| Forest and taiga | Two-leg tyrants | Tyrant |

- **`"since": 2`** on the niche makes its species the way number 2 of `WildLooks` says (with lands, and the parts of 0.49.0) in every world,
  whenever it was begun. `body.parts` is then asked of the draw like a diet: up to 24 designs are tried for one that wears it.
- **To add more** (parts, or bodies with a `WildLooks` number of their own): write a merge file with a niche `id` no habitat has and `since` that number.
  Never change the `id`, `plans`, `diet`, `parts` or `since` of one that is out, for worlds have its species; how often and when it comes may change.
- **Nothing that picks by number may count them** (`Niche.newcomer()`): the friends an apex asks for, the sea's and caves' free tribes,
  far shoals, the four original species and old planets' life all leave them out.

### Species that belong to their land

In a world begun since 0.46, a home-world species is made for the land its biome is (`core/wild/Land`): grass, forest,
dark forest, desert, jungle, snow, swamp, shore or hills. The land weights the draw and never fixes it, so every species
still comes from the seed and no two worlds match:

- **Kind of animal.** Each body plan has two sculpted bodies of different kinds (a scaled grazer and a woolly one). The
  land says how likely each kind is: snow has furred mammals and birds and nothing cold-blooded, a desert mostly reptiles
  and insects, a swamp amphibians first, a jungle all five. The plans a land has no body for come last in its order, and a
  niche with several plans takes the one that suits the land most often.
- **Mouth and legs** that belong on that kind (a beak on a bird), taken only from the biome's own parts.
- **Coat.** One of the land's six coats, a shade its own, in place of the cold or hot tint.
- **Size.** Some species are small ones (0.55 to 0.8 of the size drawn): half of a shore's, a sixth of the snow's.

**No wild species is bigger than the size limit of 3 blocks long, 2 wide and 2 tall, and none is made bigger than it was
drawn.** Sky's rule (30 Dec 2026): the big animals of a world are its giants and apexes, and a wild species as big as they
are would take the menace out of them. It also keeps every species the size tribes, cities and packs are built for.

Before 0.46 about 85% of species wore their plan's mammal body, because the starter mouth and legs suit a mammal.

A world begun before 0.46 keeps its species exactly as they were: their looks come from the seed each time, so the way
they are made is world data (`primordia_wild_looks`, settled as the overworld first opens). The Nether, the planets, the
sea and caves have looks of their own and no land. `WildLandTests` counts what each land comes to hold.

Within a species, each herd wears one of six colour morphs (plain, warm, cool, dusky, olive and a rare dark one),
and each animal is a shade lighter or darker. The morph is a tint over the species' paint, synced to clients and
saved with the creature; wild creatures from older saves get one when they load.

