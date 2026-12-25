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

## Still to build

Old camps (2 per tribe, 200 to 450 blocks from the Totem; armoury or larder), the spice wellspring's new look, and the
later uses in the brief (Great Bone, Bone Arch, the wreck's star, nest travel, rest stops). The save already holds old
camps, so they add no format change.
