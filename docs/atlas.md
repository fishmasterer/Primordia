# The Atlas

![The land of the Atlas and what stands on it, drawn outside the game](atlas.png)

The town's home world as a small land of blocks, looked down on from high in the south. It gives no orders of its own except to pin a
plan, and to choose where a captain stands guard.

- **Land**: chunks within 96 blocks of a member of the town are read as they walk (only chunks already loaded, 12 a
  second for each player, nearest first) and saved for the whole town, each with its ground and how high it lies. Clouds lie over
  the rest. The chunk underfoot is read again, so new buildings and dug land show up in time. Land saved before heights were kept
  gets gentle ones from what it is made of, until someone walks there again.
- **Older worlds**: land round the Hall, met cities, tribes, Claim Posts and roads that was never recorded is guessed from
  its biomes when the Atlas opens, without loading a chunk, and replaced once someone goes there.
- **Borders**: each nation's land is washed in its colour. Yours is your town's colour and takes in every city that answers
  to you; so do other towns' you have met. The cities of one civilization share a colour and a border (`docs/civilizations.md`). A border reaches 120 blocks round a
  village, 160 round a town and 200 round a city or a Hall. It only shows who answers to whom: no rule reads it. Rumoured
  cities have none, since a border would give away where they are.
- **What stands on it**: the Hall, cities by their size, other towns, castles, tribes, wellsprings, Claim Posts and wrecks, each a model of
  blocks in its people's colour. Places that would stand in each other when seen from afar give way to the greater.
- **You** are the red dart: its tip lies on the ground at the very spot and it points the way you look. Nothing hides it. Seen from afar places
  are drawn much larger than they are, so near one the dart keeps to the right side of its wall: within it if you are in there, else just
  past its edge, on the side where you are (`Ground.drawn`). Parties, plans and sieges stand outside the places they are at. A plan or a
  guard put on a city as it is drawn goes to the city itself (`Ground.meant`).
- **Who holds what**: under the title a square for each city that counts toward the end of the stage (those of the Union), in its holder's
  colour, blank while the town has met nobody of that nation. Below, each nation it has met, how many of them it holds, and its face
  toward you. A narrow window leaves out the numbers and words.
- **A nation**: a click on one of them turns the Atlas to it: only its cities, its friend, its worst enemy and the place its next move is for stay
  in the light, with a dotted way to that place. At the top right stands when the move lands: a day ahead, two with a Watchtower and three with one
  of level 3. Below, what it does and why, and the buttons to write to its ruler or send a hero to help its target. Another click on it, on a place or on empty
  land goes back. The server tells of it only when asked (`AtlasNations`), and never of a move that isn't announced.
- **Who is winning**: a city's name has a bar with the way that is furthest along, in that way's colour, and a flag in the colour of
  whoever leads it (`docs/city-bars.md`). All three are told beside the city, also at one you hold.
- **On the move**: dots lead from a caravan, or a lord who goes to raid or besiege, to where they are going, in their colour.
- **At the top right**, in red: the sieges and raids that are due, then each city of yours that somebody else is winning, three lines at most.
- **Four words** choose what stands in the light: All, Yours, Trade or War. The rest is dimmed.
- **Getting about**: drag, scroll or + and -, and < and > for the next place, west to east, so a controller reaches everything. A click picks a
  place; Come closer, or a second click, goes down beside it.
- **Beside a city** its leader stands before it. Whatever would stand between you and them sinks out of sight until you go back (`Ground.before`). The three ways to win it are told with what fills each next, and here you write to
  the leader or raid at dawn. The line under its name, pointed at, has its Food, Order, Garrison and Militia (`docs/city-sheet.md`). Your
  Hall shows your own. The server tells of a city's leader only when somebody comes closer, and only of a city that is met.
- **Three ways in** are three places of the city: the gate is Force, the crowd Influence and the market Trade. Each says how open it is and why, the
  most open one in gold (`Doors`, `WaysIn.doors`). A click on one of the three bars picks the way you mean to win it by, which only the tracker goes by.
- **The first look** at a rival city goes round the three, two seconds each with one line, and then shows them all. A click goes on, Skip ends it, and it
  never comes again (`CivLesson.CITY`).
- **War** is the town's war map (`docs/civilizations.md`).

## Whom the town sees

`WorldSight.of(server, town)` decides it, and only reads. A lord, an army, robbers or a caravan is on the Atlas while within 200 blocks of
the Hall or a city or castle the town holds, or while a member or a party of the town sees it ([scouting](scouting.md)). One they only hear is a ring, "Somebody, heard", with
about how many they are and nothing else (`Kind.HEARD`). Tracks and hideouts are there
only for the player who found them. Lords who joined an army are counted with whoever leads it. A siege
by rival lords shows if the town has met the city. A city the town hasn't met is never named: its lord is "a lord from afar". It is
as things stood when the Atlas was opened. Where a party is going is only sent if the town has met that place; else only which way it heads.
A rival city's army that marches on the town is always shown, since the town is told of it as it comes.

## In code

- `core/civ/rival/atlas/` has no Minecraft in it: `Ground` lays the land in tiles at 13 levels, from 4 blocks a column up, `Models` builds
  places and figures, `Lens` is the view. `AtlasLandView` lays them on other threads and draws them; `AtlasScreen` is the words, and `AtlasMarks`
  the names, bars, squares and dots over the land. `AtlasRace` (rules) and `Atlas.tally` and `Atlas.leads` (server) say who holds and who leads.
- `AtlasLand` packs a chunk into 16 bytes of ground and 16 of heights. `Kind` is saved by its place in the list: add new ones at the end.
  Heights are saved beside the ground, so older versions still read the land.
- `-Pshots=atlas` founds a town in natural land, visits three cities and takes pictures of all of the above, a small window among them.
- `-Pshots=screens` runs the town sheet, the Party screen and the Atlas one after another in one start of the game.
