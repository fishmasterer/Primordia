package dev.primordia.core.companion;

import dev.primordia.core.job.JobCatalogue;

import dev.primordia.core.nest.NestRoles;
import dev.primordia.core.sim.Roles;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Field skills (Nest system design, "On the road"): what a creature in your pack does for you by itself, from the one
 * role its body is best at. It needs {@link #PIPS} work pips there; three pips or being Seasoned makes it strong. They
 * are small on purpose and never earn DNA. The world side is {@code nest/PackSkills}.
 */
public final class FieldSkills {
    private FieldSkills() {}

    /** The fewest pips in its best role that give a creature a field skill, and the pips that make it strong. */
    public static final int PIPS = 2, STRONG_PIPS = 3;
    /** A field skill works this close to the owner (blocks). */
    public static final double REACH = 16;

    // ---- healer ------------------------------------------------------------------------------------------------
    /** Health one pulse mends, how often it comes, how near the hurt one must be, and how long that one must have gone without a blow. */
    public static final float MENDS = 1;
    public static final int MEND_TICKS = 80, MEND_TICKS_STRONG = 60, REST_TICKS = 80;
    public static final double MEND_REACH = 8;

    // ---- guard -------------------------------------------------------------------------------------------------
    /** How long it holds an attacker's attention, how often, and from how far. Bosses look away for half as long. */
    public static final int DRAW_TICKS = 60, DRAW_TICKS_STRONG = 100, DRAW_EVERY = 240;
    public static final double DRAW_REACH = 10;

    // ---- hunter ------------------------------------------------------------------------------------------------
    /** Its damage on the creature the owner struck first, which stays first until it dies or goes unhurt this long. */
    public static final double MARKED = 1.15, MARKED_STRONG = 1.25;
    public static final int MARK_TICKS = 200;

    // ---- scout -------------------------------------------------------------------------------------------------
    /** How often it marks something, for how long it glows, and how far it sees creatures and Fossils. */
    public static final int SPOT_EVERY = 1200, SPOT_EVERY_STRONG = 800, SPOT_TICKS = 120;
    public static final double SPOT_REACH = 32;
    public static final int FOSSIL_REACH = 10;

    // ---- gatherer ----------------------------------------------------------------------------------------------
    /** How often it finds food, and how far it must have come since the last find. */
    public static final int FIND_EVERY = 2400, FIND_EVERY_STRONG = 1600;
    public static final double FIND_TRAVEL = 48;

    // ---- hauler ------------------------------------------------------------------------------------------------
    /** How near the owner it picks up drops, how many it carries, and how long they must have lain there. */
    public static final double PICK_REACH = 6, PICK_REACH_STRONG = 9;
    public static final int LOAD = 64, LOAD_STRONG = 128, LAIN_TICKS = 40;

    // ---- builder -----------------------------------------------------------------------------------------------
    /** How much faster a Fossil digs out near it. */
    public static final double DIG = 1.5, DIG_STRONG = 2.0, DIG_REACH = 8;

    // Vanilla gameplay ties (second vanilla audit, findings 19 to 21), each with its balance guard.
    /** A Builder's help mining stone and ores: 10%, under Haste I's 20%, and none while the owner has Haste. */
    public static final double MINE = 1.10;
    /** A Gatherer harvests one ripe crop this often, in ticks, within this many blocks of its owner, on the owner's land. */
    public static final int FARM_EVERY = 40;
    public static final int FARM_REACH = 6;
    /** A Scout marks a creeper after its owner within this many blocks, and waits this long, in ticks, before the next. */
    public static final double CREEPER_REACH = 16;
    public static final int CREEPER_EVERY = 200;

    /** The field skill of a creature: its role ("" for none) and whether it is the strong one. */
    public record Skill(String role, boolean strong) {
        public static final Skill NONE = new Skill("", false);

        public boolean is(String role) { return this.role.equals(role); }

        public boolean none() { return role.isEmpty(); }

        /** As one small number, for the HUD's packet. */
        public int code() { return none() ? 0 : NestRoles.ALL.indexOf(role) * 2 + (strong ? 2 : 1); }

        public static Skill of(int code) {
            return code <= 0 || code > NestRoles.ALL.size() * 2 ? NONE : new Skill(NestRoles.ALL.get((code - 1) / 2), code % 2 == 0);
        }
    }

    /** The skill these ratings give; {@code ratings} already hold a Seasoned creature's extra pip. */
    public static Skill of(Map<String, NestRoles.Rating> ratings, Collection<String> seasoned) {
        List<NestRoles.Rating> best = NestRoles.best(ratings, 1);
        if (best.isEmpty() || best.get(0).pips() < PIPS) return Skill.NONE;
        String role = best.get(0).role();
        return new Skill(role, best.get(0).pips() >= STRONG_PIPS || seasoned.contains(role));
    }

    /**
     * Whether a pack's one healing pulse may come now: the last one is long enough ago. One pulse a pack, however many
     * Healers walk with it.
     */
    public static boolean mends(long now, long lastPulse, boolean strong) {
        return now - lastPulse >= (strong ? MEND_TICKS_STRONG : MEND_TICKS);
    }

    /**
     * Whether a hurt one may be mended, also while the rest still fight: it has fallen back from the fight, and nothing
     * has touched it for {@link #REST_TICKS}. Each is counted by itself, so stepping out of a fight is worth it.
     */
    public static boolean rested(long now, long lastBlow, boolean fighting) {
        return !fighting && now - lastBlow >= REST_TICKS;
    }

    public static double hunterDamage(boolean strong) { return strong ? MARKED_STRONG : MARKED; }

    public static double digSpeed(boolean strong) { return strong ? DIG_STRONG : DIG; }

    /** Ticks until a skill that comes now and then may come again. */
    public static int every(Skill s) {
        return switch (s.role()) {
            case Roles.GUARD -> DRAW_EVERY;
            case JobCatalogue.SCOUT -> s.strong() ? SPOT_EVERY_STRONG : SPOT_EVERY;
            case Roles.GATHERER -> s.strong() ? FIND_EVERY_STRONG : FIND_EVERY;
            default -> 0;
        };
    }
}
