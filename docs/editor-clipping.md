# No clipping in the creature editor

A switch in the editor's view bar, kept with the player's settings (`noClipping`, on at first). With it on, the part being placed, moved, sized or
turned can't sink into the body or into another part, standing or walking. It slides along what is in its way or stops, and goes past it once there is
room on the other side. Off, parts go wherever they are put.

- **What counts as overlapping** (`core/editor/Clearance`): the share of a part's drawn pixels that lie inside something else, measured on the boxes
  the editor draws, so new parts need no numbers of their own. Up to 5% is a graze. Into the body it is 15%, counted a pixel over the skin, because every
  part is rooted in it; between eyes and mouth 15%; in a stride 20%. Eyes are let off the body and each other. What stands on the back may come up
  through a hide.
- **An edit** (`core/editor/NoClip`): a part may never lie deeper in anything than it does already, so one that overlaps can always be moved out and none
  is ever trapped. A drag that needs more looking than one frame allows goes on in the next.
- **What is built already is never moved.** Parts that overlap are counted over the shelf: tap the count to see them, or Make room to move each the
  shortest way clear, as one step of undo.
- `client/editor/EditorRoom` joins the two to the screen.

Tested by `./gradlew coreTests` (`NoClipTests`). `./gradlew runClient -Pshots=noclip` films it in use.
