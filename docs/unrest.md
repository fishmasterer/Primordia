# When a city has had enough of its ruler

The cities of a civilization don't all stand by its ruler for ever. One that was conquered resents it, one that is hungry and unsafe blames whoever rules it, and one that has had enough
throws them out. This is for cities that rivals rule. A city that a town took by force has its own loyalty and its own rebellion (`docs/city-sheet.md`).

Rules: `core/civ/rival/CityUnrest`, tested by `RoamTests` in `./gradlew civTests`. In the world: `neoforge/civ/rival/Unrest`, tested by `RoamGameTests.aConqueredCityRises`.
The Journal has a page "Cities that rise", the Test menu a guide "A city rises against its ruler".

- **Which cities.** Every one that is ruled from another: not a capital, a city that stands alone, a castle, or one that sleeps before a town has come.
- **Loyalty**, 0 to 100, begins at 60, also for a city that lords have just conquered and spared. It is 40 if they plundered it, and 34 if they wrecked it, which makes its people restless at once. At each dawn it goes a tenth of the way to the mood of its people, which is made of their food, homes,
  leisure, a late defeat and how safe the city is (`docs/city-safety.md`). Being conquered takes 35 off that mood at first, a little less each day, and nothing after 30 days.
- **So** a plundered city whose people are at 50 or more settles, one at 45 is ready to rise after 12 days and for 2, one at 40 after a week and for 16. A spared one settles from 40, and a wrecked one is ready after 5 days at 40 and settles from 50. Any other city is only after
  long misery, with its people under 25.
- **From 35 down it is restless.** Chat tells the towns that have met it, people in the street speak of it, and the Atlas has a line for it.
- **Below 25 it rises** one day in four, the same numbers as for a city a town holds. Not while it is besieged, nor while a lord of its ruler's stands within 160 blocks of it.
  The size of its garrison doesn't matter, for a rival city's garrison is of its own people. Its own lord is one of them too, and makes for home.
- **What follows.** A quarter of the garrison stays true to the ruler and falls, and its people take up arms until it is as full as it fills itself, so it is no empty prize.
  The city is at war with the ruler from that day. What it had agreed through them is over. It thinks of every town what it thought before.
- **Where it goes.** To the civilization it was conquered from, if that still stands and it was less than 30 days ago, and the war is theirs too. If that one has a truce with the ruler, the city
  stands alone until the truce is over, and then goes home. If its home is gone it stands alone for good, with a name and colour of its own.
- **One that was a town's** never comes back by itself. It stands alone, the town's members who are on are told, and the Atlas has a line for it. For 30 days the town's leader can ask its governor to take it in
  again ("Take Fernhaven in again"): it is Joined at 60 loyalty, and the town has declared war on that ruler. Not in a truce with them. One that the town sold doesn't ask.
- **Once in 30 days** at most does a city rise, so that it doesn't go back and forth.
- **Conquered back** by its own side within 30 days, it is as loyal as any other of theirs. Taken by a third side, it still remembers its first.

**What a player can do about it.** Everything that makes a city unsafe or hungry works against its ruler: robbed carts, raided tribes, an empty market, a hideout nobody clears. Everything that helps
its people calms them. Beating the ruler's lords near by takes away what keeps it quiet. A city that stands alone has no ruler's lords to help it.

World data `primordia_city_unrest`: the loyalty of each city that is ruled from another, by which side, and from whom and when it was conquered, and for 30 days which cities rose. An older world begins with every city at 60.

**How it goes** (30 days on the full map, `docs/realm-bench.md`, with 35 in place of 45): three cities were conquered, two of them in the last days, and none rose, so a rising is seen in the tests only. Cities ruled from another stood at 53 on
average, and nowhere but in a conquered one were people restless. So the map doesn't fall apart by itself. Such a city is on the edge, and what lords and players do near it decides.

**From Bannerlord:** loyalty that drifts, what a foreign ruler, hunger and low security take from it, one day in four, at war with the old ruler at once, and lords near by who keep a city down.
**Ours:** it drifts to the people's mood, resentment ends after a month, and a city goes home if it can.
**Left out:** a new clan of rebels with lords of its own. The city's own lord leads it, as before.
