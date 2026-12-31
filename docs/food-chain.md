# The wild food chain

Wild meat-eaters hunt other wild species, and herds answer. Rules: `core/wild/FoodChain.java`. In the world:
`neoforge/wild/FoodChains.java`, `HuntGoal` and `HerdFleeGoal`.

- **Who takes part.** Only wildlife the spawner made, living free on land or in the sea. Pets, tribe and city members, raiders,
  giants and the apex neither hunt this way nor are hunted. With the `wildVanillaLife` setting, wild vanilla
  meat animals are prey too, and wild wolves and foxes hunt small plant-eaters (`docs/vanilla-bridges.md`).
- **Hunger.** Only carnivores hunt. A hunter eats about once a day: a kill feeds it and the packmates beside it for
  a day, and a new hunter isn't hungry for its first quarter day or so. Hunger is not saved; a reloaded hunter that
  is past its first hunger is hungry again.
- **Picking prey.** While its herd forages, a hungry hunter looks round every two seconds for another species within
  24 blocks. It goes for the young and the hurt first, then a straggler, then the nearest, and leaves prey with more
  than 1.5 times its health alone (a pack of up to three takes on more).
- **The stalk.** It creeps up at walking pace. Twice a second every member of the herd gets a chance to notice it:
  the lookout from 14 blocks, others from 8, a sleeper from 3, likelier the closer it is. At 5 blocks, or once it is
  seen, it charges with its hungry packmates. A chase that catches nothing ends after 15 seconds and it waits a
  minute before trying again.
- **The alarm.** Whoever notices (or is bitten) calls. The herd within 16 blocks wakes and runs to one point straight
  away from the hunter, each keeping its place, and keeps running while the hunter is still chasing nearby. The
  grown alpha turns and fights the hunter instead.
- **A player's blow.** Striking (or killing) one of a wild herd of plant-eaters sends the whole herd off the same way
  (`FoodChains.struck`). One on its own, and anything that eats meat, stands and fights as before. The herd keeps one
  heading, and turns together from the player or a companion of theirs that stands within 4.5 blocks of its way
  (`FoodChain.fleePoint`, `FoodChains.turn`), so a pack placed well can turn it back.
- **In the sea** (`core/wild/SeaLife`) a school of three or more that notices a hunter balls up and circles in place of
  running, giving way a little; half the bites at one in the ball find nothing. The grown alpha still turns to fight. Each
  kind of hunter has its own way to strike ([habitats.md](habitats.md)).
- **Scavengers** (rich generated planets). A scavenger eats meat but never hunts. When a hunter makes a kill, every
  scavenger within 48 blocks walks to it and eats there, for up to 30 seconds after.
