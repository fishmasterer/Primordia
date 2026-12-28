# What a place sounds like

Every place has a **bed**, a 20 second loop heard all round you, and some **lives**, short sounds from something unseen 16 to
30 blocks off, 50 to 150 seconds apart and never the same one twice running. Sky asked for it quiet, rare and not repetitive, so a
bed is faint, is heard for 25 to 45 seconds, then rests for a minute and a half to four minutes. Each spell is pitched a little differently. All of it is made from scratch by `tools/sounds/places.py`; nothing is recorded or
taken from another game.

| Where | Bed | Heard far off |
|---|---|---|
| Open land, day and night | insects and a breeze; crickets | pipes, chatter, gusts; hoots, cries |
| Forest and taiga, day and night | leaves and small voices; night insects | the same |
| Jungle, swamp | teeming insects; frogs | whoops; booms |
| Desert, snow, above height 150 | dry, cold and high wind | skitters, cracking ice, gusts |
| Beach and open sea | waves | pipes |
| Under the sea | a low stir, over the game's own underwater sound | moans, clicks |
| Caves, and caves below height 0 | hollow air; a deep rumble | drips, falling stones, groans |
| Airless and barren worlds, burnt worlds, spore worlds | thin wind; smoulder; drifting chimes | gusts, embers, bells |
| Six or more settled creatures or villagers within 32 blocks | a crowd, louder up to 24 of them, over a quieter land | |

- Indoors the outside is a quarter as loud, and nothing calls through the roof.
- Rain quiets insects and animals. The rain itself is the game's own.
- A town is quieter at night.
- Biomes with a loop of their own (the Nether), the Deep and a Spawnling's pool are left alone.
- Loudness is Minecraft's Ambient/Environment slider. `placeSound` in the client config turns it all off.

`core/voice/Places.java` decides what is heard where and has no Minecraft in it; `neoforge/client/Ambience.java` looks at the
world and plays it. A new biome of ours needs a line in `Places.ownLand`; a test fails until it has one.

## A ship's rooms

Aboard there is no bed: the ship's own hum is that. Every 20 to 50 seconds, and a few seconds after you step into another room, something in the room makes one
small sound from where it stands: pipes tick by the reactor, the dash blips, the chart table chimes, the guns' desk whirs, a pot simmers, the medic's station beats,
a flask bubbles, leaves drip, bunks creak. One in five is the hull groaning behind a wall, which is all that passages and holds have, never twice running.
The same slider and setting turn them down or off. `core/voyage/ship/RoomNoise.java` decides, `neoforge/client/RoomSounds.java` plays them and
`tools/sounds/rooms.py` makes them, three takes of each.
