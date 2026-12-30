# Tribes of the sea floor and the caves

A new world has, besides its three tribes of the land, one free tribe on the sea floor and one in the caves. It comes in four
parts; plan and pictures: https://claude.ai/artifact/LRro9oGo4xbYezxHurP1ar#98243740-6274. What a dwelling is: [dwellings.md](dwellings.md).
What a free tribe is and does: [early-peoples.md](early-peoples.md).

| Part | What it adds | State |
| --- | --- | --- |
| 1 | Peoples to meet: one free tribe of each | built |
| 2 | Meeting Stones and trade between the layers | built |
| 3 | A player's own tribe on the sea floor or in a cave | built |
| 4 | Rivals below, and raids by swimmers and through the rock | built |

The cities down there: [low-cities.md](low-cities.md).

## Placing

- `core/tribe/LowTribeRules` has the numbers, `neoforge/tribe/LowTribes` does it, once, when the server starts, after the land's tribes. The
  world remembers it by itself (`Early.low`), so a world from before them gets them too, on ground that was never made.
- 200 to 900 blocks from the world's spawn, else as far as 3,000, else none. 160 blocks from any Hall, Totem or Nest and 250 from any camp
  or city.
- The place is judged by the world's noise (`DwellSites.Need.CAMP`): a seabed under 16 to 48 blocks of water that never freezes over, or rock with some open cave in
  it and 8 blocks of roof. Each is a tribe of six, of a herd species that lives there.
- When its ground loads, the builder looks at the real blocks. Where they don't fit (too shallow, too steep, a wreck, a monument, a mine, no
  cave to come in by) nothing is touched, and the tribe picks another place, a few at a time (400 for the sea, 64 for the rock), then again after a day. **It never
  goes up on land.**

## The camps

`core/tribe/LowCamp` has the plans, `neoforge/tribe/LowCampBuilder` puts them up. They keep a land camp's bones: the hearth in the middle, the
Totem behind it, the chief's home behind that, the gate in front.

- **Sea:** the seabed is levelled 14 blocks out and graded 6 more. Whatever the plan leaves empty is water, and every block that can hold
  water does. The hearth is a magma vent, and its bubbles give breath. It never burns those who live in water.
- **Cave:** a hall 10 high is dug out, its back wall and its east wall mended for the rooms cut in them, and any water, lava, sand or gravel
  round it stopped up. A way three wide is dug from the gate to the nearest cave floor within 36 blocks.

## The people

- Each member's `Dwelling` is its tribe's: those of the sea swim and never drown. Spots to stand on are found on the camp's own floor
  (`LowTribes.floorAt`), never by a heightmap.
- They live the day of any rival camp (`RivalLife`) and keep within 16 blocks of the Totem. They defend themselves and chase nobody past 48.
- Nobody of the land takes them on as rivals, and no robbers take their name: `Villages.onTheirOwn` leaves them out.
- From above nothing shows. Whoever comes within 72 blocks hears drums once, with which way and how deep.

## Meeting Stones

`neoforge/tribe/MeetingStones`, plan in `LowCamp.stones`, trades in `core/tribe/StoneTrade`. World data: `primordia_meeting_stones`.

- **Where:** each tribe of the sea and the caves has one ring, on the nearest dry land to its camp that the world's noise shows and that lies clear
  of other peoples. When its ground loads, steep, wet or built-on ground is refused and the next place is tried. If the camp has to move, a ring that isn't built yet
  moves with it. If something is built over the Meeting Stone, the tribe picks a new place and leaves the old ring.
- **What:** four gates round a pool one block deep, prismarine for the sea, tuff and deepslate for the caves, with banners of the tribe's colour. The Meeting Stone in
  the middle can't be broken.
- **Who:** by day, while a player is within 40 blocks, one of the tribe stands in the pool. It can't be hurt, doesn't count as one of the camp and is never saved.
- **Trade:** right-click it or the stone. The sea asks for what fire makes, the caves for wood, hide and fibre. The stock is the same for everybody and fresh each day.
  A player who struck one of the tribe gets nothing until the camp forgets. The first time, a message says which way and how deep the camp lies.

| Sold there | What it does (`neoforge/dwell/LowGear`) |
| --- | --- |
| Air Sac | 3 minutes of breath under water, for any body |
| Kelp Wrap | A body with only gills dries no further for 3 minutes; any water starts the 3 minutes again |
| Glow Jar | In the hand it keeps the Dark away like a glowing body does; set down it is a light of 12 |

## A tribe of your own

In a cave a tribe always worked: huts are carved into the rock and people keep to floors they can walk to ([tribe-camps.md](tribe-camps.md)).
On the sea floor (`neoforge/tribe/SeaCamp`):

- **Founding:** the Totem goes on a Reef Nest. The chief's body must breathe under water by itself (born to the sea, Gill slits or its own air), as kin hatch with it; else
  `Founding.Refusal.SEABED`. The same is asked when a tribe moves its Totem there, of every member at hand.
- **`CampGround.wet(level, totem)`** says whether a camp is in the sea. There water counts as air for standing, walking, hut spots and doorways, on both sides.
- **Kin** swim (`CreatureEntity.setReefHome`). A creature that can't breathe there isn't taken in.
- **The hearth** is a warm vent: a magma block in the seabed. It needs no logs, and nobody stands on it.
- **Food:** full Shell Beds, seagrass and kelp. Full Grub Nests feed a tribe in a cave.
- **Huts** (`core/tribe/ReefHut`): each land hut's first style, cell for cell, in coral, shell and kelp mats, with water in every gap. Blueprint ids end in `_reef` and are made, not stored.
  There is one style, and nothing smokes. An old Hut Stake turns into the right kind where it is used.
- **Who comes:** raiders of the sea only. No raids from the land, night prowlers or food thieves.
- **No town:** a Hall is refused (`TownFounding.Refusal.IN_THE_SEA`). The chief raises the Totem on a Nest on land first; a Totem raised off the tribe's
  land takes the land along (`Tribes.moveLand`).

## Rivals below

- A tribe whose Totem stands in the sea or in the rock (`LowTribes.home`) gets rivals of its own layer (`LowTribes.rival`), in the ring rivals keep or up to
  twice as far out. The world's own tribe of that layer comes first if it is near. Where none has room, one of the land settles instead. Rivals a tribe has stay as they are when it moves.
- They are won as any rival. Their camps are those of the free tribes below, with the size of their place.
- **Who gets at whom** (`LowTribeRules.meet`): people of the sea meet only people of the sea; land and caves meet each other. It decides raids, allies who come to help,
  robbers between camps and whether a Trader walks. A load for a camp it can't walk to is worked out in the background.
- **Raids in the sea** come from every side, up to 8 blocks over the ground, and the warning says so.
- **Raids by people of the caves** on a camp under cover come by its caves. With no way in they dig one (`neoforge/tribe/Breach`): 14 long, 3 wide and 3 high, through natural
  rock only, never through anything built or beside water, and not with `mobGriefing` off. It closes when the raid ends, but on nobody. Raiders of the land still wait outside.

Swimmers dive and climb by `entity/SwimControl`: the game's own control only goes down as steeply as the body looks, and that look is levelled every tick.

## Try it

`/primordia early own_sea_tribe` founds a tribe of yours on the nearest sea floor (Test menu: **Your tribe in the sea**). Tests: `SeaTribeGameTests`.


`/primordia early sea_tribe` and `/primordia early cave_tribe` build one at the nearest place with room and put you at its gate. The Test
menu has both under **Tribes below**. `/primordia early stones` builds the nearest Meeting Stones and puts you beside them (the Test menu has it too). `/primordia early list` says where the world's own are. Tests: `LowTribeGameTests`, `MeetingStonesGameTests`, `RivalTests`.

To see new plans without the game: `CampPreviewExport low` prints both camps for each kind of rival.
