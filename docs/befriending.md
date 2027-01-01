# Befriending a wild creature

In social stance you win a wild creature over by reading its body and answering with your own. Nothing hangs over its head: the
mood it shows is the question. The rules are in `core/social/SocialRules`, the server's side in `neoforge/social/ImpressEncounter`.

1. **It sees you.** Within 8 blocks it lifts its head and looks you over for a second and a half. Moving about makes it take
   longer, sprinting at it scares it. Nothing you do yet is wrong.
2. **It shows a mood**, for 6 seconds at most.

   | Mood | Its body | Your answer |
   | --- | --- | --- |
   | Playful | Bows, tail up | Dance |
   | Proud | Rears up tall, everything spread | Flare |
   | Singing | Calls with its head back, then listens | Call, in the pause |
   | Glowing | Its light swells and sinks | Glow, as it brightens |
   | Hungry | Sniffs about, nose down | Its favourite food (the screen shows it) |
   | Shy | Crouches and looks away | Keep low and still for 2 seconds |

3. **It answers you.** The right answer brings it a step closer, one at the wrong moment 60% of a step. A wrong one sends it back,
   and it is shy next; settling a shy one takes back a slip. After three wrong ones in a row it leaves for a quarter of a day.
4. **It trusts you**: it comes up and touches heads with you. You may name it then; later that takes a Name Tag.
   After the touch it steps back, so that you see it while you name it. The picture of you both stays on top, and chat and labels wait.

Keeping low near it all along still wins it, slowly, and its favourite food counts at any time. Teammates may each answer the same
mood. A knocked-out creature skips the looking over and is never shy, nor is a planet's apex, which asks for its world's voices alone.

## Bodies

`core/anim/BodyTalk` has every mood, the four displays and the touch as a pose over time, in the channels of `FightPose`, so any
body can do them. `RigAnimator.talks` eases them in over the walk. A creature's is synced (`CreatureEntity.talk`), a player's is sent
with `BodyTalkPayload`, so everyone near sees your body do the display. Pack creatures that join in do it too. The moments that count
(`BodyTalk.inTime`) and the pose come from the same clock.

## Who can be befriended

Only a wild creature. One of somebody's people never takes an interest, lies down for another or can be won with food or after a
knock-out: `social/Belongs.toSomebody` is the one rule, on the server, and the client only shows what the server began. It covers
tribes' and cities' people, visitors, travellers, every army's bearer and troops, shipmates and fighters sent by a tribe, an empire or
pirates. A click on one says why, or does what it is for: your own bearer opens your party, a rival chief speaks. A Nest's raiders are
wild and can still be calmed. Whoever adds a new kind of person gives it a `groupOwner`, which is enough.

## Alphas

An alpha takes twice the rapport (`SocialRules.ALPHA_GOAL`), knocked out or not, and one meal (Sky, 30 Dec 2026). Halfway it shows it is
hungry and warms no further. After two seconds it takes one thing its kind eats from what anyone on your side carries, the plainest first; you may
also hand it over, then or earlier. If nobody has any it waits, counts no slips, and lets you go without a grudge. Neither it nor
the screen says what it eats: befriend its kind first to learn that. Food by hand alone never wins one.

A Flare also turns living monsters that are after you ([monsters.md](monsters.md)).

## Which one it is

- **One at a time.** Of all the wild ones close by, the one you look at takes an interest, or else the nearest (`SocialRules.notice`). Until
  that ends, no other does. It never changes to another by itself: only greeting another with an empty hand does that. After one leaves,
  the next waits 3 seconds, and 12 after one is won, while you name it.
- **`Social.wooed`** is that one, for the displays, the drum and the screen alike. A teammate with none of their own helps with yours.
- **The others** within 10 blocks go at least 3 blocks further from you than it does and lie down with their lights low (`HangBackGoal`,
  `BodyTalk.ASIDE`), so it alone is on its feet, facing you. No creature has a label
  over its head meanwhile, and nothing is drawn round it (Sky, 27 Dec 2026).

## On the screen (`client/Befriending`)

- **Top centre, under any boss bars:** the two of you, drawn live from the side, since a hill or a tree can stand between you. The gap
  between you closes as it warms to you. Under it are its mood, the food if it is hungry, and your slips once there are any.
- **Over the hotbar:** one line that says what its body means. After three good answers to a mood its line stays away, and comes back if
  you slip (`moodsLearned` in the client config).
- **The view** is always the player's own: nothing here moves the camera. Your own body's answer shows in the picture on top.

## Pictures

`./gradlew runClient -Pshots=befriend` (`BefriendShots`) goes from first sight to the naming screen: each mood, your answer to it,
one with a bank of earth in between, and the touch of heads.

## What an alpha looks like

`core/genome/AlphaCoat`: its species' coat gone dark, bright markings, gold detail, and the part of its own 1.45 times as large. The creature keeps its species' paint
(`alpha_paint` in its record), and `speciesBody()` puts it back, so the species is never known by an alpha's coat. It stands proud (`RigAnimator.proud`), calls deeper
(`Voices`), and has a gold crown before its name on the look label. A friend keeps all of it, and its size. Its young get neither.

## Bond parts

At each tier above Wary the owner picks one of three parts (`core/companion/BondParts`, `BondGrowth`). They took the place of the hidden 20% health and attack.
None changes speed, jump or height, and all of them together make at most 1.3 of the Might it was born with (`bondTests` prints the spread). One with a high bond from
an older world has its missed picks waiting. Petting it with an empty hand, or Grow a part in the box, opens the choice (`GrowPartScreen`).
