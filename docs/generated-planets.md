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
| `LandForm` | The one big shape that ground is bent into: a rift, a basin, a spine of peaks ([Land forms](#land-forms)) |
| `Dressing`, `DressingField` | Patches, cliffs, bands of rock, and which rock or plant stands where |
| `Region` | A part of a planet with its own ground, rocks, plants, sky and fog, and where it lies |
| `ThingShapes` | The thirteen shapes of rocks and plants, block by block |
| `PlanetSites`, `Site`, `SiteShapes` (`core/galaxy`) | What was left there to be found: where, which kind, and its blocks |
| `PlanetDresser` (`neoforge/worldgen`) | Lays all of it in a chunk, from the `stamp_paint` feature |

`land`, `set` (stamps at chosen spots), `dressing` and `regions` are optional parts of a terrain script, so they are saved with a
planet's recipe, and a recipe or data file without them loads as it did.

## Land forms

The looks change a planet's blocks and stamps, not its shape. So on top of its swells and hills, a planet's ground is
bent into one big shape of nine (`LandForm`), each one feature large enough to see from the ship on the way down.

| Form | The ground | Its numbers (`a`, `b`, `c`) | Goes with |
|---|---|---|---|
| `plain` | swells, hills, ranges and steps, as every planet had before | none | every look |
| `continents` | two or three landmasses in a deep sea, 35 to 55% land, shelves at the shore | the sea's level, its depth, the cut that makes land | looks with a sea |
| `rift` | one canyon 60 to 110 deep and 40 to 90 wide winding right across, a flat floor, side gullies | depth, width, which way it runs | dry and hot looks, moons |
| `basin` | one crater 500 to 700 across: a rim range, a sunken floor, a central rise | width, depth, which way it lies from the pad on its rim | moons, volcano, ice |
| `shelves` | tableland and lowland split by one escarpment 50 to 80 high that wanders across, broken here and there by a ramp | height, which side is high, which way it runs | mesa, ice, forest |
| `spine` | one chain of peaks 110 to 150 high across the map, with two or three passes | height, width, which way it runs | cold, mild |
| `sinks` | level land full of round sinkholes 20 to 50 wide and about as deep; on a world with a sea the deepest hold water | radius, depth for its width, the sea's level | forest, dune, ice |
| `needles` | hundreds of flat-topped towers 40 to 90 high, in clusters, over a low floor | height, radius, how far apart | mesa, forest, moons |
| `maze` | flat upland cut by narrow winding slots 6 to 12 wide and 30 to 50 deep that break off, so the land between joins up | depth, width, how far apart | dune, mesa |

- **Dealt, not rolled.** Each look lists five forms (`Draft.forms`, in `PlanetLooks`) from those the table gives it,
  and takes them, with plain, in one order shared by all looks (`PlanetRoller.FORM_ORDER`). A planet is dealt a card
  by its place in the order a pilot meets planets (`Star.turn` and its place round the star), so planets side by side
  differ in shape, and the same look a few planets on always has another form. About one planet in five keeps plain
  ground. Two planets of one form round a star are twins, whatever their looks, and a twin by its form is dealt the
  next form. `PlanetVarietyTest` has the land line.
- **Its numbers are rolled on their own**, after the rest of the planet, so a planet dealt plain ground is the planet it
  would have been before there were forms. Heights are 1.4 times as tall under 0.55 gravity and 0.75 over 1.05.
- **Pads.** A form keeps clear of the three landing spots (`LandForm.LANDING`): a line threads between them, a basin
  puts one of them on its rim looking in, and pits, towers and slots stay 75 blocks off. `continents` runs one landmass
  through all three, so a team that lands apart can walk to each other.
- **Low ground.** On `rift`, `basin` and `shelves` the low ground is a region of its own where the look has one that
  fits: the one it keeps below a height, or else one of two lying in patches. It comes first, so it holds all of it.
- **Height.** Nothing digs below y -40 with the deepest stamp on top (the world's bottom layers are -64 to -59), or
  builds over 290. A deep form on a shallow look is made shallower, not lower.
- **Cost.** Each form reads at most two more noises a column; a planet with its re-rolls takes about a fifth longer.
- **Saved planets are untouched.** A recipe's `land` with no `form` is plain, and plain is never written, so a recipe
  reads and writes as it did. `upgradeSavedPlanets` never changes ground.
- **Not here:** caves, and land that hangs over land, want 3D density, not a height: [planet depth](planet-depth.md).
- **Names.** "Land form" is a code and docs word; a player reads a form's name from orbit once that read is in.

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

## Plant colours

No planet's grass is home's green by default. `PlanetPlants` holds sixteen hand-picked cards, each two kindred grasses and two
kindred leaves that go with them: teal under amber, gold under crimson, violet under rose. Two of the cards are greens, so a
green world is still met now and then.

- **Which card.** The star's name picks where to start, and each planet round it is five cards further on. No two planets
  of a star share a card. Of the card's two leaves, the planet's own ground takes the one that stands out more from its
  horizon.
- **Regions.** The first takes the card's other grass and leaves, the second the colours half way between.
- **Never saved.** The colours are worked out from the planet's address and fog, so a planet somebody has landed on, or
  one saved long ago, has them too. They change how its ground looks and not a block of it. Changing a card, or the
  number of cards, repaints planets people know.
- **What takes them.** Grass, ferns, vines and every leaf but a cherry's. Spruce and birch have one green everywhere in the
  game, and azalea leaves and moss have it in the picture; `PlanetLeaves` colours those on a generated planet only.
  A dead planet has a card as well, which shows once a colony brings it to life.
- **Where they are seen.** On the ground (`PlanetSkies`, from `PlanetAir`) and from a ship's windows (`Outlook`).
- **Left as they are.** The quiet world, which is as green as home on purpose, the overworld, and Hush and the other
  worlds made by hand.

`./gradlew runClient -Pshots=plants` takes pictures of every leaf and moss on three planets, then at home.

Six planets, a row each: the planet's own ground, then its two regions. From the renderer below, not the game.

![Plant colours on six planets](plant-colours.jpg)

## Creatures

A living planet's species are its own (`PlanetNatives`). This is what a fair planet has; see "Life in grades" for the
rest. Each region with enough dry land has a plant eater that comes in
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
- **The Survey Lens**, used on nothing, names a region with a species you haven't surveyed. Where all life comes out
  at night it says so by day.

A recipe with no `homes` is from before this. Its two to four species are the habitat's and live all over it, as they did.

## Life in grades

How much lives on a planet, and the odd ways it can (`PlanetNatives.of`, tested by `planetLifeTests`). A planet keeps
its species' ids whatever its grade: a rich one's extra species come after a fair one's.

| Grade | On each region with creatures | Herds near a player |
| --- | --- | --- |
| Poor | One small plant eater in twos and threes. One hunter on the whole planet, on half of them | 2 |
| Fair | A plant eater in twos to fives and a hunter | 4 |
| Rich | A small plant eater in fives to eights, a large one in twos and threes, a hunter, and a scavenger. One percher for the planet where its land form has cliffs | 7 |

| Ecology | What is different |
| --- | --- |
| Swarm | One tiny species in crowds of 20 to 24 that turn as one. No hunter |
| Garden | No animals. Three times the plants, and orange tulips and pitcher plants, which grow wild on no other planet and both count in a colony's food web (`PlanetGarden`, written into the recipe) |
| Night | Everything comes out at dusk with lamps for eyes and lights in its coat. By day it digs into the ground |
| Sea | Bare land. Three swimmers and a large one |

An ecology its ground can't hold (a sea world with no sea) is a plain one (`PlanetNatives.ecology`). Poor, rich, odd and
giant worlds each have a line in what a pilot reads from orbit; a fair one says nothing.

- **How many at once.** An area holds 24 wild creatures at most whatever the grade (12 on a poor planet), and the whole
  planet 36, however many teams are on it (`SpawnerRules.planetRoom`). A second team far from the first shares what is
  left. A swarm is no bigger than an area, so there is room for part of another.
- **Survey.** The Journal shows the true number of species. Finishing them pays 10 DNA for each, 50 at least, to each
  player.
- **Nests.** Herd nests grow only in the Overworld's biomes, so no generated planet has any, of any grade.
- **Colonies.** A planet's grade does not change the level it starts at (`TerraRules`): that is its climate and the rows
  of its food web. Wild creatures in colony land count towards its rows, so a rich planet fills its animal places sooner.

- **Planets kept from before.** A planet landed on before `runtime_planets` v4 was played as fair and plain with no
  giant, whatever its recipe had been dealt, and stays so (`SaveFormats.planetsKeepTheirLife`).

### The roaming giant

One living planet in ten has a giant (`character.giant`): its largest plant eater's body at a giant's size
(`GiantRules`). It walks a closed loop of 1,200 to 2,000 blocks in 24,000 ticks.

- **It is a number until somebody is near.** `GiantLoop` works the loop out from the recipe, and where it is from the
  game time, so everybody finds it in the same place. `PlanetGiants` puts it in the world when a player is within 128
  blocks and takes it out with none within 160. It is never saved.
- **It bends round held ground**: pads, finds, claims and colonies, with 12 blocks to spare. In a fight it lets go 48
  blocks from its loop or on the edge of held ground, so it can't be led into anybody's base.
- **It hunts nobody.** Hurt, it fights as any giant does and throws its riders off.
- **Feeding and riding.** Food a plant eater takes makes it know your whole team until it falls. An empty hand then
  climbs on, as many friends as like, and it carries them round its loop. It is not steered or tamed.
- **Falling.** Another walks the loop ten dawns later. The day it fell is the only thing kept (`Voyage.Data`,
  `GiantsFell`), and the new one knows nobody. Surveying it is a First for each player (60 DNA).
- **Tracks.** `PlanetDresser` presses its prints into the ground along the loop the recipe gives, in what lies under the
  surface. They don't move when a claim bends the loop.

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
- **Small tasks** (`FindTasks`, game side `voyage/FindWork`; `FindTaskGameTests`). Eight finds keep their chest shut to a player
  until something short is done. Trying the chest says what, and the compass shows where. It is done for whoever of the
  team is within 64 blocks, pays each 30 DNA once, and is kept with the player's firsts (`task:<n>`). One under way is in
  memory only: a restart or 30 seconds with nobody by begins it again. No block changes.

  | Find | Task |
  | --- | --- |
  | `stones` | Stand among them for 30 seconds while hunters come twice |
  | `hall` | Beat the alpha that sleeps by the chest |
  | `wreck`, `vault` | Pick up three lock pieces, or two key stones, 12 to 30 blocks out |
  | `bones` | Look at the skull, the ribs and the tail |
  | `causeway` | Run it from the ramp to the broken end in 34 seconds |
  | `probe` | Carry its core to your ship, your Landing Beacon or a pad. A blow makes you drop it; it is shared out where it is brought |
  | `mine` | Carry the last load up into daylight |

  Four are open, as getting there is the task, and give something besides: the `tower` shows the team the planet's finds for a
  day and lets you glide down, the `well` empties the hazard meter, the `idol` points to a find you don't know, and the
  `dock`'s sunk hull holds air to breathe. The well and the mine also give a few pieces of the planet's mineral.
- **A new kind** is a constant in `Site.Kind`, a card in the deck (every kind is), a shape in `SiteShapes` with one
  chest (and one `USE` block if it is worked by hand), a loot table, and its lang lines
  (`primordia.msg.voyage.life.site.<kind>` with `.1` to `.3`, and the journal's `site_<kind>`).
- **Pictures.** `./gradlew runGameTestServer -PplanetSamples=sites` builds one of every kind and saves the ground round
  it for `tools/planet-samples/Render.java`.

## Character

What a planet is like beyond its ground (`PlanetCharacter`, kept in the recipe as `character`): who lives there, how its
day turns, what hangs in its sky, its weather, how much lives there, and its hazards. Planets/README.md (in the project's
handoff folder) is the design; P4 to P7 draw, people and fill what this deals.

- **Dealt, not rolled.** `PlanetCharacters` deals every axis like cards. A star's `turn` counts the planets of the stars
  nearer home (counting stars with planets out from the home star), so the planets a pilot meets one after another take
  the cards one after another; each axis starts from its own place in its deck. Only sizes, colours and how often come
  from the planet's own seed. `PlanetVarietyTest` is the measure: over the 40 stars nearest home for three seeds, any
  two planets within five of each other differ on at least `axes - 3` axes (4 of 7: tech, day, sky, weather, life,
  hazards, land form; 3 when both are lifeless, as life can't tell those apart), and every six living planets in a row have a people somewhere.
- **Who lives there** (`Tech`, Spore's tech levels): `NONE` (dead), `WILD`, `TRIBE`, `CITY`, `NATIONS`. A star's
  `living` counts the living planets nearer home (`PlanetLives.alive` reads it from a planet's seed, without rolling
  it); one living place in four brings its star a people, and of each three peoples the middle one has cities (`CITY`
  and `NATIONS` by turns). A star has one peopled planet at most: the one the count fell on, unless another of its
  living planets has twice its level dry ground (`PeoplePlaces.room`). Empires' starting stars and the Gloam's have
  none of their own. `peopleShare` scales the count; `planetPeoples` off deals none.
- **Where they live** (`PeoplePlaces`, after the sites, on numbers of its own): level dry ground 150 or more from a
  pad, up to 700 from the middle, 80 from a site's edge and 150 from the lair. A tribe has two to four camps of radius
  16, 180 to 400 apart, the first 200 to 350 from the first pad. A city world has one small city
  (`RivalCityLayout.footprint(TOWN)`); a nations world three to five, 300 apart, held by two or three nations, each
  holding the cities nearest its first. No room for cities: camps. No room for a camp: wild. The people are one
  species on a body with hands (ape, monkey or rearer, one no wild species there has where it can), in a coat no wild
  species there wears (`PlanetNatives.peopleBody`, `peopleCoat`). A tribe's camps are built, lived in, met and dealt with as
  [planet peoples](planet-peoples.md) says.
- **Day.** Half a red star's planets are locked: the sun stands at dusk, behind the planet, or at noon over the pads, in
  turn, so no two locked worlds near each other match (a locked night world is dark). Other days are 12,000, 16,000,
  24,000, 32,000 or 48,000 ticks.
- **Sky.** Moons and a ring are one deck of ten, so no two planets within five of each other have the same: three in
  ten no moon, three one, two two, two three, and one in five a ring. Every planet of a binary star has a second sun, the pair's ([A planet's sky, day and weather](planet-sky.md), "Double stars"), and half a double red dwarf's planets are locked like a red star's.
  One planet in seven beyond the third orbit is a giant's moon.
- **Weather**, from Spore's grid of air by heat: none without air; molten ash; hot dust, ash or thunder; mild rain, fog
  or thunder; cold snow or fog, with aurora on half the cold worlds. One airy planet in four is clear. Between 15% and
  60% of the time.
- **Hazards** are dealt before life, so its family keeps them off: heat on every molten world with air and half the
  hot ones, cold on half the cold ones, dark on a world locked at night, pressure on one in three over 1.15 gravity.
  Never two on one planet (an airless one keeps only no air), and none on the living planet nearest home.
  `planetHazards` off deals none.
- **Grade, giant, ecology** on living planets ("Life in grades"): a quarter poor, a quarter rich, half fair by deck; a roaming giant on one in ten, never
  beside an apex or a people; plain on six in ten, the rest swarm, garden, night or sea where they fit (sea needs a
  sea, night a turning day, garden no people).
- **What a pilot reads from orbit** (`PlanetTraits`): who lives there ("Camp fires", "City lights", "Many cities"), the
  day, the sky and the weather, the same lines on the planet's page in the Journal. A star whose people some team has
  read from orbit has a warm spark beside it on every team's map (`Galaxies.Data`, "Peoples").
- **Old recipes.** A recipe with no character reads as `PlanetCharacter.none`: wild or dead by its life, a home day, an
  empty sky, clear, fair, no giant, plain. Every reader works with that. See [runtime planets](runtime-planets.md) for
  how a kept one gains a character.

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
| no way off the pad | from some pad, a walker (a block of rise a step, three of drop) cannot get 200 blocks out |
| nowhere to build | less than 20% of the dry ground inside the edge is level enough for an Outpost (3 blocks across 13) |

A twin is a planet too like one of those in `near`: the same kind and look, whatever its colours, or enough of the
rest. Roll a star's planets in order, giving each the ones before it. The same inputs always make the same planet.

`turn` is the star's place in an order that keeps neighbours together. Looks are dealt round it like cards, so a look
comes back only some stars later and in other colours, and no star needs to know another's planets. An anomaly is dealt
by the same place as the forms, so one a few planets on is another. About 75 ms a planet with its re-rolls,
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
all 22 `rolled_*` biomes (`rolled_home` is the hidden home's; see the end of this page).

## Looking at them

```
./gradlew planetTests                              # the rules above, in seconds
./gradlew runGameTestServer -PplanetSamples=50     # real chunks of 50 fresh planets, about 45 seconds each
./gradlew runGameTestServer -PplanetSamples=looks  # one planet of every look
./gradlew runGameTestServer -PplanetSamples=sites  # one of every kind of site
./gradlew runGameTestServer -PplanetSamples=forms  # one planet of every land form, round the spot that shows it
java tools/planet-samples/Render.java build/planet-samples <textures> build/planet-samples/pictures
```

`<textures>` is `assets/minecraft/textures/block` out of the game's client jar. The last command draws each planet from
its first pad, from the air and out of the middle of each region, and all of them on sheets.

## One more thing

Every galaxy hides one quiet world (`HiddenHome`, Spore parity C3). It is the first planet of the yellow star farthest
from the centre that has planets and no part in the story, so the same seed always hides it at the same star. In place
of its rolled planet it is small, blue and made of the overworld's own ground: grass, oak and birch, a sea of water, a
blue sky and nothing alive. A few blocks from its landing pad stands an empty camp: a tent, a campfire gone out, a
jukebox and a sign. Coming within a few blocks of the camp gives the Homecoming badge and a line on the planet's
Journal page, and nothing more. Nothing points to it: no map mark, no guide page. A world that already kept that
star's first planet keeps it as it was.
