# Hearts, hunger and armour

They are Minecraft's own icons in Minecraft's own places. Two things differ:

- **Colours.** Hearts are coral, armour is bone, and what is empty is dark brown instead of grey. Poisoned, withered, frozen and golden hearts keep Minecraft's
  colours, which say something.
- **Just hurt.** The hearts a hit took stay for a second as white bone with claw marks, then empty. Minecraft shows the same hearts, but only flickering.

`ownHearts` in the client settings turns both off at once, for a resource pack that changes these icons.

## Where it is

- `assets/minecraft/atlases/gui.json` has the game recolour its own icons as it loads, from the palette `gui/hearts/minecraft` to `gui/hearts/primordia`. None of Minecraft's art
  is in the mod. A resource pack with other colours keeps its own. Palettes and claw marks: `tools/art/make_hearts.py`.
- `core/hud/Hearts` says which picture stands for which of Minecraft's. A new icon goes there and in `gui.json`; `./gradlew lastSceneTests` checks that they agree.
- `mixin/GuiMixin` and `client/HeartsHud` swap the pictures as Minecraft draws its bars. The bars, their places and their numbers are untouched, so other mods' go on working.
