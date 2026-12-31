# Your records

The statistics page: Story on the Journal's shelf, the last tile of your own past, "Your records". One group for your whole life, one for each stage
that has something to tell, and what stands out ("The most and the least"). A group shows its first lines, and all of them when its heading is
pressed. A small window or a phone has the groups' names in rows and shows one at a time.

- What it can show is `core/journal/LifeStats.Stat`; the world side is `neoforge/progress/PlayerStats`. The first lines of the whole life and of Creature, and
  the most and the least, are older and come from `JournalPages.records`.
- A number of 0 is left out, so nothing tells of a stage you haven't reached.
- **Kept anyway**, so an old world has them at once: what Minecraft counts of everybody (time, ways, kills, blocks), the journal, the body,
  the tribe and town as they stand, and what the badges count (`docs/badges.md`).
- **Counted since this page has them:** battles, sieges and town raids, cities and vehicles lost, contracts, grand acts, and money earned and spent. They have a * for a
  player who played before that, and the page says since which day. A new player sees no *.
- **100+** is a badge's last tier, where it stops counting. Deeds in space that add up (jobs, spice, ships beaten, hulks) go on past it from now on. Stars, empires
  and other things that count once each don't, but for planets, which the game keeps all of.
- Town and tribe counts go to every member who is on at the time. A battle counts for the player who led it, not for one a hero led alone.
- Money that goes into your town's fund or comes out of it is neither earned nor spent.

To add a number: a `Stat` in its group, a lang line `primordia.ui.journal.records.<id>`, and a line in `PlayerStats.page`. For one that nothing keeps
yet, mark it `counted` and call `PlayerStats.one` or `town` where it happens. The counts are in the journal's `tallies`, a map that was open already: no save step.

Tests: `./gradlew journalTests` (`lifeStats`), `JournalGameTests.recordsTellOfEveryStage`. Pictures: `-Pshots=journal`.
