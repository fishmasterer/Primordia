package dev.primordia.core.voyage;

import dev.primordia.core.lineage.Path;
import dev.primordia.core.stage.Stage;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A small power each earlier stage leaves the captain, by the path they took in it: Spore's consequence abilities, one
 * for each stage and path, on Spore's own stage and path (Spore parity D1b). Each does what Spore's does; a few carry an
 * extra of ours beside it, named in its javadoc. Twelve in all, four held, one for each stage. Passive. Settled with the
 * {@link Philosophy} from the same four paths, so a world already in Voyage has them from the paths it kept. A stage
 * with no mark leaves a blank. Pure; the game side reads {@link #of} where each one acts.
 *
 * <p>Spore's numbers marked "file" are from its {@code spacesuperpowers.prop}; the rest are from how Spore plays.
 */
public enum StagePower {
    // Tide Pool (Spore's Cell: herbivore, omnivore, carnivore)
    /** Social Suave: friendly tools cost less energy. Ours beside it: Mend, a still ship patches itself. */
    SOCIAL_SUAVE(Stage.TIDE_POOL, Path.PEACEFUL),
    /** Gentle Generalist: energy bought at a yard costs less. Ours beside it: Charge, a sunlit tank fills faster. */
    GENTLE_GENERALIST(Stage.TIDE_POOL, Path.MIDDLE),
    /** Power Monger (file: energy x1.5): every tool costs two thirds of its energy, so a tank goes half as far again. Ours beside it: First Strike. */
    POWER_MONGER(Stage.TIDE_POOL, Path.AGGRESSIVE),
    // Creature (Spore's social, adaptable, predator)
    /** Gracious Greeting: an empire's first words with the town count double. Ours beside it: Kindred, wild creatures are calm on a first landing. */
    GRACIOUS_GREETING(Stage.CREATURE, Path.PEACEFUL),
    /** Speed Demon (file: interstellar speed x2): a warp spools and travels in half the time. Never flight in a world. Ours beside it: Deep Bay. */
    SPEED_DEMON(Stage.CREATURE, Path.MIDDLE),
    /** Prime Specimen (file: health x1.5): the ship's hull. Ours beside it: Claws, more damage on foot. */
    PRIME_SPECIMEN(Stage.CREATURE, Path.AGGRESSIVE),
    // Tribe (Spore's social, industrious, aggressive)
    /** Pleasing Performance: the town's colonies are happier. */
    PLEASING_PERFORMANCE(Stage.TRIBE, Path.PEACEFUL),
    /** Colony Craze (file: colony tool price x0.8): a colony founded gives back one iron ingot of its kit's six. */
    COLONY_CRAZE(Stage.TRIBE, Path.MIDDLE),
    /** Arms Dealer: weapon (Hardpoint) licences cost less. Ours beside it: Watchtowers, stronger colony turrets. */
    ARMS_DEALER(Stage.TRIBE, Path.AGGRESSIVE),
    // Civilization (Spore's religious, economic, military)
    /** Green Keeper (file: eco-disasters x3 rarer): the town's planets fall sick a third as often. Ours beside it: Goodwill, gifts count more. */
    GREEN_KEEPER(Stage.CIVILIZATION, Path.PEACEFUL),
    /** Spice Savant (file: spice x1.5): colonies make half as much spice again. Ours beside it: Haggler, routes sell for more. */
    SPICE_SAVANT(Stage.CIVILIZATION, Path.MIDDLE),
    /** Pirates-B-Gone (file: pirate attacks x3 rarer): raids on the town's colonies come a third as often. Ours beside it: Dread, smaller war parties. */
    PIRATES_B_GONE(Stage.CIVILIZATION, Path.AGGRESSIVE);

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
    /** Social Suave: a friendly tool's energy, in percent. */
    public static final int SUAVE_PERCENT = 80;
    /** Gentle Generalist: a yard's price for energy, in percent. */
    public static final int GENERALIST_PERCENT = 80;
    /** Power Monger: every tool's energy, in percent (Spore's tank x1.5, as uses). */
    public static final int MONGER_PERCENT = 67;
    /** Gracious Greeting: how much a first greeting counts. */
    public static final int GREETING_TIMES = 2;
    /** Speed Demon: warps are this many times as quick. */
    public static final int SPEED_TIMES = 2;
    /** Prime Specimen: hull, in percent. */
    public static final int SPECIMEN_PERCENT = 150;
    /** Pleasing Performance: happy points in each of the town's colonies ({@link ColonyMood#rows}). */
    public static final int PERFORMANCE_CHEER = 1;
    /** Colony Craze: iron ingots a founding gives back. */
    public static final int CRAZE_IRON = 1;
    /** Arms Dealer: a Hardpoint licence's price, in percent. */
    public static final int ARMS_PERCENT = 80;
    /** Green Keeper and Pirates-B-Gone: how many times rarer. */
    public static final int RARER = 3;
    /** Spice Savant: spice a colony makes, in percent. */
    public static final int SAVANT_PERCENT = 150;

    // ours, beside Spore's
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

    /** A colony's spice a day with Spice Savant, rounded down but never less than without. */
    public static int gathered(int lots, boolean savant) {
        return savant ? lots * SAVANT_PERCENT / 100 : lots;
    }

    /** A tool's energy, in hundredths, with Power Monger and (for a friendly tool) Social Suave; never below one hundredth. */
    public static int energy(int hundredths, boolean friendly, boolean monger, boolean suave) {
        long e = hundredths;
        if (monger) e = e * MONGER_PERCENT / 100;
        if (friendly && suave) e = e * SUAVE_PERCENT / 100;
        return hundredths <= 0 ? hundredths : (int) Math.max(1, e);
    }

    /** A price in percent, rounded up, never below one. */
    public static int price(int price, int percent) {
        return price <= 0 ? price : Math.max(1, (price * percent + 99) / 100);
    }

    /** Ticks of a warp's spool or trip with Speed Demon. */
    public static int warp(int ticks, boolean demon) {
        return demon ? Math.max(1, ticks / SPEED_TIMES) : ticks;
    }

    /** A gift's worth with Goodwill. */
    public static double gift(double worth, boolean goodwill) {
        return goodwill ? worth * (100 + GOODWILL_PERCENT) / 100 : worth;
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
