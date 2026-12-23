# Primordia events and world services (for add-ons)

Everything here is server side. Events are posted on NeoForge's main bus (`NeoForge.EVENT_BUS`) on the server
thread; listen with `NeoForge.EVENT_BUS.addListener((SomeEvent e) -> ...)`. Classes under `dev.primordia.api`
are the stable surface; the services below are the supported entry points into the rest.

## Events (`dev.primordia.api.event`)

| Event | When | Can you change it? |
| --- | --- | --- |
| `ClaimEvent.Claim` | before a free chunk is claimed | cancel to refuse |
| `ClaimEvent.Unclaimed` | after a chunk is released | no |
| `ClaimEvent.Check` | every permission check on claimed land, after Primordia's answer | `setAllowed` overrules |
| `WorldClockEvent.NightFell` | dusk (13000 day time) | no |
| `WorldClockEvent.DayBroke` | dawn, including sleeping through the night | no |
| `WorldClockEvent.NewDay` | the day count went up | no |
| `WorldClockEvent.JobDue` | a saved job came due, before its handler | `setHandled` skips the handler |
| `RaidEvent.Start` | a Nest raid is about to be announced | cancel to stop it |
| `RaidEvent.End` | a raid is over, with its outcome | no |
| `PlayerProgressEvent.DnaGain` | a player is about to earn DNA (before team sharing) | `setAmount`, or cancel |
| `PlayerProgressEvent.StageCompleted` | a player finished a stage | no |
| `PlayerProgressEvent.MigrationCompleted` | a Nest migration finished | no |
| `VehicleEvent.Built` / `Wrecked` | a Workshop finished a vehicle / a vehicle was wrecked | no |
| `VehicleEvent.Arrived` | a vehicle entered a rival city's land (once per entry) | no |
| `VehicleEvent.RamAtGate` | once a second while a crewed ram touches a city gate, with the gate-meter fill rate | no |
| `DeedEvent` | a player did something in Voyage that a badge counts; post one yourself to add to a badge. Colonies post `COLONY_FOUNDED` (planet id), `WORLD_RAISED` (planet id, `\|`, level 1 to 3) and `WORLD_LIVING` (planet id), and a sanctuary `SANCTUARY_SPECIES` (how many species count there), once for each member of the team who is online | no |
| `SpiceRouteEvent` | a colony's route sold spice to a Trade Post at dawn, once for each sale. `getPaid()` is what the town fund got; `getEmeralds()` is its old name | no |
| `MoneyEvent` | credits came into or went out of a player's purse or a town's fund, after it happened, with a reason such as `spice_sold` or `licence`; a payment from one to another posts one for each side | no |
| `VehicleEvent.CatapultHit` | a parked, crewed catapult hit a wall post (the guard there ducks for the given ticks) | no |
| `SystemEvent.Arrived` / `Left` | a player came to, or left, the space round a star in the Deep: by flying up, landing, a warp or a black hole ([the-deep.md](the-deep.md)) | no |
| `DeedEvent` (`BLACK_HOLE`) | everyone aboard a ship that went through a black hole, with the star it came out at | no |
| `SpecimenEvent.Lifted` | a ship's Lift beam took a creature aboard; it is about to leave the world | no |
| `SpecimenEvent.Released` | a creature was let out of a ship onto the ground: `getPlanet()` is where (empty at home). `isWreck()` is always false now that ships are never lost | no |

`DeedEvent` carries a deed, its subject and an amount. The empires (`docs/empires-and-spice.md`) post these, once for each online player who had
a part: `SPICE_SOLD` (spice id, lots), `TRADE_POST` and `GIFT_GIVEN` by the one who dealt; `EMPIRE_MET`, `ALLIANCE`
and `PEACE_MADE` (empire id) for everyone of the town online; `WAR_PARTY_BEATEN` and `GLOAM_BEATEN` (empire id) for
those near the fight; `JOB_DONE` (the kind of job) by the one who handed it in.

## Land claims (`dev.primordia.neoforge.claim.Claims`)

One chunk-to-owner map for the whole server, saved in `data/primordia_claims.dat` (overworld), so it answers
for unloaded chunks and offline owners.

- Owners are a `Claimant(kind, id)`: `player`, `team`, `species`, `settlement`, or a kind you add with
  `Claims.addKind(kind, relations, name)`.
- `Claims.may(player, dim, pos, action)` is the one check. Actions: `BREAK`, `PLACE`, `USE`,
  `OPEN_CONTAINERS`, `HURT_ANIMALS`. Members may do everything; allies and outsiders get the owner's
  `ClaimPolicy` (default: allies may use blocks and open containers, outsiders nothing); hostile sides nothing.
- Relations: your own land and your species' or settlement's land make you a member, teammates are allies.
  Other systems (factions) add answers with `Claims.addRelations(...)`. Membership anywhere wins, then war
  anywhere, then the friendliest answer.
- `Claims.claim / unclaim / releaseAll / transfer / setPolicy` change the map. Callers check their own rules
  (cost, adjacency, a Claim Post) first.
- Protection is applied to block breaking, placing, right-clicking blocks (and item use on them), and
  attacking animals. Explosions leave claimed blocks alone, unless a player who may break there set them off.
- Ops: `/primordia claim [team]`, `/primordia unclaim [force]`, `/primordia claims [bypass]`.

## World clock (`dev.primordia.neoforge.clock.WorldClock`)

- `now(server)` is the game tick and `day(server)` the day number, the same in every dimension.
- `every(period, job)` and `everyPlayer(period, job)` for repeating work (register during mod setup).
- `schedule(server, kind, key, delay, data)` saves a job in `data/primordia_clock.dat`; it runs the handler set
  with `handle(kind, handler)` when due, even after a restart. Scheduling the same kind and key again moves the
  job. `remaining(...)` gives a countdown; `cancel(...)` removes it. Jobs whose kind has no handler are
  dropped with a warning.
- `later(server, ticks, job)` for one-off waits that don't need saving.
- `tryCooldown(server, kind, who, ticks)` and `cooldowns()` for cooldowns; a player's are cleared on logout.
- `/primordia clock` shows the time and the next saved jobs.

Raids, migrations, display and play-style cooldowns, the journal's day stamps and team invites all read
time from the world clock. Ability cooldowns (`ActiveAbilities`) still keep their own per-player table because
the client mirrors it for the HUD.
