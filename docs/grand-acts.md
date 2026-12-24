# Grand acts

Step 7 of making the Civilization stage work as Spore's does: its nine super weapons, under our own names. A town calls
them at the Spire Stone of a finished Unity Spire. Rules: `core/civ/act`, tested by `./gradlew actTests`. World side:
`neoforge/civ/act/GrandActs`, and `neoforge/civ/war/SiegeActs` for the four that strike a siege. Numbers: the `acts` part
of `data/primordia/civ_tuning.json`, before the money scale. Server setting: `grandActs`.

| Act | Route | Cities | Price | Rest | What it does |
| --- | --- | --- | --- | --- | --- |
| Stonefall | Force | 2 | 4,000 | 3 days | Every engine of a walled city you besiege is out, and each gate is at least 75% broken. A giant there loses 60% of its health |
| Broken Gates | Force | 4 | 16,000 | 5 days | Every outer gate opens, engines are out, guards go down (each gets up once, as usual). A giant there dies |
| The Last March | Force | 6 | 12,000 a city | once ever | Takes every city left; they join as Occupied, loyalty 50 |
| Quiet Day | Influence | 1 | 2,000 | 3 days | Your town's mood is 60 at least, a protest or riot ends, members and citizens within 64 blocks of the Hall are healed |
| Dark Sky | Influence | 4 | 16,000 | 5 days | For 120 seconds a besieged city's guards and engines stop, and guards don't hold the square |
| The Great Chorus | Influence | 6 | 12,000 a city | once ever | Takes every city left; they join as Befriended, loyalty 100 |
| Fat Purse | Trade | 2 | 4,000 | 3 days | For one night of siege the war wagon and skiffs stay in and no relief comes |
| Golden Week | Trade | 4 | 16,000 | 5 days | Fills the Trade bar (+100) of a city you have met that no town holds (a Hermit city: half) |
| The Grand Bargain | Trade | 6 | 12,000 a city | once ever | Takes every city left; they join as Partners, loyalty 100 |

## Where the numbers come from

Cities needed, prices, and "one last act for a side, ever" are Spore's, read from a public reconstruction of its code. How long each rests is
from Sky's copy of the game: 3 and 5 minutes, and one of our days stands in for a minute. Its list also gives the Dark Sky's 120 and the
Golden Week's 100, which no label explains; a guide says the first lasts a while and the second fills the bar. The other strengths, the
vote and the loyalty a last act leaves are ours.

- **Which act a town has earned.** Spore counts all of a side's cities and gives the last act of the side's own speciality.
  Ours counts Atlas cities the town holds itself (never free or Charter cities, nor an ally's). At least one must have been won
  by the act's route, and for a last act no other route may have won more. A town here has no fixed speciality, so how it won its cities stands in for one.
- **Sieges.** Spore's weapons strike any city at any time. Ours strike only a city the town besieges itself, because a
  city here fights only in a siege. An act called by day waits, saved, until the night's fighting has begun and besiegers are there. If
  the siege ends first the fund gets the price back, even if a member paid it, and the act is ready again.
- **Dark Sky** also waits until an outer gate is open (and a Builder city's inner one), so it isn't spent on a shut wall.
- **Fat Purse.** Spore's bribe takes over a city's vehicles. Ours sends them in for the night, with the relief.

## The vote

The leader or a steward calls a last act at the stone. Every member online gets the cities it would take, the price, and
Yes and No; `/town vote` shows the card again. It passes once more than half of the members who were online at the call have
said yes, within 5 minutes. No answer is a no, and whoever called it counts as a yes, so a town of one needs no vote.

- Nothing is paid until it passes. Then the caller pays as for any town purchase. If the caller has left, the fund pays
  through any leader or steward online; nobody else's purse is touched.
- A steward can't call it while no other member is online: only the leader may use it alone.
- Only cities that were on the card, and that nobody holds by then, are taken and paid for. One that can't join after all is paid back.
- A failed vote can be called again after one of the town's online days. A restart drops an open vote.
- The leader still raises the last banner, and at least half of the banners must still be the town's own.

## Other players

- No act touches a player's town: not its Hall, buildings, chests, land or people.
- A city another town holds can be struck only by a siege act, and only while `TownWars.cityWar` says there is a war for it
  (setting `townWar`). That is asked when the act is called and again when it falls. Every member of the holding town who is on is told both times.
  Dark Sky doesn't stop players: a defender in the square still holds it.
- Golden Week and the last acts reach only cities no town holds. A city another town besieges, or one that a held city took in, is left out.
- Everything counts the town's online days, and belongs to the town. Members are told who called what.
