# Home finds

Places on the home world's new land with something in them for every player once. The builder's brief is
https://claude.ai/artifact/H9624ELLntu8uR2Cbp117Y; this page says what is built and where it differs.

Code: rules in `core/home` (`HomeFinds`, `HomeFindBook`, `HomeFindShapes`, tested by `HomeFindTests`), the game side in
`neoforge/home`, game tests in `HomeFindGameTests`. World data `primordia_home_finds` (`HomeFindsData`).

## Where they are

- One find a 320-block cell (20 chunks; a find sits at least 8 chunks into its cell), never two within 128 blocks.
- Each 5×2 block of cells deals a deck of 10: 4 bone fields, 3 empty nests, 2 crashed ships, 1 giant's bone heap. Within
  300 blocks of 0,0, ships and heaps are bone fields instead.
- A find needs flat dry ground (6 blocks of rise at most over its 33×33), a land biome, and no village within 8 chunks.
  If the ground fails, that cell has no find.
- Finds are drawn by a world-gen feature (`HomeFindsFeature`, biome modifier `home_finds`) that redoes vanilla's
  `random_spread` in `HomeFinds.spot`, so they only appear in land made after this release. The brief asked for a
  structure set; the mod has no structure code, and a feature has the same spacing.
- No Nest, Totem, Town Hall or Claim Post is founded within 48 blocks of a find. Herd nests and fossil markers keep out
  of their footprint.
- Testing: `/primordia homefind place <kind> [turn]` puts one down whole; `/primordia homefind near` lists the nearest.

## Under the sea and in the caves

Six more kinds (`HomeFinds.Layer`), none guarded, so they pay a little less than the land's.

- **Sea.** A cell of the same grid whose ground turns out to be sea floor (all 25 samples under at least 8 blocks of
  water, an ocean biome, as flat as the land's) holds a sea find under the same key: of ten, 4 sunken ribs, 3 shell
  fields, 3 rings of warm chimneys. Shells and chimneys follow the sea floor column by column; soul sand on each chimney
  sends up a column of bubbles that shows from above.
- **Caves.** A grid of their own, one to 160 blocks, keys beginning `c`: of ten, 4 bone pits, 3 crystal chambers, 3
  painted walls. The floor's height is worked out from the seed, from -44 to 28 under the ground above, never in the deep
  dark. Each hollows a room of its own, with three ways in that run 14 blocks past its wall to meet a cave if one is
  there. Only what a cave could have worn through is dug (`overworld_carver_replaceables` and ores), and water, lava and
  loose ground round it are shut out.
- **Noticing.** Within 56 blocks, and 14 up or down, a message says which way it lies, once a visit. It counts as found
  only at its own height, and only where its blocks really stand: land from before this release has none.
- **Pay.** Found 10. Ribs and skulls as at a bone field (30 and a part; no Great Bone). Shells, crusts and crystals 10
  each, once a player: a shell also feeds you, and a crust heals. A painted wall 20. The water in a ring of chimneys heals.
- **Founding.** Homes keep 48 blocks from a sea find as from the land's, but only 8 from a hollow.
- **Fossils.** `seabed_fossil` puts them in gravel and sand on the ocean floor, `deep_fossil` in rock from -56 to 0.
- Testing: `/primordia test find <kind>`, or the Test menu's guide Finds below. `./gradlew runClient -Pshots=below` goes to the
  nearest of each kind in an ordinary world, then wakes the giants and apexes of both layers.

## What each player has

Every working block (rib, skull, nest, hatch, console, plate, bone, cache) is one block, `primordia:home_find`, that
looks open or spent per player: the server sends each player their own view, as small finds do. Being near a find for
the first time pays 10 DNA and shows a toast.

- **Bone field.** A herd of the land's species guards it: an alpha and two more wake within 32 blocks. Win them over
  (impress, feed) or beat them; the first act decides, so no impressing after a strike. Guards are 0.8× tougher for each
  extra player, come back after 2 minutes, and are never saved (a guard that loads with no fight behind it is refused).
  Each of four ribs pays 5; then the skull gives a fossil part you lack, else one to refine, else 25 DNA. Settling the
  guards, won over or beaten, pays 15.
- **Empty nest.** Use your call within 6 blocks. After 20 seconds a straggler comes, of the role your pack lacks most; 10
  seconds later hunters come for it. Keep it alive for a minute and the nest is held (20 DNA): it joins your pack, or
  goes to your Nest. If it falls, the nest is quiet until dawn.
- **Crashed ship.** Three meat-eaters den in the wreck. Three hull plates lie 12 to 30 blocks out; right-click all three
  (30 DNA) and the hatch opens on a chest-only part. The console tells the ship's story in three lines.
- **Giant's bone heap.** A giant sleeps by the heap, spawned when a player comes within 64 blocks and gone past 96. It
  stirs every 20 to 30 seconds and looks for 3. It hears you within 12 blocks (6 with stealth feet) and lets go at 48;
  awake, it settles back to sleep after 2 minutes calm. Take the three bones while it sleeps (each holds a fossil part, and the
  three pay 120 DNA), or fell it (150, as any giant); one or the other, not both. Another giant sleeps there 10 dawns after one is felled.

Parts are unlocked straight away, never given as items.

## Old camps

The Tribe stage's find (`HomeCamps`). Old camps are not on the grid: a tribe's land is made before it is founded.

- Each tribe has two within 450 blocks of its Totem; a camp already that near counts, as tribes share them. They are
  chosen 200 to 450 blocks out (`HomeFinds.campSpot`), 120 blocks from every rival camp, Totem, claim, find and other
  camp, and kept in the save. A camp is built when its land is loaded, on dry ground nobody has built on, or at the next
  fitting spot round the same ring, as rival camps are. The first is the armoury, the second the larder.
- Fallen huts, a cold firepit and a cache. Once a day, a tribe that hasn't settled a camp finds three outcasts there,
  of the weakest unwon rival's species at 0.8 of its strength (none of a rival's gain for each win).
- **Win them over** with 20 of the tribe's food (use the cache while they are there), or by answering their one call
  with the instrument they name. One outcast joins if the tribe has room, else 15 food.
- **Drive them off** by beating all three: each runs at a quarter of its health, and nobody dies. 15 food.
- Either way each member within 64 blocks has 40 DNA, once. A blow means no winning over.
- The cache is the tribe's once: the larder gives 40 food; the armoury gives a weapon rack the tribe lacks, standing at
  its Totem with no building (`HomeCamps.freeRacks`, kept as the camp's tribe bits), or 30 food when it has all three.
- Won-over camps lean the tribe's mark Welcoming and driven-off ones Aggressive; that only breaks a tie between the
  raid and the trials (`TribeCard.decide`).

## Spice wellspring

The Gold wellspring under a new name (`Wellsprings.Kind.GOLD`, saved id still `gold`) and look (`SpiceVents`): a vent
mound of terracotta round a glowing mouth, raised the first time its land is loaded, old wellsprings included. At dawn,
when its store gains its 12, it throws a plume for ten seconds; the plume stands 8, 16 or 26 blocks high for a store up
to 20, up to 40, or more, and a thin wisp of the same size shows between dawns, so its fullness reads from afar. Its
rules, numbers, ways of taking, Claim Post and Atlas mark don't change; Stone and Green wellsprings don't change.

## Later uses

- **The wreck's star.** Once the team flies (Voyage), using a wreck's console charts the nearest star the team hasn't,
  once a team for each wreck, with no first-charter credit and no credits (`HomeShips.star`, `Galaxies.revealNearest`,
  kept as the wreck's team bits).
- **Nest travel.** An empty nest a player has held is listed on their Nests tab as a place to arrive (it is never a
  place to leave from, and has no store): `HomeNests.travelSpots`, `NestList`, `NestTravels`.
- **The heap in Civilization.** No new rule: a giant sleeps there again ten dawns after one falls, and `GiantCharm`
  already works on any wild giant.
- **The Great Bone.** A tribe's chief uses a skull of a bone field they settled to lift its Great Bone, and carries it
  slowed, with the way to the Totem on the bar. A blow, leaving, or no longer leading drops it back to its skull. Using
  the tribe's own Totem sets it there: +1 Show and weapon racks cost 20 food, not 30. One a tribe, kept as the field's
  tribe bits (`HomeGreatBone`, `TribeHuts.food`).
- **The Bone Arch.** The leader of a town lifts another Great Bone the same way, from a field whose bone their people
  haven't taken, and uses it on their Hall. The town may then raise a Bone Arch with the Town Blueprint or the planner:
  a civic object that costs nothing but its plot, one a town (`TownBuilding.BONE_ARCH`, kept as the field's tribe bits,
  `HomeGreatBone.atHall`). It can be moved, or called off and placed again, but not built by hand.
- **The rest stop.** A waystation raised inside an old camp any member of the town settled starts as a rest stop
  (`Waystations.placed`, `HomeCamps.settledCampAt`).
