# How wild creatures read your approach

On top of your standing with a species, a wild creature reacts to how you come at it. Rules:
`core/social/Approach.java`. In the world: `neoforge/social/WarnGoal.java`, `CuriousGoal.java` and
`CreatureEntity.fleeDistance`.

- **How you move.** The distance a creature shies away at is multiplied by 0.6 while you sneak, 1.4 while you
  sprint and 0.5 while you hold out food it eats. Sneaking with food brings you closest.
- **The warning.** A creature that would turn on you (a Wary meat-eater, a bolder one at night, a herd defending
  its nest) first stops, faces you and growls for three seconds, with a line on the action bar. Get out of its
  range for a second and it stands down. Stay, close half the gap, come within 2.5 blocks or sprint closer and it
  attacks, and then keeps after you for 20 seconds without warning again. A Hostile species, giants and the apex
  give no warning.
- **Curiosity.** About half of all wild creatures are the curious kind (fixed by the animal). One that sees a
  player its species is Neutral or better towards, within 12 blocks and not sprinting, walks over and stops just
  outside the distance it would shy away at. Let it stand by you for three seconds and it has sniffed you: +2
  standing with its species, once a day for each species. Move suddenly beside it and it bolts. It looks for eight
  seconds, then leaves you be for a minute.
