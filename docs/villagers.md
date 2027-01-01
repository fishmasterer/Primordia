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
- **What they teach.** With at least 3 villagers and their average Allied, you learn the Grasping arms if you lack them, as mending a golem teaches the Golem fists
  (`MobParts.allied`, `Progression.allied`).

| Land (Minecraft's own sorting of biomes for villagers) | Their food |
| --- | --- |
| Plains, savanna and anything else | Bread |
| Desert and badlands | Beetroot |
| Snow, taiga and windswept hills | Potato |
| Swamp and jungle | Carrot |

## Balance guards

| Guard | Why |
| --- | --- |
| Trades open for every body, and fear raises prices only as a blow does | Emeralds work for everybody |
| Fear is -25, and -100 makes a golem strike | No golem attacks because of a body |
| Kindnesses are all minor positive gossip, which Minecraft stops at 25 and lets fade | They help a stranger and never replace trading |
| Only 50 is won by standing your ground, and major negative gossip stays | A killing isn't settled by it |
| One that knows no bed doesn't run | Minecraft's own bell leaves such a villager standing in its hiding for good |

## Good to know

- Being away, alarms, contests and nights are kept in memory only: a restart forgets them. What a villager saved itself (`primordia_villagers` in its data: whom it
  sized up, and the day's gifts) goes with it.
- `Chain.prey` takes the size of the pack, so that other peoples can ask it too. Villagers ask it for one.
- In words players read, a village is a small city. Minecraft's place has no name there: "these villagers" ([glossary](glossary.md)).
- The Journal page is How villagers see you. To try it: the same name in the Test menu, or `/primordia test villagers`.
- Tests: `./gradlew villagersTests`, and `VillagerPeopleGameTests` in the game.

## Not built

Quests, a mark on the Atlas, troops, a village that joins a town, trades of their own, and a scene at the first meeting.
