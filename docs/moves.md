# Moves and their keys

Everything a player can do with a key is a **move**: what a part does (Lunge, Roar, a shot, the Heavy move), the play-style ability, apex moves, mob powers and the gear helper. Evade, burrowing and rearing up keep keys of their own.

- **Six keys**, three over three as on a keyboard: `` ` R G `` over `Z X C`. Any move goes on any of them. The key ids are the old ones (`docs/glossary.md`, Keys), so nobody's bindings are lost.
- **Three sets**: Fight, Explore and Social. A tap of the stance key takes out the next one that has a move in it; the Explore set is empty until the player fills it, and Social is always the displays.
- **The Moves page** (`client/MovesScreen`): hold the stance key. The player's creature stands in the middle with a line from each move of its body to the part that makes it; what was learnt from others is beside it, and the six keys are below.
- **New moves** go on a key by themselves (`core/companion/MoveKeys.settle`): the one the move had before keys could be chosen, or else a free one, or else one whose move the body has lost. With no room the move is left off and the player is told once. What a player takes off a key stays off.
- **A lost part** leaves its move on its key, unseen, so that it is there when the part comes back.
- **Keys can't be changed** within 5 seconds of a blow (`ApexPowers.calm`).
- **Saved** with the player, over death too: `primordia:move_keys`, format `move_keys`. An old save has none: the apex move and the mob power that were ready then are the first to get keys.
- **Who decides.** The server holds the keys and checks each change (`neoforge/moves/PlayerMoves`). A press sends the move and not the key, and what the move needs is checked where it always was.
- **Shown** right of the hotbar as the keys stand (`Hud.strip`), on the phone's buttons (`PhoneButtons`), and on a controller's action wheel for the two keys it has no button for.

To add a move: a word in `MoveKeys`, a line in `PlayerMoves.has`, and its cases in `client/Moves`.

Tests: `MoveKeysTests` and `PlayerMovesGameTests`.
