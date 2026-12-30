# Song match

Two players play the Totem's song against each other, at either one's Totem, in peace or war. The higher score wins. It is for fun, or
for what both put in. It is the other kind of **Challenge** beside the chiefs' bout, so there is one way in for both.

## Playing

- Use a Totem with a drum, flute or horn while another player stands within 32 blocks, or `/tribe song <player>`. The other one uses
  the Totem or the link in chat to join. At your own Totem the choice also has "Practise alone".
- Three songs: Gentle, Lively and Wild. Both hear the same calls and play the same notes.
- A Perfect is 100 and a Good 50. Each hit in a row adds 1%, up to 50%. A stray tap costs 25. Missing nothing adds 1,000. Grades run S to D.
- Everyone sets their timing once for each device: twelve beats to tap along with. The delay found is taken off every tap, so a phone
  that plays through a stream is judged fairly. A shaky connection still costs a few Perfects.
- Whoever is near hears the calls and sees the scores. Nobody can hurt the two by the Totem, nor they others.

## Stakes

- DNA and up to ten stacks, only from your own pack. Nothing leaves it until both accept, and any change clears both yeses.
- The winner takes both sides. A tie gives both back. DNA won can be spent but never raises a level.
- Leaving, dying or going offline: your missed calls score nothing and the other plays on. Come back and you join at the next call.
  If both are gone for a minute, or the server stops, both get their own back.
- What a full pack has no room for waits, and so does what an offline player is owed. Until it is fetched they can play only for fun.

## In the code

`core/tribe/SongMatchRules` has the rules, `neoforge/tribe/SongMatches` the agreeing and playing, `neoforge/tribe/Wagers` the stakes
(world data `primordia_wagers`; its class comment says why a crash neither loses nor copies anything), `client/SongClient` the timing
and scores, `client/SongScreens` the screens. The notes are `client/RhythmClient`'s, as in every song. Each player's own game judges
their notes, so a changed client could cheat.

Tests: `songMatchTests` and `SongMatchGameTests`. The screens: `./gradlew runClient -Pshots=song`.

More than two could play: calls and scores are per player already. The table, the tie rule and the score bar are for two.
