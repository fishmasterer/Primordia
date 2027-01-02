# Planet peoples: tribe worlds and city worlds

A generated planet whose `Tech` is `TRIBE` ([Generated planets](generated-planets.md#character)) has a people: one
species on a body with hands, in two to four camps. This page is what is built of them (brief P5-a, "the camps,
alive"), how a visitor deals with them on foot (brief P5-b: gifts, trade, needs, raids, rewards), and the people of a
`CITY` or `NATIONS` planet (brief P6-a, [Cities](#cities)). Dealing with cities is P6-b. Names are
placeholders: see the [glossary](glossary.md).

## The record

`core/galaxy/people` (no Minecraft imports) holds a planet's people as plain data; the game keeps it in world data
`primordia_planet_peoples` by planet id (`PlanetPeoplesData`, save format `planet_peoples` v3, corpus sets
`0.31.0-planet-peoples`, `0.32.0-planet-peoples` and `0.32.0-planet-cities`; v1 to v2 folds P5-a's list of events into one memory a kind,
and v3 may hold cities). The record is the truth: the camp's blocks and its members are views of it, as in
[off-screen groups](off-screen-groups.md). It is not `RivalTribe`: a rival belongs to one player tribe and is won once,
a planet's people belong to the planet and are met by every team.

| Piece | What it is |
|---|---|
| `PlanetPeople` | A planet's camps, how each two of them get on (`FRIENDS`, `WARY`, `FEUD`), its seed, the last day it lived, the teams it is allied to, and the Monolith at work on it (`Uplift`) |
| `Camp` | Its place (from P1), a name, a temper (`RivalPersonality.Trait`), its room (6 to 14), population and young, food, huts and tool racks standing and harm done to them, when its chief is back on its feet, whether it is built, its need, who has seen it, how it met each team's ship, members a beam took, what it remembers of each team, the teams it fears, the teams one of its members joined, and the bands each team has been rewarded for |
| `PeopleMemory` | The kinds a camp remembers and each kind's row (base, repeat, caps, fade) for brief G's memory engine |
| `PeopleMood` | Mood from memories, side-taking, fading, the floor between teams, rewards owed, folding a player's memories into their new team |
| `Need`, `PeopleNeeds` | A camp's one need at a time, how it is chosen, met and paid |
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

Every later landing of that team's ships is answered the same way. A team the people are allied to is cheered (awe)
every time.

## The Lift beam

Any member but the chief, a raider, or one of a camp down to 3 can be lifted (Spore's abduction). The camp is one
fewer and remembers "stole one of us" (-20) of the lifter's team; a young one is "stole a baby" (-35), and a camp's last
young one can't be taken by a team while another team, not at war with it, is Friendly there. The member is a specimen like any other. Set down
within 32 blocks of its own camp, by any team, it goes home: the camp is one more again and takes half the grudge back
(+10 to whoever set it down). Set down anywhere else, it lives there, no longer one of them.

## Mood

A camp's mood toward a team is the sum of what it remembers of the team (`PeopleMood`), -100 to 100, read in the five
bands every meter is read in: Hostile, Wary, Neutral, Friendly (30 and up) and Allied (70 and up), the glossary's
Hostile to Allied. It runs on brief G's engine (`core/faction/Memories`): each kind is one memory per team that new
events add to as far as its row's caps allow, worth less each time the same day, and fading back toward 0 a little each
dawn. A team with nobody online keeps its good memories; its grudges still fade.

| Memory | How a player causes it | Worth (cap) |
|---|---|---|
| gift | drops food by the fire, or hands it to the chief; worth the Tribe stage's food value | a quarter of the food (30) |
| social | plays an instrument within 16 blocks of the fire at night; they dance | 8 (25) |
| recruit | a member joins their crew, at Allied | 5 |
| convert | every camp of the planet is Allied: the people are their allies | 10 |
| attack | strikes a member | -6 (-40) |
| kill | kills a member | -25 (-80) |
| raid | beats the chief | -30 (-60) |
| steal_baby | lifts a young one | -35 (-70) |
| harm | tries to break a block of the camp | -3 (-30) |
| destroy_tool | harm past 20 breaks the tool rack | -15 (-30) |
| need_met | meets the camp's need | 25 (60) |
| took_sides | good done to a camp it feuds with: half that good, as a grudge | (-40) |
| from_sky, spears, stole_one, returned | a ship's (above) | 10, -5, -20, 10 |
| uplifted | The team set down a Monolith (`UpliftRules.start`) | 30 |

Gifts alone stop at Friendly; needs take a camp the rest of the way. Good done to one camp is half as bad a memory with
each camp it feuds with, so winning both sides of a feud means making peace (a need, below).

## Needs

A camp asks for one thing at a time (`PeopleNeeds`), chosen at dawn: food when its store is under a day's eating,
otherwise, one dawn in three, one of these, by seed, what the planet has and what its people's body can't do. The chief stands by the fire with a sign
of it over its head and tells it, once, to whoever comes within 16 blocks. A need never fails while nobody comes. Any
team may meet it; a second team that brings what was asked the same day (for food, a whole day's eating of its own) is paid as well; the met need goes at the next
dawn.

| Need | Met by |
|---|---|
| hungry | food given to the camp, a day's eating in all |
| beast | ridding the camp of the planet's hunter that prowls near it and goes for its members: kill it, befriend it or frighten it off |
| feud | being Friendly with both camps, taking the chief's peace gift and handing it to the other chief: the feud becomes wary, and both camps remember it |
| lost | finding the young one out on the land and leading or carrying it home to the fire, or guarding it for 5 minutes where it was lost |
| fetch | gathering a thing from deep water or a deep dark cave and handing it to the chief, or dropping it by the fire |
| sick | handing the chief the small plant of a region another camp stands in |

### What its own people can't do

Beast, lost and fetch are asked by the rule a city's asks go by (`CityNeeds`, [city-missions.md](city-missions.md), "What its own
people can't do"), so there is one system to learn. They come half the time a camp asks for something other than food, or always if it has no feud and no sick.

- **Who asks.** A people who neither swim nor breathe water ask for things from the deep, if the planet has a sea; without night
  eyes, from a dark cave; without a nose, for a lost young one (never a camp at its floor of 3); and a plant-eating or scavenging people of herds, if the planet
  has a hunter, to be rid of a beast.
- **Where.** A thing to fetch lies 150 to 400 blocks out, clear of camps, cities, claims and the planet's edge. The chief names its
  distance and direction, and so does the Survey Lens once the team has seen every camp. A camp with no such place never asks.
- **Whom it suits.** Anybody can do each; a fitting body is quicker, as at a city, and the chief's words say which.
- **What is gathered** is one marked item for that camp and that need. The same item from elsewhere won't do.
- **Pay** is the camp's, not a city's: the memory of a need met. The first time a team does each of the three for a camp, its
  members within 64 blocks also learn a step toward a part that people wear (`Camp.taught`).
- World side: `neoforge/voyage/people/CampAsks`, with the finding, carrying and frightening shared from `GapAsks`. Nothing that stands in the
  world is saved: it is put back from the need, and a half-gathered thing starts again.

## Trade, rewards and raids

- **Trade** at Friendly: using the chief with an empty hand opens a trade of the planet's goods (its small plant, hides,
  fruit) for food and worked goods. No emerald price.
- **Friendly**: each player of the team on the planet learns the part the people wear that is only found off the home
  world (the `alien` unlock type, as befriending a wild creature does), and the planet's finds are marked on their map
  for a day (the team's finds beacon). A player who wasn't there is paid when they next talk to the chief.
- **Allied**: crouch and use a member to ask it to join: it leaves the camp and follows the player as a tame
  companion, one for each team from each camp. Each Allied camp is also one free House's worth of colonists to the
  team's colony on the planet (`ColonyRules.colonists`).
- **All camps Allied**: the people are the team's allies for good, each player there gets 150 DNA once and the badge
  "Friend of the tribes", and the people cheer the team's ships. Their star is the town's if nobody holds it, while they live there (`PeopleStars`). The DNA and badge are for being there when it
  happens, by design: a teammate elsewhere has the alliance but not the prize.
- **Raiding**: guards fight whoever strikes them. Beating the chief is a raid: the camp gives up half its store
  (carried off as bread, at most once a day), lies low without its chief for two days (until the next dawn if
  another team, not at war with the raider, is Friendly there), and fears the team (members run from its players and
  the chief won't trade) until its mood climbs back to Neutral. A camp is never removed by fighting: it falls to 3 and
  regrows a head every two dawns.
- **Harm**: nothing in a camp breaks, but trying is harm to its huts and tools, kept as a number: every 10 is a hut
  down, 20 breaks its tool rack, and the people mend 2 a dawn.

## Multiplayer

- The camps, their numbers, food, feuds and needs are the planet's and the same for every team. Meetings, memories,
  mood and who has seen a camp are a team's: a town, else a players' team, else a player alone. When a player joins a
  team or a town, what camps remember of them on their own (before any team) is folded into the new key, kind by kind, the stronger standing. A team's key is never moved, as one member may be in a town while the rest are not.
- **The floor between teams**: a camp Friendly with any team can't have its huts and totem harmed or its last young one
  taken by another team, unless the two are at war (`Relations.atWar`). Fights never take any camp below 3, and a raid
  on it still happens and still pays.
- Nothing happens while nobody is in the star system. No need lapses, no mood fades toward Hostile, and no ally is lost
  while a team is offline; grudges may fade.
- `planetPeoples` off: camps are not built, members don't show, and camps already built stand empty and held.
- Cost: one pass a second over open tribe worlds only; members exist only near players; the sim is a few sums a dawn.

## Departures from the brief

- **Dawns are the world clock's**, not each planet's own day length: a planet's day is P4's sky, and the record needs
  one count of days for every planet.
- **The totem** is `CampPlan`'s rival totem in the camp's colour, not one carved for the body yet.
- **Bowing** is facing the ship and standing still; creatures have no bow.
- **Gift parties and fishing** are numbers only; hunting parties and raids are the ones a player sees walk.
- **Food at the ramp** is three sweet berries.
- **A performance** is an instrument played at their fire at night; the body's own display isn't counted yet.
- **Crew** is a tame companion that follows the player; ships have no crew of creatures to join.
- **Trade goods** are fixed (the camp's plant, leather, rabbit hide, berries for bread, beef, iron and string); no spice
  lot yet.
- **The chief's sign** is particles over its head by the fire, not at the totem.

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

- Up to 16 citizens work by day, meet at the square and go home at night. Four of the 16 are its chief, market keeper and two
  guards at the gate ("Dealing with a city").
- A city earns 2 wealth a dawn, 2 more from a spice vent within 200 blocks (the nearest, one city to a vent) and 3 from
  each cart. Wealth mends its garrison, engines and wall.
- Nations at trade send a cart each way by day. It keeps to the straight line between the two gates and is hidden while
  that line crosses water.
- A nation at war sends three to five vehicles at its nearest enemy city every four dawns. They march by day, camp at
  dusk out of the wall engines' range, and assault the gate at night with the siege's gate rules. With nobody there to see it the fight
  is worked out from garrison, engines, wall and party. A city that falls changes nation and colour.
- When one nation holds every city the wars end. 20 dawns later a launch tower begins to rise beside its largest city,
  and 20 dawns after that its people have reached space. Then they found an empire ("Reaching space"). The server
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
| A civilised planet reaches space | A launch tower, then a young empire | A lone city doesn't start by itself; it needs a Monolith, so a player sees a cause |
| Citizens panic at a ship and turrets answer harm | The same, by team | A crowd that cheers is ours |
| Seen from above | Walls, streets, carts and sieges at a player's own height | First person |

### Departures from brief P6-a

- Dawns and the road's hours are the world clock's, as for camps.
- War is unseen as often as not, so a siege is shown only at its gate: the fight inside the walls is numbers.
- The founder's look stays when a city falls. Only the colour changes.

## Monoliths

A Monolith (`Monoliths`, `MonolithBlock`, rules in `UpliftRules`) carries a planet's people to space, and makes them the
allies of the town that set it down. Scholar and Builder empires sell one at their yard for 30,000 credits, from the town's
fund or the buyer's purse.

**Setting one down.** On foot, use it on the ground within 48 blocks of a camp's fire or a city's wall. In a ship's seat,
use it while hovering at most 48 blocks up: a beam runs from the ship to the ground below and it settles there. While a pilot holds
one, a ring marks the spot and a line names the camp or city, or says why not. Both do the same thing.

It is refused where there are no people near, at a camp where another town is Friendly or better and not at war with this one, on a planet with a Monolith at work or whose people are in space, to a player
with no town, to a town with one at work elsewhere, and on a planet where somebody else has a colony or claimed land,
unless that is a town at war with this one and the server's PvP is on.

**Its days.** Each dawn counts only if one of the town is in that star system.

| Dawn | From a camp | From a city |
|---|---|---|
| 0 | Everyone there remembers it (+30) | The same; the planet's wars stop and the launch tower begins |
| 2 | A village where the camp was, laid a few rows at a time | |
| 4 | A town | |
| 6 | A walled city, and the launch tower begins | |
| 7 | | In space |
| 13 | In space | |

The tower does three dawns' work in one. The village keeps the camp's name and memories. It grows over its own ground, and
leaves alone the Monolith and any chunk somebody has claimed.

**Whose it is.** While its town is away the tower waits. After 10 dawns in a row that somebody was in that star system for
and none of the town was, the Monolith stops, the town is told when one of it is next online, and anybody may take the block up and
keep it. Only its own town can take it up again, and gets it back; its people stay as they are, and another
Monolith goes on from there. A town at war with it can destroy it, with PvP on and somebody of the owners online, wherever they are. The people it raises can't be hurt or
lifted by other towns on the same terms. Explosions and pistons don't move it. Once its people are in space it stays for good.

## Reaching space

A people that finishes its launch tower, by itself or by a Monolith, founds a young empire (`YoungEmpires`,
`core/galaxy/YoungEmpire`), once for each planet:

- It is called after the city the tower stands by, in its nation's colour, with its people's own body, and the nation's
  trait gives its temperament (Martial: Warlike, Merchant: Trader, Devout: Devout, Builder: Builder, Hermit: Scholar).
- Its home is its planet's star, if an empire may hold that star and nobody holds it or has a colony there. Otherwise the
  nearest free one with planets. With none free they stay on their planet.
- It begins with one star and the lowest arms, and from then on is an empire like the others: its own turns, trade, jobs
  and yard.
- The town whose Monolith it was is its ally at once, with a memory that never fades (`raised_us`), and every empire that town has met
  hears of it (`uplifted`). It is neutral to every other town.
- Saved as `Young` in `primordia_realms`.

### Spore, ours, differences

| Spore | Ours | Difference, and why |
|---|---|---|
| The Monolith is a tool of the ship, used from above | A block, set down by hand or let down from the ship | A player can stand beside it |
| A tribe or civilisation reaches space within minutes | 13 dawns from a camp, 7 from a city, built in front of you | There is something to come back and see |
| The new empire is your ally | The ally of the town, neutral to the others | More than one town plays |
| It always works | The same, once it stands | It can be taken up or, in a war, destroyed |
| Sold by some empires | Scholars and Builders, 30,000 credits | none to speak of |

## Dealing with a city

Brief P6-b, `CityDeals` and `CityBook` in core, `CityVisits` in the game. Spore's pilot never lands in a city; everything
on foot here is ours, beside Spore's memories of harm. A city's mood toward a team is its memories added up, as a camp's
is (`PeopleMemory`, the Brief G engine), and fades the same way: a team with nobody online keeps its good memories.

| Memory | Spore's? | Worth | When |
|---|---|---|---|
| came from the sky | yes | +10 once | A team's ship first comes near |
| panicked | yes | -10, once a day | Low and slow over it, or a ship's tool used over it |
| harmed | ours | -20, once a day | One of its people struck |
| destroyed | yes | -15 | A Ground bomb falls in it: one building burns (smoke over a house), rebuilt one a dawn |
| flooded | yes | -20, once a day | Water or lava poured within 64 blocks of its ring, by bucket or a ship's tool, reaches the ring in the next five minutes. The ring stops it |
| abducted | yes | -20 | The Lift beam takes a citizen (never the chief, keeper or guards). Set down again in its ring: returned, +10 |
| spice stolen | yes | -10, once a day | A lot taken by hand from the vent the city works |
| good tool, bad tool | yes | +5, -8 | A climate tool used within 150 blocks pushes the planet toward its best level, or away |
| uplifted | yes | +30 once | A Monolith set down by it ("Monoliths") |
| gift | ours | +1 a stack's quarter | Whatever is in hand, given to the chief |
| trade done | ours | +3 | A lot bought or sold at the market |
| request done | ours | +15 | One of the chief's requests |
| fought for | ours | +20 | A "side with us" request done; every city of the enemy nation remembers it as a side taken, half as large |
| fought against | ours | -30 | An assault begun |
| peace made | ours | +20 | Terms carried to the end, in every city of both nations |
| taken | ours | -40 | The city's tribute is over |

The harm kinds (harmed, destroyed, abducted, spice stolen, fought against) turn its wall engines on the team's ship for
three dawns. A flood and a bad tool frighten it but bring no guns.

**The gate.** Each gateway has a portcullis (the siege's `city_gate` block). From Neutral, anyone who comes without a weapon
in hand is let in; one with a weapon drawn, or of a team it dislikes, is warned by the guards; one of a team it hates has
spears thrown at them, outside the wall or in. The portcullis is one block for everyone, so it drops only while someone it
turns away is at it and nobody it would let in is at it or inside the wall; nobody inside ever shuts a gate, and a hostile
player inside may flee (`CityDeals.drops`). In an assault every gate is shut to everyone.

**The staff.** The chief is at its desk in the hall by day and night, and on the wall over the gate in an assault. The
market keeper stands at the stall. Two guards stand inside the gate nearest a player. Use one to talk: the screen is the
home world's city talk screen, with the speaker drawn.

**The market** (from Friendly; not during an assault): four lots a day for each team, of the one good only this city sells on
its planet (eight items) and of the planet's own spice at its source price (what a Trade Post asks for its own spice,
undrifted). At Allied the keeper also buys the planet's spice at its whole worth, out of the same four lots a day, and
never on a day it sold that team spice, so buying and selling back is no loop.

**Requests** (from Neutral, one done a day): carry a crate of goods to a city of a nation it trades with; bring something
the planet lacks; clear a pack of three of the planet's hunters from its fields; or, on a nations world, side with it, which
is done when its side wins a war fight that someone of the team is within 160 blocks of (riding with its war party, or
breaking a siege of it). Each team's request is seeded by city, team and day, so two teams never race for one errand; a
request taken stays the same kind for three days. "Side with us" is never offered against a nation another online team, not
at war with this one, is Allied with.

**Peace.** Allied with every city of two nations at war, a team takes terms from one hall to the other, back, and there
again: three trips, and the two are at peace. Terms the team can no longer carry (the war is over, or a city cooled) are
dropped. A badge the first time (`city_peace`).

**Rewards.** Friendly: the market, and the city marks the planet's finds (`Finds.light`) and its camps on the team's map.
Allied: one citizen of each city joins the team and follows the player who asked; the city counts as an Allied camp does
toward a colony's hands (`PlanetPeoples.friends`); the market buys the planet's spice; its wall engines shoot Corsairs near
the team's ships within 56 blocks of it. Every city Allied: the people are the team's allies (`PlanetPeople.allies`; when they
reach space, by themselves or by a Monolith, `YoungEmpires.found` makes the young empire that town's ally too), each player there gets 150 DNA, and a badge (`cities_won`).

**Force.** A member of a town who may plant a War Banner plants one within 64 blocks of a gate to begin an assault. The
attackers work that gate (four minutes on foot for a City, two for a Town, as a siege's gate) while the ballistae and the
guards answer; through it, they hold the square with no guard in it (`SiegeRules.meterTick`). Taken, the city is never the
town's: it pays the town's fund 250 credits and 10 for each point of its wealth a day that a member is online, for ten days, then is free
and remembers it was taken. The assault ends if its banner falls or no attacker is near for a minute, and does not outlast
a restart. Refused, with the reason said: a city not yet built, a city already paying tribute (to any team, even one with
nobody online, so a second team waits until those ten days are paid), a city another team is Friendly
at (unless the two teams are at war), and any city of a planet where another town has a colony (unless the two towns are at
war and the server allows PvP).

**Multiplayer.** Moods, requests, terms, lots and tribute are a team's. One team's frights send a city indoors at most three
times a day, so it can't keep the city hidden from another team. The floor between teams: a city at Friendly or better with
any team can't be taken, have a building burnt or be emptied of citizens by the Lift beam by another team unless the two
are at war; an assault on it is called off when the walls are at their last quarter. Flooding is refused everywhere in held
ground. Tribute needs no role to receive; beginning an assault needs the War Banner's role (`TownRoles`). A team's standing
doesn't fall while it is offline.

Tests: `CityDealsTests` (`./gradlew cityDealsTests`), `PlanetCityGameTests.dealingWithAPlanetCityOnFoot`.

### Spore, ours, differences (P6-b)

| Spore | Ours | Difference, and why |
|---|---|---|
| Cities remember panic, a building destroyed, a flood, an abduction, stolen spice, good and bad tool use, being uplifted | The same kinds, by team | Ours beside them: gifts, trade, requests, fighting for or against them, peace, being taken |
| A pilot can't hail or land in a city | Gate, market, chief, requests, peace and assault on foot | All ours: first person and multiplayer |
| A city's turrets answer harm | Its ballistae, for three dawns | none |
| Cities pass between civilisations by attack | A team's assault takes tribute, never the city | No colony by conquest (brief) |

### Departures from brief P6-b

- "Destroyed a building" burns a house that smokes until it is rebuilt, rather than a burnt shell of blocks: the city's
  blocks are laid once from its plan and never changed by play.
- An assault lives in memory only and ends with a restart, where the home world's sieges are saved.
- The Allied city buys the planet's spice from a team's pockets, not from a colony's route.
- The engines guard a team's ships from Corsairs; raids on Outposts on foot are not answered yet.
