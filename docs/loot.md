# After a won fight

What a beaten army leaves, as in Mount & Blade II: Bannerlord. Rules: `core/civ/war/LootRules`, tested by `./gradlew civTests`. World side:
`neoforge/civ/field/AfterBattle`, called once as a battle or a small fight ends. The number is not playtested.

- **Captives:** half of the knocked out (`docs/captives.md`).
- **Money:** a fifth of the recruit prices of the foes who fell (`MONEY`), dead or knocked out, before the money scale. It goes to the town's
  fund. Those who ran took theirs with them.
- **Food:** 2 for each of them (`FOOD`), into the party's pack, which has no limit, so none is lost.
- **Not** from an army made up to try a battle, and between two players only captives change hands, so that nothing is made from nothing.
- All of it is given as the fight ends. Nothing on a battlefield can be picked up or changes the world.

Tests: `GarrisonGameTests.captivesAreTakenHeldAndSold`.
