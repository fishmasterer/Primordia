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
   The view stays at the side until you have, with the picture of you both on top, and chat and labels wait.

Keeping low near it all along still wins it, slowly, and its favourite food counts at any time. Teammates may each answer the same
mood. A knocked-out creature skips the looking over and is never shy, nor is a planet's apex, which asks for its world's voices alone.

## Bodies

`core/anim/BodyTalk` has every mood, the four displays and the touch as a pose over time, in the channels of `FightPose`, so any
body can do them. `RigAnimator.talks` eases them in over the walk. A creature's is synced (`CreatureEntity.talk`), a player's is sent
with `BodyTalkPayload`, so everyone near sees your body do the display. Pack creatures that join in do it too. The moments that count
(`BodyTalk.inTime`) and the pose come from the same clock.

## On the screen (`client/Befriending`)

- **Top centre, under any boss bars:** the two of you, drawn live from the side, since a hill or a tree can stand between you. The gap
  between you closes as it warms to you. Under it are its mood, the food if it is hungry, and your slips once there are any.
- **Over the hotbar:** one line that says what its body means. After three good answers to a mood its line stays away, and comes back if
  you slip (`moodsLearned` in the client config).
- **The view** swings to the side when you answer (`client/BefriendView`), and back as soon as you walk or look about, are hurt, or open
  a screen. `befriendView` in the client config turns it off. Walls on both sides keep it in.

## Pictures

`./gradlew runClient -Pshots=befriend` (`BefriendShots`) goes from first sight to the naming screen: each mood, your answer to it,
one with a bank of earth in between, and the touch of heads.
