# Shader packs

What the mod does when Iris draws with a shader pack. Without one nothing here runs, and nothing changes.

## Why

A pack replaces the game's own drawing of each kind of thing:

- **Sky.** Anything drawn while the sky is drawn is painted as a piece of the pack's own Overworld sky, whatever its colour. Planets became pale see-through discs with spikes.
- **Worlds.** BSL and Complementary take every world they don't know for the Overworld, so space and a ship's rooms got clouds, a horizon and haze.
- **Shining things.** What is drawn as a spider's eyes shines. Its light is always added, so nothing can be painted dark that way.
- **Even light.** A dimension's `ambient_light` is unknown to them: ships and stations in the Deep were black.

## How

- **`PackPicture`** draws something in the mod's own colours beside the world, blacks the world out where it is to show, and adds the picture after the pack's last step. What stands before it hides it.
  Glass, flames and shots still go over it. The black is drawn with the pack's program for shining things, with the blending set straight on the graphics card (`PackPicture.over`).
- **`PackSky`** does so for skies: space, what a ship's windows show, and moons, giants, rings and second suns over a planet. On a planet with air, the air, clouds, stars and first sun stay the pack's, since its light and shadows come from them. So a red star's sun is the pack's colour there.
- **`PackSkyMixin`** finds the moment after all that is solid, for which there is no event.
- **Ship doors** (`DoorView.beside`) are drawn the same way, in the game's own light.
- **`ShaderPack.evenLight`** tells a pack of the Deep's even light as night vision, which every pack knows.
- **Ships' hulls**: lamps are drawn once more as shining things, and each corner of a face gets the light of where it is (`HullLight`), looked up again every half second at most. A hull is an entity, so it lights nothing round it, and packs have no list of its materials.
- **A ship's ceiling lamp** gives its light to the room but not to its own block (`Interiors.LampBlock.getLightEmission`). That block's underside was a second bright square beside the lamp, faint without a pack.
- Light shafts are added by the pack after that, so BSL leaves a faint grey veil over space. Blacking space out again at the end would take plumes and shots with it.
- If anything throws, the log says so and the pack's own sky, or the plain door, comes back until the game is started again.

New drawing in the sky goes through `PackSky.on()` and `PackSky.paint`. Never draw it straight.

## To look at it

Put Iris, a Sodium that goes with it (0.6.13 with Iris 1.8.12) and a pack in `run/mods` and `run/shaderpacks`, set `enableShaders=true` and `shaderPack=<file>` in `run/config/iris.properties`, then
`xvfb-run -a -s "-screen 0 1280x800x24" ./gradlew runClient -Pshots=packs` takes each picture with the pack and then without. It takes about four minutes without a graphics card. It leaves the pack turned off, so set `enableShaders` again before the next run. `SHOT_PACK_ONLY=1` leaves out the second round.
