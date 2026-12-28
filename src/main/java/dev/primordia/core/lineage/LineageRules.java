package dev.primordia.core.lineage;

import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.tidepool.FoodLog;

import java.util.List;
import java.util.Optional;

/**
 * Lineage marks (0.17): every stage ends with one mark, earned by how it was played. A mark gives one small effect
 * in the next stage only (nothing stacks, after the Spore complaint that carried-over perks broke balance) and
 * then stays on the Lineage page as history. Pure rules, so the core tests can check them.
 */
public final class LineageRules {
    private LineageRules() {}

    /** One mark, the stage that earns it, and what it does in the stage after. */
    public enum Mark {
        GRAZER(Stage.TIDE_POOL, "Grazer", "Wild plant-eating species start at +" + LineageRules.GRAZER_STANDING + " standing"),
        STALKER(Stage.TIDE_POOL, "Stalker", "Lunge cools down " + Math.round((1 - LineageRules.STALKER_LUNGE_COOLDOWN) * 100) + "% faster"),
        FORAGER(Stage.TIDE_POOL, "Forager", "A new biome pays " + LineageRules.FORAGER_BIOME_DNA + " DNA"),
        LANDBORN(Stage.TIDE_POOL, "Landborn", "Fossils pay " + Math.round((LineageRules.LANDBORN_FOSSIL - 1) * 100) + "% more DNA"),
        KINDRED(Stage.CREATURE, "Kindred", "Hatching kin costs less food"),
        HUNTER(Stage.CREATURE, "Hunter", "Hunters bring home more food"),
        ADAPTIVE(Stage.CREATURE, "Adaptive", "Builders work faster"),
        FRIENDLY(Stage.TRIBE, "Welcoming", "Influence wins cities " + LineageRules.TOWN_MARK_PERCENT + "% faster"),
        INDUSTRIOUS(Stage.TRIBE, "Industrious", "Town Chests take in " + LineageRules.TOWN_MARK_PERCENT + "% more a day"),
        AGGRESSIVE(Stage.TRIBE, "Aggressive", "Sieges take a city's square " + LineageRules.TOWN_MARK_PERCENT + "% faster"),
        // Civilization's say what the stage power of the same path will do in Space (core/voyage/StagePower): nothing on top of it.
        UNITER(Stage.CIVILIZATION, "Uniter", "Your town's planets fall sick a third as often"),
        BROKER(Stage.CIVILIZATION, "Broker", "Your colonies make half as much spice again"),
        VICTOR(Stage.CIVILIZATION, "Victor", "Your colonies are raided a third as often"),
        /** No city won, or as many one way as another. */
        SETTLER(Stage.CIVILIZATION, "Settler", "An attribute point and a focus point to place as you like"),
        /** Voyage's mark: you rekindled the Kiln. Its effect is the Starseed, which works on any world. */
        KINDLER(Stage.VOYAGE, "Kindler", "The Starseed hatches your next generation in any water, on any world");

        public final String stage, displayName, effect;

        Mark(String stage, String displayName, String effect) {
            this.stage = stage;
            this.displayName = displayName;
            this.effect = effect;
        }

        public static Optional<Mark> parse(String s) {
            for (Mark m : values()) if (m.name().equalsIgnoreCase(s)) return Optional.of(m);
            return Optional.empty();
        }
    }

    /** Standing a Grazer starts with each wild plant-eating species it meets. */
    public static final int GRAZER_STANDING = 10;
    /** A Stalker's lunge cooldown, as a share of the normal one. */
    public static final double STALKER_LUNGE_COOLDOWN = 0.9;
    /** DNA a Forager gets for a new biome (normally {@code DnaRewards.NEW_BIOME}, 15). */
    public static final int FORAGER_BIOME_DNA = 18;
    /** A Landborn's fossil DNA multiplier. */
    public static final double LANDBORN_FOSSIL = 1.1;
    /**
     * How much a Tribe mark speeds its own route in Civilization (Fable's review, step 1: the three Tribe marks
     * differ, the way the Creature marks do in Tribe). A town's style is its tribe's mark, so the town carries it.
     */
    public static final int TOWN_MARK_PERCENT = 25;
    public static final double TOWN_MARK = 1 + TOWN_MARK_PERCENT / 100.0;

    /** The Tribe mark a town carries, from its style (the style is set from the same card as the mark). */
    public static Mark townMark(dev.primordia.core.civ.TownStyle style) {
        return switch (style) {
            case HEARTHBOUND -> Mark.FRIENDLY;
            case MARTIAL -> Mark.AGGRESSIVE;
            case MERCANTILE -> Mark.INDUSTRIOUS;
        };
    }

    /** The Tide Pool mark from what the Spawnling ate: 65% or more of one kind, or a mix. */
    public static Mark tidePool(FoodLog food) {
        int total = food.plant() + food.meat();
        if (total == 0) return Mark.FORAGER;
        if (food.plant() >= FoodLog.MOSTLY * total) return Mark.GRAZER;
        if (food.meat() >= FoodLog.MOSTLY * total) return Mark.STALKER;
        return Mark.FORAGER;
    }

    /** The Creature mark is the play style (its lean decides it, as it already did). */
    public static Mark creature(StageGoals.Style style) {
        return switch (style) {
            case KINDRED -> Mark.KINDRED;
            case HUNTER -> Mark.HUNTER;
            default -> Mark.ADAPTIVE;
        };
    }

    /** The Tribe mark is the card of the route that won the rivals (by its name: Friendly, Industrious, Aggressive). */
    public static Optional<Mark> tribe(String cardName) {
        return Mark.parse(cardName).filter(m -> Stage.TRIBE.equals(m.stage));
    }

    /** The Civilization mark is the way most of the town's cities were won ({@code Philosophy.civilization}). */
    public static Mark civilization(Path path) {
        return switch (path) {
            case PEACEFUL -> Mark.UNITER;
            case MIDDLE -> Mark.BROKER;
            case AGGRESSIVE -> Mark.VICTOR;
            case NONE -> Mark.SETTLER;
        };
    }

    /** The detail line for a Civilization row, such as "9 cities, most won by trade"; the town itself is not one of them. */
    public static String civilizationDetail(int cities, Path path) {
        if (cities == 0) return "No other city won";
        if (cities == 1) return "1 city" + (path == Path.NONE ? "" : ", won by " + way(path));
        return cities + " cities, " + (path == Path.NONE ? "no one way more than another" : "most won by " + way(path));
    }

    private static String way(Path path) {
        return switch (path) {
            case PEACEFUL -> "influence";
            case MIDDLE -> "trade";
            default -> "force";
        };
    }

    /** The detail line for a Tide Pool row, such as "140 plants, 22 meat". */
    public static String tidePoolDetail(FoodLog food) {
        return food.plant() + " plants, " + food.meat() + " meat";
    }

    /** The detail line for a Creature row, such as "31 befriended, 9 hunted". */
    public static String creatureDetail(int socialActs, int predatorActs) {
        return socialActs + " friendly acts, " + predatorActs + " hunts";
    }

    /** One finished stage. {@code day} is -1 where it isn't known: the mark came to a world that was past the stage. */
    public record Row(String stage, Mark mark, String detail, long day, int generation) {}

    /**
     * The mark whose effect is live in {@code currentStage}: the one earned in the stage just before it. In the
     * Creature stage a player who never swam in the Tide Pool is Landborn.
     */
    public static Optional<Mark> active(List<Row> rows, String currentStage) {
        String before = previous(currentStage);
        if (before == null) return Optional.empty();
        for (Row r : rows) if (r.stage().equals(before)) return Optional.of(r.mark());
        return Stage.CREATURE.equals(currentStage) ? Optional.of(Mark.LANDBORN) : Optional.empty();
    }

    static String previous(String stage) {
        return switch (stage) {
            case Stage.CREATURE -> Stage.TIDE_POOL;
            case Stage.TRIBE -> Stage.CREATURE;
            case Stage.CIVILIZATION -> Stage.TRIBE;
            default -> null;
        };
    }

    /** Adds a row for a stage unless that stage already has one (the first finish is the one history keeps). */
    public static List<Row> add(List<Row> rows, Row row) {
        if (rows.stream().anyMatch(r -> r.stage().equals(row.stage()))) return rows;
        var out = new java.util.ArrayList<>(rows);
        out.add(row);
        return List.copyOf(out);
    }
}
