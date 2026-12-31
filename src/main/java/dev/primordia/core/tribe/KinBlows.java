package dev.primordia.core.tribe;

import dev.primordia.core.weapon.Design;
import dev.primordia.core.weapon.Quality;
import dev.primordia.core.weapon.WeaponStats;

import java.util.Optional;

/**
 * What only one weapon does in a kin's hands (Tribe plan, "Numbers for step 6"), and how guards and healers fight. A club
 * stuns, an axe strikes two, a spear is set against a charge. Pure numbers, so the core tests can check each.
 */
public final class KinBlows {
    private KinBlows() {}

    // ---- the club ---------------------------------------------------------------------------------------------------

    /** Every so many club hits on one target stun it, at most once every {@link #STUN_EVERY} ticks. */
    public static final int STUN_HITS = 3, STUN_TICKS = 20, STUN_EVERY = 120;
    /** How long a chief or an alpha is stunned. */
    public static final int STUN_STRONG_TICKS = 8;
    /** A target nobody has clubbed for this long starts its count again. */
    public static final int STUN_FORGET = 200;

    /** How a target stands with the tribe's clubs: hits since its last stun, when that was and when it was last hit. */
    public record Dazed(int hits, long stunnedAt, long hitAt) {
        public static final Dazed NONE = new Dazed(0, Long.MIN_VALUE / 2, Long.MIN_VALUE / 2);

        /** After one more club hit at {@code now}. It was stunned by it when {@link #stunnedAt} is {@code now}. */
        public Dazed hit(long now) {
            int n = now - hitAt > STUN_FORGET ? 1 : hits + 1;
            return n >= STUN_HITS && now - stunnedAt >= STUN_EVERY ? new Dazed(0, now, now) : new Dazed(n, stunnedAt, now);
        }
    }

    public static int stunTicks(boolean strong) {
        return strong ? STUN_STRONG_TICKS : STUN_TICKS;
    }

    // ---- the axe ----------------------------------------------------------------------------------------------------

    /** An axe's swing also hits one more foe this close in front, for this share, and passes this much armour. */
    public static final double SWEEP_RANGE = 2.5, SWEEP_SHARE = 0.5, AXE_PIERCES = 3;

    /** Whether something {@code dx}, {@code dz} away stands in front of a body that faces {@code fx}, {@code fz} (the half circle before it). */
    public static boolean inFront(double fx, double fz, double dx, double dz) {
        return fx * dx + fz * dz >= 0;
    }

    /** The part of what armour takes off a blow that an axe gives back. */
    public static double pierced(double armour) {
        return armour <= 0 ? 0 : Math.min(1, AXE_PIERCES / armour);
    }

    // ---- the spear --------------------------------------------------------------------------------------------------

    /** A set spear's first hit on a foe that runs at its holder: this much harder, and the foe stands still this long. */
    public static final double BRACE_DAMAGE = 2;
    public static final int BRACE_TICKS = 10, BRACE_EVERY = 160;
    /** How fast a foe must come nearer to count as charging, in blocks a tick: above a walk. */
    public static final double CHARGE_SPEED = 0.13;

    /** Whether a spear set at {@code lastAt} may meet a foe closing at {@code speed} blocks a tick. */
    public static boolean braces(double speed, long now, long lastAt) {
        return speed >= CHARGE_SPEED && now - lastAt >= BRACE_EVERY;
    }

    // ---- a giant's bone ---------------------------------------------------------------------------------------------

    /** How far round a champion its weapon's trick reaches: the stun, the axe's swing and the set spear take in every foe there. */
    public static final double GIANT_RANGE = 3.5;

    // ---- shields ----------------------------------------------------------------------------------------------------

    /** Under Defend a guard takes this share less of a blow from the front, and foes this close go for it first. */
    public static final double SHIELD_FRONT = 0.4, SHIELD_DRAWS = 6;
    /** Blocks between two guards of a line. */
    public static final double LINE_GAP = 2;

    /** What reaches a guard holding the line. */
    public static float shielded(float damage, boolean front) {
        return front ? (float) (damage * (1 - SHIELD_FRONT)) : damage;
    }

    /** How far along the line from its middle guard {@code i} of {@code n} stands. */
    public static double lineOffset(int i, int n) {
        return (i - (n - 1) / 2.0) * LINE_GAP;
    }

    // ---- healers ----------------------------------------------------------------------------------------------------

    /** A healer this close to a fallen kin goes and picks it up, and walks at this share of its pace with it. */
    public static final double CARRY_RANGE = 8, CARRY_SPEED = 0.7;

    /** How long a carried kin lies before it stands again, and with how much of its health. */
    public static int restTicks(boolean mender) {
        return mender ? 400 : 900;
    }

    public static float standsWith(boolean mender) {
        return mender ? 0.4f : 0.2f;
    }

    // ---- designs from the chief's crafted parts ------------------------------------------------------------------------

    /** What a design may add to a kin's blows at most: its own strength counts for half. */
    public static final double DESIGN_SHARE = 0.5, DESIGN_MOST = 0.10;

    /** The kind of kin weapon a crafted design makes: a cutting blade an axe, a piercing one a spear, a blunt one a club. */
    public static Weapon kindOf(Design d) {
        return switch (WeaponStats.of(d, Quality.PLAIN).kind()) {
            case CUT -> Weapon.AXE;
            case PIERCE -> Weapon.SPEAR;
            case BLUNT -> Weapon.CLUB;
        };
    }

    /** What the design hung for a weapon adds to the attack of the kin who carry it. */
    public static double designAttack(Optional<Design> d) {
        return d.map(x -> Math.max(0, Math.min(DESIGN_MOST, (WeaponStats.of(x, Quality.PLAIN).companionDamage() - 1) * DESIGN_SHARE))).orElse(0.0);
    }
}
