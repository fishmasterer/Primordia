# Planet tools: changing a planet from the ship

Tools on the ship's belt that work on the planet below. They are belt tools like any other (`ShipPart`, `BeltRules`,
`ShipTools`): the pilot or the operator uses them, and they cost energy.

## Air, heat and water

| Tool | Gauge | What is seen |
| --- | --- | --- |
| Cloud seeder | air up | clouds gather and it rains for a minute |
| Vaporiser | air down | a shimmer, and the clouds burn off |
| Ember strike | heat up | 14 small meteors fall and glow |
| Frost comet | heat down | an ice comet breaks up into snow |
| Rain bringer | water up | dark clouds, thunder and a downpour |
| Dry wind | water down | dust blown over the land, all one way |

The rules are in `Climate` (`Push`, `pushed`, `refusal`), the world side in `ClimateTools`.

- One use moves the gauge 4, which is two dawns of one device, and takes 0.8 energy. On its way to 50 a push stops there.
- A team can push each gauge of each planet once a day. The day is the world's, so it is free again at dawn. It is saved with
  the climate (`Pushes`, in `primordia_voyage` v6). A crew member with no town pushes for the ship owner's town.
- Tools push, living things hold. A push doesn't reset the days counted without life, so a planet pushed past what its rows
  hold slips back as it does with devices.
- While another team has a colony on the planet, a push away from 50 is refused, as it would undo their work. In a war with
  every such team, and with someone of each online, it goes through.
- A push that lowers the planet's level is a deed empires hear of (`EmpireDeeds.WORLD_LOWERED`), whoever lives there.
- They open at rank 3. A Builder or Warden empire that likes your town (standing 20) sells each one's licence sooner, for 32
  credits, under Ship tools in its Shipyard. The tool still costs its items at the pad.
- The show is particles and sound only: no block changes and nothing is hurt.
- What water does to a planet (rain, dry grass, floods, the sea in new land) is in `docs/colonies.md`, "Water".

## Peoples and creatures

| Spore's tool and badges | Ours, opened by | What it does here |
| --- | --- | --- |
| Mini Happy Ray, Happy Ray, Super Happy Ray (Diplomat or Economist 2, 3, 4) | Small cheer ray, Cheer ray, Grand cheer ray: Common cause or Spice runner 1, 2, 3 | standing +3, +6, +12 with the people of a post, city or camp within 64 blocks |
| Fireworks (Missionista 2 or Traveler 2) | Fireworks: Hired hand 1 or Stargazer 1 | standing +3, and a show; rays and fireworks share one cap of 50, and a people enjoys each of them twice a day from one town |
| Crop Circles (Zoologist 1 or Traveler 1) | Crop circler: Naturalist 1 or Stargazer 1 | rings of light; a city gathers, looks for 30 s, then runs. No block changes |
| Mind Erase, for a city and for a planet (Brain Surgeon or Cleaner 1, 3) | Mind wipe, World mind wipe: Maker of peoples or Beam me up 1, 2 | thefts, abductions and frights are forgotten; never a war, a kill or a bomb |
| Supersizer (Zoologist 4 or Eco Hero 4) | Enlarger: Naturalist 2 or Groundbreaker 2 | a wild creature becomes a giant |
| Species Eradicator (Cleaner 3 or Missionista 4) | Species ender: Beam me up 2 or Hired hand 2 | that species is gone from the planet, and empires hear (`species_ended`) |
| Creature Tweaker, Creature Creator (Traveler 2 or Cleaner 3) | Species shaper, Species maker: Stargazer 1 or Beam me up 2 | the creature editor opens; the new species is the pilot's, and up to 5 go to the hold |

Spore's five badge levels are our three tiers: 1 and 2 are tier 1, 3 and 4 are tier 2, 5 is tier 3 (`ToolBadges`). Its badges are
ours by what they count: Diplomat is `alliance`, Economist `spice_sold`, Missionista `job_done`, Traveler `star_charted`,
Zoologist `species_surveyed`, Brain Surgeon `people_raised`, Cleaner `creature_lifted`, Eco Hero `world_raised`.

**For many players.** Cheer and forgetting are a town's, not a pilot's. A planet holds one enlarged giant at a time and makes one a
day. The Enlarger and the two that make a species don't work within reach of another town's colony. A planet that keeps 48 brought
creatures, or 12 of that species, has no room for a giant; made creatures set down off their own world count toward the same caps
(`Sanctuary`). The Species ender doesn't work on a planet where another town has a colony, on a sanctuary, on any planet of the home star,
nor on a species another town set down there (`SetDown` in the voyage data); Wardens never forget it. No tool works on a people's own or
another player's creatures.

**Making a species** (`SpeciesMaking`, `CreatureTools`). The shaper works on the creature looked at, of a species its pilot has met,
or else on the last one lifted aboard; the maker on a bare body. The server keeps what was opened and checks the result like any
save: parts found, or that the species already had, and the pilot's complexity cap. Wild species can be larger than a player's
creatures may be; one made from them may be as large, no larger. It costs no DNA, as in Spore, and takes the tool's energy when it is saved.
The new species has its own id, counts as met by its maker, and as many go to the hold as fit, up to 5 (ours: Spore's hold always has room).

The cheer values, the two a day, the 64 blocks and the energy are our numbers.

## The World breaker

Spore's Planet Buster (`WorldBreaking`, `WorldBreaker`). Spore's needs Conqueror 5 or Colonist 5 and each shot is bought for 5,000,000
sporebucks. Ours is a belt tool opened by Stood your ground 3 or Founder 3, and each shot takes a Breaker charge from the ship's
bay, sold by any empire's Shipyard for 16,000 (Spore's price by `EmpireRules.fromSpore`) to a pilot who may fit the tool.

- It is mounted on a Hardpoint, which it takes before any gun does; without one free it doesn't fire (ours).
- While it charges it takes all the ship's power (ours): Weapons get as many pips as they hold and every other system none. The pilot's own
  sharing comes back when it ends.
- Fired in space: the pilot looks at a planet within 400 blocks and holds use for 10 seconds, the ship within 8 blocks of where it
  began. The beam is seen, and the sound and news of it reach everyone in the star system. Losing any hull stops it, and the charge is kept.
- The planet leaves the map, the Deep and every list of places to go; rubble stays where it was, and a belt if the star had none. Its
  dimension's files are kept on disk. Its peoples, sickness, climate, landing beacons and jobs go. If an empire lived on it, nobody
  holds the star afterwards, and no empire settles there again.
- Every empire the town has met with a star within 44 of it (Spore: 10 parsecs) feels `used_great_weapon`.

**For many players** (ours). It is refused, with the reason said, on: the home system and the story's planets; a planet with anybody's
colony, claim or sanctuary, the pilot's own too; one where any player ever placed, broke or shaped anything, or that was kept before
this was watched for; one where anybody is, logged out or left a ship; a star another town holds; one an empire holds, unless the
town is at war with it and nothing of another town's stands in the way (`StarWars.barred`); one where an adventure's site is up; and one another town has a job on. The
server option `worldBreaker` turns it off.

## The marks tools and weapons leave

In Spore every tool carries twelve numbers: what a hit does to the planet's air, water and heat, for each of four things it can
hit. Ours do too (`SideEffect`, on each `ShipPart` as `sideEffect()`), in points of a gauge:

| Tool | Ground | Sea | A creature or ship | The air |
| --- | --- | --- | --- | --- |
| Pulse cannon 0.003, Beam 0.004, Seeker 0.015, Ground bomb 0.02 | heat up, air down by half that | heat up, water down | heat up by half | heat up by half |
| Ember strike 0.25 | heat up | water down | none | heat up |
| Frost comet 0.25 | heat down | water up (ice) | none | heat down |
| A ship shot down | heat up 0.1, air down 0.05 | water down 0.1 | none | air down 0.05 |
| Every other tool, and the Static lance, which only takes a ship's power | none | none | none | none |

- Marks add up through the day (`Marks`, saved with the climate) and whole points are laid on the gauges at dawn, before the
  devices work. What is left over waits. The Outpost screen's planet tab says what the last dawn brought.
- A team moves a gauge 2 points a day at most, counting both ways. All teams together move one 4 at
  most. Spore has no such limits; ours are there for shared worlds.
- Where another team has a colony, no mark or push brings the water past 85, where shores flood. That holds in a war too.
- While another team's colony there is spared (as for a push, above), no mark moves a gauge away from 50.
- Only a player's shots and kills count, so a fight nobody is at changes nothing.
- If the marks lower the planet's level, each team that made them has done `EmpireDeeds.WORLD_LOWERED`.

## Shaping the ground

Two tools move the planet's own blocks, both from rank 3. The brush, the channel and the budget are in `Sculpt` (pure), the
world side in `Sculpting`, and the see-through picture of what will change in `client/SculptGhost`, which goes by `Sculpt` too.

- **Shaper**: hold use. It works a disc under the ship, 3 blocks out at rank 3 and one more a rank up to 9. Its modes are
  raise, lower, level (to the ground right under the ship when use went down) and smooth. Each mode counts as one step of the
  scroll wheel or a bumper, so scrolling on past them reaches the next tool, and a number key always does.
- Raising and lowering work the rim less often than the middle, which leaves a hill or a bowl.
- **River line**: use at one end, then at the other, 4 to 64 blocks away. The channel is 3 wide, 5 from rank 6, and 2 deep. If
  either end is at the sea or under it, the sea fills it at its own height. If not, a spring at the higher end does, and the water
  steps down with the land. It cuts at most 12 blocks deep through a hill. All of a river may be dug or none of it is. It is dug while
  whoever drew it stays aboard. On a world with no sea it is water, and where water boils away there is none.
- A column keeps its own top block, with the planet's rock put under it. Land that goes under the sea's height floods with the
  planet's fluid, and land that rises pushes it out. Ore is never dug away.

**What no ship may shape** (`Sculpt.Refusal`): a column anybody placed or broke a block on, with a block entity in it, or with anything but bare
ground on top; land another team claimed; within 48 blocks of another team's colony; your own colony's plots; near a Waymark, Trade
Post or nest; anything the game generated; bedrock; and where somebody stands. Off a planet only your own claims may be shaped.
The server option `shipSculpting` turns it all off. At home nothing remembers who placed a block, so dirt or stone you placed
on your own claim counts as ground there.

**What flows**: water and lava run on by themselves, so none is let in or set down within 8 blocks (12 for lava) of ground that is or may be
somebody else's: land another team claimed, or a column anybody touched outside your own claims, whoever it was. At home that is all
land you haven't claimed. Near it the Shaper still moves dry ground, but not under the sea's height nor beside standing fluid, and no
river is dug at all. The Shaper asks this once a pass, for its whole disc.

**Budget**: a player changes 10 columns a tick (200 a second) at most, over all tools and ships, and all sculpting together
takes at most 3 ms a tick, besides the column it is on. Ten columns cost a hundredth of a unit of energy.

**What stays**: these are a player's changes, so a prune keeps the chunk (`PlanetChanges`). Each column is also marked in
`turned_ground` (v2) as `used`, so the planet's level never turns it, and as `shaped`, so a ship may shape it again. Placing or
breaking a block there clears `shaped`, and then it is somebody's.

A town's Shaper's Hall shapes ground at home by the same code (`Sculpting.Crew`): `docs/landshaping.md`.

## Colouring

**The Tinter** (from rank 3) paints the biome of the land under the ship, from the ground to the sky: its grass, leaves, water, sky and fog
follow, and so do the planet's own wild creatures. The world side is `Tinting`.

- It paints squares of 4 by 4 blocks, which is how finely the game keeps biomes, over the same disc as the Shaper, with the same
  refusals, option and budget. A square is refused if any of its 16 columns is. It moves no block.
- The scroll wheel or a bumper goes through what it may paint, the planet's own first (which takes paint off), then the biomes of every
  level the planet has reached (`TerraLook.allowed`). A Barren planet allows none, and it does nothing off a planet.
- Paint is kept in the chunk (`painted_biomes`, v1) and laid over whatever `TerraChunks` makes of the air, so a new level leaves it. It
  marks the chunk as changed, so a prune keeps it. If the planet falls a level, paint stays.
- `TerraChunks.nativeBiome`, which wild creatures go by, gives the painted biome where there is one. `firstBiome` gives what the spot
  had to begin with. The overworld's own animals and monsters still never spawn on a planet by themselves, painted or not.

**Sky and water** (`PlanetTint`): on a Living planet where only your team has colonies, the Outpost screen has a Colours tab with three
sliders, for the hue of the sky, the hue of the water and how strong both are. Everyone there sees them. The choice is saved with the climate (`Tint`, in
`primordia_voyage` v8). It shows while the planet is Living and comes back if the planet does. It changes once a day at most, so nobody
can keep undoing a teammate's choice. If another team settles there later, the colours stay but nobody can change them, and the tab says why. The client lays them over its biomes' own colours and puts those back when it
leaves (`PlanetSkies.tint`). Seen from inside a ship's rooms, a planet still has its own sky.
