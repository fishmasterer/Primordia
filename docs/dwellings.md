# Dwellings: life in water, underground and in the air

Where a creature or a people is at home: `land`, `water`, `underground` or `air` (`core/dwell/Dwelling`). This is the
groundwork that water and cave tribes and civilizations are built on. A world has one free tribe of each
([low-tribes.md](low-tribes.md)). One city on the sea floor and one in the caves have [low-cities.md](low-cities.md). Nothing is built for the air beyond the gliders of [habitats.md](habitats.md). What water, dry land, the dark and the sun do
to a body is in [elements.md](elements.md).

A dwelling says where someone belongs, not where they are: a land creature may dive, a water one may come ashore. Ask it
for "where should this be put, and how does it live"; ask the block or the fluid for "what is it standing in". It is known
to the server only. What is drawn (light, shadows, dust) goes by where the body is right now.

## Creatures (built)

- A wild creature takes its dwelling from its niche: `water` and `surface` give water, `cave` gives underground, `air`
  gives air. It keeps it for good: tamed, in a tribe, saved and loaded (`CreatureEntity.dwelling()`).
- At home in the water (`livesInWater()`): it paths through water, swims at any depth without bobbing up, never drowns, and
  with nothing else to do swims about near its Nest or camp while it is in the water
  (`WaterLifeGoal`). Ashore it walks about like any other. Before this a tamed swimmer turned into a
  walker once the world was loaded again. It follows its owner ashore for as long as it can stay wet ([elements.md](elements.md)). One tamed before this stays as it was.
- Goals that keep the navigation they were made with (vanilla's fleeing and following do) still steer a creature whose
  navigation was swapped: `WideGroundNavigation` hands on to the new one. Wild schools now flee, which they couldn't before.
- At home underground: its spawn spots are cave floors, counted apart from the herds on the surface so neither fills the
  other's room, and it doesn't wander out under the sky.
- One with gills that lives at a Reef Nest swims like one at home in the water for as long as it lives there ([nest.md](nest.md)).
- An egg takes the dwelling of the mother, who lays it.

## Tribes and cities (the record and the rules)

- `RivalTribe` and `RivalCity` carry a `dwelling`, saved as `Dwelling` only when it isn't land. Older worlds need no
  upgrade step. `SaveFormats.RIVALS` and `RIVAL_CITIES` have a step that changes nothing, so that an older game warns before it drops the field.
- **A water city is not a misplaced one.** Everything that puts, vets or moves a people by dry land first asks
  `Dwelling.buildable()`, which is for dry land only. A tribe that says no is `LowTribes`' to build; a city is `LowCities`',
  and is never moved ashore.
- `core/dwell/DwellSites` judges a place by the world's noise, with no ground loaded: on the seabed (open sea, deep enough
  for its buildings with room for boats over them, not too steep) or in the rock (a roof thick enough over it, at the height
  with the most open cave; the rest is to be dug out). `Need.CAMP` holds a camp's size. The sea's city has a rule of its own, `LowCityRules.bed`, for few seas are deep enough all over.
- `neoforge/dwell/DwellSearch` finds the nearest place. `/primordia sites water` and `/primordia sites underground`
  show where a camp and a city would go from where you stand. One place takes up to some 40 ms to judge, so search for one
  at a time, never for many in a tick.

## What is still missing below

- **War, sieges, raids and marching armies** between the layers, and a player's own town down there. Roads end at the shore, and goods go through a gate ([doors.md](doors.md)).
- **Other maps:** the Atlas, the compass and the tribe screens show x and z only. A city's Atlas card says where it lies.
- **Planets** keep their peoples in a record of their own ([planet-peoples.md](planet-peoples.md)), which has no dwelling yet.

Tests: `DwellTests` (rules) and `DwellGameTests` (in the game, and the site rules on the Overworld's own noise).
