# Guidance: where a player learns each system

How a player finds out what to do, and where a new feature's guidance goes. Read this before merging a feature that
players have to learn.

## The channels

| Channel | Code | What it is for |
| --- | --- | --- |
| Guide pages | `core/journal/JournalGuide` (pages and chapters), text mirrored in `en_us.json` | The how-to: short paragraphs, at most 6 a page, at most 240 characters each. Keys as `[key:name]` tokens, money as `[money]`. |
| How-to scenes | `core/journal/JournalScenes` | 3 or 4 steps per page, played on a strip in the journal. Every page needs one. |
| Goal line and next steps | `core/civ/CivGuide` (town), `core/voyage/VoyageGuide` (space), `neoforge/progress/LoopGoals` | The gold pinned line is the stage's point; the tracker under it is the next one to three steps. |
| Lessons ticked off | `neoforge/data/Journals.lessonsDone` | A page is done when the player's progress shows it. |
| Item How-to links | `core/journal/ItemLessons` | Every Primordia item points at a page, or is listed as exempt. |
| Instinct prompts | `core/journal/InstinctPrompts`, `neoforge/progress/Prompts` | Eight words at most, shown when a player is stuck, retired once they do the thing. |
| In-screen guides | `core/voyage/ship/FirstShip` and `client/ShipGuide` (Shipyard), the editor's ? card | Learn by doing, inside the screen. |
| Glossary | `docs/glossary.md` and the journal's Search | Names. |

Run `./gradlew journalTests` after any change: it checks the lang file matches the pages and scenes word for word, every
page has a chapter and a scene, keys are known, and paragraphs are short.

## Chapters

One chapter per stage, opened on the player's own: Tide Pool, Creature, Tribe, Town (`civilization`), Space (`voyage`),
and This journal. A page sits in the chapter of the stage where it is first needed. A chapter past the player's stage is
ticked off whole, so a Space page must never sit in the Town chapter.

## The Space road (`VoyageGuide`)

Pinned: take the Waymarks' marks (n of N), then rekindle the Kiln. Next steps, first undone first, at most three: make
the ship, land on a planet, survey a species, found an outpost, meet an empire, sell spice, do a job, chart a star,
take a mark, then the Kiln. Everything counts for the whole team (`Deeds.teamCount`, `PlanetLife.waymarks`), so a crew
sees one road. On a planet with life, that planet's firsts take the tracker over (`Voyage.goals`).

## Hooks for work still landing

When one of these merges, add its guidance in the same PR, or tell the thread that owns guidance.

| Feature (PR) | Where its guidance goes |
| --- | --- |
| Sick planets and four more empire jobs (#508) | A `sick_planets` page in the Space chapter after `raiders`; a sentence on `empire_jobs` for heal, raise, fetch and escort; a `VoyageGuide` step when a team's planet falls sick. |
| Empire standing that fades (#516) | One sentence on `hailing` (the meter) and `diplomacy`. |
| Planet levels, spice and colony limits aligned with Spore (#517) | Check the numbers on `terraforming`, `colonies` and `empires`. |
| The Tinter, a Living planet's sky and water (#522) | A paragraph on `planet_tools`. |
| Smooth ship flight (#521) | Check `flight` still says how steering feels. |
| Wild events: Night Lurker, Tidemaw, Starfall, Visitors (#520) | A `wild_events` page in the Creature chapter after `giants`, as a field note, written when a player first meets one. |
| Relics (#511) | A `relics` page in the Space chapter and an item link for each relic. |
| Tide Pool: the Old One and more swimmers (#519) | A `tidepool_boss` page after `tidepool_dangers`; swimmers on `tidepool_dangers`. |
| Harbours, ram boats and landing barges (#523) | A paragraph on `siege_vehicles`. |
| Nether outposts (#238), Roads (#269) | Pages in the Town chapter. |

## Last full pass

22 Dec 2026, covering everything merged since the Civilization guidance pass (#405, 18 Dec): Space got its own chapter,
eight new pages (flight, galaxy and warps, talking with empires, jobs, pacts and war, raiders, planet tools, ranks) and
the `VoyageGuide` road; bosses, siege vehicles and the pack in a fight got pages of their own; the editor and Tide Pool
pages were rewritten for the outline view, colour schemes and the new swimmers and parts.
