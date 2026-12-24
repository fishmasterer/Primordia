# Preaching

Winning a rival city's people over with vehicles, as Spore's cultural vehicles do. The rules are in `core/civ/vehicle/PreachRules`,
tested by `./gradlew vehicleTests`; the world side is `neoforge/civ/vehicle/Preaching`.

## How it works

Park a vehicle with a horn, drum, harp or stage, and no weapon, within 24 blocks of a rival city's edge. Stay aboard, or have a guard
crew work it or go there by itself (`docs/vehicle-orders.md`). Citizens come out to listen, day or night, and every 10 seconds (a **tick**) some of them come over.

| What | Number | From |
| --- | --- | --- |
| Citizens one small horn, drum or harp wins in a tick | 0.15 | Spore |
| All of them together, for each vehicle after the first | +15% | Spore's number; how it is added is ours |
| A big horn, gong, organ or stage | x1.5 | ours |
| A held Devout city | one step better, +0.5 | ours |
| The city's mood (`TownMood.sway`) | x1.5 angry to x0.5 joyful | ours |
| Its trait | Devout x1.5, Hermit x0.5, a Builder city of more Renown x0.5 | as other Influence |
| Turned back in a tick, preaching or not | 0.02, and 0.02 for each Temple or Playhouse | ours |
| What the city thinks of the town, for each citizen won over | -1 relation | Spore |
| How long a tick is | 10 seconds | ours |

Outshining and the Welcoming mark count as they do for all Influence.

**The Influence bar is the share of the city that leans to you.** Preaching moves it by citizens; festivals, landmarks and visitors move
it as before. Only those won by preaching drift back, so `CityStanding.progress("preach", "swayed")` keeps how many they are, in
hundredths of a citizen. At 100 the city joins as Kindred.

## Crowds

A rival city's mood comes from its food, homes, Temples and Playhouses, and whether it was beaten lately. From 60 the crowd dances, under 35 it is angry.
An angry city is easier to win, but after a minute its crowd may drive your preachers off: a coin toss for each town, city and online day.
Then nobody there listens to your town before its next day. Guard crews take their vehicles home; nothing is damaged.

## Who can't be preached at

- Player towns, ever.
- A city that isn't on your town's Atlas, as with every way of winning one.
- A city your town holds, one under siege, and one that is hostile to you (relation -50 or worse).
- A city another town holds hears you, but your bar stops at 75, as with all Influence there.

Nothing moves for a town with no member on: nobody comes over, and nobody drifts back. The server setting `preaching` turns it all off.
