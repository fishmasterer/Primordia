# The Totem's screen

Opening your Totem moves the view through your real camp. Each page is one spot in it, with small words over the picture and no panel.
The player stays where they are, the game goes on, and being hit closes the screen. Sky picked this from drawings (27 Dec 2026).

| Page | What it looks at | What is there to do |
| --- | --- | --- |
| Camp | The Totem, with a line to each rival won and to who may be next | Take a meal, the ability card, a contest, level the camp (until the chief says yes), rename, disband (two presses) |
| Kin | Everyone in two rows by the fire; those too far off are named as away | Pick somebody, meet them (their own page), hatch, shape a body for the fighters or the workers ([job-bodies.md](job-bodies.md)) |
| Work | The camp from above, each kin with what it does | Pick a job on the shelf, click a kin to give it, set how many, its weapon, order, shape the body for it, let kin choose |
| Huts | The camp's ground from above, with the chosen hut see-through under the mouse | Click where it should stand; drag the ground to look further; the wheel or R turns it; style and flip |
| Rivals | All the other chiefs round your fire, the warmest nearest; a click on one goes close to it, a second click or "See all" back to all | How to win, mark the way (a light over their camp), a player tribe's acts |

**People** can be clicked themselves, on every page that shows them, with some room round them; where two overlap, the one whose middle is nearest the
mouse is meant. Whoever is pointed at pales a little and has their name lit, and somebody who was walking about stops and looks at you. That is only so in your
picture (`CampView.point`): the real one goes on with its work, and the picture catches up with it when the mouse leaves.

**A hut's place** is on the natural ground under the mouse, below any tree or building (`TribeHuts.under`), so what is built there shows as in the way.
`TribeHuts.trouble` says what is wrong with it (off the land, built, water, too steep): the outline turns red and the words say so. The server asks the
same before it builds. The Totem's name beam isn't drawn on this page, as it would hang before the ground.

Stores and Nest on the same row open the Nest's pages, which work the same way (docs/nest.md, "The Nest screen").

## A town

A town's pages are places in the town itself, opened from its sheet, from the Totem or from a Job Board. Sky picked them from drawings (27 Dec 2026).

| Page | What it looks at | What is there to do |
| --- | --- | --- |
| People | Your friends in the street before one of your Houses; a click on a House, or Houses at the top, goes to that one and those who live there | Meet somebody (their own page), find, call, move house, change the people of two Houses, hatch, bring in a friend |
| Work | The town from above, with a name and a number over each crew | Pick a crew, see what asks for it, its leader (those who could lead stand in the street), call it. Under More: goal, speciality, weapon, DNA |
| Totem | The Camp page above, without rename and disband | Take a meal, the ability card, a contest |

Only who is picked has a name over them. The others show one only when something is wrong: hurt, or no job. No House, No job and Hurt at the top
are there while there is somebody to show for them.

- `client/TownLifeScreen`: both pages. The street is before the House that shows most of the people (`CampShots.street`), out of the six nearest the Hall.
- Somebody this game can't see where they are, but who is at home, stands there in a body made like theirs. Those who are away don't.
- `client/SceneScreen`: what these pages and the camp's share: names over things, the two lines with their buttons, the shelf.
- `TownCrewsPayload.Place`: where a House stands and which side its front is.

## Founding a tribe

Using an uncarved Totem shows it where it stands: you at its left, the creatures who would join at its right, the first eggs at its foot
and lights along the land that would be yours. The name goes on the Totem's crossbeam as it is typed. "Found the tribe" (or Enter) asks the
server; a refusal is said in red and keeps the screen open. Once the tribe is founded the same view shows the carved face, the first fire
and the name for six seconds, and a key or a click ends it sooner. Sky picked this from drawings (27 Dec 2026).

The beam with the name stays on every founded Totem that has air over it, seen by every player.

- `client/FoundScreen`: both halves. `CampShots.found`, `chief`, `joiners` and `eggs` say where everything goes.
- `client/TotemBeam` with `core/tribe/NameBeam`: the beam. It runs east to west, so the view is from the north or the south.
  The name comes with `TribeViewPayload.Look`; while it is typed it is `TotemBeam.typing`.
- `client/LandEdge`: the lights along the land. They are only drawn.
- `Firepit.first`: the first fire, four blocks before the Totem on the founder's side, or at the nearest free spot. A campfire that is
  already there is lit instead.

## Code

- `core/tribe/CampShots`: where the view stands for each page and where people stand in it. No game classes, tested in `TribeTests`.
- `client/CampView`: the camera. `to(shot)` glides there, `cast(...)` stands creatures in the picture and leaves the real ones out,
  `ghost(...)` shows a building see-through, `on(spot)` says where a spot of the world is on the screen. A screen that uses it is marked
  `CampView.Shown`, and the view ends with the screen. With the game's screen effects turned off the view cuts instead of gliding. A dark place is lifted a little (`sight`).
  Ask `CampView.here` whether land can be seen: the game's own `hasChunkAt` always says yes on the client, and a view of land that was never sent is a view of the stars.
- `client/CampScreen`: a tribe's five pages. `show(page)` turns to one, `meet(totem, id)` opens one kin's page (`client/KinScreen`, see kin-look.md). Words and buttons are `Fine` and
  `FinePress` (docs/ui-kit.md).
- `client/WayMark`: the light over a marked rival's camp.
- `CampScenePayload`: where the fire, the huts and the rivals' camps are, sent before the screen's other facts.
- `TotemActionPayload.BUILD_HUT`: builds at the spot shown. The server checks the place as it does for a stake, and that it is within 48 blocks.

## How the view finds its place

A camp can be full of huts, drums and tall grass. `CampScreen.look()` tries eight ways round, four heights and, for the kin, three places
to stand, and takes the one where most of what the page is about can be seen (`CampView.shows`). Turning, rising and moving cost a little
(`CampShots.trouble`), so an open camp is seen from the fire's side and low. A kin or chief whose place is taken steps aside. Creatures
right before the viewer are left out.

The Rivals page works the other way round: `CampShots.whole` gives the nearest view that has every chief wholly in it for the window's shape, and
`CampScreen.ring` tries it from eight ways, four slopes and two widths. It is never moved nearer, as that cut off those at the ends. The same is done for
one chief. Smoke of campfires isn't drawn on the Kin and Rivals pages (`CampSmokeMixin`). On a slope people stand on the ground up to six blocks higher or lower.

No two rivals of a tribe have the same name: they are called after their species, and `RivalSavedData.put` gives the later of two a name of its own (in older worlds `SaveFormats.rivalNames` did).
Two players' tribes still can, so the page tells rivals apart by `rivalIds()`, not by name.

## Looking at it

`-Pshots=tribe` takes every page, also in the smallest window and at dusk.
