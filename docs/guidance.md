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
| Digging and rail prompts | `Prompts.helm`, `WellspringWorld.near` | A driver who could dig, a rail car off its rails, a town at a spice wellspring whose cave it has not reached. |
| Space prompts | `core/journal/SpacePrompts` | What a new pilot is stuck on: taking off, climbing to space, picking a planet, warping, finding the Waymark. |
| Hazard advice | `Planets.advise`, `voyage.hazard.how.*` | What covers a planet's worst hazard: in chat on landing, once for each kind, and on the galaxy map. |
| In-screen guides | `core/voyage/ship/FirstShip` and `client/ShipGuide` (Shipyard), the editor's ? card | Learn by doing, inside the screen. |
| Glossary | `docs/glossary.md` and the journal's Search | Names. |

Run `./gradlew journalTests` after any change: it checks the lang file matches the pages and scenes word for word, every
page has a chapter and a scene, keys are known, and paragraphs are short.

## Chapters

One chapter per stage, opened on the player's own: Tide Pool, Creature, Tribe, Town (`civilization`), Space (`voyage`),
and This journal. A page sits in the chapter of the stage where it is first needed. A chapter past the player's stage is
ticked off whole, so a Space page must never sit in the Town chapter.

## The Space road (`VoyageGuide`)

Pinned: reach the Kiln at the heart of the galaxy and rekindle it. Next steps, first undone first, at most three: make
the ship, land on a planet, survey a species, found an outpost, meet an empire, sell spice, do a job, chart a star,
earn the Rift drive (chart 25 stars or make an ally, buy the licence, fit it), then the Kiln. Once it burns: worlds to wake with the
Kindling, the Heart drive, the next pilot rank. Most counts for the whole team (`Deeds.teamCount`), so a crew sees one road;
the drive is the pilot's own. On a planet with life, that planet's firsts take the tracker over (`Voyage.goals`).

## Hooks for work still landing

When one of these merges, add its guidance in the same PR, or tell the thread that owns guidance.

| Feature (PR) | Where its guidance goes |
| --- | --- |
| Harbours, ram boats and landing barges (#523) | A paragraph on `siege_vehicles`. |
| Nether outposts (#238), Roads (#269) | Pages in the Town chapter. |

Done in the 23 Dec batch: standing that fades (#516, on `hailing` and `diplomacy`), Spore's spice wants and colony
building caps (#517, on `empires` and `colonies`; teammates' answers adding up on `social`), the new swimmers and the
Old One (#519, `tidepool_dangers` and a new `tidepool_boss` page), smooth flight (#521, `flight` still holds). The
Tinter (#522), crippled ships and relics (#511) brought their own guidance.

Sick planets and empire jobs (#508) and wild events (#520) brought their own pages; a sick planet the town may cure
now goes first in the Space tracker (`VoyageGuide.sickStep`, `Sicknesses.forTown`).

## Last full pass

22 Dec 2026, covering everything merged since the Civilization guidance pass (#405, 18 Dec): Space got its own chapter,
eight new pages (flight, galaxy and warps, talking with empires, jobs, pacts and war, raiders, planet tools, ranks) and
the `VoyageGuide` road; bosses, siege vehicles and the pack in a fight got pages of their own; the editor and Tide Pool
pages were rewritten for the outline view, colour schemes and the new swimmers and parts.
