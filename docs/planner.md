# The planner

One screen at the Hall for the town and every city it decides for, as Spore has one for each city. The Hall's **Planner**
button opens it. The Town Blueprint, the Vehicle Workshop, the Anthem Stand and the Hall's own pages do all they did.

- The plots are drawn as they lie, north at the top, the square in the middle. `<` and `>` turn from place to place.
- Pick a building on the right. Each plot you point at tells what the building would be linked to there, what it would earn and
  how its neighbours would take it. Click to order it. A leader or a steward may; any member may look.
- **In the town** it places the same buildings, at the same prices, as the Town Blueprint. The builders raise them.
- The bottom row leads to the Hall, the Vehicle Workshop nearest it, the anthem and the town's look, and hands out a Town
  Blueprint.

## Cities you hold

A town or a city (not a village) has twelve wards. In each you may put a building in place of what its people built:

| Building | What it does there | From |
| --- | --- | --- |
| House | Room for vehicles, and workers for the Works beside it | Spore |
| Works | 400 a day for each House beside it, with 5 citizens to staff it | Spore |
| Playhouse | Cheers the Houses beside it | Spore |
| Barracks | Its soldiers beat off raids on the city, as a Defend governor's do | ours, for Spore's turrets |

- The town's stockpile pays the building's usual price. The city's citizens finish one a day the town is played.
- Right-click a ward to call off what is going up (its price back), or to give the ward back to its people.
- **Money.** The city makes what its Works earn by their links, or what it makes by itself (400 a day for each level),
  whichever is more. How it was won and how much lies in ruins count as before.
- **Loyalty.** What the links do to the city's cheer, against what it had by itself, moves its loyalty by up to 3 a day. It
  can use up what the governor gives, but never more.
- **Works.** A city has room for 1 at levels 1 and 2, 2 at 3 and 4, and 3 at 5. The best plan of a level 5 city makes less than
  twice what the city does alone.
- **The governor** builds by itself if you tell it to, from the city's own stores: Grow puts up Houses, Trade Works and
  Houses beside them, Defend a Barracks, and any of them a Playhouse when the links have made the city glum. It fills no more
  wards than the city's level and one. It starts switched off.
- Nothing can be ordered in a siege or in a ward that lies in ruins. What stands stays when the city changes hands, and
  what was going up is finished then.
- Where several towns hold a city, the one with the seat plans it.

The room for Works, the 3 loyalty and the governor's wards are ours.

## What is kept

`primordia_city_plans`: for each planned city its orders (ward, building, the holder's day it is finished) and what of them
the world shows. A city nobody has planned has no entry, and is as it was before this. Rules: `core/civ/rival/CityPlans`.
