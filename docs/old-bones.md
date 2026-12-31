# Old bones: getting your things back after a death

A player who dies leaves their old body where it fell. It turns to a skeleton in the shape of their own design, and holds
everything they carried. They hatch again with their body, parts, DNA and level as before; only the things stay behind.

- **What they are**: `core/remains/Skeleton` lays out the design's own backbone, ribs, skull, legs, arms, wings and tail; horns,
  plates and quills stay on it, bleached. All of it without the game: `./gradlew bonesSheet -Pout=/tmp/bones.png`.
- **The way back**: no compass. A scent runs along the ground from the player toward their nearest bones, and dark birds circle
  over the place, to be seen from far off. Both are drawn by that player's client alone (`OldBonesClient`, `BoneBirds`), so they
  cost the server nothing. A sniff at a Goal Scent leads to the bones first.
- **Digging**: hold on the bones, or tap, with use or with attack. Eight scrapes, about two seconds. Each thing goes back to the slot
  it was in; what finds its slot taken goes anywhere there is room, and at the player's feet if there is none, for them alone.
  The scent pouch stays behind if the player already has another from their Nest, so there is only ever one.
- **Whose**: only the player whose bones they are. Nobody else can dig them, not their pack mates and not their team.
- **Where**: on the first ground under where they died, on the sea floor too. One who died in lava or fell out of the world has them
  on the last good ground they stood on. They never go by themselves, and each death leaves its own.

## Nothing lost, nothing doubled

The things are kept with the player (attachment `primordia:old_bones`, `neoforge/remains/OldBones`), so they leave the bag and come
back to it within one file: no crash, unloaded chunk or removed entity can lose or double them. The skeleton in the world
(`BonesEntity`) holds nothing. It is put back whenever it is missing, and goes when its owner's list doesn't have it.

What goes into the bones is exactly what would have dropped (`LivingDropsEvent`), and the experience with it. So `keepInventory`,
curses of vanishing and mods that keep things back all work as before, and arenas and battlefields, where nobody dies, leave none.

## Sending a companion

The order wheel has "Fetch my things" while its player has old bones, with no Bone Whistle in hand too, as that may lie in them. The
nearest free companion of theirs within 32 blocks runs off toward the nearest bones and is back after `core/remains/FetchTrip`'s time:
longer the further they lie, three minutes at most, and that long from another world. One trip at a time; the wait stands still
while the player is dead, in an arena, on a battlefield or inside a ship. Only the player's own companions go, and only to the
player's own bones.

The companion never carries the things (`neoforge/remains/BoneFetch`): they stay in the player's list until it is back, and go from
there to the bag as if dug up. So a trip that is broken off, by leaving the game or a crash, costs nothing. While it is gone it waits
unseen and unhurt beside its player, as a companion does whose copy fights in an arena.

Server setting `oldBones` (on): off, things drop as in the plain game. Bones that are there already stay.

Pictures: `-Pshots=bones`.
