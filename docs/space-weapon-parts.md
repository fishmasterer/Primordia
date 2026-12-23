# Space weapon parts

Eight creature parts for the Space stage, modelled on Starfield's weapons: ranged and melee, half of them made to kill
and half to stun. Spore's Space stage has no weapon parts; this is our own extra. They are parts of the body, worn from
the creature editor, never items in the hand.

| Part | Slot | Does | Key |
|---|---|---|---|
| Beam organ | detail | Automatic: hold to keep firing. 0.22 of an attack, 5 a second, 64 blocks | Ranged mode |
| Rail spine | detail | The one that winds up (1.1 s, a hit can spoil it): 2.0, 96 blocks, no loss with distance | Ranged mode |
| Stun gland | detail | Stuns. Semi-automatic: 0.45 a click, 48 blocks | Ranged mode |
| Shock fan | detail | Stuns. Scatter: three sparks of 0.4 a click, 20 blocks | Ranged mode |
| Arm edge | arm | A wide cut, 1.75 | Heavy |
| Arm breaker | arm | A narrow blow, 2.0, knocks shields aside | Heavy |
| Arm shock | arm | Stuns, a jab, 1.6 | Heavy |
| Shock horn | detail | Stuns, a wide sweep, 1.2 | Heavy |

Each has three tiers. The light says what it does: coral or steel kills, blue stuns.

**Firing them** (`FireRule`, `PlayerShots`, `ShotFeel`, `client/ShotClient`, `client/BoltRenderer`). The same for the three
older parts (spit is semi-automatic, quills scatter, acid is a lob). The Spit key (G) turns **ranged mode** on and off. In it
attack is the trigger and use aims: held, or tapped to stay aimed. Your hands do nothing else until it is off; social stance,
going down and losing the part end it, and a crew seat's tool belt comes first. A shot leaves the moment you pull, and a
click a moment too soon still counts. From the hip it strays a little and you may run; aimed it zooms, goes where you look,
and you walk. The view kicks (never your aim; off with the screen shake setting), and a cross marks a hit: white, blue for
a knockout, red for a kill. **Don't give the other parts a wind-up** (Sky, 23 Dec 2026).

`Shot` holds a creature's numbers and tells, which must stay dodgeable; `FireRule` holds a player's. A player's shots each
count inside the half second after a hit, without a new flinch or push.

**Overheating** (`Strain`). There is no wait after a shot, but each heats the organ, a lost one too. At full heat, after 4
to 9 seconds of fire, it overheats: it steams, the creature pants, and it won't fire until it is cold (6 to 11 s). Stop
sooner and it starts to cool by itself after a second, at the same rate. Better tiers cool faster but hit no harder.
Creatures don't overheat; they pace their shots. While it fires a part does 1 to 1.5 attacks a second, and at most 0.56
over a whole cycle, about half of steady biting (balance review, 23 Dec 2026).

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

**Limits.** One player's shots of any kind, acid pools, Space weapons, held-back blows and pack do at most 6 to another player within 5 seconds, every
bonus counted. An opening pays nothing from over 20 blocks, nor after the first shot of a burst,
and never together with First Strike.

Art: `tools/art/redesign/space_weapons.py`. Tests: `SpaceWeaponGameTests`, `ShotTests`.
