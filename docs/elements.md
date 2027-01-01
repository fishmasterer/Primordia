# Sea, land and deep

Every body is at home somewhere. Out of that place it can still go, but the place is hard on it, and parts make it easier. The rules are in `core/dwell/Elements`, the player's side is `neoforge/dwell/PlayerElements`. All numbers are first guesses.

## Born element

A species is born to land, water or underground (`Dwelling`), and has the organ for it for free.

| Born to | Has for free | Can add by a part |
| --- | --- | --- |
| Land | Lungs | Gills |
| Water | Gills | Lungs |
| Underground | Lungs, sight in the dark | Gills, lidded eyes |

A player's species is saved with its body (`born` in `primordia:form`; without it, land). Every player is born to land for now.

A land body with Gill slits keeps its lungs, so it lives on land and stays under water for as long as it likes.

## The four hardships

| | Who | When | Clock | Then | Eased by |
| --- | --- | --- | --- | --- | --- |
| Breath | No gills | Head under water | 30 seconds | It drowns, as in Minecraft | Any swimming part: 2 minutes. Gills, or a sealed body: no clock |
| Wet | No lungs | Out of water and rain | 30 seconds | Half a heart a second | Slime skin: 2 minutes. Lung sac: no clock. Feet in water put it right in 3 seconds |
| Dark | No sight in the dark | Light under 4 at the eyes | None | Never hurts | Any light, a Glow Jar in a hand or a glowing body within 8 blocks, night eyes, night vision. Under water, any swimming part or gills |
| Glare | Born underground, no lidded eyes | Open sky by day in clear weather | None | Never hurts | Night, rain, a roof, lidded eyes |

In the Dark and in Glare the screen closes in, name plates and the glint before a strike are hidden past 6 blocks (Glare: 12), shots spread half again as wide, and the first blow of a creature that sees where you can't is an ambush. Neither is felt in the Nether, the End or space, which have no sky light and are lit all the same.

Creative players, spectators, players with no creature body and Spawnlings in the Tide Pool feel none of this.

## Parts

| Part | Gives | DNA | Found |
| --- | --- | --- | --- |
| Gill slits | Gills | 120 | Ocean biomes |
| Lung sac | Lungs | 120 | Beaches and river banks |
| Side line | Under water, a strip at the top shows schools and big bodies within 32 blocks | 60 | Ocean biomes |
| Slime skin | Wet lasts 2 minutes | 60 | Swamps |
| Lidded eyes | No Glare | 60 | Under open sky at dawn |
| Lure light | Glow: lights the dark around it, no Dark within 8 blocks, but noticed from twice as far (a monster that reads bodies counts at most 1.6 times in all: [monsters.md](monsters.md)) | 80 | Caves under y 0 |
| Antennae | Echo: creatures within 24 blocks are outlined through rock for 3 seconds, every 20 seconds | as before | as before |

They have no tiers: a body has gills or it hasn't. They cost more than other parts of their size on purpose, as being at home in two elements is worth saving up for.

The editor says where a body is "At home in", and warns when a change takes away the organ you are breathing with.

## Things to carry

An Air Sac gives any body 3 minutes under water. A Kelp Wrap stops a body with only gills from drying further for 3 minutes, and water wets it again. A Glow Jar keeps the Dark away while held. The tribes of the sea and the caves sell them ([low-tribes.md](low-tribes.md)).

## Glow light

A body that glows (your own, another player's or a creature's) lights what is round it, the ground and other bodies alike. The light comes from the parts that glow (`core/dwell/GlowLamps`): a lure lights the ground before the face, a glowing tail the ground behind, at most 3 lights on a body. The more of a part glows, the stronger its light, up to 10; a few lit dots, such as an eye's, shine but light nothing. A Lure Light is 11 at the lure, evenly down to 4 at 8 blocks, where the Dark ends, and nothing from about 12.5 (`core/dwell/GlowLight`); weaker ones fall off as fast and end sooner. A torch is 14. It is the same under water. Night eyes still see further, as they brighten the whole view.

- **It is only drawn** (`neoforge/client/GlowLightClient`). Spawning, plants and the Dark go by the world's own light and by who glows within 8 blocks, on the server, so nothing depends on what a client drew.
- **What it costs:** at most the 8 nearest glowing bodies within 32 blocks give light, with 12 lights between them. A light moves a whole block at a time, and only the chunk sections it lights or lit are drawn again. By day, where it wouldn't show, there is none.
- `glowLight` in the client settings turns it off. With another renderer, such as Sodium, blocks may stay dark, but names and aim come back all the same.

## Moving and shooting under water

A Dash under water is a burst of swimming the way you look. Shots fly on under water, and each block of it counts as two against their reach.

## The sea to a creature's eyes

Past the Tide Pool a creature keeps that stage's water ([tide-pool.md](tide-pool.md)): shafts of sun, a rippling surface, light moving on
the seabed, and plankton that glows by night. Colour, sight and brightness go by the hour and the depth (`core/tidepool/OpenSea`): whole
daylight down to 10 blocks, about a third of it at 60, up to 112 blocks of clear water by day at the top and 44 where no light comes. A body
with fins or gills sees it at once; any other sees 60% as far, dimmer, and still has the Dark at night. The surface is drawn as
far as the eyes reach, block by block close by and in squares of up to 8 blocks further off (`SeaSurface`), and goes on under banks and roofs, fading over 12 blocks.
It is the same water from both sides: the game's own water is built at 55% (`SeaClearMixin`), the sky and the land show through from below (all of
it overhead, none along the surface), and from above it has the sea's colour and the same ripples. Going under or coming up, the view goes over
in half a second. Only in the overworld: other worlds' seas keep their own colours. The client setting `seaView` turns it
off, `spawnlingSea` on PLAIN leaves only the colours, and a shader pack's water comes first.

## Fins

A fin used to mean its owner never drowns. Now it gives speed and two minutes of breath, and only gills take the limit away. A player whose body already swims when this first loads is given Gill slits for nothing, once (`greeted` in `primordia:elements`).

## Creatures (`neoforge/entity/CreatureElements`)

- Every creature has the same clocks, by the place it was born to and its parts. A creature's fins no longer keep it from drowning either, only from drowning soon. Wild waders go in and out of the water as they please.
- **Wildlife keeps to where it can stay.** A land hunter lets go of whoever has been in deep water for 2 seconds, unless it can still bite them. A school lets go of whoever walks up the beach, and neither runs from danger into the other's place.
- **A companion follows its owner out of its place** until its clock has run out, then goes back to the edge and waits until its owner comes back. The order to follow sends it in regardless. Time runs while it swims, at the top of deep water as much as under it; it rests with its feet on dry land or in the shallows.
- **On a crossing it comes along.** Once its owner is 24 blocks from its bank at the top of the water, or in a boat, it doesn't turn back, as it breathes up there. 20 blocks behind, it is put in the water beside them, its head out of it (`entity/LostCompanions`). It never goes to the Nest for it.
- **Out of the water with no lungs** a creature dries out and is hurt. One that lives at a Nest, in a tribe or in a town is looked after and has no clock, nor does an apex or a giant. A Nest takes in only who can stay there ([nest.md](nest.md)), so this helps just those who lived at one before that rule.
- **A companion is spared.** Neither the dry nor the water takes it below a quarter of its health, so an order to follow can't kill it.
- **An egg is born to its parents' place**, the mother's if they differ. She is the one who lays it.
- Reach has two readings. `Body.atHome` (the editor) wants nothing to be hard on the body, so caves need eyes for the dark. `Body.canStay` (creatures) counts the clocks only, as the dark and the glare stop nobody.

## Seeing it

`./gradlew runClient -Pshots=elements` takes a picture of each hardship and each screen (`ElementsShots`).

The Journal has a page, "Sea, land and deep", and a species' page says where it lives. The Test menu has a guide of the same name, and buttons on its Set up page that set where your species is born and fill or empty the clocks.

## Settings

- `elements` (on): off, everything is as it was in 0.40.1. Fins never drown, and there is no Wet, Dark or Glare.
- `relaxedElements` (off): every clock lasts twice as long.

## Saves and sync

- `primordia:form` v2 has the optional `born`. The step to v2 changes nothing; it is there so that an older game warns before it drops the field.
- `primordia:elements` holds how dried out a player is and whether it was given its free gills. Without it: not at all, and not yet.
- A creature's record has `elements` with its `clock`, beside `dwelling`. An egg has `born`, written only when it isn't land. Without either: rested, and of the land.
- `born` goes to clients with the body (`SyncFormPayload`). Dryness, Dark and Glare go to their own player only (`ElementsPayload`).
