# When a city has had enough of its ruler

The cities of a civilization don't all stand by its ruler for ever. One that was conquered resents it, one that is hungry and unsafe blames whoever rules it, and one that has had enough
throws them out. This is for cities that rivals rule. A city that a town took by force has its own loyalty and its own rebellion (`docs/city-sheet.md`).

Rules: `core/civ/rival/CityUnrest`, tested by `RoamTests` in `./gradlew civTests`. In the world: `neoforge/civ/rival/Unrest`, tested by `RoamGameTests.aConqueredCityRises`.
The Journal has a page "Cities that rise", the Test menu a guide "A city rises against its ruler".

- **Which cities.** Every one that is ruled from another: not a capital, a city that stands alone, a castle, or one that sleeps before a town has come.
- **Loyalty**, 0 to 100, begins at 60, and at 40 for a city that lords have just conquered. At each dawn it goes a tenth of the way to the mood of its people, which is made of their food, homes,
  leisure, a late defeat and how safe the city is (`docs/city-safety.md`). Being conquered takes 45 off that mood at first, a little less each day, and nothing after 30 days.
- **So** a conquered city whose people are at 55 or more settles, one at 50 is ready to rise after 8 days and for 9, one at 40 after 5 days and for three weeks. Any other city is only after
  long misery, with its people under 25.
- **From 35 down it is restless.** Chat tells the towns that have met it, people in the street speak of it, and the Atlas has a line for it.
- **Below 25 it rises** one day in four, the same numbers as for a city a town holds. Not while it is besieged, nor while a lord of its ruler's stands within 160 blocks of it.
  The size of its garrison doesn't matter, for a rival city's garrison is of its own people. Its own lord is one of them too, and makes for home.
- **What follows.** A quarter of the garrison stays true to the ruler and falls. The city goes back to the civilization it was conquered from, if that still stands and it was conquered less than
  30 days ago. Otherwise it stands alone, with a name and colour of its own. Its side is at war with the one it left from that day, truce or not. What it had agreed through its old ruler is over.
- **A town at war with that ruler** is liked 15 more by a city that rises and that it has met.
- **Conquered back** by its own side within 30 days, it is as loyal as any other of theirs. Taken by a third side, it still remembers its first.

**What a player can do about it.** Everything that makes a city unsafe or hungry works against its ruler: robbed carts, raided tribes, an empty market, a hideout nobody clears. Everything that helps
its people calms them. Beating the ruler's lords near by takes away what keeps it quiet. A city that stands alone has no ruler's lords to help it.

World data `primordia_city_unrest`: the loyalty of each city that is ruled from another, by which side, and from whom and when it was conquered. An older world begins with every city at 60.

**How it goes** (30 days on the full map, `docs/realm-bench.md`, with 35 in place of 45): three cities were conquered, two of them in the last days, and none rose. Cities ruled from another stood at 53 on
average, and nowhere but in a conquered one were people restless. So the map doesn't fall apart by itself. Such a city is on the edge, and what lords and players do near it decides.

**From Bannerlord:** loyalty that drifts, what a foreign ruler, hunger and low security take from it, one day in four, at war with the old ruler at once, and lords near by who keep a city down.
**Ours:** it drifts to the people's mood, resentment ends after a month, and a city goes home if it can.
**Left out:** a new clan of rebels with lords of its own. The city's own lord leads it, as before.
