# Preaching

Winning a rival city's people over with vehicles, as Spore's cultural vehicles do. The rules are in `core/civ/vehicle/PreachRules`
and `PreachSets`, tested by `./gradlew vehicleTests`; the world side is `neoforge/civ/vehicle/Preaching` and `PreachSongs`.
Numbers: `civ_tuning.json`, section `vehicles`.

## How it works

Park a vehicle with a horn, drum, harp or stage, and no weapon, within 24 blocks of a rival city's edge. Stay aboard, or have a guard
crew work it or go there by itself (`docs/vehicle-orders.md`). Citizens come out to listen, day or night. Playing for them (below) is what
wins them over. Left to itself, with a crew or with you just sitting there, a vehicle does half of what the table says. It is counted every 10 seconds.

| What | Number | From |
| --- | --- | --- |
| Citizens one small horn, drum or harp wins in a minute | 0.15 | Spore's number, our minute |
| Left to itself | x0.5 | ours |
| All of them together, for each vehicle after the first | +15% | Spore's number; how it is added is ours |
| A big horn, gong, organ or stage | x1.5 | ours |
| A held Devout city | one step better, +0.5 | ours |
| The city's mood (`TownMood.sway`) | x1.5 angry to x0.5 joyful | ours |
| Its trait | Devout x1.5, Hermit x0.5, a Builder city of more Renown x0.5 | as other Influence |
| Turned back in a minute, preaching or not | 0.06, and 0.05 for each Temple or Playhouse | ours |
| What the city thinks of the town, for each citizen won over | -1 relation | Spore |

Outshining and the Welcoming mark count as they do for all Influence.

**The Influence bar is full when half the city leans to you**, as in Spore: as many as still keep to their own ways. Somebody else's lead
has to be won back first. Preaching moves the bar by citizens; festivals, landmarks and visitors move
it as before. Only those won by preaching drift back, so `CityStanding.progress("preach", "swayed")` keeps how many they are, in
hundredths of a citizen. At 100 the city joins as Kindred.

A city turns the same number back whoever plays, so one small horn left to itself wins next to nothing in most cities. Playing for the crowd is what does it.

## Playing for the crowd

Aboard a parked vehicle of your town's that a city can hear, press the ship power key (N). That starts a **set**: four calls of the
Tribe stage's rhythm game (`core/tribe/RhythmRules`, Z drum, X flute, C horn), 30 to 70 seconds in all. `neoforge/rhythm/Songs` runs
the calls for both.

- **The calls are the city's own anthem** (`docs/anthem.md`): its first half, its second, then the whole tune twice with drums under its
  beats and where it rests. Low notes are the drum's, middle ones the horn's and high ones the flute's. A half has 3 to 6 notes and goes at the tune's own
  tempo, no quicker than the dusk ritual. The whole tune goes at a hard song's speed (4 ticks a step).
- **Stars**: two calls played back well are one star, three are two and all four three.
- **Each star wins 0.75 citizens at once**, times what the town's vehicles there are good for beside one small horn, times the city's
  mood and ways as in the table. Three stars with one horn are a quarter of an hour of what the horn does with someone playing. The cap, the -1 relation and
  the drifting back are the same as for any citizen won by preaching.
- **Again the same day** pays less: 100%, 75%, 50%, then 25% each time, for each town, city and online day. A set counts once its first call is over.
- One set at a time for each vehicle, and for each town at a city. Getting off, driving out of reach, or the city no longer listening
  ends it with nothing won. A hit only starts the call again.

**The city's performer.** From an Influence bar of 50 a set is a duel: a citizen comes out, stands before your vehicle and plays the calls,
each the whole tune long (16 steps): two at a hard song's speed, then two with drums at a fierce one's (3 ticks). Every failed call also turns half a citizen back, never below none. It goes in when the set is
over, and is never saved.

## Crowds

A rival city's mood comes from its food, homes, Temples and Playhouses, and whether it was beaten lately. From 60 the crowd dances, under 35 it is angry.
An angry city is easier to win, but it loses patience sooner.

**Temper**, 0 to 100 for each town, city and online day, is how near the crowd is to driving your preachers off:

| | Angry crowd | Any other |
| --- | --- | --- |
| A failed call | +25 | +10 |
| A minute of preaching with nobody playing | +10 | 0 |
| A call played back well | -10 | -10 |

It is on the screen during a set. From 50 some of the listeners show it, more as it grows, and whoever is aboard is told at 50 and at 75.
At 100 nobody there listens to your town before its next day. Guard crews take their vehicles home; nothing is damaged. Under a Dark Sky it doesn't rise.

As many of the listeners as the Influence bar says have a mote of your town's colour over them: those lean to you.

## Who can't be preached at

- Player towns, ever.
- A city that isn't on your town's Atlas, as with every way of winning one.
- A city your town holds, one under siege, and one that is hostile to you (relation -50 or worse).
- A city another town holds hears you, but your bar stops at 75, as with all Influence there.

Nothing moves for a town with no member on: nobody comes over, and nobody drifts back. The server setting `preaching` turns it all off.
