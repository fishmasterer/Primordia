# Serving a ruler

A town of players can swear to the ruler of a rival side, as a clan swears to a king in Bannerlord. The town keeps everything that is its
own. The ruler decides its wars and its peace, and pays it. Rules: `core/civ/rival/OathRules`, tested by `WarTests` in `./gradlew civTests`.
In the world: `neoforge/civ/war/Oaths`, kept in `primordia_oaths`, tested by `RivalAimGameTests.aTownServesARuler`. Needs the server's
`townWars` (and so `realmWars`): with either off nobody is offered an oath, and those sworn sleep. None of the numbers is playtested.

## Swearing

The town's leader, in the talk with one who rules a side: its chief at the bell, the ruler met on the road, or the ruler in the great hall.
"Swear to serve them", and once more to confirm. He takes the oath only if all of this holds:

- he thinks at least 10 of the town,
- the town is at war with nobody, a town of players included, and has no truce with him,
- the town has no allies. An alliance should swear as one or not at all; for now it is not at all, and a town in service makes no alliance,
- the town serves nobody yet, and has not broken an oath in the last 10 days.

A new leader inherits the oath.

## What it means

- **His wars are the town's.** The town joins every war he is in, on his side, at once, and every one he begins or is drawn into later. A
  truce of the town's own does not hold against that. It is a war like any the town has (`docs/town-wars.md`): it stands still while none
  of its players is there, his enemies' lords besiege the cities it holds and come to it only while it goes on, and what happens in it
  counts for it.
- **His peace is the town's.** When he makes peace, the town is at peace with that side, with the truce that follows. A town in service
  declares no war, plants no War Banner and orders no dawn raid against a side it is at peace with, asks for no peace, buys none, and is
  offered none.
- **Nobody declares on it alone.** Rivals weigh war on his side, not on the town.
- **Never town against town.** A war of his with another side of players is not the town's: towns of players fight each other only by
  their own rules (`docs/player-wars.md`).
- **It keeps what it has**: its land, its fund, its buildings, and every city it holds or takes.

## Pay

- **At dawn** he pays half of what the town pays its own troops that dawn (garrison, parties, the garrisons of its cities, hired heroes),
  into the town's fund. Not on the day it swore, and not at a dawn none of its players is there for.
- **For his enemies**: 5 for each of them that falls to the town's troops in a war of his, up to 200 a day. What falls to it of anybody
  else is not paid for.

## Leaving

The leader, in the same talk: "Leave their service", and once more to confirm. Not while a city the town holds is under siege, since the
peace that follows would lift it.

- The town is at peace with his enemies at once, with the usual truce.
- There is a truce of 5 days between the town and him.
- He thinks 30 less of the town.
- Nobody takes the town's oath for 10 days.

**It ends with no loss** when his side is no more: at the next dawn the town is told, and may swear to another at once.

## Not built yet

- Sway for a town in service, and with it calling his lords to an army and a voice in his votes (`docs/clans.md`). A town in service
  does not stand for ruler.
- An alliance that swears as one.
- A page that shows whom the town serves. For now the talk with the ruler says so, and the leader is told at every dawn's pay.
