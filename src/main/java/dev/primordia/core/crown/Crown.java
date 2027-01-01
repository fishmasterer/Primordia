package dev.primordia.core.crown;

import dev.primordia.core.companion.BossPhases.Temper;
import dev.primordia.core.crown.TrialRules.Trial;
import dev.primordia.core.progress.StageGoals;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * King of creatures (docs/crowns.md): the apex of every Overworld land dealt with while still in the Creature stage.
 * Pure rules, so the core tests can check them without Minecraft.
 */
public final class Crown {
    private Crown() {}

    private static final int ALL = Integer.MAX_VALUE;

    /** How hard a land's apex is, fixed by the land. */
    public enum Step { HOME(1, new Trial(1, 6, 2, 6, 3), 1, 7, new Temper(1, 9, 3, 1.15, 0, 0)),
        HARD(2, new Trial(2, 5, 3, 6, 3), 1.25, 8.9, new Temper(2, 1, 3, 1, 0, 0.13)),
        FAR(ALL, new Trial(3, 4.5, 4, 6, 4), 1.5, 11.5, new Temper(3, 1, 3, 0.85, 10, 0.2)),
        DEEP(ALL, new Trial(3, 4, 4, 7, 4), 1.8, 14, new Temper(3, 1, 2, 0.7, 10, 0.24));

        private final int allies;
        /** What it takes to befriend its apex. */
        public final Trial trial;
        /** Its apex's health in its arena, times {@code StageGoals.APEX_HEALTH}, and its attack there: set for a grown body with nothing on it and three companions. */
        public final double health, attack;
        public final Temper temper;

        Step(int allies, Trial trial, double health, double attack, Temper temper) {
            this.allies = allies;
            this.trial = trial;
            this.health = health;
            this.attack = attack;
            this.temper = temper;
        }

        /** With how many of the {@code live} species its apex answers for you must be Allied to befriend it. */
        public int allies(int live) { return Math.max(1, Math.min(allies, live)); }

        /** One to four, as it is shown. */
        public int skulls() { return ordinal() + 1; }
    }

    /** The lands that count, easiest first. The names are those the saves keep ({@code ApexDesigns.Lair}). */
    public enum Land {
        PLAINS(Step.HOME), FOREST(Step.HOME), SAVANNA(Step.HOME), HILLS(Step.HOME),
        COAST(Step.HARD), DESERT(Step.HARD), SWAMP(Step.HARD), SNOWY(Step.HARD),
        JUNGLE(Step.FAR), BADLANDS(Step.FAR),
        CAVES(Step.DEEP), REEF(Step.DEEP);

        public final Step step;

        Land(Step step) { this.step = step; }
    }

    /** What became of a land's apex for one player. A save from before befriending was kept by land only knows it was dealt with. */
    public enum State { WAITING, DEALT, DEFEATED, BEFRIENDED;
        public boolean done() { return this != WAITING; }
    }

    /**
     * One land as the Journal shows it.
     *
     * @param fits whether the player's body can stay there
     * @param map  whether their lair map leads there
     * @param clawed whether they beat it with neither armour nor weapon
     */
    public record Row(Land land, State state, boolean fits, boolean map, boolean clawed) {}

    /** One of the world's kings: the kind of crown, by {@link StageGoals.Style} name, and the world's day they won it. */
    public record King(String name, String route, long day) {}

    /**
     * The Journal's crown page.
     *
     * @param open  whether the crown can still be won in this life
     * @param route the crown they wear, by {@link StageGoals.Style} name, or ""
     * @param nest  whether they stand at a Nest of theirs, which gives the maps
     * @param tribe the team's tribe that waits for them, which they may join instead, or ""
     * @param roll  the world's kings of creatures, the first of them first
     * @param crest whether a king wears the crest
     * @param offer the part the Nest offers to a player who has none that lets them stay under water, or ""
     */
    public record Page(List<Row> rows, boolean open, String route, boolean nest, String offer, int offerDna, String tribe, List<King> roll, boolean crest) {
        public static final Page NONE = new Page(List.of(), false, "", false, "", 0, "", List.of(), false);

        public Page {
            rows = List.copyOf(rows);
            roll = List.copyOf(roll);
        }

        public boolean isEmpty() { return rows.isEmpty(); }

        /** Whether going on to the Tribe stage would close a crown they could still win. */
        public boolean atStake() { return open && route.isEmpty() && !isEmpty(); }

        public int done() { return (int) rows.stream().filter(r -> r.state().done()).count(); }
    }

    /** What the Nest asks to teach the one part that lets a body stay under water. */
    public static final int OFFER_DNA = 100;

    public static int done(Set<String> dealt) {
        return (int) Arrays.stream(Land.values()).filter(l -> dealt.contains(l.name())).count();
    }

    public static boolean complete(Set<String> dealt) { return done(dealt) == Land.values().length; }

    public static State state(Land land, Set<String> befriended, Set<String> defeated, Set<String> dealt) {
        String n = land.name();
        return befriended.contains(n) ? State.BEFRIENDED : defeated.contains(n) ? State.DEFEATED : dealt.contains(n) ? State.DEALT : State.WAITING;
    }

    /** The crown's kind, by how the apexes were dealt with. Those from before that was kept lean neither way. */
    public static StageGoals.Style route(int befriended, int defeated) { return StageGoals.style(befriended, defeated); }
}
