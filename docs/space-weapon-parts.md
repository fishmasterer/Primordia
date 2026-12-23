# Space weapon parts

Eight creature parts for the Space stage, modelled on Starfield's weapons: ranged and melee, half of them made to kill
and half to stun. Spore's Space stage has no weapon parts; this is our own extra. They are parts of the body, worn from
the creature editor, never items in the hand.

| Part | Slot | Does | Key |
|---|---|---|---|
| Beam organ | detail | A fast bolt, 1.3 of an attack, 5 s, 18 blocks | Spit |
| Rail spine | detail | A long wind-up a hit can spoil, then 3.0, 12 s, 28 blocks, no loss with distance | Spit |
| Stun gland | detail | Stuns, 1.5, 6 s, 14 blocks | Spit |
| Shock fan | detail | Stuns, three sparks of 0.8, 8 s, 8 blocks | Spit |
| Arm edge | arm | A wide cut, 1.75 | Heavy |
| Arm breaker | arm | A narrow blow, 2.0, knocks shields aside | Heavy |
| Arm shock | arm | Stuns, a jab, 1.6 | Heavy |
| Shock horn | detail | Stuns, a wide sweep, 1.2 | Heavy |

Each has three tiers. The light says what it does: coral or steel kills, blue stuns.

**Firing them** (`ShotFeel`, `client/ShotClient`, `client/BoltRenderer`), after TaCZ, MrCrayfish's Gun Mod and Vic's Point Blank.
Hold the Spit key to aim: the view zooms and four marks close on the crosshair until the shot is ready. Let go to fire. A
ready shot waits 3 s, then goes by itself; you walk slowly meanwhile and a hit can still spoil it. The view kicks (never
your aim; off with the screen shake setting), a flash and a streak show to everyone near, and a cross marks a hit: white,
blue for a knockout, red for a kill. A tap fires as soon as it is ready. Damage is the same either way.
Every shot recharges for 5 to 12 s, counted from when it leaves, so holding never hides the wait; a bar under the crosshair
shows how much is left.

**Finding them.** A ship shot down after it fired teaches one a third of the time (`SpaceParts.fromShip`); stripping a hulk
always does. Unlock type `space`: hidden until the Space stage, never on wild creatures.

**Stunning** (`WeaponRules`, `Stuns`). A stun never takes the last point of health.

- A wild creature it would have killed is knocked out: it lies for 60 s at 1 health and everything lets go of it. Greet it
  and the usual encounter opens, with the clock stopped. Won over, it joins at half health; otherwise it wakes at a quarter
  and runs. For 20 s only whoever knocked it out and their team may try. Another player's lethal hit can still kill it.
- A kind that hates you, or an alpha, takes half as much rapport again. An alpha gives one try a day.
- Giants, apexes and champions take half and are never knocked out: at 1 health they collapse as if worn down.
- Members of tribes, cities and planet peoples can be knocked out but not befriended.
- Vanilla mobs reel for 5 s at 1 health. Tame creatures and players are slowed for 2 s, at most every 10 s.
- It is still a hit: it costs standing, and where harm is forbidden it does nothing, not even the slow. It is not a kill:
  no DNA, no hunt or cull count. The beam and Safari can't lift a creature that is knocked out.

**Holding back.** With a stunning part on and the social stance up, bare blows and the pack's do half and never kill.

**Limits.** One use does at most 6 to a player, every bonus and spark counted. An opening pays nothing from over 20 blocks,
and never together with First Strike.

Art: `tools/art/redesign/space_weapons.py`. Tests: `SpaceWeaponGameTests`, `ShotTests`.
