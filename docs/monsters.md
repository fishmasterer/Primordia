# Monsters read your body

Players are creatures they designed, and Minecraft's monsters see that. Rules and numbers: `core/wild/MonsterSight.java`. In the
world: `neoforge/vanilla/MonsterReads.java`. Only what a monster decides on seeing an evolved player changes: looks, drops, spawning and
damage are Minecraft's. Nothing applies to a player without a creature body, a Spawnling, a downed player, in Creative or as a
spectator, or on Peaceful. The server setting `monstersReadBodies` (on) turned off leaves Minecraft's own behaviour.

## The rules

- **How far you are noticed.** Your height against a human's 1.8 blocks, times 0.8 with a stealth part, times 2 with a glowing part,
  held between 0.6 and 1.6. It goes through `LivingVisibilityEvent`, as sneaking and mob heads do. A monster that noticed you from beyond
  its usual range follows you as far (a modifier on its follow range while it is after you).
- **Whether you are prey.** The [food chain](food-chain.md)'s own test, `FoodChain.takesOn`: a monster that fights hand to hand leaves
  a body with more than 1.5 times its health alone. It holds back 6 to 8 blocks off, facing you, until there are three monsters that see
  you within 12 blocks of you (itself counted), you hurt it, you come within 3 blocks, or its time is up. Then it fights, and doesn't think again in
  that encounter. An encounter ends when it has not been after you for 30 seconds.
- **The undead know no fear, the living do.** A living monster that holds back from a body with Intimidate backs away, to 14 blocks.
  The Weakness and Slowness of Intimidate are as they were, for everything.
- **Flare** in the social stance turns every living monster within 8 blocks that is after you, sees you and has at most your
  health. It backs away for 5 seconds, once in 30 seconds. Hurting it ends that. Only what walks by Minecraft's
  paths can back away, so slimes, magma cubes, ghasts and vexes don't mind a Flare.

| Monster | Its own way | Grown from |
| --- | --- | --- |
| Zombie, husk, zombie villager | Wait for numbers | Zombies calling others |
| Skeleton, stray, bogged | Keep 6 blocks off a body with Bite, and shoot from there | They avoid wolves |
| Creeper | Keeps 6 blocks off a body with Pounce. It never holds back otherwise | It avoids cats and ocelots |
| Spider, cave spider | A body under 1 block tall is noticed from a quarter further and leapt at from 5 blocks, and they never hold back from it | They leap from 4 blocks |
| Drowned | Notices a body with gills or fins in the water from 0.6 of the distance | It hunts in the water |
| Enderman | A body with Lidded eyes may look at it | A carved pumpkin |

## Who doesn't

The Ender Dragon, the Wither, the Warden, the Elder Guardian and all in the `c:bosses` tag, raiders while their raid goes on, piglins and
hoglins of every kind, and Primordia's own mobs. Pillagers on patrol and at their outposts, with their witches and ravagers, are a people with rules of their own
([pillagers.md](pillagers.md)): of the rules here only how far you are noticed is theirs too. Another mod's monsters notice and weigh a body (the first two rules) and nothing else.

## Balance guards

| Guard | Why |
| --- | --- |
| Holding back ends after 20 seconds, 5 on Hard, counted from its start whatever happens between | A big body buys time and never safety |
| Three go in together | Nights stay dangerous |
| A monster that can't see the player is exactly Minecraft's | Mob farms work as ever |
| Each monster weighs each player by themselves | A big friend doesn't hide a small one |
| Creepers, shooters and throwers don't hold back | Size is no answer to everything |
| A small body is noticed late but hunted by spiders | Small is a trade, as elsewhere |

## Good to know

- The glow of a body counted twice the distance for everything that looks (`PlayerElements`). It still does for whoever doesn't read
  bodies; for a monster that does, it is part of the one number, so at most 1.6.
- A hidden player's visibility is `StealthRules`' alone, which counts size already.
- Keeping off Bite and Pounce uses Minecraft's own `AvoidEntityGoal`, whose 6 blocks shrink with how far a body is noticed, as they do for a cat.
- What a monster thinks is kept in memory only, and forgotten when it unloads.
- The editor says how the night sees a body, in the tip over "zombie hits survived". The Journal page is How monsters see you.
- To try it: How monsters see you in the Test menu, or `/primordia test monster zombie`.
- Tests: `./gradlew monsterSightTests`, and `MonsterReadGameTests` in the game.
