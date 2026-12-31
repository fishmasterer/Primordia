# The space stage's big moments

As a town's are ([city-moments.md](city-moments.md)), one size up. The design is `space-remaster/screens/moments/moments.md` in the project files.

**Their looks wait for Sky.** The server decides who sees what and sends it; the player's game does nothing with it yet, and the titles and
chat lines of before still show.

- `core/moment/VoyageBeats` has each kind's times: how long the whole and the short version are, when the card comes, when the ring sets out and how far.
- `neoforge/voyage/VoyageMoments` sends one `VoyageMomentPayload` to each player who is there, after what it is of is saved.
- A scene that takes the view is offered through `CityMoments.offer`, so nothing hurts who watches it, for its length and only once.

| Kind | Sent from | Who | Whole version |
| --- | --- | --- | --- |
| `LANDING` | `Jumps.firstLanding` | Each player aboard who never landed on a planet | Always |
| `COLONY` | `Outposts.found` | Its founder, and members within 96 blocks | The founder, for the town's first |
| `LIFE` | `Climates.settle`, when the level rises | Members of each town with a colony there who are on the planet | The town's first Living planet. Below Living the view is left alone |

A new kind goes last in `VoyageBeats.Kind`, with a method in `VoyageMoments`.
