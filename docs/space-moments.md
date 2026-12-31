# The space stage's big moments

As a town's are ([city-moments.md](city-moments.md)), one size up. The design is `space-remaster/screens/moments/moments.md` in the project files.

The server decides who sees what and sends it. The player's game waits up to 20 seconds for a quiet moment, then plays the kind's scene. A kind
with no scene yet, or a player with staged moments off, gets its ring, its card and its sound over play.

- `core/moment/VoyageBeats` has each kind's times: how long the whole and the short version are, when the card comes, when the ring sets out and how far.
- `neoforge/voyage/VoyageMoments` sends one `VoyageMomentPayload` to each player who is there, after what it is of is saved.
- A scene that takes the view is offered through `CityMoments.offer`, so nothing hurts who watches it, for its length and only once.

| Kind | Sent from | Who | Whole version |
| --- | --- | --- | --- |
| `LANDING` | `Jumps.firstLanding` | Each player aboard who never landed on a planet | Always |
| `COLONY` | `Outposts.found` | Its founder, and members within 96 blocks | The founder, for the town's first |
| `LIFE` | `Climates.settle`, when the level rises | Members of each town with a colony there who are on the planet | The town's first Living planet. Below Living the view is left alone |

## The shared frame

- **Two lights** beside a town's four, in `LightRing.Light`: `LIFE` is white, and `GLOAM` is dark red and the only one that runs inward. `RingPayload.run`
  takes either, so a ring over play needs nothing else.
- `client/moment/VoyageMoment` waits, draws the ring and the card, hides who is really there, fades and gives everything back. Hold Jump skips it.
- `client/moment/VoyageScene` is what one kind shows: a view, light, things made of blocks, and bodies from `VoyageMoment.body`.
- **Sounds**: 19, made by `tools/sounds/voyage_moments.py`, as `PrimordiaSounds.VOYAGE_*`.

**To add a moment**: a kind, last in `VoyageBeats.Kind`, with its times; a method in `VoyageMoments` that sends it; a case in
`VoyageMomentPayload.takesView` and in `VoyageMoment.card`; and its scene in `VoyageMoment.SCENES`.
