# Newcomers and big towns

People come to live in a town's empty Houses by themselves. Rules: `core/civ/folk` and `core/civ/TownScale`; the world side is
`neoforge/civ/Arrivals` (who comes), `Townsfolk` (what is kept about them) and `Homes` (who lives where). Before this, families
were bought in neighbouring cities.

## Who comes

At each of the town's online dawns (`Newcomers`):

| | Newcomers |
| --- | --- |
| Restless | 1 |
| Content or better | 1, and 1 more for every 10 empty places |
| Joyful | 2 more |
| Most Houses comfortable | 1 more |

They walk in by the end of the south avenue and take a House with a free place. A town that holds cities gets some of their species: of
two cities held, one newcomer in four is of each. With 4 citizens of a held city's kind that city gains 1 loyalty a day.

Nobody comes with the server's switch off, with no House, with an empty food store, while the town is Weary or Angry, for 2 days
after a lost raid, or when the Houses are full. The first of these that holds is told at the Hall ("Needs you"), under People on the town sheet and
in the hint. Places won from rival tribes have no beds, so newcomers never take them. Whoever asks in a city's crowd
(`docs/city-sheet.md`) brings 2 to 4 with them.

A town whose store is empty for 2 days loses one citizen, and one more each day until there is food (`Tribe.dusk`): its newest
newcomer, or its newest kin when no newcomer is left. Befriended creatures, who are also the only ones to lead a crew or a
garrison, never leave, and neither does anyone a player has with them.

Server settings: `townNewcomers` turns them off, `townNewcomersMost` (200) is where they stop.

## Houses

A House is **comfortable** (`Comfort`) with a finished Garden, Fountain, Market, Playhouse or Temple in its ward or beside it. All those of a
complete Homes ward are. When more than half are, one more comes each dawn and the mood falls half as fast.

The People page (`client/TownLifeScreen`, [the Totem's screen](tribe-screens.md)) goes to each House and shows its level, its comfort and who lives there, and changes its people with those of
another House. A befriended creature moved into a full House takes the place of its newest newcomer, who finds another. A
House's name comes from its plot, or is the one its family had.

## Work

- **Skill** (`Skill`): five days in a row at one job and a citizen is gifted at it, in place of the gift they were born with, until they
  have learnt another.
- **Trades** (`Trade`): the best of a building helps the work that belongs to it. The first 2 of each count.

| At level 3 | Help |
| --- | --- |
| Granary | 4 of those who bring food in take none from the store, 8 at most |
| Workshop | damaged buildings in its ward and beside it mend by themselves |
| Works | miners bring coal and raw iron twice as often |
| Market | 50 credits a day more |
| Temple | the wounded mend faster |
| Playhouse | entertains 5 citizens more |

## The town's size

A town reaches a size with its townsfolk alone. Its own troops count only towards keeping the size it has
(`CitySize.counted`), so an army that marches off doesn't shrink it and a big army doesn't make a village a town.

## Saves

`primordia_town_families` keeps its file name. Version 2 has for each town the names of Houses (`Names`), what each citizen has learnt and which city they are
from (`Lived`), trades kept for good (`Kept`) and those on the road (`Waiting`). Version 1 had families: their people stay as
citizens, their House keeps its name, a Settled or Rooted family's trade becomes the skill of its people, a Rooted one's help
stays with the town, and each family on the road comes as 4 newcomers. A town with a standing order is told once that it has ended.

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
