# The city sheet

Every city, yours, held or rival, runs on the same four numbers. For all five of the town sheet, with why they move, see `docs/town-sheet.md`. The Atlas shows them beside a met city, and on your own
Hall's tooltip. It is step 1 of the Bannerlord plan: nothing else in the game read the squads or the voices then.

| Number | A rival or held city | Your town |
| --- | --- | --- |
| Food | days its stock of food lasts | days its store lasts |
| Order | its people's mood (`PreachRules.mood`) | its Mood; left out with moods off |
| Garrison | its guards fit to fight, in squads, and how many are hurt | its Guards |
| Militia | those who join a siege's rally: half the garrison and 20 at the most (`GuardRules.militia`) | not shown |

Order is the mood under one name, not a third number beside mood and loyalty. A held city's loyalty is still its own thing.

**What you can tell.** A town knows a city's true numbers if it holds it, if the city is Friendly (30), or for 3 online days after
a member was there. Otherwise the card says how it looks from outside: "Looks well fed and Content, with a strong garrison".

**Its people.** The card and the city's sheet also say how its species lives, what it respects and when it is awake, from the day the town met it. What it
likes is told only while the town knows the numbers: `docs/peoples.md`.

**The crowd** (`core/civ/rival/CrowdTalk`, `civ/rival/CityCrowd`). Everybody in a city talks (`docs/city-folk.md`), and each says one true thing
about it: the food, the mood, the guards, its ways, what it wants or sells, or what it thinks of your town. The next person
says something else. Three different people in a day and the town knows the numbers for 10 online days. In a hungry,
starving, Weary or Angry city the third may ask to come home with you and bring 1 to 3 others, once every 3 online days, if a House has room:
"Take them with you" agrees. They come for nothing, and the city thinks 5 less of you unless it is Kindred. Someone in a scene
says what the scene is about instead. The days are kept in the standing's progress under `crowd`.

Rules: `core/civ/rival/CitySheet`, `Garrisons` and `Voice`, tested by `./gradlew civTests`.

## Garrisons

`RivalCity.roster().garrison()` is a list of squads (`docs/squads.md`) of the city's own species, and they are who they are. The dead and
the captured are gone, the hurt are in their squad, and `RivalCity.guards` counts those at home who can fight. `RivalCity.guardsAtMost`,
twice what the city keeps by itself (below), says only how many it has room for. In a save from before those sizes each city that no town holds is as full
as it was, of that half (`RivalCity.regarrisoned`).

At dawn (`Garrisons.dawn`, `neoforge/civ/war/CityTroops`):

- **It hires.** Each of its voices gives it one recruit (`A_VOICE`), the least trained first, while there is room: up to 4 a dawn in a city
  a town holds, 2 in a village. One nobody holds takes one a dawn (`A_DAWN`), up to half of its room (`RivalCity.resting`: 5, 8, 13, 14 or 21 by its level, times 1.6 for a Martial city, 1.7 for a Builder, 0.8 for a Hermit and 0.5 for a Devout one), which is also what it is founded with, for its lords bring it others (`docs/sieges.md`). They are the same people a player could have hired there that day (`docs/squads.md`), so a city that has bled has fewer to offer.
  Nobody joins while it has less than a day's food in store, so a city that is robbed stays weak, nor on the day it lost a raid or a siege, nor the next (`SHAKEN`). In a city a town holds, each voice's first place is left for the holder.
- **It trains.** Those at home drill 100 experience a day until they have the rank the city trains to (`Garrisons.rank`): Levies in a village,
  Guards from level 2, the first 40 Veterans from level 4. A Martial city is one rank better, but only one of level 5 has Elites. A Levy is a Guard in
  3 dawns, and a Guard a Veteran in about 6.
- **It shrinks.** With more than it has room for, one leaves a dawn.

A new city is founded with all its places filled (`RivalCity.mustered`). The hurt serve again after 2 days, or the next day after a siege. Captives sold to their own
city join its garrison again. What a choice after a win does to Order belongs in the holder's standing progress, as a lean does. Clamp a lean when it is written.

### The garrison of a city you hold

Rules: `core/civ/war/HeldRules`; world side: `neoforge/civ/war/HeldCities`. Open the Party screen in the city to see it.

- **It is yours.** Leaders and stewards move troops between it and their party. It is the garrison that defends the city.
- **Wages** are only what the limit below is counted in: a town pays none now (`town_wages`, `docs/squads.md`). Where they are paid they come from the town's fund at the town's own dawn, as for the troops at home. Without pay for 2 days they leave. A town that
  held a city before garrisons were paid, or that a city has just joined of its own will, is told a day ahead what it will cost. The city's own stores feed them.
- **Wage limit.** 200 a day for each level of the city, before the money scale, in steps of 50 up to 5000. Once the city has a governor, which is
  after its unrest, it hires one troop a dawn from each voice while the wages stay within the limit. The limit only stops hiring: nobody is sent away for it.
- **Rebellion.** A city taken by force whose loyalty is under 25 rebels one day in four, as in Bannerlord. It doesn't while one troop for every 6 citizens
  can fight there, while it is besieged, or while a member of the town that holds it is there. None of that lifts its loyalty, which can go on
  falling to 0. The town is told once its loyalty comes down to 35.
- **Loyalty and pay.** A held city pays all its money from loyalty 50 up, less below that, half at 25, and nothing under 25.

The limit and what became of the city are kept in the holder's standing progress under `held`, so they needed no save change.

## Voices

Four people speak for each city: its chief, market keeper, captain and speaker. Each has two tempers, on two of the three marks
they judge a town's name by (`docs/town-name.md`), and an opinion of its own chief, 0 at first.

What a voice thinks of a town is the city's relation to it, what the voice makes of its name, and the voice's lean, which is kept per town in the standing's
progress under `voices`. It moves by up to 60 either way, by what the town does for that person: `docs/city-folk.md`.

## Saving

`primordia_rival_cities` v3: each city has `Garrison` and `Voices` (v5: a squad's `Xp` in place of fights won and days drilled; v7: the squads lead,
and `GuardsDown`, `GuardsDownUntil` and `Wounds` are gone, so a place that was waiting for a dead guard's successor reads as someone hurt who comes back). A city from before is given both as it is read, from its id
and size, the same every time.
