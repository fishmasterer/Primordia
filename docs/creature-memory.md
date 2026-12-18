# What single creatures remember of you

Rules: `core/social/Memory.java`. In the world: `neoforge/social/Memories.java`, `EatOfferingGoal`, and
`CreatureEntity.memoryOf` / `bandFor`. Saved with each wild creature (`wild.memory` in its record).

- **Memory.** Each wild creature keeps a number from -100 to +100 for each player it has met. From +30 it trusts
  you, from -30 it fears you. A line on the action bar tells you when that changes.
- **What it does.** A creature that trusts you treats you one standing band better than its species does (never
  better than Friendly on trust alone); one that fears you, one band worse. That sets how far it shies away,
  whether it warns or attacks, and whether it comes to look.
- **Good turns.** Fed by hand +15, ate food you left for it +10, sniffed you +8, petted +5.
- **Bad turns.** You hit it -30. Herd members within 12 blocks that see you hit one of them -10, kill one -25.
  Grown members whose young you hurt -40.
- **Petting.** Sneak and right-click a wild creature with an empty hand. One that trusts you, or whose kind is
  Friendly or better and that doesn't fear you, lets you: it settles if it was frightened, and trusts you a little
  more (once every 30 seconds). Any other shies away.
- **Leaving food.** A wild creature walks to food it eats that has lain on the ground within 8 blocks for a second
  and takes one. It remembers whoever threw it, which is how to win over an animal too shy to feed by hand. Meat
  takes the edge off a hunter's hunger for half a day.
