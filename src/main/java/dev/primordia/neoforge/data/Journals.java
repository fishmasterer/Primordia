package dev.primordia.neoforge.data;

import dev.primordia.core.journal.Journal;
import dev.primordia.core.journal.JournalPages;
import dev.primordia.core.journal.PartFind;
import dev.primordia.neoforge.Primordia;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.function.UnaryOperator;

/**
 * Server side of the creature journal: reads and records what a player has met, befriended, hunted and found,
 * and where their DNA came from. Reputation, level and unlocks are read from {@link Evolution}.
 */
public final class Journals {
    private Journals() {}

    public static Journal get(ServerPlayer player) {
        return player.getData(Primordia.JOURNAL);
    }

    public static void update(ServerPlayer player, UnaryOperator<Journal> change) {
        Journal before = get(player);
        Journal after = change.apply(before);
        if (after != before) player.setData(Primordia.JOURNAL, after);
    }

    private static long day(ServerPlayer p) {
        return dev.primordia.neoforge.clock.WorldClock.day(p.server);
    }

    public static void met(ServerPlayer p, String species, String name) {
        update(p, j -> j.meet(species, name, day(p)));
    }

    public static void befriended(ServerPlayer p, String species, String name) {
        update(p, j -> j.befriend(species, name, day(p)));
    }

    public static void hunted(ServerPlayer p, String species, String name) {
        update(p, j -> j.hunt(species, name, day(p)));
    }

    public static void foundPart(ServerPlayer p, String partId, PartFind how) {
        update(p, j -> j.foundPart(partId, how));
    }

    public static void earned(ServerPlayer p, String reason, int amount) {
        update(p, j -> j.earned(reason, amount));
    }

    // ---- pages, for the journal screen ---------------------------------------------------------------------

    public static List<JournalPages.SpeciesRow> species(ServerPlayer p) {
        return JournalPages.species(get(p), dev.primordia.neoforge.faction.Relations.speciesStandings(p));
    }

    public static List<JournalPages.PartRow> parts(ServerPlayer p) {
        return JournalPages.parts(get(p), PartDataLoader.INSTANCE.all().values(), Evolution.get(p).unlockedParts());
    }

    public static List<JournalPages.DnaRow> dna(ServerPlayer p) {
        return JournalPages.dna(get(p));
    }

    public static JournalPages.Snapshot snapshot(ServerPlayer p) {
        EvolutionData d = Evolution.get(p);
        return JournalPages.snapshot(get(p), d.lifetimeDna(), dev.primordia.neoforge.faction.Relations.speciesStandings(p), PartDataLoader.INSTANCE.all().values(), d.unlockedParts())
                .withLineage(dev.primordia.neoforge.stage.Lineage.journalRows(p), dev.primordia.neoforge.stage.Lineage.currentLean(p))
                .withGoal(goalPlace(p))
                .withRoad(road(p))
                .withNests(dev.primordia.neoforge.nest.NestLedger.rows(p));
    }

    /** Where the Goal Scent would lead now, for the You page's compass (only in the Creature stage, where the scent works). */
    static JournalPages.GoalPlace goalPlace(ServerPlayer p) {
        if (!dev.primordia.neoforge.progress.LoopGoals.inCreatureStage(p) || !dev.primordia.neoforge.form.Forms.isEvolved(p))
            return JournalPages.GoalPlace.NONE;
        for (dev.primordia.core.progress.CreatureGoals.Goal g : dev.primordia.neoforge.progress.LoopGoals.goals(p)) {
            var t = dev.primordia.neoforge.progress.GoalScent.targetFor(p, g);
            if (t != null) return new JournalPages.GoalPlace(true, t.pos().getX(), t.pos().getY(), t.pos().getZ(), t.what(),
                    JournalPages.GoalPlace.lessonFor(g.where().name()));
        }
        return JournalPages.GoalPlace.NONE;
    }

    /** The road out of the player's current stage: Creature to Tribe, or Tribe to Civilization. */
    static JournalPages.StageRoad road(ServerPlayer p) {
        String stage = dev.primordia.neoforge.stage.Stages.current(p);
        if (dev.primordia.core.stage.Stage.CREATURE.equals(stage)) {
            EvolutionData d = Evolution.get(p);
            return JournalPages.StageRoad.creature(d.level(), dev.primordia.core.progress.DnaRewards.MAX_LEVEL, d.goals().apexDealt());
        }
        if (dev.primordia.core.stage.Stage.TRIBE.equals(stage)) {
            var tribe = dev.primordia.neoforge.tribe.Tribes.ledBy(p);
            if (tribe.isEmpty()) return JournalPages.StageRoad.NONE;
            var board = dev.primordia.neoforge.tribe.Rivals.board(p.server, tribe.get().id());
            return JournalPages.StageRoad.tribe(tribe.get().name(), tribe.get().population(), board.won(), board.total(),
                    tribe.get().peak(), dev.primordia.core.tribe.TribeRules.TOWN_MEMBERS);
        }
        return JournalPages.StageRoad.NONE;
    }

    /** Sends the journal's pages to the player and asks their client to open it. */
    public static void open(ServerPlayer p) {
        dev.primordia.neoforge.network.Net.send(p, new dev.primordia.neoforge.network.SyncJournalPayload(snapshot(p)));
    }

    /** Gives the journal book once: on first joining, or on hatching for saves from before 0.17.2. Returns true if it was given now. */
    public static boolean giveBookOnce(ServerPlayer p) {
        if (get(p).bookGiven()) return false;
        update(p, Journal::giveBook);
        net.minecraft.world.item.ItemStack book = new net.minecraft.world.item.ItemStack(Primordia.JOURNAL_ITEM.get());
        if (!p.getInventory().add(book)) p.drop(book, false);
        return true;
    }

    public static JournalPages.StageProgress progress(ServerPlayer p) {
        EvolutionData d = Evolution.get(p);
        return JournalPages.progress(get(p), d.lifetimeDna(), dev.primordia.neoforge.faction.Relations.speciesStandings(p), PartDataLoader.INSTANCE.all().values(), d.unlockedParts());
    }
}
