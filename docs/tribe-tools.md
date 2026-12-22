# Tribe tools (Spore parity, brief T)

Spore's tribal stage gives a village twelve tool huts. Primordia's huts already cover gathering, building, healing,
the pen and the drums; brief T adds the rest. Part T-a (this page so far): the three weapons, the chief's staff, the
alarm drum and Show. Part T-b adds the instruments, fishing, the firepit and the food pile.

## Weapons: Club Rack, Axe Rack, Spear Rack

Three small huts, one of each per tribe, staked from the Huts tab and raised by builders like any hut (30 food each).
Code: `core/tribe/Weapon`, `TribeGear`, `HutKind.RACK_*`, `neoforge/tribe/TribeTools`.

| Weapon | Spore's | Ours |
| --- | --- | --- |
| Club | best in a close fight | +20% attack |
| Hand Axe | best against buildings | +10% attack; a blow on a rival's Totem counts 2 |
| War Spear | ranged | +15% attack (the Watch Post spear's old bonus); thrown at 3.5 to 10 blocks every 2.5 s |

- Who takes one: hunters and guards (a rack set for anyone arms guards too, so they gain its attack). A rack is set by the chief using it with an empty hand: anyone, hunters only, or
  guards only. A member takes the nearest rack set for its job, else the nearest rack set for anyone.
- A member with a weapon who follows the chief hacks at a rival's Totem it stands next to (chief within 16 blocks),
  only while the tribe means to attack that rival: it is hostile, one of its guards has fallen, or the chief struck
  one of its members in the last 30 seconds. A camp visited with a gift is never touched.
  The Totem falls after 24 points of blows (club and spear 1, axe 2). Only the rival's own player tribe can do this.
- Tribes saved before the racks that had a Watch Post own a spear rack that needs no building (save `tribe_work` v3),
  so their hunters hit exactly as hard as before. The guard's shield stays at the Watch Post.

## Chief's Staff

Crafted (sticks, a bone block, a feather, a gold nugget). The chief uses it on the Totem once to raise it. From then
on members within 16 blocks of the chief, or of the Totem while the chief is away or offline, work 10% better (every
job skill +0.1) and take a tenth less from each blow. Players never: PvP is untouched.

Held out at a rival's Totem by someone who may command the tribe, once its staff is raised, the staff demands
tribute, once a day per rival. A rival yields when the tribe's Show is
at least 1.5 times its own: it hands over up to 30 food and the meter drops 3. Otherwise it refuses and the meter
drops 6.

## Alarm Drum

Crafted (leather, planks, a note block) and put down on the tribe's land. Any player of the tribe's side may strike
it; others only hear a boom. When a raid begins, a guard strikes it by itself if the tribe has a drum and a guard. With
a raid on, the alarm sets the Defend order and every grown member, whatever its job, takes the nearest weapon. When the
raid ends the tribe goes back to the order it had, and the weapons go back on their racks.

## Show

`TribeRules.standingShow`: 1 per rack or instrument stand owned, 0.5 per member, the members' average outfit points,
2 for the raised staff. Shown on the Totem's Tribe tab beside the member count. Used in exactly three places:

1. A rival that settles near the tribe starts up to 15 meter points warmer (1 per 2 Show).
2. A full band's good performance counts for two only with Show 8 or more. (Rule and tests are in core; it is
   switched on with T-b's instrument stands, so no tribe of today gets weaker.)
3. The staff's demand: whether a rival yields (a wild rival's Show is its members, its instruments and its chief).

It never changes a fight number. Worked out on the server and sent with the Totem screen.

## Multiplayer

- Racks are huts: built inside the tribe's claim and protected as huts are. Setting one needs the right to command
  the tribe; raising the staff is the chief's; any member of the tribe's side may strike its drum.
- The alarm ends only when the raid ends, and raids already need the chief at home, so nothing here acts against an
  offline tribe.
- A rival's Totem can be felled only by members of the tribe it belongs to, as only that chief may break it by hand.
