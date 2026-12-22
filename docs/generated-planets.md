# Generated planets

How a planet nobody wrote gets its land, its colours, and its rocks and plants, and how a dull one is thrown back.
[Runtime planets](runtime-planets.md) covers how the finished planet joins a running world.

```
number + climate + neighbours ── PlanetRoller ──> RolledPlanet ── recipe() ──> PlanetRecipe ──> the world
                                     ^    |
                                     └── PlanetScore: dull, or a near planet's twin? roll again
```

`core/planetgen` and `core/terrain` have no Minecraft imports. The world makes the ground from the same functions the
roller judged, so a planet can be judged, and tested, with no world running.

## The parts

| Piece | What it does |
|---|---|
| `PlanetLooks` | The 32 looks, eight kinds of world with four looks to a kind, and four rare ones. Each is a short recipe with a range for every number |
| `Draft` | What a look writes itself on. Rolls each number near the one the look gives |
| `PlanetRoller` | `roll(seed, climate, near, turn)`: up to 12 tries, keeping the first with no fault |
| `PlanetScore` | Measures the ground round the landing pads and names what is wrong with it |
| `Land` | The plain ground of a rolled planet: swells, hills, ranges, steps |
| `Dressing`, `DressingField` | Patches, cliffs, bands of rock, and which rock or plant stands where |
| `Region` | A part of a planet with its own ground, rocks, plants, sky and fog, and where it lies |
| `ThingShapes` | The thirteen shapes of rocks and plants, block by block |
| `PlanetSites`, `Site`, `SiteShapes` (`core/galaxy`) | What was left there to be found: where, which kind, and its blocks |
| `PlanetDresser` (`neoforge/worldgen`) | Lays all of it in a chunk, from the `stamp_paint` feature |

`land`, `set` (stamps at chosen spots), `dressing` and `regions` are optional parts of a terrain script, so they are saved with a
planet's recipe, and a recipe or data file without them loads as it did.

## Regions

Every look has two regions beside its own ground: Palm isles has beaches, jungle and volcano slopes. A look writes one
with `Draft.region`, giving it a palette, an air to lean towards, where it lies, and its patches, rocks and plants.

- **Where.** Any mix of: in patches a few minutes' walk wide, above or below a height, round a layer's stamps, or over
  the whole field a layer stands in. The first region that holds a spot wins, and the look's own ground is the rest.
- **Shared.** A region that lies in patches anywhere, tied to no height or layer, is in a pool. When a planet is rolled,
  each such region of its look is, two times in three, one from another look with the same air that suits the climate
  (`PlanetRoller.mix`, `Draft.borrow`). It takes the planet's sea, cliffs and air. Anomalies keep their own.
- **What changes.** The ground's blocks, the cliffs' bands, rocks, plants, sky, fog and water. Stamps swap the planet's
  own colours for the region's (`Region.swaps`). The shape of the land and the creatures do not change.
- **Adding or changing one moves nothing else.** A region's rolls are its own, so the ground outside it stays the same.
- **Biomes.** The game sees a region as a biome: `rolled_mycel` is the planet's own ground, `rolled_mycel_2` and
  `rolled_mycel_3` its regions (`RegionBiomes`). The three files differ in nothing, and all are in the family's tag, so
  one set of species lives in all of them. A client is told each one's colours on arrival.
- **A planet saved before there were regions has none**, and stays one biome all over.

## Creatures

A living planet's species are its own (`PlanetNatives`). Each region with enough dry land has a plant eater that comes in
herds and a hunter that comes in twos and threes and lives off it; a sea has a swimmer. A planet with one kind of ground has
two plant eaters. The recipe's life keeps the regions that have creatures as `homes`, and the biome a creature spawns in says
which region it is, so nothing turns up outside its home. A region under 4% of the planet shares the first home's creatures.

- **Bodies.** On land every species is an `AlienBody`: a crested strider (walker), an ape, a monkey, a mask stag
  (centaur), a lantern pod on six stilts (harvester), a hooded rearer, a shell hauler and a sabre prowler, none of which
  live on the home planet. Each wears a sculpted body (`BodyKit`, a body part named `kit_<body>` drawn by
  `tools/art/redesign/alien_bodies.py`) in place of the seven plain boxes: its own head, torso, neck and tail, painted as
  one skin, riding the same rig. Bones named `altA0_`, `altA1_` are crests and horns of which a species has one, and
  `meat_` or `plant_` bones follow its diet, so two species on one body differ. They are sound but may be larger than a
  player's creature (`WildDesigns.sound`). Never add one to `BodyPlan.ALL`: that list deals out the home planet's species.
- **Parts.** A creature is composed whole, not dealt from everything there is. Each body lists the legs, arms, mouths and
  eyes that look right on it (`AlienBody.Looks`), at the size that fits its face, and wears one standout piece at most:
  one from its list, or about one time in three its planet family's. Look at a body with every part you add to its list.
- **Alien parts** (`tools/art/redesign/alien.py`) have the unlock type `alien`: no fossil, chest or home creature has them.
  Befriending or hunting a creature that wears one teaches it, and the journal leaves it out until then.
- **Colour.** `Coats` holds twelve hand-picked sets of hide, belly and marks. A planet's species share them out, none
  alike, each one that shows up on its region's ground. Their patterns are calm ones ("calm", "calm_gradient"): soft
  shading, no hide texture and a clean belly line. `GroundTints` holds the blocks' colours: add a block there when you add
  it to a look (a test fails if you forget).
- **Gravity.** Below 0.55 the plans are tall ones and legs grow long and thin; above 1.05 they are low and broad.
- **The Survey Lens**, used on nothing, names a region with a species you haven't surveyed.

A recipe with no `homes` is from before this. Its two to four species are the habitat's and live all over it, as they did.

## Sites

Something was left on most planets for players to come upon: a **find** (code calls them sites). There are eighteen
kinds, and a planet has one to three of them, so the fifth planet still shows something new (planets brief P3).

| Kind | What it is | Does something |
| --- | --- | --- |
| `stones` | A ring of standing stones about an altar | |
| `hall` | A roofless hall with its columns up | |
| `wreck` | A crashed ship, nose down | |
| `vault` | A stair down to a sealed room | |
| `bones` | Giant bones you can walk in under | |
| `tower` | A broken tower with its light burning | |
| `observatory` | A cracked dome, a brass ring and a sight glass | Charts one star the team hasn't, within a level-4 hop |
| `well` | A shaft twenty deep, a stair round it, water or magma at its foot | |
| `garden` | A walled garden gone wild | Gives the team 4 seeds of a plant the planet has nowhere else |
| `idol` | A head four storeys tall, sunk to its chin; in at the left eye | |
| `causeway` | 120 blocks of road on arches, ending in the air | |
| `beacon` | A pillar with a cold lamp (player-facing: **lamp pillar**) | Lit with a fire, shows the team the planet's other finds for a day |
| `mine` | A head frame, a sloping adit and a gallery showing the planet's ore | |
| `ring` | A sunk fighting ring with seats | Stepping in wakes a champion; beating it pays everyone in the ring |
| `ice_tomb` | A creature in clear ice, or amber on a hot world | The Survey Lens reads it into the journal |
| `archive` | Rows of stone tablets, one still whole | Names a star where a people lives, or one the team has never been to |
| `dock` | A quay on a shore, a hull sunk beside it (only on a sea) | |
| `probe` | A small lander on four legs, its lamp still lit | |

- **Dealt, not rolled.** `PlanetSites.cards` deals the kinds like cards. Planets are counted out from home, nearest
  star first (`Galaxy.deal`), and each takes the next one to three cards (`PlanetSites.wanted`, from its place alone:
  one at half the places, two at three in ten, three at one in five). The deck of eighteen is reshuffled every round
  so the same few don't keep coming back together, and the shuffle keeps any 15 cards in a row of different kinds.
  So the planets a pilot meets one after another don't repeat a find, and five neighbouring stars with nine or more
  finds between them show nine kinds or more (`GalaxyTests`). A card that can't be placed (no level ground, a dock
  with no sea) is lost, never swapped, so the deal stays as it was counted.
- **Rolled once and kept.** `PlanetSites.roll` runs after the rest of the planet, on numbers of its own, so it moves
  nothing else. The recipe keeps its `sites`, and a planet from before there were any has none. A planet landed on
  before P3 keeps its three to five of the first six kinds as they were: nothing rolls a kept recipe's sites again.
  Planets nobody has landed on are worked out afresh each time, so they get the new deal.
- **Where.** On level, dry ground 110 blocks or more from a landing pad and up to 760 from the middle, 200 apart, away
  from the apex, and in different regions where it can be. A long kind (the causeway) is judged along its length,
  and covers a strip, not a circle (`Site.covers`). A dock wants a shore: its quay just above the sea, deep water to
  its east.
- **What of.** One people built all of a planet's ruins, in blocks its ground has none of (`PlanetSites.builders`).
- **From orbit** the scan counts a planet's finds as signals ("2 signals"), never what they are.
- **Finding one** writes it in the journal's Planets tab, tells one of three lines, and pays DNA once to each player.
  Finding all of them pays again (`SurveyRules.SITE_DNA`, `ALL_SITES_DNA`). With fewer a planet, all is an evening.
- **The Survey Lens** points to the nearest you haven't found: used while crouching, or on a planet with no life, or one
  whose species and apex you are done with.
- **The chest** holds nothing itself. Opening it gives each player their own share, once, rolled from the loot table
  `primordia:chests/site_<kind>` with a seed of planet, find and player (`FindRules.shareSeed`): no race to the chest,
  and nothing to roll again. A data pack can change the table. Keep it small: a find, not a mine. Taking a share
  changes no block, so it holds no chunk; the share is kept with the player's firsts (`loot:<n>`).
- **Finds that act** (`FindRules`, game side `voyage/Finds`). The observatory, garden, lamp pillar and archive are
  worked by right-clicking their block (`primordia:find`, never broken in survival, passed over by the Shaper and by
  colony ground). The ring wakes as a team steps onto its floor; the ice tomb takes the lens. Using one is the
  team's (a town, or a player with none), once, kept in `Voyage.Data` as `used:<n>`: a second team is never left
  with a spent find.
  - The **ring** wakes for one team at a time and never while another team's fight is on. Its champion is one of
    the planet's own species (its hunter, or one that lived there once), made an alpha, kept to the ring. Beating it
    pays 80 DNA to everyone in the ring, once each, and the ring sleeps for their teams from then on. A fight nobody
    of its team stands in for 30 seconds ends, and a restart ends it too.
  - The **lamp pillar** burns for the team that lit it for a day, and shows its members a beam over each of the
    planet's other finds (`FindMarkers`).
  - The **ice tomb**'s creature is designed like the planet's species but numbered from 90 (`FindRules.EXTINCT`), so
    it never meets a living one. The reader gets the journal line; the team gets a species' DNA once.
- **A new kind** is a constant in `Site.Kind`, a card in the deck (every kind is), a shape in `SiteShapes` with one
  chest (and one `USE` block if it is worked by hand), a loot table, and its lang lines
  (`primordia.msg.voyage.life.site.<kind>` with `.1` to `.3`, and the journal's `site_<kind>`).
- **Pictures.** `./gradlew runGameTestServer -PplanetSamples=sites` builds one of every kind and saves the ground round
  it for `tools/planet-samples/Render.java`.

## Anomalies

One planet in 24, and at most one round a star, is an anomaly: Candy hills, Monolith plain, Lantern dark or Hive world.
They are looks like any other, of the kind "Anomaly", which is what a pilot reads from orbit. They are left out of the
deck the rest are dealt from.

## Made alive by a colony

Terraforming ([Colonies](colonies.md)) has to work on every look, however strange its ground.

- **Its own ground turns.** On a generated planet, whatever its recipe lays as ground turns to soil and grass
  (`PlanetLevel.ownGround`), beside the blocks that turn anywhere. Its rocks' and plants' blocks stay.
- **Regions stay.** Each has a landscape of its own at every level (`TerraLook.at(level, region)`). Nothing that counts
  in a food web may be a level's cover, or the ground would fill a colony's row by itself.
- **The kind says what it becomes.** Volcanoes, dunes and badlands turn as hot worlds do and start too hot, so they want
  coolers. A planet saved before there were regions goes on as it began.
- **No free metal.** A look's blocks are never ore, raw metal or anything else worth mining a planet flat for.

## What makes a planet pass

| Fault | Limit |
|---|---|
| flat | less than 35 blocks from its low ground to its high ground |
| gentle | less than 13 blocks of rise in an average 64-block square |
| one block | one block covers more than 72% of its dry ground |
| all sea | more than 80% under the sea |
| bare | less than one rock or plant to three chunks |
| nothing in sight | from some pad, nothing within 170 blocks stands 6 degrees over the horizon |
| one region | one region covers more than 85% of the dry ground inside the edge |

A twin is a planet too like one of those in `near`: the same kind and look, whatever its colours, or enough of the
rest. Roll a star's planets in order, giving each the ones before it. The same inputs always make the same planet.

`turn` is the star's place in an order that keeps neighbours together. Looks are dealt round it like cards, so a look
comes back only some stars later and in other colours, and no star needs to know another's planets. About 65 ms a planet with its re-rolls,
so not all of a galaxy at once on the server thread.

## Landing pads

Three pads, at the same spots on every planet: level, above any sea, and with no rock or plant on or over them. Each
has a landmark of the look's own kind (a butte, a sea stack, a volcano) standing 60 to 130 blocks off.

## Rules for adding to it

- **A new idea is a new look, not a wider range.** Two planets of one look are close relations.
- **No air, no life.** A look without air has no water, and only shapes that are rock or bone (`Shape.lifeless`).
- **Everything stays in its own chunk.** A tree over a chunk's edge is built by both chunks, each its own part. So
  where it stands must come from the planet's numbers and its generator, never from blocks already placed: a pruned
  chunk is made again beside neighbours that are not.
- **No thing reaches further than `Thing.REACH`** from its foot. `planetTests` checks every shape at its largest.
- The looks are code. The galaxy design wants them as data files so a server owner can add some; every part of a look
  is already plain data by the time it is rolled, so that is a loader and a file format, not a redesign.

## Not done here

Sky, ores, creatures and landing are in [Runtime planets](runtime-planets.md). A rolled planet's biome is picked by what
lives there (`rolled_mycel`, `rolled_barren`), not by its kind. A feature added for every rolled planet has to be added to
all 21 `rolled_*` biomes.

## Looking at them

```
./gradlew planetTests                              # the rules above, in seconds
./gradlew runGameTestServer -PplanetSamples=50     # real chunks of 50 fresh planets, about 45 seconds each
./gradlew runGameTestServer -PplanetSamples=looks  # one planet of every look
./gradlew runGameTestServer -PplanetSamples=sites  # one of every kind of site
java tools/planet-samples/Render.java build/planet-samples <textures> build/planet-samples/pictures
```

`<textures>` is `assets/minecraft/textures/block` out of the game's client jar. The last command draws each planet from
its first pad, from the air and out of the middle of each region, and all of them on sheets.
