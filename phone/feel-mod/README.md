# Thumbwise

A NeoForge mod (Minecraft 1.21.1) that makes the game easier to play by touch. It needs no other mod and nothing on the server.

| What | Setting |
| --- | --- |
| Holding attack on a creature goes on hitting, each time the weapon is back at full strength | `holdAttack` |
| A hit that misses a creature by a few degrees counts, in reach and not through walls | `nearMisses`, `nearAngle` |
| The game's own auto-jump is on | `autoJump` |
| Holding use with a block lays a straight row as fast as you move: no gaps, no doubles | `blockRows` |
| Placing at the air just past the block you stand on puts a block there | `reachAround` |

`when` says when any of this happens: `PHONE` (while a phone is connected, the default), `ALWAYS` or `NEVER`. The settings are in
`config/thumbwise-client.toml` and behind the mod's Config button in the game.

**Who is helped to hit whom.** Going on hitting is for monsters and for whoever the player hit in the last ten seconds, never for their own pets or team.
A near miss never picks another player who isn't already in the fight.

**Other mods' moves.** Every blow is the game's own click, so other mods hear of it. If one cancels the click, it has a move of its own on the button,
and holding is left to it until the button is let go.

**Knowing that a phone is there.** Primordia's phone line is asked by name (`PhoneBridge.connected`, `WorldTouch.picking`), without needing it.
Another mod can call `dev.thumbwise.client.Phone.connected(true)`.

`./gradlew build` makes `build/libs/thumbwise-*.jar` and tests the logic in `core`. `./trial.sh` opens the game and plays everything in a new flat world;
`./trial.sh primordia.jar` does so beside another mod.
