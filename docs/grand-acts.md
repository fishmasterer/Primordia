# Grand acts

Spore's super weapons, under our own names. A town's leader or a steward calls them from anywhere: the Grand acts button on
the Hall's Towns page, `/town act`, or the Spire Stone ("Picking one" below). Rules: `core/civ/act`, tested by `./gradlew actTests`. World side:
`neoforge/civ/act/GrandActs`, and `neoforge/civ/war/SiegeActs` for what they do to a siege. Numbers: the `acts` part
of `data/primordia/civ_tuning.json`, before the money scale. Server setting: `grandActs`.

| Act | Given by | Cities | Price | Rest | On a city no town holds, or on your town | In your own siege |
| --- | --- | --- | --- | --- | --- | --- |
| Hard Hulls | Stalker | 1 | 2,000 | 3 days | For 60 seconds nothing harms your town's vehicles | the same |
| Stonefall | Hunter | 2 | 4,000 | 3 days | 4 buildings fall, half the guards are down until tomorrow, whoever it has on the road is called back. A giant there loses 60% of its health | Every engine is out and each gate is at least 75% broken |
| Broken Gates | Aggressive | 4 | 16,000 | 5 days | Takes the city: Occupied, in unrest, wrecked. A giant there dies. Every other free city you have met thinks 90 worse of you | In a war for another town's city: gates open, engines out, guards down |
| Quiet Day | Grazer | 1 | 2,000 | 3 days | For 2 days your town's mood is 60 at least and nobody protests. Every rival's Influence in your cities is halved at once, people near the Hall are healed, your vehicles are mended | the same |
| Good Word | Kindred | 2 | 4,000 | 3 days | For 3 days the city's opinion of you is 50 at least (a pact still goes by its true one) | |
| Dark Sky | Welcoming | 4 | 16,000 | 5 days | For 2 days its mood is 20 at most, and nobody there drives preachers off | For 120 seconds guards and engines stop, and guards don't hold the square |
| Dead Calm | Forager, Landborn | 1 | 2,000 | 3 days | For 1 day it earns, builds and sends nothing | Engines and vehicles stop for 120 seconds; guards fight on |
| Fat Purse | Adaptive | 2 | 4,000 | 3 days | For 2 days it sends out no raiders, preachers or traders, and nobody else's goods move its Trade bar | For one night the war wagon and skiffs stay in and no relief comes in a war between towns |
| Golden Week | Industrious | 4 | 16,000 | 5 days | Fills your Trade bar, whoever led it and whatever the city thinks of you. Your first offer within 7 days costs a quarter less | |
| The Last March | most cities won by Force | 6 | 12,000 a city | once ever | Takes every city left: Occupied, loyalty 50, wrecked | |
| The Great Chorus | by Influence | 6 | 12,000 a city | once ever | Takes every city left: Befriended, loyalty 100 | |
| The Grand Bargain | by Trade | 6 | 12,000 a city | once ever | Takes every city left: Partners, loyalty 100 | |

## Picking one

`ActRowScreen`, a place as the other Civilization screens are: the acts the town was given, nearest first, and a last one, each on a stone
before the Hall. What stands on the stones and where is `core/civ/act/ActRow`; how each act stands, and what it would change, the server
says (`ActRows`, `ActRowPayload`).

- A stone has its way's colour once the town has the cities for it, and is grey before. Under it: Ready, the days it still rests, or the
  cities it needs. "The last act" has no name until the town has enough cities for its way to be known.
- An act that falls on a city has a row of cities. The strip over the words shows what would be different there, before and after.
- Two lines say what it does, which earlier life gave it and how long it rests; for one that can't be called, what is in its way.
- The gold button calls it (`/town act <act> <city>`) and closes the screen, so that the call is seen. For a last act it calls the vote.
- A town of several players can have more than three: < and > turn the row.

## When one would help

One line on the tracker, "Call Quiet Day at the Hall (2,000)", for whoever may call it, once the town's lesson is done. The town must have the
act, the cities for it and its price in the fund, and the act must be rested. `ActCalls` picks the first of these whose moment it is:

| Act | Its moment |
| --- | --- |
| Hard Hulls | A town vehicle near you is under half its health and was struck in the last 10 seconds |
| Stonefall | You are in camp before a city whose gates are whole |
| Dead Calm | A city it can reach has announced a move against you for the next dawn, which it puts off by a day |
| Quiet Day | Mood under 50, or a protest or riot |
| Fat Purse | A rival has led a bar at one of your cities for 2 days, and the act can reach a city of theirs |
| Good Word, Broken Gates, Dark Sky | You picked Trade, Force or Influence for the city you work on, and that way is shut there |
| Golden Week | You picked Trade, and the fund holds its price and the city's smallest offer |

The days a rival has led are counted from when the world was last opened.

## What is seen

Looks only, for anyone within 160 blocks, and everyone keeps the controls. The server says what happens (`GrandActShow`, `ActPayload`),
the client shows it (`ActMoment`), the seconds are in `core/moment/ActBeats` and the drawing, which knows no Minecraft, in `core/fx/ActFx`.

- **The call**, for all twelve: the caller rears up and roars, and a line of light in the way's colour goes up from them: a horn for
  Force, voices for Influence, bells for Trade. Walking off ends the pose, not the act. The strike sets out 1.6 seconds into it. One that
  waited for a siege strikes without a call.
- **The strike**, 6 seconds, and **the sign** that stays for as long as the act is at work:

| Act | Strike | Sign |
| --- | --- | --- |
| Hard Hulls | Plates of light close round each vehicle | A faint shell and a glint; a plate lights where it turned a blow; it flickers for the last 5 seconds |
| Stonefall | The sky reddens and 14 burning stones fall, on the buildings that come down first | Smoke over what fell, until the next dawn |
| Broken Gates | All gates shake, then burst at once | Dust at the gates for a day |
| Quiet Day | One bell and a soft ring; people lie down where it passes; doves come | The doves, by day and not in rain. Run at one and it flies off |
| Good Word | Four lines of notes go in at the gate nearest to whoever looks and through the streets, people look up and nod | Warm windows, and a line of notes every 20 seconds |
| Dead Calm | The wind runs once round the wall and stops; it goes quiet and grey | Motes that hang in the air and straight smoke |
| Fat Purse | Four purses drop before the gate nearest to whoever looks | Three guards sit there counting, and sleep there by night |
| Dark Sky | A black cloud closes over the city like a lid, with lightning | The cloud, and a flash every 15 seconds |
| Golden Week | Beams of gold light, falling coins, five wagons roll in | Bunting and stalls on the square for a day |

Stonefall and Broken Gates are kept as running for a day only for their signs. A Golden Week runs until the first offer, but its stalls stay a day. The city's buildings are held up
until the stones land (`CityLooks.hold`). A Broken Gates that takes the city leaves its red rings out, because the scene for a city won
by Force follows. The last acts have the call, and scenes of their own.

Limits: at most 400 bits of light, far fewer on a phone or with Minimal particles; no more than three flashes a second and none with
"hide lightning flashes"; the knock of a landing stone follows Screen Shake and Damage Tilt; each act can be followed with the sound off.

## Whose rules these are

The owner's choice (24 Dec 2026): super weapons follow the rules a rival has in the SporeCoop mod, which are Spore's own, but
for one: they can't be aimed at another player's home. So there is no Spire or siege to wait for.

- **Spore's:** which earlier stage gives which, the cities needed (a nation's first city counts, so the town does here), the
  prices, that a last one works once, and the rests of 3 and 5 minutes, with one of our days for a minute. Also the Dark Sky's 120
  seconds (2 days on the map), the 90 that Broken Gates costs with everyone, and a full
  bar for the Golden Week. Its files give no label for those four numbers: the reading is from what a guide says each does.
- **Ours:** the Good Word's 3 days (Spore's 90 seconds would be 2; it takes 3 to fill a bar and make the offer), that a town may call one
  of the three 16,000 acts in any 5 days, the quarter off after a Golden Week, the rests of Hard Hulls and Dead Calm (we couldn't read them; they have the rest of the others at their price), how
  long those two and the Fat Purse last, how many buildings Stonefall brings down, the mood and opinion numbers, and the vote.
- **Different on purpose.** Spore's bribe makes a city's vehicles fight each other. A city here has few, so ours keeps them in.
- **Marks.** Any member's lineage marks count for the whole town, from the first dawn they are on as a member (the
  leader's at once), while they are away too, and until they leave the town. Someone who hatched on land has the mixed eater's act. The town's style always gives its Tribe act.
- **Last acts** have no mark. Spore gives the last one of a nation's speciality. A town here has none, so the way it won most cities stands in.
- **Counting.** A city that another took in is no city of its own here, though it flies a banner. Days are the world's, as a city's own are.

## In a siege

A city that the town besieges is struck in the way of the last column, when the night's fighting has begun and besiegers are there. An
act called by day waits, saved. If the siege ends first the fund gets the price back, even if a member paid it, and the act is ready again.
Dark Sky also waits until an outer gate is open (and a Builder city's inner one), so it isn't spent on a shut wall. Broken Gates doesn't wait
if no town holds the city: it takes it, and the siege is over.

## The vote

The leader or a steward calls a last act. Every member online gets the cities it would take, the price, and
Yes and No; `/town vote` shows the card again. It passes once more than half of the members who were online at the call have
said yes, within 5 minutes. No answer is a no, and whoever called it counts as a yes, so a town of one needs no vote.

- Nothing is paid until it passes. Then the caller pays as for any town purchase. If the caller has left, the fund pays
  through any leader or steward online; nobody else's purse is touched.
- A steward can't call it while no other member is online: only the leader may use it alone.
- Only cities that were on the card, and that nobody holds by then, are taken and paid for. One that can't join after all is paid back.
- A failed vote can be called again after one of the town's online days. A restart drops an open vote.
- If it brings in every banner the Spire needs, the stage ends with it, at the Spire or at the Hall of a town that has none. The page and the vote's card say so
  before anyone votes. At least half of the banners must be the town's own. If they are not, the leader raises the last banner once they are, and it still counts as the last act.

## Other players

- No act touches a player's town: not its Hall, buildings, chests, land or people.
- A city another town holds can be struck only in a siege, and only while `TownWars.cityWar` says there is a war for it
  (setting `townWar`). That is asked when the act is called and again when it falls. Every member of the holding town who is on is told both times.
  Dark Sky doesn't stop players: a defender in the square still holds it.
- Every other act reaches only cities no town holds. A city another town besieges, or one that a held city took in, is left out.
- Rests count the town's online days, and an act belongs to the town. Members are told who called what.
