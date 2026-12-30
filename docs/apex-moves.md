# Apex moves

Dealing with an apex teaches the player its own move: a helpful one if they befriended it, a fighting one if they defeated it. Design:
https://claude.ai/artifact/5P7fUdDnUVUPNfJ9uXzZAA. Four of the thirteen apexes have theirs so far.

- **When.** Won with the apex, at any time. Locked until the player founds (or joins) a tribe or becomes King of creatures. The server says once that all of them are ready.
- **Which.** Worked out from `Hunts.befriended` and `Hunts.defeated`; only the ready one, the end of the shared rest and "was told" are saved (`Hunts.move`).
  A land that is only `dealt` (an old save) is asked about once on the Trophies page.
- **Numbers and pure rules**: `core/tribe/ApexMove`. **Who may, and what all moves share**: `neoforge/apexmove/ApexPowers`. **What each does**: `HelpfulMoves`, `FightingMoves`.
- **No stacking.** Nobody a move held, pulled, threw or knocked down can be again for 10 seconds, whoever does it, and a Pit Snare and a move don't add up.
- **Whom.** The wild, monsters, rivals and raiders. Never a player or anything that belongs to one: no two tribes can declare a fight on each other yet.
- **Against an apex** the moves are weaker, so that they decide no fight: it is never moved or knocked down, takes half of a wide blow, its stagger bar fills by a
  tenth and not a quarter, Roll softens none of its blows and Shell lets 35% through.
- **Blocks.** Ram and Slates break only what the player could break there by hand. Fighting moves change no block. Ram and Anchor don't work in arenas, battlefields or ship rooms.
- **Seen.** The player's body borrows the apex's own clip (`client/ApexMoveClient.borrow`), and the effects are the apex's own (`ApexFx`).

To add an apex's pair: two entries in `ApexMove`, a case in `HelpfulMoves.use` and `FightingMoves.use`, a clip in `ApexMoveClient.borrow`, words under
`primordia.ui.apex_move.*`, and two pictures in `tools/art/make_apex_moves.py`.
