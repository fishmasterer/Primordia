# The last scene, and hatching again

When a hatched player dies, "You died!" does not come. The view rises out of the creature's eyes and goes slowly round its body, on the side with the most room and
with whoever did it behind it. The colour and the light go out of the land. Its hide blows away in its own colours and its bones stay: they are its real
[old bones](old-bones.md), where its things are. Under it stand its name, what it fell to, its body bar with nothing but bones, what this life was (how long,
how far, hunted, befriended) and what becomes of its things. Then you hatch, and the shell of your egg breaks before your eyes.

- **Nobody waits.** The button can be pressed after a second (Minecraft's own time), and Enter presses it. Dying again within three minutes is a short scene.
- **Staged moments off** keeps the view where it is, and no shell breaks. Short makes every one a short scene.
- **Nothing else changes.** How dying works, what is kept and where you come back are as before. A hardcore world says so, and offers to watch. Lava and the
  void leave nothing to look at, so the view stays.
- An unhatched player, and one who wakes in a bed, see no shell.

| Part | Where |
|---|---|
| What it was, by the name of the damage | `core/death/Fate` (words in `primordia.ui.last.*`) |
| When what happens, and where the view stands | `core/death/LastScene` |
| What the server tells of a life | `neoforge/death/Deaths` |
| View, grey, dust, bones, shell | `client/death/DeathView` |
| Words and buttons | `client/death/FellScreen` |

## Advancements

They come as entries of the Journal: the thing pinned on a scrap of hide, and its name written as you look on, then underlined. A task's scrap is tied with thongs, a
goal's held by knobs of bone, a challenge's by gilt claws (`client/ui/PopUp`, art from `tools/art/make_ui_fine.py`).

`-Pshots=tour` plays all of this in the real game (`client/TourShots`).
