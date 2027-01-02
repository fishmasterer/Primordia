# What cities ask of a town

Spore's cities send missions, and an unhappy city opens one by itself. Here a rival city's governor has something to ask, and
a town's own citizens ask when they are unhappy. Players read "Hear its ask" and "Asked of you", never "mission".

Rules: `core/civ/rival/CityMissions` and, for what a people can't do itself, `CityNeeds` (pure). World side:
`neoforge/civ/rival/CityAsks`, `TraderEscort` for the trader on the road, and `GapAsks` for the thing, the lost one and the hunter.
What Minecraft's villagers ask goes by the gathering, scents, guarding and carrying in `GapAsks` too ([villagers.md](villagers.md), "What they ask"). Saved in world data `primordia_missions`. Server setting `cityMissions`. Numbers: the `missions` section of
`data/primordia/civ_tuning.json`, all of them ours: Spore's own pay for these was not read.

## What a governor asks

Time is cut into windows of 3 online days of the town. In each, a city that nobody holds, that the town's relation with
is 0 or more, asks with a chance of 6 in 10. What it asks is drawn from the two ids and the window, so everyone hears the
same and nothing is saved until someone answers.

| Ask | Done when | Days | Pay |
|---|---|---|---|
| Delivery | 16 of a wanted good are handed to the governor, by any member | 3 | 500 |
| Escort | The city's trader reaches 10 blocks from the Hall | 2 | 1,000 |
| Festival | A festival with at least one star ends with the city as guest of honour. Asked only of a town with a Temple | 5 | 500 |
| War | The town takes a third city by force. Asked from relation 25, of a city it could be set against | 8 | 2,000 |

- Pay goes to the town's fund, times the difficulty's share. Done is relation +5, late or a lost trader is -10 (Spore's one step), turned down -1.
- Any member takes an ask on or does it. Turning one down costs relation, so it is for those who may spend the fund. The news names who.
- At most 3 at a time for a town, one from each city.
- No city at war with the town, hostile to it, under siege or held by another town asks anything. If that happens while one
  is open, or its target is won some other way, it ends with no cost.
- Days are the town's online days, so nothing runs out while nobody is on. No ask is ever against a player's town.

**The trader** walks after the nearest member within 24 blocks and waits where it is left; the place is saved. Players can't
hurt it. Past halfway, if a city hostile to the town would raid it, two or more of that city's robbers come once. If the
world has no hostile events, none do.

## What its own people can't do

A city's people are a species (`docs/peoples.md`), and what their body can't do they ask of you. The camps of other planets ask by the same rule
(`docs/planet-peoples.md`, "Needs"). When a city asks at all, it is one of
the four above half the time and one of these three the other half; if its people lack nothing of these, or the land has no place for
it, one of the four. Which one goes by the ids and the window too. A city a town holds asks as it did.

| Ask | Who asks | Done when | Days | Pay |
|---|---|---|---|---|
| Fetch | Who can't go where it is (below) | 8 of it were gathered at the spot and are handed to the governor | 3 | 750 |
| Find | A people with no nose, and every sea or cave city | The lost one comes within 10 blocks of the governor or the city's bell, or was guarded for 5 minutes | 3 | 1,000, guarded 667 |
| Drive off | A Herd, School, Scrounger or Burrower that doesn't eat only meat, in a world with hostile events | The hunter is dead, befriended or frightened off | 4 | 1,500 |

Standing, the fund, the difficulty and the most at a time are as above. Of 5,200 generated land peoples (parts of the newer worlds):
96.7% can't take the deep, 81.7% the dark, 53.7% ask to find, 41.1% are hunted, 0.4% lack nothing. Sea and cave cities always can ask to
fetch and to find; 84.8% and 76.2% of such peoples are hunted.

**Every body can do each of them.** The governor names up to three things it suits, with a tick for what you or a creature of yours
within 16 blocks has. They make it quicker and are never needed.

**Fetch.** The spot is 150 to 400 blocks from the city (further round a great city, whose own land is left out).

| Home of its people | Where it is | Suits |
|---|---|---|
| Sea | Dry land, 20 or more above the sea | legs |
| Caves | Under the open sky, and only by day | legs |
| Land, without fins or gills | Under 8 or more blocks of water | fins, gills |
| Land, without night eyes | In a cave under height 30, in full darkness | night eyes, echo, a glow |

Whoever stays within 4 blocks gathers it: 24 seconds, 6 with a body it suits, 12 with a creature of yours there that it suits (which
can also do it alone). What is done stays done, so one who comes up for air goes on where they were. A hero who leads a party and whose
body suits can be sent there from their duties; once the party is within 24 blocks they have it. Lost items may be replaced with any others of the
kind, once it was gathered.

**Find.** They hide 120 to 300 blocks from the city. The Atlas shows a circle 96 wide that holds them. Eyes find them within 16 blocks;
ears within 48 hear them call every 10 seconds, and heat shows them within 48 at night, both with the way and how far; and a nose, by day or night
but not in rain, finds their scent from the circle's edge to them, drawn as any scent is (`docs/scouting.md`). Until somebody finds them nothing
can hurt them. Then they walk after the nearest member as a trader does, and players can't hurt them, but others can: if they die, the town let the
city down. Crouch by them for 2 seconds to take them on your back, with a body 1.5 times their size; crouch again to set them down. Or stay within
16 blocks of them, where they were found, for 5 minutes in all, and their own people come.

**Drive off.** An alpha of a meat-eating species of that land, one that would take on this people if there is one, prowls 64 to 128
blocks from the city. Killed, befriended by displays or frightened: each counts the same. A body that intimidates frightens it for good with a roar within 8 blocks, if
it is under half its health or the body is 1.5 times its size; a creature of yours can do it too.

**A piece of them.** The first time a town does each of the three for a city, every member within 64 blocks gets a step towards a part that city's species
wears, as a planet's hunter gives (`docs/adventures.md`). If nobody is there, the next time counts as the first. The city's sheet says which part
its people could still teach you, while the town knows the city.

**Where.** Places are read from the world's noise, so no land is loaded for them, and lie on land nobody but the town itself has claimed. If somebody claims it
later, the ask moves, or ends with no cost if there is no other place. When a member first comes near, a fetched thing moves up to 16 blocks to fit
what was really generated. Two towns have each their own. The one sea city lies far out, so for it dry land is looked for up to 800 blocks off.

## What is saved

`primordia_missions` holds only answered asks, in the record it always had; there is no new format. For the three new kinds:

| Field | Fetch | Find | Drive off |
|---|---|---|---|
| `Target` | the ground and the item, `deep\|minecraft:kelp` | where they were lost | which of the land's species hunts, by number, or `event` or `sea` for one of the wild's event hunters |
| `At` | the spot | where they are now | its den |
| `From` | | seconds guarded, every 10 | |
| `Sprung` | gathered | found | |

What stands in the world is never saved: it comes back when a member is near, a hunter at full health. Time already spent gathering is forgotten by a restart.
Which kinds have taught a town something is in its standing with the city (`primordia_rival_cities`, `progress`, route `asks`), which also needed no new format. The steps themselves are where the adventures keep them.

## Unhappy cities

- **A held city** whose mood is below 35 asks for 16 of what would help its lowest mood line: bread, bricks, pumpkin pie or
  arrows. That gives loyalty +3, as a citizen's request does, and no money.
- **The town itself**: when a day dawns with its mood below 35, its citizens ask for what they miss most. When that line of
  the mood rises, the mood goes up to the next band at once and a protest over it ends. One in each window.
