package dev.primordia.core.people;

import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.part.Stats;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.social.Display;
import dev.primordia.core.social.Reputation;
import dev.primordia.core.social.Reputation.Band;
import dev.primordia.core.social.Taste;
import dev.primordia.core.wild.FoodChain;

import java.util.List;
import java.util.Set;

/**
 * Minecraft's pillagers as a people ({@code docs/pillagers.md}): the same kind as its villagers, and its hunting side. They respect
 * whoever beats their leader alone. Standing with them is one number for each player, on the mod's own -100 to +100: where a body starts,
 * and what the player has earned. Pure rules; {@code neoforge/vanilla/PillagerPeople} acts on them.
 */
public final class Pillagers {
    private Pillagers() {}

    /** A pillager: Minecraft's 24 health and the 5 of its blow, and it lives by hunting. */
    public static final People.Body BODY = new People.Body(Diet.CARNIVORE, new Stats(24, 0.35, 5, 0, 32, 0.42), Set.of(), true);
    /** The food stands for any raw meat. Nobody asks pillagers for displays, so the rest is never shown. */
    public static final People PEOPLE = People.of(BODY, Dwelling.LAND, new Taste(List.of(Display.FLARE, Display.CALL), Display.DANCE, 0, "minecraft:beef"));

    private static final Set<String> KINDS = Set.of("minecraft:pillager", "minecraft:vindicator", "minecraft:evoker", "minecraft:illusioner", "minecraft:ravager");
    private static final String WITCH = "minecraft:witch";

    /** Whether this entity type is of theirs. A witch is only in their company: by herself she is a monster like any other. */
    public static boolean isOne(String id, boolean inCompany) { return KINDS.contains(id) || WITCH.equals(id) && inCompany; }

    /** How far apart those of one patrol stand at most, how far a witch's company does, and from where they make out a body and mind it. */
    public static final double PATROL = 32, COMPANY = 16, WATCHES = 16;
    /** How many there have to be before they can teach anything: the smallest patrol Minecraft sends. */
    public static final int A_FEW = 2;
    /** How long a player has to have been gone to be told again how they stand. */
    public static final int GONE_TICKS = 5 * 60 * 20;

    // ---- where a body starts ------------------------------------------------------------------------------------

    /**
     * For how many a patrol counts when it weighs a body. A body has 60 health at most, and two hunters take on 72 together, so with more
     * than one no body would ever be too much for them.
     */
    public static final int ALLOWANCE = 1;

    /** Whether they would bring this body down. */
    public static boolean bringsDown(double health) { return FoodChain.takesOn(BODY.stats().health(), ALLOWANCE, health); }

    /** What a body is to them. */
    public enum Sees {
        /** Something to hunt: Hostile, as Minecraft has it. */
        PREY(-60),
        /** Too big to bring down, and nothing more: Wary, and two fights begun from Hostile. */
        BIG(-45),
        /** A meat-eater too big to bring down. */
        RIVAL(-30);

        public final int start;

        Sees(int start) { this.start = start; }
    }

    public static Sees sees(Diet diet, double health) { return bringsDown(health) ? Sees.PREY : diet == Diet.CARNIVORE ? Sees.RIVAL : Sees.BIG; }

    // ---- standing -------------------------------------------------------------------------------------------------

    /** Standing is where a body starts and what its player earned, so growing up changes it even after they have met. */
    public static int standing(Sees body, int earned) { return Reputation.clamp(body.start + earned); }

    /** What a player has earned after standing moves by {@code by}. Nothing is counted past either end. */
    public static int earn(Sees body, int earned, int by) { return standing(body, standing(body, earned) + by - body.start) - body.start; }

    /** How much of what they hold against a player is forgotten in a day played. What they think well of is kept. */
    public static final int FORGETS = 5;

    public static int faded(int earned, long days) { return earned >= 0 || days <= 0 ? earned : (int) Math.min(0, earned + FORGETS * Math.min(days, 1000)); }

    /** The band shown and gone by: a friend of the villagers is Wary at best, whatever else they earned. */
    public static Band band(int standing, boolean villagersFriend) {
        Band own = Reputation.band(standing);
        return villagersFriend && own.ordinal() > Band.WARY.ordinal() ? Band.WARY : own;
    }

    /** What the first blow of a fight costs, and each killing. */
    public static final int HIT = Reputation.HIT, KILL = Reputation.KILL, KILL_CAPTAIN = Reputation.KILL_ALPHA;

    /** A gift of raw meat, and how many they take from one player in a day. */
    public static final int GIFT = Reputation.GIFT, GIFTS_A_DAY = 4;

    public static boolean takesGift(int givenToday) { return givenToday < GIFTS_A_DAY; }

    // ---- holding back ---------------------------------------------------------------------------------------------

    /** They let a player come this near, and step back from one who comes nearer. The captain stays where he is. */
    public static final double KEEPS_OFF = 6;
    /** Nearer to their captain than this, or inside their tower, a player has this long to leave. */
    public static final double CLOSE = 4;
    public static final int WARNING = 3 * 20;
    /** How long they are after a player they lost sight of. */
    public static final int ANGER = 30 * 20;

    // ---- the captain's fight --------------------------------------------------------------------------------------

    /** Who is down to this share of their health has lost: the captain yields, and the player is let go. Nobody dies of it. */
    public static final double YIELDS = 0.25;
    /** A player needs this share of their health to begin. */
    public static final double FIT = 0.5;
    /** Further from the captain than this a player has fled, and after this long nobody has won. */
    public static final double FLED = 24;
    public static final int LONGEST = 2 * 60 * 20;
    /** Afterwards they leave each other alone for this long, whatever was still in the air. */
    public static final int TRUCE = 5 * 20;
    /** What winning is worth. It is one band up in any case, and never two. */
    public static final int WIN = 25;

    /** Only the Wary and the Neutral put a player to it. */
    public static boolean offers(Band band) { return band == Band.WARY || band == Band.NEUTRAL; }

    /** How far standing goes up for beating the captain. */
    public static int won(int standing) {
        Band now = Reputation.band(standing);
        if (now == Band.ALLIED) return 0;
        return Math.max(WIN, Band.values()[now.ordinal() + 1].floor() - standing);
    }

    /** How much of a blow lands in the captain's fight: none that would take either below where they have lost. */
    public static double lands(double damage, double health, double maxHealth) { return Math.max(0, Math.min(damage, health - YIELDS * maxHealth)); }

    public static boolean beaten(double health, double maxHealth) { return health <= YIELDS * maxHealth + 1e-3; }

    // ---- frightened off -------------------------------------------------------------------------------------------

    /** How long they run, and how far off they stop. */
    public static final int RUNS = 30 * 20;
    public static final double RUNS_TO = 48;
    /** How far off they then set out for, as far as any patrol of Minecraft's. */
    public static final int LEAVES = 500;
}
