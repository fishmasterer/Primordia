package dev.primordia.core.people;

import dev.primordia.core.companion.EvadeRules;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.part.Stats;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.social.Display;
import dev.primordia.core.social.Reputation.Band;
import dev.primordia.core.social.Taste;
import dev.primordia.core.wild.spawn.Niche.Rhythm;

import java.util.List;
import java.util.Set;

/**
 * Minecraft's villagers as a people ({@code docs/villagers.md}): a herd, awake by day, who respect whoever stands their ground. What
 * they think of a player stays Minecraft's own number; here it only gets its band, and what a body adds to it. Pure rules;
 * {@code neoforge/vanilla/VillagerPeople} acts on them.
 */
public final class Villagers {
    private Villagers() {}

    /** A grown villager: Minecraft's 20 health, and it lives on what its fields give. */
    public static final People.Body BODY = new People.Body(Diet.HERBIVORE, new Stats(20, 0.25, 0, 0, 16, 0.42), Set.of(), true);
    /** The food stands for any villager's: each place has its own ({@link #food}). Nobody asks villagers for displays, so the rest is never shown. */
    public static final People PEOPLE = People.of(BODY, Dwelling.LAND, new Taste(List.of(Display.CALL, Display.DANCE), Display.FLARE, 0, "minecraft:bread"));

    /** How far the villagers of one place reach, how near a player is told how they stand, and from where a villager makes out a body. */
    public static final double PLACE = 48, NEAR = 32, SEES = 16;

    /** Whether they are up and about: villagers go to bed at 12000. */
    public static boolean awake(long dayTime) {
        return PEOPLE.waking() == Rhythm.DIURNAL && Math.floorMod(dayTime, DAY) < 12_000;
    }

    private static final long DAY = 24_000;

    // ---- their food -----------------------------------------------------------------------------------------------

    /**
     * What the villagers of a land like best: its crop.
     *
     * @param land Minecraft's own sorting of biomes for villagers: {@code plains}, {@code desert} (badlands too), {@code savanna},
     *             {@code snow}, {@code taiga}, {@code swamp} or {@code jungle}. Any other counts as plains
     */
    public static String food(String land) {
        return switch (land) {
            case "desert" -> "minecraft:beetroot";
            case "snow", "taiga" -> "minecraft:potato";
            case "swamp", "jungle" -> "minecraft:carrot";
            default -> "minecraft:bread";
        };
    }

    // ---- standing -------------------------------------------------------------------------------------------------

    /**
     * Where the bands begin on Minecraft's number. At -100 a villager's golem turns on the player, a blow is -25, a murder seen -125, and
     * without curing anybody the most there is to have is 50: 25 from trading and 25 from small kindnesses, both fading by the day.
     */
    public static final int HOSTILE = -100, FRIENDLY = 15, ALLIED = 40;

    /** The band of one villager's number, or of the average of a place. */
    public static Band band(double standing) {
        if (standing <= HOSTILE) return Band.HOSTILE;
        if (standing < 0) return Band.WARY;
        if (standing < FRIENDLY) return Band.NEUTRAL;
        return standing < ALLIED ? Band.FRIENDLY : Band.ALLIED;
    }

    /** How many villagers there have to be before they can teach anything, or be watched over. */
    public static final int A_FEW = 3;

    // ---- what a body adds to it -----------------------------------------------------------------------------------

    /** What seeing a hunter costs, once: as much as a blow (minor negative gossip), which Minecraft forgets in two days. */
    public static final int FEAR = 25;
    /** How many players a villager remembers having sized up. */
    public static final int JUDGED = 8;

    /** Whether a villager fears this body: it is prey to it alone. */
    public static boolean fears(Diet diet, double health) {
        return Chain.prey(diet, health, 1, BODY.diet(), BODY.stats().health());
    }

    /** Whether it shows in their standing: never on top of what they hold against a player already. */
    public static boolean judges(Diet diet, double health, int standing) { return standing >= 0 && fears(diet, health); }

    /** A gift of their food (minor positive gossip), and how many a villager takes in a day. */
    public static final int GIFT = 2, GIFTS_A_DAY = 4;

    public static boolean takesGift(int givenToday) { return givenToday < GIFTS_A_DAY; }

    /** A night watched over (minor positive gossip, for each villager there). */
    public static final int WATCHED = 5;

    // ---- the herd -------------------------------------------------------------------------------------------------

    /** How long after one alarm a player can cause the next at the same place, and how long golems stand in the way. */
    public static final int ALARM_REST = 2 * 60 * 20, GUARD_TICKS = 20 * 20;
    /** How long a player has to have been gone to be told again how a place stands. */
    public static final int GONE_TICKS = 5 * 60 * 20;

    /** Whether these villagers run from a body. */
    public static boolean runs(double standing, long dayTime) { return standing < 0 && awake(dayTime); }

    // ---- standing your ground ------------------------------------------------------------------------------------

    /** Three shoves, the first a second after the golem is asked, two seconds apart; then a second and a half to come to rest. */
    public static final int SHOVES = 3, FIRST_SHOVE = 20, SHOVE_EVERY = 40, SETTLES = 30;
    /** A knockback's strength that moves a human-sized body without any resistance about three blocks over flat ground. */
    public static final double SHOVE = 0.56;
    /** How much ground a player may give to the three shoves together. Ground walked back afterwards doesn't count. */
    public static final double HELD = 4;
    /** What it is worth with every villager there: minor positive gossip, and at most this much of their minor negative gossip forgotten. */
    public static final int HELD_GOSSIP = 25, HELD_FORGETS = 25;

    /** The shove (0 to 2) that falls so many ticks into the contest, or -1. */
    public static int shoveAt(long ticks) {
        long n = ticks - FIRST_SHOVE;
        return n >= 0 && n % SHOVE_EVERY == 0 && n / SHOVE_EVERY < SHOVES ? (int) (n / SHOVE_EVERY) : -1;
    }

    /** When it is decided, in ticks from the start. */
    public static final int DECIDED = FIRST_SHOVE + (SHOVES - 1) * SHOVE_EVERY + SETTLES;

    /** How hard a shove is before the body's own resistance to knockback, which Minecraft takes off. */
    public static double shove(boolean bracing) { return bracing ? SHOVE * EvadeRules.HALVED : SHOVE; }

    /** How far a body has gone the way it was shoved, from where the shove found it. Going the other way is no ground given. */
    public static double given(double dx, double dz, double wayX, double wayZ) {
        double len = Math.sqrt(wayX * wayX + wayZ * wayZ);
        return len < 1e-6 ? Math.sqrt(dx * dx + dz * dz) : Math.max(0, (dx * wayX + dz * wayZ) / len);
    }

    /** Whether a body kept its ground: by the farthest each shove took it, added up. */
    public static boolean held(double given) { return given <= HELD; }

    /** Only the Wary put a player to it: nobody else has anything to settle, and the Hostile fight. */
    public static boolean offers(double standing) { return band(standing) == Band.WARY; }

    /** How much of a villager's minor negative gossip is forgotten, with its standing after the good word: what is missing to Neutral. */
    public static int forgets(int standing) { return Math.max(0, Math.min(HELD_FORGETS, -standing)); }

    // ---- a night watched over -----------------------------------------------------------------------------------

    /** When the night that counts begins and ends. */
    public static final int DUSK = 13_000, DAWN = 23_000;
    /** The longest step of the clock between two looks: one who sleeps, leaves the game or moves the time on hasn't watched. */
    public static final int LOOK = 100;

    /** One player's night beside villagers, from dusk to dawn without a break. */
    public static final class NightWatch {
        private boolean on;
        private long last = Long.MIN_VALUE / 2, lostOn = -1;

        /** Call every second or so. Returns whether the night is over and was watched to its end. */
        public boolean look(long dayTime, int villagers) {
            long time = Math.floorMod(dayTime, DAY);
            boolean follows = dayTime >= last && dayTime - last <= LOOK;
            last = dayTime;
            if (!follows || villagers < A_FEW) on = false;
            if (on && time >= DAWN) {
                on = false;
                return true;
            }
            if (time >= DUSK && time < DUSK + LOOK && villagers >= A_FEW && lostOn != Math.floorDiv(dayTime, DAY)) on = true;
            return false;
        }

        /** A monster killed a villager there: this night is lost. */
        public void lost(long dayTime) {
            on = false;
            lostOn = Math.floorDiv(dayTime, DAY);
        }

        public boolean on() { return on; }
    }
}
