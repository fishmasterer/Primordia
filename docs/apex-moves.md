# Apex moves

Dealing with an apex teaches the player its own move: a helpful one if they befriended it, a fighting one if they defeated it. Design:
https://claude.ai/artifact/5P7fUdDnUVUPNfJ9uXzZAA. All thirteen teach theirs, and each has its two scenes.

- **When.** Won with the apex, at any time. Locked until the player founds (or joins) a tribe or becomes King of creatures. The server says once that all of them are ready.
- **Which.** Worked out from `Hunts.befriended` and `Hunts.defeated`; only the end of the shared rest, "was told" and, from before the Moves page, the one that was ready are saved (`Hunts.move`).
  A land that is only `dealt` (an old save) is asked about once on the Trophies page, and the player is told so once a visit.
- **Keys.** Each is a move that goes on any of the six move keys (`docs/moves.md`), so several can be had at hand. They share one rest. An Anchor may lie while another is used, but while a Clamp holds something nothing else can be.
- **Numbers and pure rules**: `core/tribe/ApexMove`. **Who may, and what all moves share**: `neoforge/apexmove/ApexPowers`. **What each does**: `HelpfulMoves`, `FightingMoves`, `HomeMoves`, `FarMoves`, `Clamped`, `DeepMoves`, and `client/ClickSight` for what Click shows.
- **How hard.** A fighting move is worth so many of its player's own plain blows, weapon and all (`ApexMove.*_TIMES`: 2 for Bone Hands up to 8 for Sting, 10 on the great),
  and never less than its fixed number. Whoever lands one feels it: their screen kicks and dust bursts from whoever it struck (`ApexPowers.land`).
- **Rest.** One rest for all of a player's moves: 60 seconds after a helpful one, 45 after a fighting one, and 90 after a fighting one in an apex's arena.
- **No stacking.** Nobody a move held, pulled, threw or knocked down can be again for 10 seconds, whoever does it, and a Pit Snare and a move don't add up.
- **Whom.** The wild, monsters, rivals and raiders. Never a player or anything that belongs to one: no two tribes can declare a fight on each other yet.
- **Against an apex** the moves are weaker, so that they decide no fight: it takes only a move's fixed number, is never moved or knocked down, takes half of a wide blow, its stagger bar fills by a
  tenth and not a quarter, Roll softens none of its blows and Shell lets 35% through.
- **Blocks.** Ram, Slates, Mow and Fell break only what the player could break there by hand. Fighting moves change no block. Snow and vines go only where the player could build, into air, and are gone after a while
  (their blocks see to that themselves, after a restart too). Ram, Anchor, Clamp, Snow Ramp, Vine and Bubble don't work in arenas, battlefields or ship rooms.
- **Clamp.** A chest is saved with its player (`primordia:clamped`, format `clamped` v1) until it stands somewhere again, over a death too, and one whose loot isn't
  settled can't be taken. An animal stays in the world, held over its player's head, and is let go when they leave. Clamp rests from the setting down.
- **The Nether's.** The Ashen Ribwalker has no arena and is not in `Hunts`: `Goals.nether()` says how it ended, and its land is `NETHER`.
- **Seen.** The player's body borrows the apex's own clip (`client/ApexMoveClient.borrow`), and the effects are the apex's own (`ApexFx`).

## The granting

The scene that plays right after the win, 10 seconds long, or shorter if skipped (hold Space). It teaches the move and says when it unlocks.

- **Who.** Up to four of those who earned the move (there at the end, with a quarter share) are stood on marks before the apex. Anyone else in the arena stays put and sees it
  happen. One scene for everybody, not one each. Those sent home earlier earn nothing.
- **The Nether's apex** has no arena, so its scene is held on level ground within 16 blocks of it, and only those who earned it are safe. With no such ground the move is only named above the hotbar.
- **Clear.** The place is chosen for a clear view: everything between each camera and those it shows, and where their bodies are, is looked at (`GrantBeats.sight`). In an arena that is won, tall wheat and bushes are taken away round the stage, and so is anything left in that space, such as a cactus. The reef's scene is held under water. In the Nether nothing is taken away.
- **Seen.** A beaten apex lies across the picture, on the ground and clear of the player (`GrantBeats.lies`). It is drawn at the last tick of its death for as long as it lies there (`GrantPoses.fallen`), and is quite still. `./gradlew grantSight --args="out.png hart mantis"` draws the scenes without the game and tells how much of a small, middling and large player is hidden; the tests hold every apex to it.
- **Safe.** From the win until the scene ends nothing in the arena can be hurt (`neoforge/arena/Grants`).
- **Three beats.** The apex gives, its light flows across and lands in you, you do the move with the apex's spirit behind you, and the card comes up.
- **Pure parts**: `core/moment/GrantBeats` (times, camera, marks, colours, and `find`, which looks for level ground with nothing in the camera's way),
  `core/anim/GrantPoses` (bodies), `core/fx/GrantFx` (tongue, tunnel, ore, ball, anchor, shell). The nine later apexes are in `MoreGrantPoses` and `MoreGrantFx`. **On screen**: `client/moment/GrantMoment` and `GrantLight`.
- **Sounds**: `tools/sounds/grants.py`, one for each scene.
- **After it** the victory tune plays until they are home (`docs/arenas.md`).
- **Film it**: `FILM_OUT=<folder> ./gradlew runClient -Pshots=grants`, with lines such as `SWAMP friend`, `NETHER beaten` and `quit` in `<folder>/cmd`.

To add an apex's pair: two entries in `ApexMove`, a case in `HelpfulMoves.use` and `FightingMoves.use`, a clip in `ApexMoveClient.borrow`, words under
`primordia.ui.apex_move.*`, and two pictures in `tools/art/make_apex_moves.py`. For its scenes: a cast in `GrantBeats`, clips in
`MoreGrantPoses`, props in `MoreGrantFx`, and two sounds in `grants.py` and `events.py`.
