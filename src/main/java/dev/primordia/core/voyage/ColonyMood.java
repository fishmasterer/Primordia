package dev.primordia.core.voyage;

import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.mood.MoodValue;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.civ.mood.TownMood.Row;
import dev.primordia.core.civ.mood.TownMood.Source;

import java.util.List;

/**
 * How a colony's people feel: a town's mood ({@link TownMood}), 0 to 100 with 50 as neutral, with the same words and pips and
 * fewer causes: its building links, what entertains it, and the land, which stands where a town has its decorations. It
 * moves a little at each dawn, as a town's does, and a colony works at the speed a town in that mood does. Pure.
 */
public final class ColonyMood {
    private ColonyMood() {}

    /** Mood for each level of the planet. */
    public static final int LAND = 5;
    /** What a colony makes when it is Angry. The other words work at a town's speeds ({@link TownMood.Band#work}). */
    public static final double ANGRY_MAKES = 0.5;
    /** The least a mood moves at a dawn, so that it gets where it is heading. */
    static final double LEAST_STEP = 1;

    /** The middle. */
    public static double middle() {
        return MoodValue.NEUTRAL.get();
    }

    /** A new colony's, and one's from before colonies had a mood: the middle, or higher if it has reason to be. */
    public static double first(List<Row> rows) {
        return Math.max(middle(), TownMood.target(rows));
    }

    /**
     * What makes the mood, in a town's order.
     *
     * @param governor the loyalty the hero who governs brings
     * @param feasts   happy points from the Pleasing Performance stage power
     */
    public static List<Row> rows(Outpost o, TerraRules.Stage stage, int governor, int feasts) {
        int glad = ColonyRules.beside(o, TownBuilding.TEMPLE, TownBuilding.HOUSE),
                sad = ColonyRules.beside(o, TownBuilding.TEMPLE, TownBuilding.WORKSHOP) + o.count(TownBuilding.WORKSHOP);
        int temples = o.count(TownBuilding.TEMPLE), need = (int) (ColonyRules.colonists(o) / MoodValue.LEISURE_CITIZENS.get());
        double fun = (temples < need ? temples - need : temples) * MoodValue.LEISURE_EACH.get() + governor + feasts * MoodValue.FACE.get();
        return List.of(row(Source.LINKS, (glad - sad) * MoodValue.FACE.get(), -MoodValue.LINKS_MOST.get(), MoodValue.LINKS_MOST.get(), glad, sad),
                row(Source.LEISURE, fun, MoodValue.LEISURE_LEAST.get(), MoodValue.LEISURE_MOST.get(), temples, need),
                row(Source.CIVIC, stage.ordinal() * LAND, 0, MoodValue.CIVIC_MOST.get(), stage.ordinal(), TerraRules.Stage.LIVING.ordinal()));
    }

    private static Row row(Source source, double value, double least, double most, int have, int need) {
        return new Row(source, (int) Math.round(Math.clamp(value, least, most)), have, need);
    }

    /** The mood after a dawn: a fifth of the way to where it is heading, and never less than a point until it is there. */
    public static double dawn(double mood, List<Row> rows) {
        double way = TownMood.target(rows) - mood, step = Math.max(LEAST_STEP, Math.abs(way) * MoodValue.APPROACH.get());
        return mood + Math.signum(way) * Math.min(Math.abs(way), step);
    }

    /** Whether they are unhappy enough to work slower. */
    public static boolean unhappy(double mood) {
        return mood < middle();
    }

    /** How fast they work, as a share of a content colony. */
    public static double work(double mood) {
        TownMood.Band b = TownMood.band(mood);
        return b == TownMood.Band.ANGRY ? ANGRY_MAKES : b.work();
    }

    /** What a colony in this mood makes of what a content one would. */
    static int made(double mood, int made) {
        return (int) Math.round(made * work(mood));
    }
}
