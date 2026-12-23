# Planet peoples: tribe worlds and city worlds

A generated planet whose `Tech` is `TRIBE` ([Generated planets](generated-planets.md#character)) has a people: one
species on a body with hands, in two to four camps. This page is what is built of them (brief P5-a, "the camps,
alive"), and of the people of a `CITY` or `NATIONS` planet (brief P6-a, [Cities](#cities)). Dealing with camps on foot
(gifts, trade, needs, raids, rewards) is P5-b; dealing with cities is P6-b. Names are
placeholders: see the [glossary](glossary.md).

## The record

`core/galaxy/people` (no Minecraft imports) holds a planet's people as plain data; the game keeps it in world data
`primordia_planet_peoples` by planet id (`PlanetPeoplesData`, save format `planet_peoples` v2, corpus sets
`0.31.0-planet-peoples` and `0.32.0-planet-cities`). The record is the truth: the camp's blocks and its members are views of it, as in
[off-screen groups](off-screen-groups.md). It is not `RivalTribe`: a rival belongs to one player tribe and is won once,
a planet's people belong to the planet and are met by every team.

| Piece | What it is |
|---|---|
| `PlanetPeople` | A planet's camps, how each two of them get on (`FRIENDS`, `WARY`, `FEUD`), its seed and the last day it lived |
| `Camp` | Its place (from P1), a name, a temper (`RivalPersonality.Trait`), its room (6 to 14) and population, food, huts and tool racks standing, when its chief is back on its feet, whether it is built, who has seen it, how it met each team's ship, members a beam took, and what it remembers of each team |
| `Memory` | One thing a camp remembers a team did: what, how good or bad, and the day |
| `PeopleRules` | Founding the record from the recipe, the bonds, the first meeting, and every range |
| `PeopleSim` | A people's dawns, as numbers |
| `CampKit` | The camp's plan, in the planet's own blocks |
| `PeopleLook` | The people's body: P1's body and coat, made from the people's seed |

The record is made the first time the planet is open. Every number is a starting value in `PeopleRules` or
`PeopleSim`, with tests in `PlanetPeopleTests` (`./gradlew peopleTests`).

- **Founding.** Each camp takes P1's place, a name (`GivenNames`), a temper and a size of 6 to 14 by seed, and starts
  with two days' food a head. Each two camps are friends, wary or feuding by seed, one in three each; three or more
  camps always have at least one feud.

## Building

`neoforge/voyage/people/PlanetPeoples`. A camp is built the first time a player comes within 160 blocks and its
ground is loaded, by `RivalCampBuilder.buildPlan` with `CampPlan`'s layout. The planet gives the blocks
(`CampKit`): walls of the trunks of the trees where the camp stands, roofs of their crowns, the thorn ring of its small
plants, the clearing graded into the land in the planet's own ground; on a planet with no trees, walls of its rock and
roofs of its ground. Each camp has its own colour, its temper's props, a totem, and a campfire on a hay bale in the
middle, whose smoke stands tall enough to find the camp by eye. The Survey Lens used on nothing points to the nearest
camp your team hasn't seen (before the species count; crouch for sites).

## Held ground

The camp's circle, 16 blocks round its fire, is the people's ground, not a team's claim:

- No player breaks or places a block there, or uses a bucket, fire or bone meal, outside creative.
- Building marks every chunk under it as somebody's (`PlanetChanges`), so a prune keeps them, and every column as used
  (`TerraChunks.used`), so a colony's turning ground and a ship's Shaper leave it as it is.
- No colony is founded within 64 blocks (`ColonyRules.Refusal.PEOPLE`).
- Explosions (TNT, creepers, ship weapons) take none of its blocks (`ExplosionEvent.Detonate`).
- A piston move that would push, pull or break a block across the ring's edge is refused.
- Fluids don't spread in from outside (`HeldGroundFluidMixin` on `FlowingFluid.canSpreadTo`).
- No chunk within 64 blocks of a camp's place, built or not, is claimed (`ClaimEvent.Claim`), and a Claim Post
  there is refused. If land is claimed before the camp is built, the camp is skipped and the server log says so.
- Ships with no owner (empire, Corsair, hulk) are no team's, so a camp doesn't meet them.

## Daily life

As numbers (`PeopleSim`), one step a dawn while a player is in the star system, and at most three steps caught up when
someone comes back after longer. A dawn: members bring home what they gather (one a head), the land gives 2 more,
a sea within 60 blocks 2 more, and a hunting party 3 where there are herds and the camp has three to spare. Feuds raid
(below), friends send a gift party every four dawns when one is fed and the other isn't. Each member eats one. With
food over twice the population there is a party, and a baby up to the camp's room. Under half, a member is lost every
other dawn. A store holds four days a head. Nothing takes a camp below 3, by hunger, raids or fighting.

**Raids between camps.** Each side of a feud sends a raid party of four every three dawns. It carries home a third
of the other's store, at most 6, and the smaller camp may lose one in the fight. A camp at 3 stops raiding and is left
alone.

**Seen** (`PeopleMembers`): members are creatures only within 96 blocks of a player (gone past 112), at most 12 a
camp, the chief first, each in the people's body with one outfit piece the whole camp wears. By day they wander the
camp and three go out hunting, a new way every two minutes; at night they sit round the fire, and on a party night
their own music plays (`RivalMusic`). A raid on a camp a player is near walks in from the raiders' side, fights at the
fire, and goes home after a minute and a half; what it carries is already in the numbers, so nobody it loses counts.
The planet's hunters now and then take a member near the camp for prey, and the others drive them off. Whoever
strikes a member is fought by the rest. A member killed is one fewer in the record, never below 3; a chief killed is
back the next day.

## When a ship comes down

A ship standing on the ground within 120 blocks of a camp, the first time for each team, is met by the camp's temper,
decided by planet, camp and team so a second team gets its own first meeting:

| Temper | Meets it with |
|---|---|
| Curious, Forgiving, Greedy | **Awe**: members gather under the ship, face it, and leave food at the ramp. Remembered as "came from the sky" (+10) |
| Cautious | Awe half the time, fear the other half |
| Austere | **Fear**: members run for the huts, the chief watches from its door. Nothing is remembered |
| Stubborn | Fear half the time, spears the other half |
| Warlike, Proud | **Spears**: guards throw spears at the ship (it takes no harm) and at anyone of that team who walks out (2 damage), for a minute after landing or after the last time someone struck back. Remembered warily (-5) |

Every later landing of that team's ships is answered the same way until P5-b gives camps a mood that can change.

## The Lift beam

Any member but the chief, a raider, or one of a camp down to 3 can be lifted (Spore's abduction). The camp is one
fewer and remembers "stole one of us" (-20) of the lifter's team. The member is a specimen like any other. Set down
within 32 blocks of its own camp, by any team, it goes home: the camp is one more again and takes half the grudge back
(+10 to whoever set it down). Set down anywhere else, it lives there, no longer one of them.

## Multiplayer

- The camps, their numbers, food and feuds are the planet's and the same for every team. Meetings, memories and who
  has seen a camp are a team's: a town, else a players' team, else a player alone.
- Nothing happens while nobody is in the star system. A camp loses nobody and remembers nothing while its players are
  offline.
- `planetPeoples` off: camps are not built, members don't show, and camps already built stand empty and held.
- Cost: one pass a second over open tribe worlds only; members exist only near players; the sim is a few sums a dawn.

## Departures from the brief

- **Dawns are the world clock's**, not each planet's own day length: a planet's day is P4's sky, and the record needs
  one count of days for every planet.
- **The totem** is `CampPlan`'s rival totem in the camp's colour, not one carved for the body yet.
- **Bowing** is facing the ship and standing still; creatures have no bow.
- **Gift parties and fishing** are numbers only; hunting parties and raids are the ones a player sees walk.
- **Food at the ramp** is three sweet berries.

## Cities

A planet whose `Tech` is `CITY` has one walled city; a `NATIONS` planet has three to five cities of two or three
nations. They are the planet's, the same for every team, and are kept in the same record as camps
(`PlanetPeople.cities`). They are not the home world's rival cities and share no data with them, only code: the plan
(`CityBuilder`), the streets and townsfolk (`RivalCityWorld`), the wall engines and the gate rules (`SiegeRules`).

| Piece | What it is |
|---|---|
| `Cities` | A planet's cities, its nations (a colour and a `RivalTrait`), how each two nations stand (`PEACE`, `TRADE`, `WAR`), war parties on the road, and the space program |
| `City` | Its place, who founded it and who holds it, a name, a size, wealth (0 to 100), garrison, wall engines, wall, how far it is built, who has seen it and what it remembers of each team |
| `CityRules` | Founding from the recipe, the ranges, which city works which vent, and how a city takes a ship |
| `CitySim` | A dawn, as numbers |
| `CityRoads` | Where carts and war parties are, from the time of day alone, so nothing about them is saved |
| `CityLook` | The plan in the planet's own ground, trunks and leaves, and the launch tower |

Tests: `PlanetCityTests` (`./gradlew peopleCityTests`), `PlanetCityGameTests`.

**Founding.** The first city of a nation is a City, the rest are Towns. There is always one war, and with three nations
one trade as well; the other pairs are drawn by seed.

**Building** (`PlanetCities`). A city is laid the first time a player comes within 250 blocks, a few rows at a time and
only on loaded ground, never twice. It takes the founder's look and the holder's colour, so a city that falls is painted
over and never torn down. A city whose ground was claimed first is skipped, and the log says so.

**Held ground.** The plan and a ring of 24 blocks round it are held as a camp's circle is: the same rules for players,
explosions, pistons, fluids, claims, colonies and the Shaper.

**Daily life** (`PlanetCitizens`, `PlanetRoads`), seen within 96 blocks and numbers otherwise:

- Up to 16 citizens work by day, meet at the square and go home at night. They can't be lifted yet (P6-b).
- A city earns 2 wealth a dawn, 2 more from a spice vent within 200 blocks (the nearest, one city to a vent) and 3 from
  each cart. Wealth mends its garrison, engines and wall.
- Nations at trade send a cart each way by day. It keeps to the straight line between the two gates and is hidden while
  that line crosses water.
- A nation at war sends three to five vehicles at its nearest enemy city every four dawns. They march by day, camp at
  dusk out of the wall engines' range, and assault the gate at night with the siege's gate rules. With nobody there to see it the fight
  is worked out from garrison, engines, wall and party. A city that falls changes nation and colour.
- When one nation holds every city the wars end. 20 dawns later a launch tower begins to rise beside its largest city,
  and 20 dawns after that its people have reached space. The young empire that follows comes with brief E2. The server
  option `peoplesReachSpace` turns the program off.

**When a ship comes near** (150 blocks, with somebody aboard), by what the city remembers of that ship's team:

| Answer | When | What is seen |
|---|---|---|
| Crowd | It thinks no worse than nothing of the team | Citizens come out and stare. The first time is remembered as "came from the sky" (+10) |
| Indoors | It thinks badly of the team, or its people are Hermits who have never met it | Everyone goes in |
| Panic | The ship stays low and slow over the city for 30 seconds, or uses a tool over it | The bells ring and everyone runs in (-10, once a day) |
| Guns | The team harmed it in the last three dawns | The ballista on each corner shoots at the ship within 64 blocks. A creak and a dotted line warn first, and walls, trees and hills stop the shot (-20 for the harm, once a day) |

The engines shoot at that team's ship only, and never at a crippled one.

**Multiplayer.** Cities, wars and the space program are everyone's; moods and who has seen a city are a team's. War
parties go for cities only, and fight a player only if struck. No city falls, no war ends and no program moves on unless a
player was in the star system for that dawn; after a longer absence at most three quiet dawns of work and trade are
caught up. No number depends on how many players are there. `planetPeoples` off leaves built cities standing, empty and held.

### Spore, ours, differences

| Spore | Ours | Difference, and why |
|---|---|---|
| A planet's civilisations hold cities in their colour, with wealth, vehicles and turrets | Nations of three to five cities, wealth, carts and war parties, a ballista on each corner | none to speak of |
| Cities change hands and one civilisation wins the planet | The same, by war parties | Two nations at peace fall out after 12 quiet dawns, or some planets would never end |
| A civilised planet reaches space | A launch tower, then a young empire (E2) | A lone city doesn't start by itself; it needs a Monolith, so a player sees a cause |
| Citizens panic at a ship and turrets answer harm | The same, by team | A crowd that cheers is ours |
| Seen from above | Walls, streets, carts and sieges at a player's own height | First person |

### Departures from brief P6-a

- Dawns and the road's hours are the world clock's, as for camps.
- War is unseen as often as not, so a siege is shown only at its gate: the fight inside the walls is numbers.
- The founder's look stays when a city falls. Only the colour changes.
