# Grand acts

Spore's super weapons, under our own names. A town's leader or a steward calls them from anywhere: the Grand acts button on
the Hall's Towns page, `/town act`, or the Spire Stone. Rules: `core/civ/act`, tested by `./gradlew actTests`. World side:
`neoforge/civ/act/GrandActs`, and `neoforge/civ/war/SiegeActs` for what they do to a siege. Numbers: the `acts` part
of `data/primordia/civ_tuning.json`, before the money scale. Server setting: `grandActs`.

| Act | Given by | Cities | Price | Rest | On a city no town holds, or on your town | In your own siege |
| --- | --- | --- | --- | --- | --- | --- |
| Hard Hulls | Stalker | 1 | 2,000 | 3 days | For 60 seconds nothing harms your town's vehicles | the same |
| Stonefall | Hunter | 2 | 4,000 | 3 days | 4 buildings fall, half the guards are down until tomorrow, whoever it has on the road is called back. A giant there loses 60% of its health | Every engine is out and each gate is at least 75% broken |
| Broken Gates | Aggressive | 4 | 16,000 | 5 days | Takes the city: Occupied, in unrest, wrecked. A giant there dies. Every other free city you have met thinks 90 worse of you | In a war for another town's city: gates open, engines out, guards down |
| Quiet Day | Grazer | 1 | 2,000 | 3 days | Your town's mood is 60 at least, a protest or riot ends, people near the Hall are healed, your vehicles are mended | the same |
| Good Word | Kindred | 2 | 4,000 | 3 days | For 2 days the city's opinion of you is 50 at least (a pact still goes by its true one) | |
| Dark Sky | Welcoming | 4 | 16,000 | 5 days | For 2 days its mood is 20 at most, and nobody there drives preachers off | For 120 seconds guards and engines stop, and guards don't hold the square |
| Dead Calm | Forager, Landborn | 1 | 2,000 | 3 days | For 1 day it earns, builds and sends nothing | Engines and vehicles stop for 120 seconds; guards fight on |
| Fat Purse | Adaptive | 2 | 4,000 | 3 days | For 2 days it sends out no raiders, preachers or traders | For one night the war wagon and skiffs stay in and no relief comes in a war between towns |
| Golden Week | Industrious | 4 | 16,000 | 5 days | Fills the Trade bar (+100; a Hermit city: half) | |
| The Last March | most cities won by Force | 6 | 12,000 a city | once ever | Takes every city left: Occupied, loyalty 50, wrecked | |
| The Great Chorus | by Influence | 6 | 12,000 a city | once ever | Takes every city left: Befriended, loyalty 100 | |
| The Grand Bargain | by Trade | 6 | 12,000 a city | once ever | Takes every city left: Partners, loyalty 100 | |

## What is seen

`GrandActShow`, looks only, for anyone within 160 blocks of the city. Stones fall out of the sky on a Stonefall and break nothing
(the buildings that fall do that themselves), the gates burst for Broken Gates, and a Golden Week cheers and glitters. A Dark Sky
hangs a black cloud over the city for as long as it lasts, a Dead Calm lets ash drift down, a Fat Purse glints and a Good Word
sends up notes and hearts. Vehicles spark while their hulls are hard.

## Whose rules these are

The owner's choice (24 Dec 2026): super weapons follow the rules a rival has in the SporeCoop mod, which are Spore's own, but
for one: they can't be aimed at another player's home. So there is no Spire or siege to wait for.

- **Spore's:** which earlier stage gives which, the cities needed (a nation's first city counts, so the town does here), the
  prices, that a last one works once, and the rests of 3 and 5 minutes, with one of our days for a minute. Also the Dark Sky's 120
  seconds (2 days on the map), the Good Word's 90 (rounded up to 2 days), the 90 that Broken Gates costs with everyone, and a full
  bar for the Golden Week. Its files give no label for those four numbers: the reading is from what a guide says each does.
- **Ours:** the rests of Hard Hulls and Dead Calm (we couldn't read them; they have the rest of the others at their price), how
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
