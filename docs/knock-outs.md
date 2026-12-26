# Knocked out in battle

A troop that falls in a battle is dead or knocked out, after Mount & Blade II: Bannerlord. So far there are only the rules: no
battle, siege or raid turns them on yet, and hunting, food and befriending in the open world are as they were.

Rules: `core/companion/KnockoutRules` (which blows are blunt) and `core/civ/war/WoundTuning` (who lives by chance), run by
`neoforge/entity/Stuns`. Whoever runs a battle calls `CreatureEntity.enterBattle(rank, healer)` on each troop and `leaveBattle()`
at the end. That is the one switch: for sieges or raids to have the rule too, they make the same two calls. Named companions are
never entered, and fall as they always do.

**Your own blunt blows always knock out.** A part file says `"blunt": true`. A blow is a move, so what counts is the part that
gives the move:

| Blow | Knocks out with | Kills with |
| --- | --- | --- |
| Tail slam | tail club | tail blade, tail spikes |
| Charge | ram horns | pointed horns, antlers, snout barb |
| Stomp | stout and armoured legs, mammoth pillars | |
| Hammer | breaker arm | |
| Plain blow, bare-handed | a dome, cowl, brow, grasping, ape, monkey or tentacle arm, tail club, ram horns or breaker arm, with no sharp mouth or arm on the body | any other body, and anything held in the hand |
| Lunge, crunch, gore, swipes, cleave | | always |
| Shots | the Space stage's stunning ones | all others |

A mouth or arm is sharp when it isn't blunt and has the bite ability, a move of its own, or 1.5 attack or more at its first tier. Two
parts that give the same move, one of them sharp: it kills. Stunning parts knock out as they do everywhere.

**Every other blow is meant to kill**, whatever part a troop or companion strikes with, and so are falls and fire. The fallen troop then dies with a chance of
1 / (1 + 0.02 x level + 0.01 x the healer's skill), with levels 6, 11, 16, 21, 26 and 31 for the six ranks and 100 for a healer's skill (the
`wounds` section of `civ_tuning.json`; the figures are Bannerlord's, the levels are our reading of them):

| Rank | 1 | 2 | 3 | 4 | 5 | 6 |
| --- | --- | --- | --- | --- | --- | --- |
| Lives | 11% | 18% | 24% | 30% | 34% | 38% |
| Lives, with a healer | 53% | 55% | 57% | 59% | 60% | 62% |

The knocked out lie at 1 health until the battle is over. Nothing targets, hits, heals, befriends or bumps into them. Giants, apexes and
champions are never knocked out.

## Not built yet

Bodies that lie there without being creatures (at most 60 drawn), prisoners, and any sign of this on a part's card.
