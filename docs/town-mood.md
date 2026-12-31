# Town mood

How the citizens of a player's town feel, 0 to 100, with 50 as neutral. The rules are in `core/civ/mood`
(`TownMood`: what makes a mood and what it does; `MoodState`: what is kept from day to day). The world side is
`neoforge/civ/Moods`. Players see it as one of five
faces, and as **Loyalty** on the town sheet (`docs/town-sheet.md`), which lists what makes it.

Mood is never spent. Cheer, which the bell spent until December 2026, is money now (`docs/town-income.md`).

## What makes it

Spore's six sources, of equal weight. Each line is on the town screen under Mood, with a tooltip. The target is 50, plus every
happy point, less every unhappy one (`TownMood.target`); at each dawn of a day a member was on, the mood moves a fifth of the
way to it. `TownMood.lit` turns a mood into the pips that are lit, 0 to 5, one for every 20 points: the only place that does.

| Line | Gives, -20 to +20 each |
| --- | --- |
| Building links | 3 for each point |
| Food | none -20, under a day -8, 3 days or more +8, and +4 for each day past 3 |
| Homes | -3 for each citizen without a bed, +2 for each spare one, +1 for every 4 citizens past 14 while all have a bed. Six sleep at the camp without minding |
| Entertainment | One needed for every 10 citizens (past 40 citizens, here and for lamps, each counts half). Playhouses, Temples, Drum Circles and one Crier: +5 each, or -5 for each missing. A tune of the town's own adds 2 (`docs/anthem.md`), and a hero who governs it 1 to 5 (`docs/heroes.md`) |
| Lamps and decorations | Each finished Fountain, Statue, Garden or Bone Arch, a World Garden as five, and block tags `primordia:civic/*` within 24 blocks of the Hall. One needed for every 5 citizens, then +1 each, 5 of a kind. Never below 0 |
| Parties | A street party +5 for 2 days, a festival +2 a star for 3 days (10 at most), and +1 for each idle builder while the town's standing work is Feast, 5 at most. Never below 0 |

Until December 2026 there were twelve lines. Idle citizens, walls, golems and raids no longer move a town's mood; a lost raid still
keeps newcomers away for 2 days. A rival city still has a Safety line of its own (`TownMood.forCity`).

Links carry money too: a Market by a House, and a Workshop by a Market, earn 50 credits a day each; a Temple by a
Workshop is one unhappy point. Spore's own are the Works by a House (money: `docs/town-income.md`),
the Playhouse by a House or the Hall (one happy point each), the Works by a Playhouse or a Temple (one unhappy point
each), and one unhappy point for the Works itself. A building that fills its ward links from all four
plots. The building ghost and the planner show both before you place it. A pair counts the same whichever of the two was built
first, and only finished buildings count.

## Playhouse, Works and civic objects

| Building | Materials | Does |
| --- | --- | --- |
| Playhouse | 16 | Entertains 10 citizens |
| Works | 24 | Jobs for 5 citizens, and money for each House beside it and for the Hall |
| Fountain, Statue, Garden (civic objects) | 1 each | Keeps 5 citizens content |
| Bone Arch (civic object) | 0 | Keeps 5 citizens content. One a town, and only with a Great Bone at the Hall (`docs/home-finds.md`) |
| World Garden (civic object) | 0 | Keeps 25 citizens content. One a town, for one piece of each planet mineral (`docs/minerals.md`) |

Playhouse, Works, House (30) and Watchtower (40) keep Spore's order of 2, 3, 4 and 5. A civic object's real price is its
plot. It names no district, adds no pull (Renown in code), so decorations alone never make a city, and the lamps and
flowers standing on its plot aren't counted a second time. Houses are unhappy in a ward painted for Craft or Arms
(one unhappy point each, `docs/planner.md`), not in a whole quarter as before. Rival cities and colonies don't build any of these (a colony has a mood of its own: `docs/colonies.md`, "Mood"); a colony's "Works" is still its Workshop.

## What it does

| Mood | Word | Work speed |
| --- | --- | --- |
| 80 and up | Joyful | x1.1 |
| 50 | Content | x1 |
| 35 | Restless | x0.95 |
| 20 | Weary | x0.85 |
| below 20 | Angry | x0.75 |

The mood by itself changes no money. As in Spore, only two things do. On the day of a street party or festival the daily money is
**doubled** while the mood is over 50, and during a riot it is **halved** while the mood is under 50. Daily money is what the Town
Chests take in for treasure, the links' money and what held cities pay (a party doesn't double that). A joyful town has 2 more pull on rival cities, a riot takes 5.

## In the square

What goes on can be seen before a number is read. `Moods.showing` says what a town's square shows, `SquarePayload` tells players within 96 blocks every
5 seconds, and `client/moment/SquareScene` draws it by the rules in `core/moment/SquareShow`. **All of it is drawn. No block is placed, nothing burns and
nothing can be taken.** The players keep their controls.

| | Seen | Heard |
| --- | --- | --- |
| Street party | Strings of flags and lanterns from a pole over the Hall, a tall cake, notes and petals | The town's anthem, if it has one, and a bass |
| Protest | Six signs in the ground round the Hall | The protesters, and four lamps lit again when a promise is made |
| Riot | The signs, and heaps of barrels on fire | Four lamps going out as it begins, then a slow, quiet drum. They are lit again when it is over |
| A dawn that paid double, or half | Coins hop from the Hall, or a shut chest stands on its step | |

When it ends, lanterns go out and signs fall one after another. None of its colours is the red, green or blue light that a city is won by.

## Protests and riots

- After a whole day Angry, or three Weary or worse, a fifth of the citizens (two at least, never guards) stop work
  from noon to dusk and stand round the Hall with signs. Use one to hear what they want.
- They go home when it is put right, at a street party or a festival, or when the leader or a steward promises it
  (sneak-use a protester, or the town sheet). A promise not kept in 2 days costs 10 mood.
- After three days of protest that a member was near enough to see, the town riots until the second dusk.
- A street party costs 20 food and 1,500 credits (fund or purse), once every 3 days, not in a riot.

Every day counted is an online day: a town with nobody on keeps its mood as it is. The leader and stewards may throw
parties and make promises. The server setting `townMoods` turns all of it off.

## Numbers

All in `data/primordia/civ_tuning.json`, section `mood`, read through `MoodValue`. A data pack may replace the file.
From Spore: neutral 50, the doubling and halving, a party's +5, the equal 20 that each of the six
sources may give, 10 citizens to an entertainment building, 5 to a civic object and 5 jobs in a Works, a fifth
of citizens protesting. That the three new links give 1 each is ours. The rest are ours.

`TownMood.sway` (how easily a city's people are swayed, by its mood) is what preaching asks (`docs/preaching.md`), with
`TownMood.forCity` for a rival city's mood.
