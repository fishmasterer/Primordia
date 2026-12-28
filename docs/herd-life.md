# Family and herd life

Rules: `core/wild/HerdLife.java`. In the world: `neoforge/wild/HerdLives.java`, `YoungGoal`, and the dusk grooming
in `HerdRhythmGoal`.

- **Young.** A land herd the spawner makes has young from its fourth member on, each with an even chance. They
  spawn part-grown (30% to 100% of a childhood left) and grow up like hatched young.
- **Keeping close.** A young one keeps to the grown herd member nearest it and trots back once it is more than 5
  blocks off. By day, with another young one within 8 blocks, it sometimes plays: a hop and a four-second chase.
- **Standing up for the young.** Hurt a herd's young one and every grown member within 10 blocks turns on you,
  plant-eaters too, with no warning. A wild hunter after a young one has the grown member nearest it to fight as
  well as the alpha.
- **Losing the alpha.** When a herd's alpha dies the herd bolts from whoever killed it. Its strongest grown member
  becomes the new alpha a day later, unless the herd has one by then. The heir is not saved: a herd that unloads
  in that day stays without an alpha.
- **Grooming.** Gathered at dusk, a member now and then turns to the one beside it and grooms it.

## Cities and camps

Rules: `core/wild/spawn/SpawnerRules` (`TOWN_*`). In the world: `neoforge/wild/Settled.java`.

- **Nobody's home.** No land or air herd spawns in a city, castle, tribe's camp or planet people's city or camp, or within 8 blocks
  of one, nor on the claims of a player's tribe or town. Fish and cave life under a city carry on.
- **Passing through.** A herd may cross a city. It doesn't graze, drink or sleep there, and walks on away from the middle.
- **Overstaying.** One still there after a minute (shut in by the walls, say) goes once no player is within 16 blocks or
  sees it. Anything `WildSpawner.keepReason` keeps (owned, named, fed lately, fighting) stays.
- **Nests.** Cities are built over herd nests, since these are too common to build round. A nest on such ground is removed when
  a player comes near, and herds from it, in older worlds too, lose their tie to it and leave as above. A nest on a player's own
  land stays, and so do creatures in their Pens.
