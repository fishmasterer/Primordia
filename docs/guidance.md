# Guidance: where a player learns each system

How a player finds out what to do, and where a new feature's guidance goes. Read this before merging a feature that
players have to learn.

## The channels

| Channel | Code | What it is for |
| --- | --- | --- |
| Guide pages | `core/journal/JournalGuide` (pages and chapters), text mirrored in `en_us.json` | The how-to: short paragraphs, at most 6 a page, at most 240 characters each. Keys as `[key:name]` tokens, money as `[money]`. |
| Before hatching | `neoforge/moment/Watching` | The pinned goal of the day, what is left of it, and one next step; the ship over the shore shows where to go. |
| How-to scenes | `core/journal/JournalScenes` | 3 or 4 steps per page, played on a strip in the journal. Every page needs one. |
| Goal line and next steps | `core/civ/CivGuide` (town), `core/voyage/VoyageGuide` (space), `neoforge/progress/LoopGoals` | The gold pinned line is the stage's point; the tracker under it is the next one to three steps. |
| The first city | `core/civ/CivLesson`, `neoforge/civ/CivLessons` | Four introductions done once by hand, one at a time: one tracker line for the next thing to do, and a light over the place. |
| One system at a time | `core/civ/CivTopics`, `neoforge/civ/CivHints.introduce` | The town's larger systems, each brought in by one toast the first time it has something to act on, once the player is done with the last. |
| Lessons ticked off | `neoforge/data/Journals.lessonsDone` | A page is done when the player's progress shows it. |
| Item How-to links | `core/journal/ItemLessons` | Every Primordia item points at a page, or is listed as exempt. |
| Instinct prompts | `core/journal/InstinctPrompts`, `neoforge/progress/Prompts` | Eight words at most, shown when a player is stuck, retired once they do the thing. |
| Digging and rail prompts | `Prompts.helm`, `WellspringWorld.near` | A driver who could dig, a rail car off its rails, a town at a spice wellspring whose cave it has not reached. |
| Space prompts | `core/journal/SpacePrompts` | What a new pilot is stuck on: taking off, climbing to space, picking a planet, warping, finding the Waymark. |
| Hazard advice | `Planets.advise`, `voyage.hazard.how.*` | What covers a planet's worst hazard: in chat on landing, once for each kind, and on the galaxy map. |
| Ship fights | `neoforge/voyage/FightLessons` | A first shield lost, a ship that gives up, the first Beam and lance, the first raid: one line on what to do, and one on what it did, each once. |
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

### Groups in a chapter

A long chapter is sorted into groups (`JournalGuide.Group`). The Journal lists every group's heading with one group unfolded, so a player
sees what the chapter has in a few words. **A new page goes at the end of the group a player would look in for it**, not at the end of the
chapter. A group holds at most 8 pages and `journalTests` fails past that: split it, or move a page. A new group also needs its name in
`en_us.json` as `primordia.ui.journal.guide.group.<chapter>.<id>`, in 20 letters or fewer. Start here, Questions, Tide Pool and This journal
are short, so they are one plain list: `new Group("", ...)`.

| Chapter | Group | What goes in it |
| --- | --- | --- |
| Creature | First steps (`first`) | The Nest, evolving, food, levels |
| Creature | Wild creatures (`wild`) | How wild kinds act, befriending them, herds, giants |
| Creature | Pack and team (`pack`) | Companions, their care and orders, teammates |
| Creature | Body and moves (`body`) | Where a body can live, its moves, sneaking |
| Creature | Fighting (`fight`) | Blows, bosses, going down, the apex, Minecraft's monsters |
| Creature | Nest and tools (`home`) | Moving and using the Nest, eggs, bones, tools and blocks |
| Creature | Out in the world (`world`) | Places, peoples and events to find, the Nether |
| Tribe | Your kin (`kin`) | Founding, feeding, jobs, what kin wear |
| Tribe | Your camp (`camp`) | Huts, tools, camp blocks |
| Tribe | Rivals (`rivals`) | Meeting, music, trade, gifts, raids |
| Town | First steps (`first`) | Founding, the Hall, the town sheet, who may do what |
| Town | Work and money (`work`) | Materials, money, crews |
| Town | Your people (`people`) | Mood, newcomers, heroes, festivals, town life |
| Town | Building (`build`) | Districts, plans, wards, town looks |
| Town | Roads and spice (`roads`) | Roads, vehicles, spice and its caves |
| Town | Rival cities (`cities`) | What a city is, winning and keeping one |
| Town | Cities you hold (`held`) | Running a won city, its neighbours, holding it |
| Town | Dealing with chiefs (`chiefs`) | Talks, requests, demands, favours |
| Town | Guards and troops (`troops`) | Guards, recruiting, better troops, your party |
| Town | Battles (`battles`) | Meeting an army, fighting, orders, captives |
| Town | Sieges (`sieges`) | Laying a siege and how it ends, engines, the last stand |
| Town | Other players' towns (`towns`) | Alliances and wars between players |
| Town | The last goal (`end`) | The three ways to finish, the Unity Spire and after |
| Space | First steps (`first`) | The ship, flying, the map, landing |
| Space | Your ship (`ship`) | Building, powering and boarding ships |
| Space | On a planet (`ground`) | Finds, hazards, gear, tools |
| Space | Planet peoples (`peoples`) | Tribes, cities and creatures of other planets |
| Space | Posts and money (`trade`) | Outposts, posts, jobs, money |
| Space | Empires and war (`empires`) | Talks, pacts, war, raiders |
| Space | Ranks and the Kiln (`end`) | Badges, ranks, powers, the Kiln |

## The Space road (`VoyageGuide`)

Pinned: the goal of the town's beat (`core/voyage/Beats`, `neoforge/voyage/SpaceGoals`). There are five, and a town never goes back one,
whatever it loses. A town that meets a later goal is past the earlier ones, so an older world starts where it has got to.

| Beat | Goal | Steps under it, first undone first, at most three |
| --- | --- | --- |
| `colony` | Sell a first load of spice (a delivery job handed in counts) | land, found an outpost, meet an empire, sell |
| `neighbours` | Be Friendly with one empire and raise one world to Settled | the best standing so far, the best world's level, the first warp |
| `empire` | Hold four stars | the Barren world of yours nearest to counting, an ally without an embassy, another colony, buying a star |
| `crossing` | Rekindle the Kiln | the Rift drive (chart 25 stars or make an ally, buy the licence, fit it), then the Kiln |
| `waking` | Wake five worlds in the Gloam's space with the Kindling | using it there; with too few charges left, raising one there to Living by any means |

A star counts with a colony on a Sheltered world or better (of two towns there, the better world, then the first to come), when bought, given
or won, and an ally's home star once they have your embassy. With the Rift drive fitted the Kiln is a step in every beat: the drive is the only lock.
During the first beat a new pilot's first flights take the steps' place, since they lead to the same goal. Once the stage is finished: worlds to wake with the
Kindling, the Heart drive, the next pilot rank.

**What gets a line.** Only what feeds the goal. Surveys, a planet's apex and Waymark, relics and badges are side activities and stay off the
tracker; at the Kiln itself it shows the Keeper and the hearth. A sick planet goes above everything. All of it counts for the whole team; the drive is the pilot's own.

The furthest beat is saved per town in world data `primordia_space_beats`. The first look at a town is silent; each beat after that is told once.

## The first city

Founding a town shows one card over the Hall (`FoundingCard`): six lines on what came along from the tribe. No toast comes with it, and the
Journal keeps the same words on `town_carried`. Then `CivLesson` takes the player through four things in this order:

| Lesson | Opens | Is done |
| --- | --- | --- |
| `WELLSPRING` | the town is founded (passed over where there is no wellspring to have) | a first load is home, by vehicle or in the arms |
| `TOWN` | after that; the first chest and the bell are its first lines | a dawn has paid a Works that stands beside a House |
| `VEHICLE` | the fund could pay for a Workshop and a first land vehicle | the player has driven 32 blocks |
| `CITY` | a rival city is met | the town leads a bar there |

Rules for a lesson, and for anything added to one:

- **One line.** `CivLesson.line` gives the next thing to do, in 80 characters or fewer. It is the first tracker line, so it is the one on the screen. Hungry
  citizens and a raid go ahead of it.
- **It waits for the player and never for a clock.** Each player has their own marks in the Journal (`lesson:<id>`).
- **Whoever goes ahead has it ticked off.** What a town had before is ticked off without a word.
- **The city's own tribes come first.** Once a way is picked, the line and the light point at the nearest one the town can still win (`Pledges.next`), until a bar has begun.
- **One toast each.** The first three get theirs when they end, the last when it opens.
- **A screen may walk a player through itself once.** It asks `CivLessons.walks(player, lesson)` and says `walked` at the end or when it is closed.
- A friend who joins a town that is past a lesson meets its page the first time they come to what it is about.

What needs one line for a while but no lesson (a raid, falling Mood, a grand act that would help now, a Fair) goes in `CivGuide.Now`.

## The second city

The same rules, with what a won city brings. `CivLesson.Nation` holds what they read.

| Lesson | Opens | Is done |
| --- | --- | --- |
| `GOVERN` | the town holds a city it won. While all its wards lie in ruins its line names only the hero (`CityPlanning.builds`) | a building is placed there, or a hero governs it |
| `RULER` | the nearest ruler comes because of it. While none could (`RivalPlans.awaited`), it and `HOLD` are passed over and open later | the talk has ended, whatever was chosen |
| `HOLD` | that ruler's first move on the city is announced | their flag is off the bar, or the city changed hands |
| `ROUTE` | `HOLD` is done | a crew or a hero sent to trade sold goods at a city, or a crew emptied it at a loading post 64 blocks or more from the one that filled it, with no player along |
| `SAIL` | the town has a shore or a boat (else it is passed over) | a player stepped ashore 64 blocks or more from where they went aboard |
| `FLY` | the town has 4 cities, itself among them | a player flew 200 blocks at one go and landed |

`ROUTE` is told by `Errands` and `Envoys` (`CivLessons.carried`). The shore is the nearest water 2 deep on the town's loaded land, looked for once a minute.

Rivals time their first visit and first move by `CivLessons.townDone`. `HOLD` has no toast: a move against a city has messages of its own.

## The end of the stage

`CivLesson.ENDINGS` opens at 6 cities, the town's own counted (`EndingChoice.open`), with one toast, a line and a light over the Spire Stone where one stands. It is
done once the player has looked at the three ways side by side. It waits only for a lesson up to `HOLD` that is open, and goes ahead of
routes, sailing and flying, so a town that never got to those still hears how its stage can end.

After that the tracker's lines come from `EndingChoice.goals`, with their words in `core/civ/EndingSteps`: what the town works toward, for a union the city that needs
least, and a last act as soon as it can be called and paid. Nothing pops up for those. Their page is `endings`.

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
| `townsfolk` | a House stands empty |
| `town_planner` (map and draft) | three buildings stand |
| `crew_goals` | a crew has a leader, or town level 2 |
| `squads` | a Barracks stands |
| `march` | a Barracks stands, after `squads` |
| `meeting` | a raid is on its way and a Barracks stands |
| `hideouts` | a Barracks stands and a second rival city is met |
| `squad_upgrades` | a squad is ready for the next rank |
| `siege_vehicles` | the town holds a city, has a Workshop and has met a city with a wall. With a siege camp at one it goes ahead of all but `war_map` |
| `wards` | the town is a Town |
| `demands` | the town could demand tribute of a ruler it has met |
| `offices` | three players live in the town |
| `great_city` | the town is a City |

When a moment comes, the player gets one toast that says what to try and names the Journal page, and that page is marked as new. The next
waits until the player is done with it (`CivTopics.waits`): they opened the page, they did what it is about, or its moment has passed. The
tracker names the page meanwhile. No clock runs, even in an old town where every moment has long come. None of them comes while a lesson of the
first city is open, except a fight, which can't wait. Until its moment a page says "later" in the Guide, but it can be opened and read.

Two moments of a siege have help of their own. The first time guards climb on one of your vehicles, a toast says how many to keep beside it
(`CivHints`, once for each player). While the walls are won and the Hall's doors still stand (`Storm.atHallDoors`), the tracker's first line says to break them.

**A new town system** gets a page (what it is, how it works, one "Try this") and an entry in `CivTopics` at its place in the
order, in the PR that ships it. Don't add a toast of its own at founding. The planned moments for what is coming:

| System | Its moment |
| --- | --- |
| A city's relation and voices | the first city met; the keeper and the speaker at relation 20 |
| Trade rank | 2,000 credits of profit |
| Loyalty and order of a held city | the first city won |
| Captives, hired tribes | the first time there is somebody to do it to |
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
