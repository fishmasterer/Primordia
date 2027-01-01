package dev.primordia.core.battle;

import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.civ.war.SquadTuning;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.field.FieldWork;

/**
 * What a blow or a shot does on a battlefield beside what it does elsewhere: by the traits of both, by how each stands just then, and by
 * where it lands. A trait belongs to a stance, and edges never stack: a blow gets the largest one it has a right to.
 */
public final class Blows {
    private Blows() {}

    /** Ordinary blows from the front do this much to the shielded. */
    public static final double SHIELDED = 0.75;
    /** Shots into a wood do this much, and against a loose shape hit this often beside others. */
    public static final double WOOD = 0.5, LOOSE = 0.5;
    /** From the tier at which the shielded lock their shields, runners ride clear of a charge, and the braced set at once. */
    public static final int MOVE = 3, SECOND_MOVE = 5;
    /** Blocks of run at which a charge begins to tell, and at which it tells in full. */
    public static final double RUN_LEAST = 4, RUN_FULL = 12;
    /** Ticks one must stand before it is braced, and the same from tier III. */
    static final int BRACE = 100, BRACE_SET = 40;

    /** Whether a blow from there lands on the front of one, by where it faces. In a ring nobody has a side or a rear. */
    public static boolean front(Fighter to, double fromX, double fromZ) {
        if (to.group != null && to.group.shape == Shape.RING && !to.runs) return true;
        double dx = fromX - to.x, dz = fromZ - to.z, d = Math.hypot(dx, dz);
        return d < 1e-6 || (dx * to.faceX + dz * to.faceZ) / d >= SquadRules.FRONT;
    }

    /** Whether it stands firm enough to stop a charge from the front. */
    public static boolean braced(Fighter f) {
        return f.has(Troop.Trait.BRACED) && f.still >= (f.tier >= MOVE ? BRACE_SET : BRACE);
    }

    /** Whether its shields count: only in a tight shape, and locked against shots only from tier III and not in a ring. */
    static boolean shielded(Fighter f, boolean shot) {
        if (!f.has(Troop.Trait.SHIELDED) || f.group == null || f.runs) return false;
        return shot ? f.group.shape == Shape.TIGHT && f.tier >= MOVE : f.group.shape == Shape.TIGHT || f.group.shape == Shape.RING;
    }

    /** What a blow's damage is multiplied by. {@code run} is how far the striker has just run at it, 0 for none. */
    public static double blow(Fighter by, Fighter to, double run) {
        double edge = SquadTuning.now().edge(), flank = SquadTuning.now().flank();
        double charge = by.has(Troop.Trait.FAST) ? 1 + (edge - 1) * Math.max(0, Math.min(1, (run - RUN_LEAST) / (RUN_FULL - RUN_LEAST))) : 1;
        boolean moving = by.group == null || by.group.stance != Group.Stance.HOLD;
        if (!front(to, by.x, by.z)) return Math.max(flank, charge);
        double most = charge;
        if (moving && by.has(Troop.Trait.SHOCK) && (to.has(Troop.Trait.SHIELDED) || to.has(Troop.Trait.BRACED))) return edge;
        if (moving && by.has(Troop.Trait.FAST) && (to.has(Troop.Trait.SHOOTER) || to.has(Troop.Trait.THROWER))) most = edge;
        return shielded(to, false) ? Math.min(1, most) * SHIELDED : most;
    }

    /** What a shot's damage is multiplied by. */
    public static double shot(Fighter by, Fighter to, Ground ground) {
        if (to.aloft) return SquadTuning.now().fieldShotHurts() * BreedTuning.now(BreedTuning.Key.FLY_SHOT); // nothing to hide behind
        boolean front = front(to, by.x, by.z);
        double n = to.has(Troop.Trait.SHIELDED) ? front ? 1 - (1 - SquadRules.SHIELDED_SHOTS) * (shielded(to, true) ? 1 : to.runs ? 0 : Skill.shields(to)) : 1 : SquadTuning.now().edge();
        if (!front) n = Math.max(n, SquadTuning.now().flank());
        if (ground.covered(to.x, to.z, by.x, by.z)) n *= FieldWork.COVER;
        return (ground.wooded(to.x, to.z) ? n * WOOD : n) * SquadTuning.now().fieldShotHurts();
    }

    /** Whether a charge is stopped dead by whom it hits, and the charger takes the blow. */
    public static boolean stops(Fighter to, Fighter by) {
        if (!front(to, by.x, by.z)) return false;
        return braced(to) || shielded(to, false) && !by.has(Troop.Trait.HEAVY);
    }

    /** Whether the first blow after such a run knocks its foe down. */
    public static boolean knocks(Fighter by, double run) {
        return by.has(Troop.Trait.FAST) && run >= (by.tier >= MOVE ? 8 : RUN_FULL);
    }
}
