# Sounds

Primordia plays only its own sound events (`primordia:*`), defined in `src/main/resources/assets/primordia/sounds.json`.

- `events.py` lists every event: its subtitle and what it plays. A vanilla source names a vanilla sound event and
  plays the player's own game files (nothing vanilla is copied into the jar). A `primordia:` source is one of our
  own files under `assets/primordia/sounds`.
- `synth.py` renders our own files from noise and oscillators (numpy and ffmpeg with libvorbis). No samples or
  recordings go in, so they are original and MIT like the code. `--wav DIR` also writes .wav copies for listening.
- `calls.py` holds the seven land mouths' voices, `strikes.py` bites and blows, `battle.py` armies: horns, calls, crowds and the noise of a melee,
  `places.py` the world's background beds and far-off lives, `rooms.py` the rooms of a ship, `opening.py` the ship opening, `sleep.py` the long sleep, `dsp.py` what they share.
  `synth.py` renders them all, on every processor core.
- `grants.py` makes the ten-second piece an apex's move is given to a tune of, one for each apex befriended and one for each beaten, on the beats of `core/moment/GrantBeats.java`.
- `victory.py` makes the tune that plays once an apex's arena is won, in three lengths (`core/crown/VictoryTune`, `VictoryMusic`).
- `moments.py` makes the sounds of Civilization's big moments (`docs/city-moments.md`), all in D, so that they sit over any town's anthem.
- `voyage_moments.py` makes the space stage's (`docs/space-moments.md`), on the same notes.
- `apexes.py` and `apex_beasts.py` make each apex's own voice, warnings and blows, no two of them in the same way. `core/voice/ApexVoice.java`
  says when each is heard; the warnings (`light`, `heavy`) are never used for anything else, because players dodge by them.
- The other `sounds/music/*.ogg` are Sky's own tracks, streamed: `menu` on the menus, `journal` in the creature journal, `editor` in
  the creature editor, `space1` and `space2` in turn in space (`PrimordiaMusic`). They are not made by `synth.py`.
- `pool.py` renders what a Spawnling hears and the Tide Pool's music: six 32-second loops that start together, one more
  heard with each growth step (`PoolMusic`).
- `build_sounds.py` turns `events.py` into `sounds.json`, the subtitles in `en_us.json` and `PrimordiaSounds.java`.

To add a sound: add it to `events.py` (and to `synth.py` if it is a new file), run `python3 tools/sounds/synth.py`
then `python3 tools/sounds/build_sounds.py`, and play it with `PrimordiaSounds.YOUR_EVENT.get()`.
`SoundGameTests` checks every event is registered, defined, subtitled and has its files.
