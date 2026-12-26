# Families and big towns

As in Spore, a House brings its own people. Rules: `core/civ/FamilyRules`, `core/civ/family`, `core/civ/TownScale`; the world
side is `neoforge/civ/Families`, `Households`, `GateFamilies` and `Homes`.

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

- Nobody comes for **2 days** after a lost raid. A town with its wall up waits half a minute less, and one with a guard on
  every post half a minute less again (`FamilyRules.wait`).

## The two at the gate

The first empty House of each online day brings **two families** to the gate, with different trades. One of each stands at
the end of the south avenue while a player is about: using it says who they are, using it again welcomes them. The Citizens
page has both side by side. The one that is welcomed moves in at once. If nobody chooses, the one with more of its wants met
there moves in after the usual wait. Further empty Houses that day fill without asking. With a Kindred city, the second family may
come from there, in its own kind, and a town that holds a city gets +1 with it a day while a family of its people lives there.

## Trades, wants and steps

A family has a trade its kind can do (Gatherers, Hunters, Fishers, Builders, Miners, Traders, Healers, Criers), a name it keeps
wherever it lives, and three wants: something near (Garden, Fountain, Market, Playhouse, Temple or Works, in its ward or beside
the House; a quarter's lots round the square count as one ward), a street (quiet: no Works or Barracks beside it; lively: a
Market or Playhouse beside it), and company (a befriended creature in the House, or a family of the same trade next door). A want
that isn't met costs nothing.

| Step | Takes | Gives |
| --- | --- | --- |
| New | | |
| Settled | 2 wants met on 2 of the town's days | its members are gifted at its trade, in place of the gift they were born with; a young one hatches once the House has a free place |
| Rooted | all 3 on 3 more | its trade's help, below |

A family never drops a step, and a day without its wants takes nothing back. It keeps one free place for its young one, so
raising a level 1 House is what makes room. Moving a House takes its family along; a family whose House is taken down moves into
an empty one that holds it. **Move** on the family's page changes Houses with another family.

| Rooted trade | Help (the first 2 families of each trade) |
| --- | --- |
| Gatherers, Hunters, Fishers | their House takes no food from the store |
| Builders | damaged buildings in their ward and beside them mend by themselves |
| Miners | their miners bring coal and raw iron twice as often |
| Traders | a stall: 50 credits a day |
| Healers | the wounded in a Mender's Hut mend 1 more each time |
| Criers | entertain 5 citizens |

Guards get no trade until towns have squads. Families are saved by their House's plot in `primordia_town_families`. In a world
from before, everyone living in a House becomes a New family at the work most of them do, under the name the House had.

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
