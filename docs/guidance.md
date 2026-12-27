# Guidance: where a player learns each system

How a player finds out what to do, and where a new feature's guidance goes. Read this before merging a feature that
players have to learn.

## The channels

| Channel | Code | What it is for |
| --- | --- | --- |
| Guide pages | `core/journal/JournalGuide` (pages and chapters), text mirrored in `en_us.json` | The how-to: short paragraphs, at most 6 a page, at most 240 characters each. Keys as `[key:name]` tokens, money as `[money]`. |
| How-to scenes | `core/journal/JournalScenes` | 3 or 4 steps per page, played on a strip in the journal. Every page needs one. |
| Goal line and next steps | `core/civ/CivGuide` (town), `core/voyage/VoyageGuide` (space), `neoforge/progress/LoopGoals` | The gold pinned line is the stage's point; the tracker under it is the next one to three steps. |
| One system at a time | `core/civ/CivTopics`, `neoforge/civ/CivHints.introduce` | The town's larger systems, each brought in by one toast the first time it has something to act on. |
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

Two chapters come first and belong to no stage (`JournalGuide.LOOK_UP`), so they are never ticked off or counted. **Start here** (`start`)
is for whoever knows nothing: what the game is, the first day, the keys, the screen, dying, friends and trying things out. It is open until the
player hatches. **Questions** (`questions`) has a page of short questions and answers for each part of the game. When a player has to ask
something, add it there, with a pointer to the page that has the rest.

Then one chapter per stage, opened on the player's own: Tide Pool, Creature, Tribe, Town (`civilization`), Space (`voyage`),
and This journal. Every page can be read from the start: one whose system the player hasn't met only says "later". A page sits in the chapter of the stage where it is first needed. A chapter past the player's stage is
ticked off whole, so a Space page must never sit in the Town chapter.

## The Space road (`VoyageGuide`)

Pinned: reach the Kiln at the heart of the galaxy and rekindle it. Next steps, first undone first, at most three: make
the ship, land on a planet, survey a species, found an outpost, meet an empire, sell spice, do a job, chart a star,
earn the Rift drive (chart 25 stars or make an ally, buy the licence, fit it), then the Kiln. Once it burns: worlds to wake with the
Kindling, the Heart drive, the next pilot rank. Most counts for the whole team (`Deeds.teamCount`), so a crew sees one road;
the drive is the pilot's own. On a planet with life, that planet's firsts take the tracker over (`Voyage.goals`).

## One system at a time

A new founder must not meet every town system together. `CivTopics` holds the larger ones in order, each with the moment
it first has something to act on:

| Page | Its moment |
| --- | --- |
| `war_map` | a raid is on its way or a siege is declared: it goes ahead of the others |
| `crews` | the first building stands |
| `city_sheet` | the first rival city is met |
| `civilizations` | a second rival city is met |
| `city_prices` | a trade route is open |
| `families` | a House stands empty and a city is met |
| `town_planner` (map and draft) | three buildings stand |
| `crew_goals` | a crew has a leader, or town level 2 |
| `family_favours` | a family asks for something |
| `squads` | a Barracks stands |
| `march` | a Barracks stands, after `squads` |
| `meeting` | a raid is on its way and a Barracks stands |
| `squad_upgrades` | a squad is ready for the next rank |
| `wards` | the town is a Town |
| `demands` | the town could demand tribute of a ruler it has met |
| `offices` | three players live in the town |
| `great_city` | the town is a City |

When a moment comes, the player gets one toast that says what to try and names the Journal page. The next waits for ten
minutes of play, even in an old town where every moment has long come. Until then the page says "later" in the Guide, but it
can be opened and read, and it isn't marked as new.

**A new town system** gets a page (what it is, how it works, one "Try this") and an entry in `CivTopics` at its place in the
order, in the PR that ships it. Don't add a toast of its own at founding. The planned moments for what is coming:

| System | Its moment |
| --- | --- |
| A city's relation and voices | the first city met; the keeper and the speaker at relation 20 |
| Trade rank | 2,000 credits of profit |
| Loyalty and order of a held city | the first city won |
| Captives, hired tribes | the first time there is somebody to do it to |
| War vehicles for the army | a Workshop and a Barracks stand |
| Alliances and war pacts | a second player's town met |
| The Wider World | the Known World is yours |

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

27 Dec 2026, the whole Guide read against the game: Start here and Questions, armies on the march, meetings, battles and their orders, raids that
walk, wild creatures' minds, tribe tools, festivals, small finds and minerals, and powers from the past.

26 Dec 2026, for the town: the Hall and building, mood and allies (#768), then crews, crew goals, families and their favours,
the planner, wards, the Great City, the city sheet, rival civilizations, the war map, city prices, sieges, offices, land styles, the army, demands on rulers, free tribes and sleeping villages, with `CivTopics` to bring them in one at a time.

Before that:

22 Dec 2026, covering everything merged since the Civilization guidance pass (#405, 18 Dec): Space got its own chapter,
eight new pages (flight, galaxy and warps, talking with empires, jobs, pacts and war, raiders, planet tools, ranks) and
the `VoyageGuide` road; bosses, siege vehicles and the pack in a fight got pages of their own; the editor and Tide Pool
pages were rewritten for the outline view, colour schemes and the new swimmers and parts.
