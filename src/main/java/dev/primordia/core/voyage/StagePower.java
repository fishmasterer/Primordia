package dev.primordia.core.voyage;

import dev.primordia.core.lineage.Path;
import dev.primordia.core.stage.Stage;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A small power each earlier stage leaves the captain, by the path they took in it (Spore parity D1, after Spore's
 * consequence abilities): twelve in all, four held, one for each stage. Passive. Settled with the {@link Philosophy}
 * from the same four paths, so a world already in Voyage has them from the paths it kept. A stage with no mark leaves
 * a blank. Pure; the game side reads {@link #of} where each one acts. Names are placeholders.
 */
public enum StagePower {
    /** Tide Pool. */
    MEND(Stage.TIDE_POOL, Path.PEACEFUL), CHARGE(Stage.TIDE_POOL, Path.MIDDLE), FIRST_STRIKE(Stage.TIDE_POOL, Path.AGGRESSIVE),
    /** Creature. */
    KINDRED(Stage.CREATURE, Path.PEACEFUL), DEEP_BAY(Stage.CREATURE, Path.MIDDLE), CLAWS(Stage.CREATURE, Path.AGGRESSIVE),
    /** Tribe. */
    FEAST(Stage.TRIBE, Path.PEACEFUL), GATHERERS(Stage.TRIBE, Path.MIDDLE), WATCHTOWERS(Stage.TRIBE, Path.AGGRESSIVE),
    /** Civilization. */
    GOODWILL(Stage.CIVILIZATION, Path.PEACEFUL), HAGGLER(Stage.CIVILIZATION, Path.MIDDLE), DREAD(Stage.CIVILIZATION, Path.AGGRESSIVE);

    public final String stage;
    public final Path path;

    StagePower(String stage, Path path) {
        this.stage = stage;
        this.path = path;
    }

    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    // ---- their numbers ----
    /** Mend: hull a still ship gets back each second, in hundredths of its whole. */
    public static final int MEND_PER_SECOND = 1;
    /** Mend waits this long after the last hit. */
    public static final int MEND_QUIET_SECONDS = 10;
    /** Charge: a sunlit tank fills this many times as fast. */
    public static final int CHARGE_TIMES = 2;
    /** First strike: the first hit on something that isn't fighting yet does this much more. */
    public static final float FIRST_STRIKE_TIMES = 1.5f;
    /** Deep bay: more bay slots, enough for one more small specimen. */
    public static final int DEEP_BAY_SLOTS = SpecimenRules.SMALL;
    /** Claws: more damage on foot. */
    public static final float CLAWS_DAMAGE = 2;
    /** Feast: more cheer in each of the town's colonies. */
    public static final int FEAST_CHEER = 1;
    /** Gatherers: more lots of spice a day from each colony, in percent. */
    public static final int GATHERERS_PERCENT = 20;
    /** Watchtowers: each colony's turrets count as this many more. */
    public static final int WATCHTOWERS_MORE = 1;
    /** Goodwill: gifts to empires count this much more, in percent. */
    public static final int GOODWILL_PERCENT = 25;
    /** Haggler: more for the spice a town's colonies sell along their routes, in percent. */
    public static final int HAGGLER_PERCENT = 10;
    /** Dread: war parties sent against the town are this many smaller, never below one. */
    public static final int DREAD_FEWER = 1;

    /** The power one stage's path gives; empty for no mark. */
    public static Optional<StagePower> of(String stage, Path path) {
        for (StagePower p : values()) if (p.stage.equals(stage) && p.path == path) return Optional.of(p);
        return Optional.empty();
    }

    /** The four held, one for each stage in the order of {@link Philosophy#STAGES}; empty where that stage left no mark. */
    public static List<Optional<StagePower>> of(List<Path> paths) {
        List<Optional<StagePower>> out = new ArrayList<>();
        for (int i = 0; i < Philosophy.STAGES.size(); i++) out.add(of(Philosophy.STAGES.get(i), i < paths.size() ? paths.get(i) : Path.NONE));
        return out;
    }

    public static boolean holds(List<Path> paths, StagePower power) {
        return of(paths).stream().anyMatch(p -> p.filter(x -> x == power).isPresent());
    }

    /** A colony's spice a day with Gatherers, rounded down but never less than without. */
    public static int gathered(int lots, boolean gatherers) {
        return gatherers ? lots + lots * GATHERERS_PERCENT / 100 : lots;
    }

    /** What a colony's route is paid for a lot with Haggler. Only for what colonies make, so nothing bought is sold back at a profit. */
    public static int haggled(int price, boolean selling, boolean haggler) {
        if (!haggler || !selling) return price;
        return price + Math.max(1, price * HAGGLER_PERCENT / 100);
    }

    /** A war party's size against a town with Dread. */
    public static int party(int size, boolean dread) {
        return dread ? Math.max(1, size - DREAD_FEWER) : size;
    }
}
