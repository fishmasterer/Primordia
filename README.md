# Primordia (working title)

A Minecraft mod where you design a creature, evolve it with DNA earned in survival, and lead your species from a
tide pool to a city. You play as the creature you build, and any body walks procedurally. Inspired by evolution
games such as Spore. Not affiliated with EA or Maxis.

Minecraft 1.21.1, NeoForge 21.1.268, Java 21. Current version: see `mod_version` in `gradle.properties`.

![Creatures built from boxes](docs/creatures.gif)

![Procedural gaits](docs/gaits.gif)

## The game

| Stage | You | Goal |
| --- | --- | --- |
| Tide Pool (optional) | A tiny Spawnling in the water by your Nest. Eat to grow, hide in kelp. | Reach full size and crawl ashore. |
| Creature | Your own body, built from parts in the editor at your Nest. Befriend or hunt wild species, raise a pack. | Reach level 5 and deal with the apex. |
| Tribe | Chief of your kin around a Totem. Huts, roles, food, rival tribes. | Win every rival tribe and grow to 14 members. |
| Civilization | A town around a Town Hall that grows from village to city. Goods, jobs, vehicles, rival cities won by influence, trade or force. | Win every rival city and raise the last banner at the Unity Spire. A star falls and leaves the Star Core. |
| Voyage | Your ship, planets, colonies, spice and the empires of a whole galaxy. | Rekindle the Kiln, then wake five worlds round it. The galaxy stays open to play in. |

Every stage has a peaceful, a middle and an aggressive path, shown in green, blue and red. DNA grows your
body in every stage; credits buy everything else, from Tribe on. The journal (J) holds what to do next, your pack, every species you have met, your parts, the guide
and your past: what every finished stage gave you.

## Build and test

```
./gradlew build                 # jar in build/libs, runs every plain test (core rules, lang keys, glossary)
./gradlew runGameTestServer     # in-game tests on a headless server
./gradlew runClient             # a dev client
```

CI (`.github/workflows/tests.yml`) runs both test tasks on every pull request.

The `core` package has no Minecraft imports on purpose: the gameplay rules are tested in milliseconds, and a port
to another loader only needs a new `neoforge`-style layer.

## Where to start reading

- `docs/glossary.md`: the word for every thing, the path colours, message channels and keys. Read it before
  writing player-facing text; the tests enforce its banned words.
- `PROJECT_CONTEXT.md`: architecture and handoff notes.
- `ROADMAP.md`: design rules, where things stand and what comes next.
- `docs/rival-chiefs.md`: how rival chiefs fight, and what war parties and vehicles do to them.
- `docs/vehicles.md`: how vehicles are made of parts, and what each kind of part does.
- `docs/shipyard.md`: ships built from modules, and how to add one.
- `docs/ui-kit.md`: how every screen and the HUD are drawn.
- `docs/events.md`: events for add-ons.

## Testing commands

Commands are for testing and server admins only (op level 2); no feature needs one. Under `/primordia`:
`dna add <n>`, `unlock all|<part>`, `sample <part>`, `spawn starter|biped|hexapod|crawler`, `edit`, `hatch`,
`devolve`, `parts`, plus stage helpers such as `ready_tribe`, `tribe`, `settlement`, `claims` and `clock`.
`/primordia help` lists them all in game, each clickable. Playtesting tools: `debug` (a live overlay of hidden
state: your stage, tribe and town stock, rival meters, and the AI goal and target of whatever you look at),
`inspect`, `report` (a state dump file for bug reports), `stock <resource> <n>`, `finish` (complete buildings under
way), `days <n>`, `summon alpha|apex|giant|rival_tribe|rival_city|visitor`, `relation <value> <rival>`,
`loyalty <value> <city>` and `bar <trade|influence|force> <value> <city>`.
`./gradlew runClient -PquickPlay=<save>` opens a single-player save straight away.
