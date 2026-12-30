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
- **Whose**: only the player whose bones they are. Nobody else can dig them, not their pack and not their team.
- **Where**: on the first ground under where they died, on the sea floor too. One who died in lava or fell out of the world has them
  on the last good ground they stood on. They never go by themselves, and each death leaves its own.

## Nothing lost, nothing doubled

The things are kept with the player (attachment `primordia:old_bones`, `neoforge/remains/OldBones`), so they leave the bag and come
back to it within one file: no crash, unloaded chunk or removed entity can lose or double them. The skeleton in the world
(`BonesEntity`) holds nothing. It is put back whenever it is missing, and goes when its owner's list doesn't have it.

What goes into the bones is exactly what would have dropped (`LivingDropsEvent`), and the experience with it. So `keepInventory`,
curses of vanishing and mods that keep things back all work as before, and arenas and battlefields, where nobody dies, leave none.

Server setting `oldBones` (on): off, things drop as in the plain game. Bones that are there already stay.

Pictures: `-Pshots=bones`.
