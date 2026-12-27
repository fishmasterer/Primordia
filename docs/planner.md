# The planner

One screen at the Hall for the town and every city it decides for, as Spore has one for each city. The Hall's **Planner**
button opens it. The Town Blueprint, the Vehicle Workshop, the Anthem Stand and the Hall's own pages do all they did.

- The map shows the town as it lies, north at the top: streets, square, wall, the Hall with its name on it, and a picture and
  colour for each building. One still going up is pale; gold dots at its foot are its level. `core/civ/PlanMap` fits any size of
  town into the same card, reading `CityPlan`. `<` and `>` turn from place to place.
- Pick a building on the right. Free plots turn green where its neighbours would make it worth more, red where less. Each plot you
  point at tells what it would do there, with a line to each neighbour that matters: gold for good, red for bad. Click to order it.
  A leader or a steward may; any member may look. The box is see-through and never covers the Hall or the plot.
- **In the town** it places the same buildings, at the same prices, as the Town Blueprint. The builders raise them.
- What the people want stands under the list: homes, jobs, fun, decorations, days of food and guards, as Loyalty on the town sheet counts them.
- Click a building of the town's to change it (`civ/TownChanges`). **Raise** costs what the blueprint costs. **Move** and **Turn**
  are free, but the builders put it up again, and it counts for nothing until then; it keeps its level and its hand-built shape.
  **Take down** asks once and pays back what the Hall gives for a packed building, or the whole price of one still going up.
  Everything is checked first, so a building is never lost to a plot that won't take it. The Unity Spire stays where it is.
- The bottom row leads to the Hall, the Vehicle Workshop nearest it, the anthem and the town's look, and hands out a Town
  Blueprint.

## The Draft page

A plan of the town to come (`core/civ/TownDraft`, `civ/TownDrafts`). Pencilling is free, and reaches onto plots of the size the
town grows to next.

- Pick a picture, then a plot. Each plot tells what the building would do there once all the draft stands. Click a pencilled
  plot to rub it out. The numbers are the order things go up in; the arrows move a building, or a run of one kind, up or down.
- **Start building** sets the builders to work through it. Each building is paid for when they start on it: materials from the
  stockpile and money from the town's fund, never from a player's purse. A new one starts every 5 seconds at most, and none
  while the builders have 4 plans open, so there is room for a building placed by hand and for repairs.
- Nothing overtakes a building that is too dear yet, and the page says what it waits for: its price, a block in the way, the
  builders, or somebody near enough for the land to be loaded. Only a building the town must grow for is passed over.
- What something else has been built on is rubbed out by itself.

## The Wards page

What each ward of four plots is for (`core/civ/WardPlan`, `civ/TownWards`), and whether you or your citizens fill it.

- Pick a purpose, then click wards to paint them. Right-click clears one. With no purpose picked, a click looks at a ward.
- **I choose** leaves the ward to you. **Citizens fill it** has them put up what suits it, for the usual prices:

| Purpose | What the citizens put up |
| --- | --- |
| Homes | Houses, with a decoration for every three |
| Trade | A Market, then decorations |
| Craft | A Works while there are more citizens than jobs, and one Workshop in the town |
| Leisure | A Playhouse, or the town's first Temple once it has a Playhouse, then decorations |
| Arms | A Barracks in an empty ward, a Watchtower where something stands already |
| Green | Gardens, Fountains and Statues, whichever the town has fewest of |

- They start nothing that would cut into the **reserve**: 100 materials and 1,000 money unless you change it, always 10 money for
  each material. They save up for the next building instead of taking a cheaper one.
- They fill the ward nearest the Hall first, and start nothing while two plans are open or a draft is being built. Pencilled
  plots are left free.
- They build on natural ground only, never on a floor or a roof somebody laid. Where something is in the way they go on to the next ward, look again a minute later, and the page says what it is.
- What you place by hand stays, whether it suits the ward or not. Take something down or move it out of a ward, and the
  citizens leave that ward to you.
- **Complete wards** (`WardPlan.complete`, `civ/WardLife`): with a finished building on all four plots, each suited to the
  ward or a decoration and at least one suited, a ward gets a name of its own, a sign by its front and a help. A lost
  building stops the help until it stands again. Only the two of each purpose nearest the Hall help:

| Purpose | What a complete ward gives |
| --- | --- |
| Homes | All its Houses are comfortable (`docs/townsfolk.md`) |
| Trade | Every third day a city the town knows, and that would sell to it, brings a lot of its own good |
| Craft | Its Works need one citizen fewer each |
| Leisure | A show at dusk for a minute; whoever is within 16 blocks at the end gets 2 Cheer |
| Arms | 2 more Guard Posts. The town's squads will turn out from it once they are in |
| Green | Visitors see it as a landmark, and it pulls on cities like one. It does not count for the town's size |

- Craft and Arms are loud: a House there costs 1 mood. Nothing else about a building depends on its ward.
- A purpose counts as a district toward the town's size once something that suits it stands;
  decorations don't count, so Green never does. A quarter with a finished building
  in it still counts too, whichever makes more, so no town got smaller when wards came.

Kept in `primordia_town_drafts`: each town's draft in its order and whether it is being built, its painted wards and its reserve.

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

`./gradlew runClient -Pshots=planner` takes pictures of the planner over a made-up town, from the title screen (`PlannerShots`).
