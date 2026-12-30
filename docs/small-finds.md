# Small finds, the hazard meter and the compass

What a captain does between a planet's big things (Fable's audit of 23 Dec 2026, items 1 to 3). Rules in
`core/galaxy/SmallFinds`, `core/voyage/Enclosure`, `core/voyage/PlanetRules` and `core/voyage/Bearings`; the game side in
`neoforge/voyage/Underfoot` and `PlanetCompass`; the strip in `client/CompassHud`. Tests: `./gradlew smallFindsTests`,
`UnderfootGameTests`.

None of it pays credits or spice: Space is Spore's, and this is Minecraft's walk between.

## Small finds

One block, `primordia:small_find`, of thirteen kinds. A planet has six, dealt from its seed, in about a third of its
chunks, and in twice as many where nothing lives ([Dead worlds](#dead-worlds)).

| Kind | What it does | Where |
| --- | --- | --- |
| Glow pod | Gives back 40% of the hazard meter, then grows back in 8 minutes. 3 in 10 of a planet's small finds | Planets with a hazard |
| Storm bloom | Shut until a storm is over it, then the best of them | Planets with weather |
| Geode | Crystals | Every planet |
| Old bones | A line, and DNA | |
| Marker stone | Puts the nearest find you don't know on your compass, for good | |
| Clutch of eggs | 8 DNA more, and up to 4 of the herd within 32 blocks come for you | Where herds live |
| Star stone | Raw metal | |
| Lost pack | A traveller's things | |
| Puffcap | Throws you about 8 blocks up, higher in low gravity, and lets you down softly. Every time. Sneak past it | |
| Chime crystal | A pulse of the lens for nothing, then rests 3 minutes | |
| Seed husk | Seeds | |
| Carved tile | One of ten lines | |
| Turned earth | Something buried | |

- **One to a chunk, inside its chunk.** The feature `primordia:small_finds` runs last in a planet's biome, reads and writes
  its own chunk only, and is worked out from the seed, so a pruned chunk comes back with the same one. It wants open sky
  and the land's own ground, away from pads, finds, the lair and camps. Ground made before there were any has none.
- **Each player has their own, once.** Taking one changes no block, so there is no race to it and no chunk is kept for it.
  A player's client is told the block is shut (`ClientboundBlockUpdatePacket`), and nobody else's; it is told again as the
  chunk is sent. What was taken is kept by chunk in `Voyage.Data` (`SmallTaken`). Pods and chimes rest in memory only.
- **Use it or strike it.** Striking takes what is in it; an empty one breaks, so it is never in a builder's way.
- **What it pays.** The first of each kind on a planet 10 DNA and a place in the journal, all six 40, and each one taken 2
  for the first 20 on a planet.
- **Loot** is `data/primordia/loot_table/small_finds/<kind>`. Keep it to a handful.
- **A new kind** is a constant in `SmallFinds.Kind` and `Underfoot.Look`, a case in `Underfoot.effect`, its boxes in
  `tools/art/make_small_finds.py`, and its lang lines `primordia.msg.voyage.small.<kind>` with `.is`.

## The hazard meter

It fills in 120 seconds on a body with no cover, twice as fast in a storm under open sky, as fast as before (60) in space.

| What eases it | How fast |
| --- | --- |
| A ship, a Landing Beacon, an outpost, a Living planet | Empty in 5 seconds |
| Being shut in: a cave, a dug hole, a room | Empty in 20 seconds |
| A glow pod | 40% at once |

Shut in (`Enclosure`) means that of 48 looks out from the head, at most 5 reach open sky within 10 blocks. A lone roof or a
tree is not enough, though it still stops the storm's half. An open door is all right.

## The compass

A strip at the top of the screen, on foot on a planet (client setting `planetCompass`). It shows your ship (always, at the
strip's end when it is behind you), Landing Beacon, teammates, finds and camps you know, and the nearest find you don't
as a "?" within 300 blocks. Using the Survey Lens on nothing, or ringing a chime crystal, is a pulse: for a minute every small
find, find, camp and lair you don't know within 150 blocks is a "?". Look at a mark to read what it is and how far. The
server works the marks out once a second and sends them when they change. On a phone the strip is there off the planets too:
[phone.md](phone.md#the-compass).

## Dead worlds

About four planets in ten have no life. They are a digger's worlds, not empty ones:

- Twice the small finds, always with star stones and puffcaps among them.
- A puffcap there throws you the way you look as well as up, so a light world is crossed in leaps.
- Twice the seams of the planet's [mineral](minerals.md).
- One relic always buried, and a second on half of them ([relics](relics.md)). A pulse of the lens shows one within 150 blocks as a "?".
