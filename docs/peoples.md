# Peoples

A people is its wild species, grown up. Every rival city has a species (`RivalCity.species`), and its body says four things about the people
who live there: how they live, what they respect, when they are awake and what they like. Trade goes by
it: what a city buys, sells and makes ("Whose body" in [city-prices.md](city-prices.md)), and where wing people and burrowers trade ("Home markets on the land" in [doors.md](doors.md)). How far a party of theirs on the roads sees at each hour goes by
when they are awake ([scouting](scouting.md#who-notices-you)), and what a city asks goes by what its people can't do ([below](#what-goes-by-it)).
Wars and standing don't yet.

Rules: `core/people/People`, `WayOfLife` and `Contest`, tested by `./gradlew civTests` (`PeopleTests`). World side: `neoforge/civ/rival/CityPeople`.
Nothing is saved: it is worked out from the body each time, and the same body always gives the same answer.

## The way of life

The first line that fits is the one. Attack, defence and health are the body's own stats (`StatCalculator`), and diet comes from its mouths (`Diet`).

| | Body | Way of life |
| --- | --- | --- |
| 1 | The city is on the sea floor, or the body has Swim or Gills and no legs | eats only meat: Hunting pack, or Hidden hunter with Stealth; anything else: School |
| 2 | Glide | Wing |
| 3 | Dig, or the city is in the caves | Burrower |
| 4 | Eats only meat | Hidden hunter with Stealth, or with attack at least 1.5 times its defence (`STRIKES`) and 12 health or less (`FRAIL`); otherwise Hunting pack |
| 5 | Armoured: defence of 6 or more (`ARMOURED`), no less than its attack, and at least 0.4 of its health (`ARMOUR_SHARE`) | Tank |
| 6 | Eats only plants, or has no mouth | Herd |
| 7 | Eats both | Hunting pack with attack at least 1 above its defence (`FIERCE`); otherwise Scrounger |

In code these are `HERD`, `PACK`, `STALKER` (Hidden hunter), `TANK`, `WING`, `BURROWER`, `SCAVENGER` (Scrounger) and `SCHOOL`: the glossary has Pack, Stalker and
Scavenger for other things.

| Way of life | Respects |
| --- | --- |
| Hunting pack | a fight |
| Herd | standing your ground |
| Tank | outlasting them |
| Wing | a race in the air |
| Hidden hunter | being found |
| School | a race in the sea |
| Burrower | a race through the earth |
| Scrounger | nothing but a good price |

## How common each is

Measured on 5,200 peoples of land cities (100 worlds, 13 kinds of land, 4 each), drawn as the game draws a city's. `PeopleTests` prints this table, and fails if Herd,
Hunting pack and two others aren't each 5% or more, or if one is over 45%.

| Way of life | Worlds begun in 0.50.0 or later | With the parts from before 0.49.0 |
| --- | --- | --- |
| Hunting pack | 27.2% | 26.3% |
| Herd | 18.4% | 22.7% |
| Scrounger | 18.0% | 23.0% |
| Tank | 16.5% | 16.0% |
| Wing | 9.7% | 4.3% |
| Hidden hunter | 5.3% | 3.3% |
| Burrower | 4.9% | 4.4% |
| School | 0%: they live in the sea | 0% |

## Awake

Night eyes: by night. A Hidden hunter without them: at dusk and dawn. Everybody else: by day. Of the newer worlds' land peoples that is 18.3%, 4.1% and 77.6%.

## What they like

Two displays they like, one they dislike and a favourite food. It is the taste every wild creature of the species has (`Taste.generate`, with the species' own diet),
so what impresses the creature in the wild is what its city likes.

## Where it is shown

For a city that was met, held or rival, and never for one only heard of:

- **The Atlas**, beside the city: a line under its name, "Its people: Herd, awake by day". The mouse over it says the rest.
- **The city's sheet** (`docs/town-sheet.md`): "Its people" under its numbers, and the rest at the bottom with a click on it.

What they respect is told at once. What they like is told only while the town knows the city's numbers (`CitySheet.known`, `docs/city-sheet.md`); until then the server
doesn't send it, and a line says that it isn't known yet.

## What goes by it

- **Battles**: how each people holds and breaks, and its hours ([battle-ai.md](battle-ai.md), "Bodies, ground and hour").
- **Sieges**: what a city has against wings, whether it feels somebody dig ([sieges.md](sieges.md), "Over the wall and under it"), how long its food lasts, when it comes out ("What it eats"), and how each side holds in an assault ("Courage").
- **What a city asks for**: a people asks for what its home, senses and way of life keep it from doing itself (`docs/city-missions.md`, "What its own people can't do").
- **What a planet's camp asks for**: the same rule, read off the body of the people who live there (`docs/planet-peoples.md`, "What its own people can't do").
- **Villagers**: Minecraft's villagers are a people of their own, a herd that judges a body by the food chain ([villagers.md](villagers.md)).
