# The town sheet

The screen a player's town opens at its Hall, its Hall Desk, a Job Board or the Totem. It is step 5 of the Bannerlord plan: four
numbers, each with what the next dawn does to it and why, and arrows by the name to the cities the town holds.

| Row | What it is | What moves it |
| --- | --- | --- |
| People | citizens, of the most the town has room for | `Newcomers`, and hunger at dusk |
| Food | the store, and how many days it lasts | yesterday's food by job, builders in the fields, Claim Posts, won tribes; citizens, troops and captives eat |
| Loyalty | the town's mood (`docs/town-mood.md`) | a fifth of the way to its target at each dawn |
| Defenders | what stands between the town and a raid or a rival (`CityDefence`) | soldiers and guards at home, citizens, Watchtowers, engines, golems and the wall, as they stand |

Defenders says whether they would hold against the raid that has been announced (`Defences.holds`). A town's Security and militia still do what they did and are no
longer shown. A city's sheet has its own Defenders (`Defences.city`), the number Force goes by, and one only seen from outside has a word for them.
A rival's third number is its Mood; a held city has Loyalty there, which is another number.

Rules: `core/civ/sheet`, tested by `./gradlew sheetTests`. World side: `neoforge/civ/TownSheets` and `civ/rival/CitySheets`; screen:
`client/TownSheetScreen`. The rows are worked out with the rules that move the numbers (`Moods.tomorrow`, `RivalCities.keep`,
`ClaimPosts.day`), so the sheet can't say one thing and the dawn do another. Change a rule there, never on the sheet.

## Security

Worked out for every town, and not shown. A town needs one guard on a post for every 6 citizens, 2 at least; past 40 citizens each counts half. It heads
for the share of them that it has. Guards without a post count a quarter. Only those at home that day count, so a party on the march leaves the town less safe.

It only helps: at 0 everything is as it was before there was such a number. At 100 a lost raid carries off half as much
(`TownRaidRules.kept`) and robbers stop its caravans half as often (`RobberyRules.robs`). A rival city's Security is another
sum, which its roads move and its people feel: `docs/city-safety.md`.

## Standing work

On a day that dawns with nothing to build, every idle builder, 5 at most, does the one work the town picked. The leader or a steward picks it.

| Work | Each builder adds |
| --- | --- |
| Feast | loyalty heads 1 higher |
| Drill | 1 more militia |
| Fields (what a town starts with) | 4 food at dawn |
| Coin | 20 credits at dawn, so 100 a day at most |

Any open work order or unfinished building of the town means its builders aren't idle. Feast and Drill are worked out live; nothing is saved for them.

## Other cities

The arrows go through the held cities; Towns has **Its numbers** on every city's card. A held city, or one the town knows
(`docs/city-sheet.md`), shows numbers. Any other city that was met shows words: the server sends no number for it. A held
city's Loyalty is its own, with what the next dawn adds. A rival's is its people's mood.

The hero who governs the town (`docs/heroes.md`, "Governors") stands before it beside its marshal. The leader or a steward clicks them, or the governor's name
of a held city, to pick another of their own heroes. What a held city works for is under that name.

## Saved

`TownSheet` in the town's own file (`primordia_towns`, the optional list `Sheets`): security, the work picked, and yesterday's food by job. A town without one reads
as the defaults, and its security starts where it is heading, so no format step was needed (`TownSheetGameTests.anOlderTownGetsASheet`).

## On the screen

The player's own town is a place (`PlaceScreen`, `docs/tribe-screens.md`), seen from above. `Sites` in the sheet says what each number hangs over: the House, the
Granary (or Market), and Guard Post (or Watchtower, or Barracks) nearest the Hall, and the Hall for Loyalty. A number without such a building hangs over a
spot of its own on the square. A click on a number, or on its building, says at the bottom why it moves, with buttons to what changes it. What needs the player is at the
top left; the fund and the day's money at the top right. A city is too far off to be seen, so its numbers are a list,
over the town it was opened from or a plain ground, never over what the player happens to look at.

Along the bottom stand the four steps of the stage (`core/civ/sheet/LoopStep`): Spice, Income, Build and Cities. Each card says how far the town is with
it. The screen opens on the step that needs the player most (`LoopStep.next`): Works first, then a wellspring, then a day that pays, then a vehicle for each
city held and one more, and then cities. The two lines under the cards say what to do about the chosen step, and its gold button, or a second click on
the card, goes there. `Loop` in the sheet carries all of it (`TownSheets.loop`). Works and the Workshop have the step's numbers over them; the city to work on,
as the stage's goal picks it, hangs at the back of the picture. A city nobody has met shows its name and never its place. Under one that somebody has met, all three ways in are said to be open, half open or shut (`WaysIn`), and the step names the
most open one: Force before Influence before Trade among equals. Mood shows five pips, 3 of them
at 50 (`TownMood.lit`). An announced raid, a riot and somebody else who leads a bar at a city the town holds (from 20 of 100) stand in red at the top left. Vehicles are counted on land, at sea and in the air apart (`Vehicles.limits`): the card shows the kind the town has most of, and a click all of them. What is being built is under Build, and the war map under Cities.

## The first time

A player's first town teaches them what it earns by (`TownWalk`). With a Works or Playhouse blueprint in hand, a line goes from where it would stand to
each building that would bring it something, with how much, and every other free plot says what a Works would earn there (`TownEffects.ties`, drawn by
`TieLines`). The lines stay 5 seconds after it is placed. The first time the screen opens after that it waits at Income, then at Mood, with one line each. Choosing anything else, or closing it, ends
that for good. Until the lesson is done, People, Food, Defenders and Cities say that they can wait, unless a number falls or there is a city to go to. The first
dawn that pays is shown once over the Hall (`DawnPay`), when the player is near enough to read it.

## Goods

`TownGoodsScreen` is the town seen from the same height (`TownLook`), with food over the Granary, materials over the Town Chest nearest the Hall and the
fund over the Works, or over the Hall while there is none (`TownSheets.goodSites`). Food and the fund say what the next dawn does to them, by the sheet's own causes;
materials say what came in today. A click on one says what the Town Chest takes for it, by the `town_goods` data map, and how much of the day's most it took.
The pile beside the chest, a block for every 24 materials and 6 at most, is only drawn on this page.

## The rest of the Hall

There are no tabs. Every other page opens from the sheet, from the number it belongs to or from **Your town**, and has one way back.
**Each day** says what the next dawn does to the fund; crates, chests and deals come on top. **Fund** opens `MoneyScreen` as one card.
