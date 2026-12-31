# A town's big moments

What the big moments of the Civilization stage share, so that they read as one stage. The design Sky approved is
`civ-remaster/moments/moments.md` in the project files.

**A banner's colour says whose the town is. The light's colour says how it was won.** Red is Force, green Influence, blue Trade, gold a
tribe that becomes a city. No moment uses the first three for anything else.

## The ring of light

`core/moment/LightRing` is where the ring is at each second: `radius`, `strength`, and `passed(x, z, t)` for whatever changes as it goes
over. `LightRing.seconds(far)` is how long it should run.

- **A moment with a view of its own** (a `Moment` played by `MomentPlayer`) calls `RingLight.draw` in its own drawing of light, between
  `GrantLight.begin` and `end`, with its own seconds, and `RingLight.sound(light, volume)` when the ring sets out.
- **A moment that leaves the player the controls** calls `RingPayload.run(level, x, y, z, far, light, trail)` on the server. The ring runs
  through the streets round everyone near, with its sound. `trail` is the colour that follows it, or -1.

It lies on streets and roofs alike and has a curtain of light standing on it, which the houses hide.

## The card

`client/moment/MomentCard(kick, name, line, colour)`: one word in the moment's colour, a name, one line. `draw(g, comes, ends, t)` puts it
over a moment's lower bar. `MomentCard.show(card)` puts the same card up over play for five seconds, for a moment that leaves the controls
alone, or for a player who turned staged moments off.

## Sounds

`tools/sounds/cities.py`: one rush of air for every ring, over a low drum (Force), a choir (Influence) or a bell (Trade). Gold has no sound
of its own, because the town's bell rings with it.
