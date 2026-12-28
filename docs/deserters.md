# Deserters

A big battle leaves armed bands behind it. Some of the beaten lord's troops have run and don't go back: they rob a road near by until somebody beats them. They are robbers
in every way `docs/roaming-parties.md` says, only better ones. Players read "deserters".

Rules: `core/civ/roam/Deserters`, tested by `RoamTests` in `./gradlew civTests`. In the world: `Roamers.deserted`, tested by `RoamGameTests.beatenTroopsRunAndRobARoad`.
The Journal has a page "Deserters", the Test menu a guide "Deserters after a battle".

- **After which battles.** Two lords on the road, a sally that beats the besiegers off, a storm that fails, a lord beaten at a player town, and a lord beaten by a player. The beaten side has to
  have lost 15 troops, the hurt with them and all its lords together, and then it happens nine times in ten. A storm counts from its first round to its last.
- **How many.** One band for every 15 lost, two at most, three where lords stood together on both sides. A band has 6 to 12 in a conquest, and at most half of the lost have run: the others fell.
- **Before a conquest** a band has 8 at most and is worth 8 at most (8 Levies are worth 4.8): the best trained are left out until it fits, so that it doesn't go for every small
  party of a new town. With fewer than 4 left there is no band. This is by rule only: the run below is of the full map.
- **Who they are.** Real troops out of those the lords lost, picked by chance, each still the troop they were. A player who takes them captive can take them in as that.
  They come out of those who are gone for good, never out of whom the winner takes captive or the hurt their lord keeps, so a band can be smaller than the numbers above, and their lord doesn't get them back.
- **Where.** By a road that has traders and no other robbers or hideout, beside its middle third, within one and a half times the usual gap between cities from the battle. If there is none,
  nobody comes. Chat tells the towns that know a city at either end.
- **What they do.** Rob traders and carts, go for players they can beat, run from stronger lords, as any band. They have no hideout, so what they took they share out, and wait for more.
  Beaten while they carry it, they drop it. After 3 days they are gone.
- **How many at once.** 1 in a world, 3 in a conquest. They count among the robbers there may be (2 and 15), so other robbers come less while they are about, and they keep no lord at home.
- **The city by whose road they are** is less safe with each robbery (`docs/city-folk.md`), and its captain asks for help, knows where they hide and is as grateful as for a hideout
  (`docs/city-troubles.md`). For 8 days after a town was thanked for robbers it isn't asked about
  deserters again. Lords of its ruler hunt them as they hunt any robbers.

Saved as any party of the roads, in `primordia_roamers`, with a kind of their own.

**How it goes** (30 days on the full map, `docs/realm-bench.md`): 12 bands of 11 on average, out of 220 bands of robbers. Cities are as safe as without them.

**From Bannerlord:** 15 lost at least, nine times in ten, a band for every 15, more bands after a battle of armies, bands of the lost troops themselves, near by, and a share of the room for
robbers. **Ours:** smaller bands (theirs have 15 to 40) for smaller armies, fewer bands (theirs 3 and 5), roads in place of villages, 3 days, and the captain who asks.
**Left out:** bands that join each other, since so few are about at once, and deserters of a player's own beaten army.
