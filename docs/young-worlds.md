# Young worlds

Brief E of the Spore parity list (project folder `handoff/spore-parity/e-young-worlds.md`). Its first part, tribes and
cities on other planets, is built from the planets briefs P5 and P6 instead. A planet's saved character alone says who
lives there; nothing here places a people of its own. Its second part, Monoliths, is in `docs/planet-peoples.md`, "Monoliths", beside the peoples it raises.

## Sanctuary planets

Spore's zoo planets, as something you make. Rules: `core/voyage/Sanctuary`. World side: `neoforge/voyage/Sanctuaries`.
Saved in world data `primordia_sanctuaries`. Screen: the last tab of `client/ColonyScreen`.

- **Declaring.** At the Outpost block of a colony on a Living planet, by the town's leader or a steward. One for each
  town, and one town for each planet. It ends when it is given up (the button asks twice) or when the town's last
  colony there is gone. The creatures stay.
- **What counts.** Every creature a ship sets down on a planet that is neither where it came from nor its species' own
  carries the tag `PrimordiaBrought` with the planet it came from first. On a sanctuary each different species with
  that tag counts once, whoever brought it, Minecraft's animals too, but at most 5 from any one world, the home
  world included, so 20 needs four worlds. One brought before the planet was declared counts at once. One that dies, is lifted away or is befriended is counted no more.
- **Kept.** A brought creature never despawns, and a prune keeps its chunk. This holds on every planet, so a herd
  brought for a food web's row stays as well. A planet keeps 48 of them, and 12 of one species. Past that a creature
  set down carries no tag and is an ordinary wild one, and the pilot is told.
- **Safe.** Nature (hunters, falls, drowning) can't take one of the last two of a species. Only the keeping town may
  hurt or lift what lives there, except that anyone may hit back at a creature that is after them or hurt them in the
  last ten seconds. One of the last pair can't die that way: it is left half a heart and lets go. No blight
  makes them mad: a blight brings creatures of its own. No sickness starts there (one that began before the planet was
  declared runs its course).
- **Milestones** at 5, 10 and 20 species, once each for a town, for good: every empire it has met remembers it (deed
  kind `sanctuary`: Wardens most, then Scholars). The badge **Keeper** has the same three tiers and pays the DNA to
  each member.
- **Visitors.** On each day that somebody of the town is on, up to 4 Scholar and Warden empires it has met and isn't
  at war with each pay 100 credits for each milestone the sanctuary holds now, into the town's fund. None come while the
  planet is below Living.

Not done: visitors are a line in the news and money in the fund; nobody walks about to look.
