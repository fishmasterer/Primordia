# Pillagers read your body

Minecraft's villagers are the people of hands, and a herd ([villagers.md](villagers.md)). Its pillagers are the hunting side of the same kind: a Hunting pack
([peoples.md](peoples.md)), who respect a fight. Rules and numbers: `core/people/Pillagers.java`. In the world: `neoforge/vanilla/PillagerPeople.java`. All that changes is
whom they go for: looks, drops, blows and spawning are Minecraft's, and so are raids and Bad Omen. They are on no Atlas, in no war and give no troops. Nothing applies to
a player without a creature body, a Spawnling, a downed player, in Creative or as a spectator, or on Peaceful. The server setting `pillagersReadBodies` (on) turned off
leaves Minecraft's own behaviour.

**Who they are:** pillagers, vindicators, evokers, illusioners and ravagers, on patrol or at an outpost, and a witch with one of the others within 16 blocks. Not a raider
while its raid goes on, and not those in a woodland mansion. Everybody within 32 blocks is one patrol.

## Standing

One number for each player, -100 to +100, in the mod's own five bands (`Reputation.band`). It is where the body starts plus what the player earned, so growing up
changes it even after they have met.

| Body | Sees | Starts at | Band |
| --- | --- | --- | --- |
| 36 health or less: what they could bring down (`FoodChain.takesOn`, 24 health, 1 hunter) | Prey | -60 | Hostile: Minecraft's behaviour |
| More, and it doesn't live on meat alone | Too big | -45 | Wary |
| More, and it eats only meat | A rival hunter | -30 | Wary |

A patrol counts as one hunter here. A body has 60 health at most, and two hunters take on 72 together: with any more no body would ever be too much for them.

| What | Standing |
| --- | --- |
| Beating a captain in his fight | 25, or what is missing to the next band if that is more. Always one band |
| A gift of raw meat | 3, up to 4 in 20 minutes played |
| The first blow of a fight, yours or your companion's | -3 |
| Killing one | -15 |
| Killing a captain | -30 |
| A day played (20 minutes) | Bad standing mends by 5, to where the body starts. Good standing is kept |

**The two peoples are opposed.** With a Hero of the Village effect, or while the villagers within 48 blocks are Friendly or Allied with you, pillagers are Wary at best, take no gifts
and no captain fights you. What you earned stays, and counts again without them. Harming villagers earns nothing.

A line says how they stand when one of them sees you within 32 blocks and you have been away for 5 minutes. With Jade a pillager's tooltip has the band.

## The rules

- **The Hostile** attack on sight. **The Neutral and better** take no notice of you.
- **The Wary hold back.** Within 16 blocks they stop, face you and let their crossbows hang, and step back from who comes within 6 blocks, unless you sneak with raw meat in
  hand. The captain, who wears the banner, gives no ground. From a body with Intimidate the others back away to 14 blocks, as monsters do.
- **What makes them attack**, all within 32 blocks at once: a blow to one of them, or, for the Wary, 3 seconds within 4 blocks of the captain or inside the outpost's
  own buildings. They warn first. It ends when they have lost you for 30 seconds.
- **The captain's fight.** While they are Wary or Neutral, use the captain with an empty hand. He is rested to full health and fights, and the others look on. Blows from
  anybody but you don't reach him. No blow in it takes him, or his take you, below a quarter of full health: who is down to that has lost. He yields and lives, so there is no Bad
  Omen. Going 24 blocks from him is fleeing, and after 2 minutes nobody has won. Losing costs no standing. Afterwards they let each other be for 5 seconds. Once in 20 minutes
  played, with half your health or more. Striking one of the others ends it, and all of them fight.
- **Frightened off.** A Flare in the social stance within 8 blocks, or a Roar (the move of a body with Intimidate) in its own reach, sends the patrol off if they were Hostile, Wary or after you
  and you have at least the health of the strongest there: the test living monsters go by (`MonsterSight.flinches`), so a ravager in their company holds them. They run for 30 seconds,
  up to 48 blocks, and a patrol then sets out for a place 500 blocks the other way and is gone as Minecraft's patrols are. An outpost's come back. Standing stays as it was.
- **What they teach.** With at least 2 of them there and Allied, you learn the Ravager horns if you lack them (`MobParts.allied`). A ravager's Genetic Sample still teaches them too.

## Balance guards

| Guard | Why |
| --- | --- |
| No body starts better than Wary | Peace with hunters is earned |
| Only what was earned badly fades, slowly | Someone who fought patrols while small can still be respected once grown |
| A fight is worth one band, once a day | Allied takes gifts over days as well |
| Nobody else's blows reach the captain | They respect who does it alone |
| Killing a captain stays worth a Bad Omen, and costs the most standing | Both ways are there, and they are different |

## Good to know

- What a player earned, the day's gifts and the day's fight are in the player's own persisted data (`primordia_pillagers`, beside Daily Instincts), which is saved and outlives death. It is no
  attachment, so it has no data version. Who is angry or frightened, warnings and a fight that is going on are kept in memory only.
- How far off they notice a body still goes by `MonsterSight.noticed` ([monsters.md](monsters.md)), with `monstersReadBodies` on.
- The hanging crossbow is a payload (`LoweredCrossbow`) and `PillagerMixin`, since Minecraft's pillagers always hold theirs up. Players without the mod see that.
- The Journal page is How pillagers see you. To try it: the same name in the Test menu, or `/primordia test pillagers`.
- Tests: `./gradlew pillagersTests`, and `PillagerPeopleGameTests` in the game.

## Not built

What they would ask of you, standing in a raid, mansions, and a way in for a small body but to grow.
