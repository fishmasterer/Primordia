# The Crossing board

What the trip to the Kiln would be like if you left now. Rules: `core/voyage/CrossingRules` (`./gradlew crossingTests`); facts: `neoforge/voyage/CrossingBoard`,
sent with the galaxy map under `Crossing`; words: `primordia.ui.voyage.crossing.*`; drawn by `client/CrossingLines` in the map's panel while the Kiln is picked.
Nothing is saved, and it bars nobody: a level 4 drive is the only lock.

It says only what the game does today. When a rule of the trip changes (depots, no refill in the Gloam's space, allies taking one interceptor each), change its line here in the same PR.

| Line | Says | Strong when |
| --- | --- | --- |
| Way stations | How often you wait for the reactor to refill, starting with a full tank. The way bends to pass your colonies where that saves time | you never wait |
| Fleet | Which allies would each send a ship, 5 at most; at peace with the Gloam they stay at home (`GloamPeace.fleet`) | 2 or more |
| Ship | How many interceptors an average pilot holds off at once, by `FightModel` | class C or a pair of guns, with a Repair pack; or class B with an engineer and a gunner of 2 pips (a player in the seat counts) |
| The Gloam | Raiders at the border, interceptors at each of their stars, guards at the hearth | at peace, or gone |

- Strong lines at war: none, you'd be towed home; one, a gamble; two, a fair fight; three or four, more than ready. With no war nobody stands in your way.
- With a weaker drive the way is worked out as for a plain level 4 one.
- A colony counts because a ship that lands there is refuelled. A post of a friendly empire is not counted.
- Only the stops on the player's own map are sent (`Route`). The number of warps is always the whole way.
