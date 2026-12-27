# Knocked out in battle

A troop that falls in a battle is dead or knocked out, after Mount & Blade II: Bannerlord. So far there are only the rules: no
battle, siege or raid turns them on yet, and hunting, food and befriending in the open world are as they were.

Rules: `core/companion/KnockoutRules` (which blows are blunt) and `core/civ/war/WoundTuning` (who lives by chance), run by
`neoforge/entity/Stuns`. Whoever runs a battle calls `CreatureEntity.enterBattle(rank, healer, made)` on each troop and `leaveBattle()`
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

**The same rule holds everywhere**, for the winner as much as the loser: a garrison in a raid or skirmish, one sent out at dawn, a city's own troops in a siege,
and raiders beaten at a town. Those have no healer with them (`WoundTuning.diesAtHome`). In a fight nobody sees one blow in ten is blunt (`unseen_blunt`), so there
a tenth fewer die: 80% of tier I and 56% of tier VI. A captain's party that fights alone has its healer count a quarter (`diesUnseen`).

The knocked out lie at 1 health until the battle is over. Nothing targets, hits, heals, befriends or bumps into them. Giants, apexes and
champions are never knocked out.

## Bodies on the field

A troop made for one battle, from an army's record, is entered with `made`. Dead or knocked out, it comes to the ground and stops being a
creature: `neoforge/entity/BattleBodies` keeps where it lay and how it looked, in memory only, and removes it. A body has no mind, hitbox
or tick, and doesn't count among the fighters. Each client near enough is sent it once and `BattleBodiesClient` draws the 100 nearest, with
a slow blue swirl over the knocked out within 24 blocks. The dead have none, and lie in the pose they fell in. Dead or alive, such a troop leaves no drops, experience, DNA or Remains.

One that isn't made for the battle, like a city's guard, stays a creature, lies there, and comes round after `leaveBattle()`.

Whoever runs the battle:

1. calls `enterBattle(rank, healer, made)` on each troop, and again on the others when a healer falls;
2. listens for `BattleFallEvent`: one for each fall, dead or knocked out, with the blow and who struck it;
3. at the end calls `BattleBodies.clear(level, area)` for its own ground, and `leaveBattle()` on every troop that isn't `made`.

## Not built yet

Prisoners, and any sign of this on a part's card.
