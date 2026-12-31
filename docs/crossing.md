# The Crossing board

What the trip to the Kiln would be like if you left now. Rules: `core/voyage/CrossingRules` (`./gradlew crossingTests`); facts: `neoforge/voyage/CrossingBoard`,
sent with the galaxy map under `Crossing`; words: `primordia.ui.voyage.crossing.*`; drawn by `client/CrossingPage` over the galaxy map, opened by its word Crossing (docs/galaxy-map.md).
Nothing is saved, and it bars nobody: a level 4 drive is the only lock.

It says only what the game does today. When a rule of the trip changes (allies taking one interceptor each), change its line here in the same PR.

| Line | Says | Strong when |
| --- | --- | --- |
| Way stations | How often you wait for the reactor to refill, starting with a full tank. The way bends to pass your colonies where that saves time | you never wait |
| Fleet | Which allies would each send a ship, 5 at most; at peace with the Gloam they stay at home (`GloamPeace.fleet`) | 2 or more |
| Ship | How many interceptors an average pilot holds off at once, by `FightModel` | class C or a pair of guns, with a Repair pack; or class B with an engineer and a gunner of 2 pips (a player in the seat counts) |
| The Gloam | Raiders at the border, interceptors at each of their stars, guards at the hearth | at peace, or gone |

- Strong lines at war: none, you'd be towed home; one, a gamble; two, a fair fight; three or four, more than ready. With no war nobody stands in your way.
- At war nothing but a colony of your own fills a tank at the Gloam's stars. The way is worked out so that the tank is filled before the border; if it still runs dry there, Way stations says so.
- With a weaker drive the way is worked out as for a plain level 4 one.
- A colony counts because a ship that lands there is refuelled. A post of a friendly empire is not counted.
- One Depot on the way counts (`Trip.depot`), because Depots serve a ship once a dawn: an ally's if there is one, since at the town's own the ship can land instead. None counts once the ship has been served today, or at the Gloam's stars while they fight you, since no Depot serves with enemies near. An allied empire with the town's Embassy counts like an ally's Depot at every star it holds that has a planet (`Depots.embassy`). It is tagged "Depot. Fills and mends", or "Ally. Fills and mends"; other colonies say "Land to refuel".
- Only the stops on the player's own map are sent (`Route`). The number of warps is always the whole way.

## The page

It shows the way as a dotted line (gold, then pink in the Gloam's space), the odds, the drive, and a box for each line. It opens on the first weak one.

- The gold button raises the picked line: go to the star where a colony would fill the tank before your first wait (`Trip.station`), go to an ally or the empire that likes you best, or go home to the Shipyard. A strong line needs none, and then "Set out now" is the gold one.
- "Set out now" is there whenever the drive is strong enough. With a weaker one the top right says what it needs. When the drive is right and the ship still can't go (no route through stars you know, or it is there already), the button is grey and the top right says why.
- The Gloam line hails them from wherever you are and opens the War or peace screen (`GloamPeace`). At peace the Fleet line has no button: nobody comes, and nobody new allies.
- Up to two allied ships are drawn beside yours. A narrow window leaves them out, with the long sentences.
- Not built yet, because the game does not do it: stops that stay clear until dawn.

## The Gloam's worlds

Once the player's town holds the Kindling (`Kiln.chart` sends `Woken` and `Left`), the page lists the five worlds to wake in place of the four lines: those woken first, then the nearest to the ship at charted stars in the Gloam's space. A town that only has free passage keeps the four lines.

- The gold button shows the picked world on the map, ready to fly to. A world not on the map yet says to chart more.
- The top right counts the Kindling's uses left. With none left, a world raised to Living by the climate tools counts, and the page says so.
