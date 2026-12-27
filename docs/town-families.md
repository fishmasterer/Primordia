# Families and big towns

A House's people are a family. The town buys families in its neighbouring cities, and each keeps its own city's species.
Rules: `core/civ/FamilyRules`, `core/civ/family`, `core/civ/TownScale`; the world side is `neoforge/civ/FamilyMarket`,
`Families`, `Households` and `Homes`.

## Buying a family

At a city's chief, **Families** lists up to 4 of those it can spare, with their trade, and their wants on hover. The town's
fund pays, or the buyer if the fund can't (`FamilyPrice`). They reach the town after 2 minutes, come in by the end of the
south avenue, and take the empty House that has most of what they want.

A family of up to 4 costs **400 credits** times the money scale:

| What | Price |
| --- | --- |
| A Kindred or Partner city | half |
| Relation 50 or more | a quarter less |
| Relation below 0 | half as much again |
| Relation -50 or worse | it won't sell, unless the town holds it |
| Each further one from the same city that day | a quarter of it more |

- A city offers one family for every 12 citizens it has, and one new one each of the town's online days. They are people it
  can spare, so its own citizens don't fall.
- **Fill the Houses** buys as many as there are Houses and money for.
- **Buy one each day** is a standing order: at dawn the fund buys one, for the price it was set at or less.
- A family needs an empty House and a place under the citizen limit. Nobody comes while the food store is empty, while the
  town is Weary or Angry, or for **2 days** after a lost raid. Those already on the road wait.
- An empty House costs nothing. Creatures the players befriended can live there, and kin hatched at the Totem who share a
  House are a family of the town's own kind.
- The places won from rival tribes have no beds, so families never take them.
- Server settings: `townFamilies` turns buying off, `townFamiliesMost` (200) is where it stops.

A family's member is saved with `Home` (its House's plot) and `Family` in `primordia_tribes`. `Homes.of` lists a town's
Houses with who lives there, `Homes.move` moves a member into one with room. A town that holds a city gets +1 with it a day
while a family of its people lives there.

## Taking families by force

Rules: `core/civ/family/FamilyForce`; the world side is `neoforge/civ/rival/FamilyRaids`.

**A raid.** On the Atlas, **Raid its families** on a free city's card shows your squads against its garrison (as far as you know
it, `docs/city-sheet.md`), what it costs, and gives the order. A Marshal, steward or the leader may; a city under treaty
takes the leader or the Marshal. All squads at home, not those on the march with a player, set out at the town's next dawn and are back at once; until then the order can be
called off. Nobody sees the fight, and chance has no part in it:

| Your squads, in Guards | You get |
| --- | --- |
| weaker than its garrison | nobody; a quarter of your fallen are gone for good |
| as strong | one family |
| twice as strong | two |

Your squads learn and fall as in a raid nobody was home to see (`docs/squads.md`). Win or lose the city thinks 30 less of you,
each city that trades with it or shares its ruler 10 less, and a treaty with it is broken. After a win half of its guards are
down for 2 days. It takes an empty House, and a city with 6 citizens on record or fewer is left alone. While the alarm
rings at home the squads wait for the next dawn.

**Resettling.** For the 3 online days a city you won by siege is in unrest, its chief's **Families** page also leads families away:
up to one in five of them, for 10 of its loyalty each.

The city loses 2 citizens on record for each family. One taken by force comes **Unwilling**: it works at half pace, takes twice
the days to settle, serves in no squad and costs the mood 2 (10 at most for all). It runs home, and its city has it back, if
the town turns Angry. Once Settled it is like any other.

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
| Rooted | all 3 on 3 more, and a favour | its trade's help, below |

A family never drops a step, and a day without its wants takes nothing back. It keeps one free place for its young one, so
raising a level 1 House is what makes room. After its first young one, a family that is
Settled or Rooted hatches another each dawn until its House is full but for one place, a friend's, so its losses are made
good for nothing. Moving a House takes its family along; a family whose House is taken down moves into
an empty one that holds it. **Move** on the family's page changes Houses with another family.

| Rooted trade | Help (the first 2 families of each trade) |
| --- | --- |
| Gatherers, Hunters, Fishers | their House takes no food from the store |
| Builders | damaged buildings in their ward and beside them mend by themselves |
| Miners | their miners bring coal and raw iron twice as often |
| Traders | a stall: 50 credits a day |
| Healers | the wounded in a Mender's Hut mend 1 more each time |
| Criers | entertain 5 citizens |

Guarding is no trade: any grown member of a willing family can serve in a squad, and the city's **Families** page says as what. Families are saved by their House's plot in `primordia_town_families`,
with those on their way and what each city offers. In a world
from before, everyone living in a House becomes a New family at the work most of them do, under the name the House had.

## Favours

A family that is Settled asks the players for something now and then, and one favour done is what it still needs to take
root (families Rooted before favours came stay so). Rules: `core/civ/family/Favour`; the world side is
`neoforge/civ/Favours`. At most one family starts asking each dawn, at most 3 wait at once, and each lets it rest after 3 days
at no cost.

| Favour | Done when |
| --- | --- |
| Lamps | two more lanterns stand within 3 blocks of its door |
| Young one | its young one, which wandered off outside the streets, is found with an empty hand and led home |
| Meal | one of them is brought a cooked meal between dusk and midnight |
| Watch | a player stands within 16 blocks of the House for 2 minutes after dusk, in one night |
| Crate | its crate is fetched from the city it came from |

The family's page has the favour and **sends a crew** that has a leader in the players' place: it stops work for the rest of the
day. A young one that grows up in a House with a befriended creature takes after that friend's best job.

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
