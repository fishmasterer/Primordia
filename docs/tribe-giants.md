# Giants in the Tribe stage

The big hunt of this stage is the roaming giant of the Creature stage (`core/progress/GiantRules`): the same animal, as rare, under the same
server setting `roamingGiants`. Rules: `core/tribe/TribeGiantRules`, tested by `./gradlew tribeWorkTests`; world side:
`neoforge/tribe/TribeGiants`, tested by `TribeGiantGameTests`. All of it is for a tribe without a town; with one, `docs/giants-in-civ.md` holds.

Nothing is forced. There is no quest and no timer, and a giant left alone leaves after three days.

## Near a camp

- A giant comes up at least 48 blocks from any Totem, and never picks a walk that passes nearer. Only one that is after somebody comes closer.
- Within 48 blocks of a Totem it breaks no bushes and leaves the animals in the pens be. Leaves a player placed are never broken, anywhere.

## Felling one

- Hold doesn't stop a giant: it tramples what is close. Follow gets the kin round it, Charge is for when it staggers (`docs/tribe-tools.md`).
- Every player who fought it and is within 64 blocks is paid, not only whoever struck last. A last blow by one of the kin counts too.
- Its meat fills the tribe's store. The next dusk feast is a **great feast**: it takes no food, has more fire and noise, and gives the
  same blessing as any other. It waits until one is held, and is saved (`GreatFeast` in `primordia_tribe_work`).

## Charming one

| What | Number | From |
| --- | --- | --- |
| Points a giant takes, and how long it is charmed | 40, 90 seconds | the town stage's (`GiantCharm`) |
| Points a song | 10, and 5 for each of up to 3 kin within 16 blocks | ours |
| A player's songs count every | 2 seconds | the town stage's |
| It hears an instrument within | 24 blocks, twice as far as it lets a stranger come | ours |

Charmed, it follows whoever played last. Within 20 blocks of the Totem it settles as the camp's guest until morning. A raid that arrives while it
is there turns back at once, and pays nothing. In the morning it walks off, and is wild again 64 blocks away or after two minutes.
It never fights for the tribe and is never kept. A blow from the tribe's own side makes it wild on the spot; anyone else who strikes it
has it after them. Giants of the sea and of the caves, and one asleep by its bone heap, can't be led home.

Its bone, for a blade or for one of the kin, is in `docs/giant-bone.md`.
