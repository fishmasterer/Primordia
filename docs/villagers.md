# Villagers read your body

Players are creatures they designed, and Minecraft's villagers see that. They are a people like any other ([peoples.md](peoples.md)): a Herd, awake by
day, who respect whoever stands their ground. Rules and numbers: `core/people/Villagers.java`, and who is prey to whom in `core/people/Chain.java`.
In the world: `neoforge/vanilla/VillagerPeople.java`. Villagers, their trades and how they remember a player stay Minecraft's. Nothing applies to a
player without a creature body, a Spawnling, a downed player, in Creative or as a spectator. The server setting `villagersReadBodies` (on) turned off
leaves Minecraft's own behaviour. The hunting side of their kind are the pillagers ([pillagers.md](pillagers.md)), who don't trust a friend of theirs.

## Standing

Standing is Minecraft's own number, `Villager.getPlayerReputation`, in the mod's five bands. A place stands with a player as the average of its villagers
within 48 blocks of them. Minecraft's villages have no name or middle of their own, so a place goes by where its villagers stand.

| Band | From | Why there |
| --- | --- | --- |
| Hostile | -100 and less | Where Minecraft's golems turn on a player. A murder they saw is -125 |
| Wary | -99 to under 0 | A blow is -25 |
| Neutral | 0 | |
| Friendly | 15 | |
| Allied | 40 | Without curing a villager 50 is the most there is: 25 from trading and 25 from kindnesses, which fade by 2 and 1 a day |

A line says the band when you come within 32 blocks of villagers you have been away from for 5 minutes. With Jade, a villager's tooltip has its own.

## The rules

- **Fear.** A villager that sees you (16 blocks, in sight, awake, you not hidden or invisible) for the first time and is prey to you thinks less of you: 25
  minor negative gossip, as much as a blow. Prey is the [food chain](food-chain.md)'s own test, `FoodChain.takesOn`, for one hunter: you eat only meat and
  have at least 13.4 health against its 20. It remembers the last 8 players it sized up, in its own saved data, so it happens once. Nothing is added to
  what it holds against you already. Minecraft forgets 20 of it a day, and villagers pass a little on when they gossip.
- **The herd runs.** By day (until 12000, when they go to bed), if a place is under Neutral with you and one of them sees you within 16 blocks, those who
  know of a bed run to it as for their bell, and the nearest bell within 48 blocks sounds. Once each time you come close, and once in 2 minutes. Every calm
  iron golem within 48 blocks stands between you and the nearest villager for 20 seconds, facing you. It strikes no blow: what angers a golem is Minecraft's affair.
- **Stand your ground.** While a place is Wary of you, use a calm golem there with an empty hand. It shoves you 3 times, 2 seconds apart, without harm: a knockback of
  0.56, about 3 blocks for a human-sized body, less your resistance to knockback, and half while you brace. A second and a half after the last you have
  held if the three shoves together took no more than 4 blocks of ground from you: for each, the farthest it carried you from where it found you, the
  way it pushed. Walking back between shoves wins nothing. Then every villager within 48 blocks gives you 25 minor positive gossip and, where that
  doesn't reach Neutral, forgets up to 25 of its minor negative gossip. Pushed out, nothing is lost. Once in 20 minutes played for each place.
- **Their food.** Sneak and use the food of their land on a villager: one is taken, for 2 minor positive gossip, 4 times in 20 minutes played for each villager, whoever
  gives. Not while it trades or sleeps. Any other food, and any click without sneaking, is Minecraft's.
- **A night watched over.** Stay within 48 blocks of at least 3 villagers from dusk (13000) to dawn (23000) without a break. If no monster killed
  one there, each gives you 5 minor positive gossip.
- **What they ask.** A few of them ask for what hands alone can't do. See below.
- **What they teach.** With at least 3 villagers and their average Allied, you learn the Grasping arms if you lack them, as mending a golem teaches the Golem fists
  (`MobParts.allied`, `Progression.allied`).

| Land (Minecraft's own sorting of biomes for villagers) | Their food |
| --- | --- |
| Plains, savanna and anything else | Bread |
| Desert and badlands | Beetroot |
| Snow, taiga and windswept hills | Potato |
| Swamp and jungle | Carrot |

## What they ask

Villagers are the people of hands: no claws, no gills, no night eyes, no speed. They ask for what that keeps them from. What can't be reached and that
they lose each other is worked out by the same rules as for a city's people (`CityNeeds`, for `VillagerNeeds.FOLK`), and gathering, scents, guarding and
carrying are the very same code (`GapAsks`, shared with [city-missions.md](city-missions.md)). Rules: `core/people/VillagerNeeds.java`. In the world:
`neoforge/vanilla/VillagerAsks.java`.

| Ask | Why | Done when | Time | Good word | Emeralds | Suits |
| --- | --- | --- | --- | --- | --- | --- |
| Watch | They sleep, and see nothing at night | You stayed within 48 blocks of their bell from dusk to dawn, and no monster (nor you) hurt one of them | 2 days | 15 | 4 | night eyes, ears, a feel for heat |
| Fetch | They can't go deep or into the dark | 8 of it, gathered 150 to 400 blocks away, are handed over at their bell | 2 days | 10 | 3 | fins, gills; or night eyes, echo, a glow, digging claws |
| Parcel | They are slow | It is handed over at the bell of the next villagers, 96 to 1,200 blocks away | Until dusk | 10, at both ends | 3 | fast legs, wings |
| Find | They have no nose | The lost villager is within 10 blocks of their bell, or was guarded for 5 minutes where it was | 2 days | 15, guarded 10 | 5, guarded 3 | a nose, ears, a feel for heat |

**Who asks.** At least 3 villagers within 48 blocks of a bell, who are Neutral to you or better. Wary and Hostile ones never do. A bell is where the
place is, so villagers without one ask for nothing. Several bells close to each other count as one.

**What is asked** is drawn from the bell's place and a window of 2 played days, so everybody hears the same, and a restart changes little. 3 windows in 4
have an ask, each kind as often as the next. If the land has no place for one, it is another. A parcel is only asked about if somebody has been to other
villagers since the world was opened: looking for villages in land nobody has loaded is slow, and would give away what is unexplored.

**At the bell.** When you come near, the line that says how they stand also says that they have something to ask. Use the bell with an empty hand: they say what,
whom it suits, what it pays and by when. Use it again within a minute to take it on. Neither rings it. Use it once more to be told where to go, or to hand over what
you bring. Sneaking, or where nobody has anything to say, the bell rings as ever. Trading, and every click on a villager, is untouched.

- Each player does an ask for themselves, one at a time, and can't take the same one twice. Two players who take on the same each have their own.
- The goal on the screen says what to do, how far it is and which way. Nothing of it is on the Atlas: who has no town has none.
- **Watch** is the same night as "A night watched over", with one day to spare. Leave, sleep or die, and it begins anew at the next dusk. A single blow by a
  monster, or by you, ends it. A body it suits makes out monsters within 48 blocks that are within 24 of a villager, every 5 seconds. The night they asked for pays its own
  15, never the usual 5 on top. If it fails by a blow and nobody dies, the usual 5 still come.
- **Fetch** and **Find** go as a city's do: 24 seconds of gathering, 6 with a body it suits, 12 beside a creature of yours that it suits. Digging claws count here and not
  for a city. The lost villager walks after you, or is carried by a body 1.5 times its size. Nothing hurts it until it is found, and no player after that. Brought home it stays,
  a villager like any other.
- **Parcel** is a named piece of paper. Asked for late in the day or at night it has until the next dusk, if this one leaves less than 2.5 blocks a second. Lose it, and it can't be delivered.
- **Time** runs only while you are in the world, by its own clock, so sleeping uses it up. A parcel's may therefore end after dusk if you were away.
- **Failing** costs 10 minor negative gossip with each villager there, never so much that one becomes Hostile. If they aren't loaded, they hear of it (good or bad) when you are
  back. If the bell is gone, or too few are left to watch over, it ends at no cost.
- **What they teach.** The first time you do each kind, for any villagers, you get a step to the Grasping arms, as an adventure gives one (`Adventures.stepTo`). Two steps are the whole part.
- No villager becomes part of a city: nothing here has troops, counts as a city or goes to war.

## Balance guards

| Guard | Why |
| --- | --- |
| Trades open for every body, and fear raises prices only as a blow does | Emeralds work for everybody |
| Fear is -25, and -100 makes a golem strike | No golem attacks because of a body |
| Kindnesses are all minor positive gossip, which Minecraft stops at 25 and lets fade | They help a stranger and never replace trading |
| An ask is worth 10 or 15, between a night by itself (5) and standing your ground (25), and is minor gossip too | Nobody gets Allied by asks alone |
| Any body can do every ask | A body that fits is only quicker |
| Only 50 is won by standing your ground, and major negative gossip stays | A killing isn't settled by it |
| One that knows no bed doesn't run | Minecraft's own bell leaves such a villager standing in its hiding for good |

## Good to know

- Being away, alarms, contests and nights are kept in memory only: a restart forgets them. What a villager saved itself (`primordia_villagers` in its data: whom it
  sized up, and the day's gifts) goes with it.
- Asks are kept in memory only as well: a restart forgets one you have taken on, at no cost, and that you have done one in these days. The parcel stays in your pocket as paper, and the lost
  villager is gone. Which kinds have taught you something is a tally in your journal (`villager_ask:watch` and so on), which needed no new format. `primordia_missions` wasn't used: it
  keeps asks by town, and who helps villagers may have none.
- `Chain.prey` takes the size of the pack, so that other peoples can ask it too. Villagers ask it for one.
- In words players read, a village is a small city. Minecraft's place has no name there: "these villagers" ([glossary](glossary.md)).
- The Journal pages are How villagers see you and What villagers ask. To try them: the same names in the Test menu, or `/primordia test villagers` and
  `/primordia test villagers ask <watch, fetch, parcel or find>`.
- Tests: `./gradlew villagersTests`, and `VillagerPeopleGameTests` in the game.

## Not built

A mark on the Atlas, troops, a village that joins a town, trades of their own, and a scene at the first meeting.
