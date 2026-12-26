# Families and big towns

As in Spore, a House brings its own people. Rules: `core/civ/FamilyRules`, `core/civ/TownScale`; the world side is
`neoforge/civ/Families` and `Homes`.

## Moving in

- A finished House makes room for 4, 6 or 8 citizens by its level. The players hear of it, and each free place waits
  **3 minutes** for creatures they befriended.
- A place still free then is taken by a family: up to 4 citizens at a time, grown, at the House's door, a family every
  20 seconds. They cost nothing. Hatching kin at the Totem still works.
- A place left by a death or a departure waits 3 minutes too.
- The places won from rival tribes have no beds, so families never take them: they stay free for the players.
- No family comes while the food store is empty, or while the town is Weary or Angry.
- Server settings: `townFamilies` turns them off, `townFamiliesMost` (200) is where they stop.

A family's member is saved with `Home` (its House's plot) and `Family` in `primordia_tribes`. `Homes.of` lists a town's
Houses with who lives there, `Homes.move` moves a member into one with room.

## What a citizen counts for

The town's numbers were made for about 40 citizens. Past that:

| What | Up to | After |
| --- | --- | --- |
| Food a day | 6 each for the first 20 | 3 each: a town cooks for many at once |
| Town Chest's day (materials 2, money 50), Claim Posts (1 for 4), entertainment (1 for 10), lamps (1 for 5) | in full for the first 40 | half for each one after (`TownScale`) |
| Raiders | 10, by the town's strength | one more for every 5 strength, 18 at most |
| Homes, in the mood | +2 a spare bed | also +1 for every 4 citizens past 14 while all have a bed, so full Houses don't sour a town |
| Guards, healers, haulers, traders, scouts with Auto on | one of each | one for every 12, 20, 20, 25 and 40 citizens |

Town sizes and level prices are as they were, so no standing town shrinks.

## Finding food

All of a tribe's or town's gatherers share one look at the land (`neoforge/tribe/FoodSpots`), at most every 5 seconds. Each
used to look for itself. With 100 citizens and nothing ripe the worst server tick fell from about 450 ms to 25 ms.
