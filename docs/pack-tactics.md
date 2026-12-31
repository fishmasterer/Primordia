# Pack tactics

Rules: `core/companion/PackTactics.java`. In the world: `neoforge/entity/RetreatGoal.java`,
`WindupMeleeGoal.goRound` and `FoodChains.maybeBreakAway`.

- **Falling back.** A companion on the Follow order that drops below a quarter of its health in a fight drops its
  target and comes back to its owner, with a line on the action bar. It rejoins at half health, or after 30
  seconds whatever its health, and then won't fall back again for 30 seconds. On the Hunt order it fights to the
  end; on Stay or at the Nest it has nowhere to fall back to.
- **Going round.** When the owner or a packmate with a lower id is already on a target and this creature is still
  in front of it, it heads for the spot behind the target before it strikes, for up to four seconds. Hits from
  the rear land on the soft side. Wild packmates of one herd do the same to their target.
- **Wildlife breaking away.** Spawner-made wildlife that drops below a quarter of its health breaks away from
  the fight and runs for eight seconds, once a minute at most: caught again, it fights on. Alphas, the young, a
  herd at its nest and grown members with their young close by never run.

How a pack stalks and strikes with its owner is in `docs/companion-natures.md`.

## In a small room

`core/companion/CloseRules`, only aboard a ship that is being boarded (`PrizeCrew.close`; `docs/ship-interiors.md`, "Its crew").

- A hard knock into a wall staggers a creature for 10 ticks more, once in 3 seconds at most. Never a champion.
- Moves that strike all round (stomps, sweeps, quakes, roars) reach nobody through a wall.
- A dash that a wall cuts short costs less stamina, down to half. It still can't be touched while it lasts.
