package dev.primordia.core.companion;

import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Weight;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Ranged attacks (Nest system design, "Ranged parts: few shots, each one meant"): each from one part, all on the Spit
 * key. The Space stage adds four ({@link WeaponRules}): two that kill and two that only stun. The rules that keep them
 * from being spam, for players, wild creatures and companions alike:
 *
 * <ul>
 *   <li>One shot to a body. With more than one ranged part fitted, the first in the body's list is live and the others
 *       only count for their stats ({@link #live}); the editor moves the picked one to the front.</li>
 *   <li>Every shot has a tell and a recovery ({@link MoveRules}), and a hit during a heavy tell spoils it with the
 *       recharge already running ({@link #spoiledBy}).</li>
 *   <li>Shots fly where they were aimed and lose power with distance ({@link #falloff}).</li>
 *   <li>One creature at a time winds up a shot at one target ({@link #tokenFree}).</li>
 * </ul>
 *
 * <p>Damage is a share of the shooter's attack. Over its recharge each comes to about a third of what the same body
 * would do biting once a second without a pause, which in a real fight, with its chasing and waiting, is near half.
 */
public enum Shot {
    /** Spitter mouth: a venom glob. Small hit, poison and slow; drops fliers. */
    SPIT(Abilities.SPIT_GLAND, "Spit", Kind.SPIT, 80, 1, CombatRules.SPIT_DAMAGE, 14),
    /** Quill back: three quills in a fan. All three only land up close. */
    QUILLS("primordia:quill_shot", "Quill fan", Kind.QUILL_FAN, 160, 3, 0.8, 10),
    /** Acid sac: a slow glob in a high arc that leaves a pool. */
    ACID("primordia:acid_gland", "Acid lob", Kind.ACID_LOB, 240, 1, 1.2, 14),
    /** Beam organ (Space): one fast, flat bolt of light. */
    BEAM("primordia:beam_organ", "Beam", Kind.BEAM, 47, 1, 0.7, 18, 3.0, false),
    /** Rail spine (Space): a long wind-up anyone can spoil, then a spike that keeps its force all the way. */
    RAIL("primordia:rail_spine", "Rail spike", Kind.RAIL, 134, 1, 2.0, 28, 3.4, false),
    /** Stun gland (Space): a slow charge that stuns and never kills. */
    STUN("primordia:stun_gland", "Stun bolt", Kind.STUN_BOLT, 68, 1, 1.0, 14, 1.4, true),
    /** Shock fan (Space): three sparks for close by, which stun and never kill. */
    SPARKS("primordia:shock_fan", "Shock fan", Kind.STUN_FAN, 90, 3, 0.45, 8, 1.4, true);

    /** The passive ability a part grants for it. */
    public final String ability;
    public final String displayName;
    public final Kind kind;
    public final int cooldownTicks; // for a Space shot, the pace creatures keep; a player's part runs hot instead (Strain)
    /** Projectiles in one shot, and what each does as a share of the shooter's attack. */
    public final int count;
    public final double damage;
    /** The furthest target it is worth firing at, blocks. */
    public final double range;
    /** How fast a Space shot flies, blocks per tick; 0 for the three older shots, which each fly their own way. */
    public final double speed;
    /** It stuns: it never takes the last point of health ({@link WeaponRules}). */
    public final boolean stuns;

    Shot(String ability, String displayName, Kind kind, int cooldownTicks, int count, double damage, double range) {
        this(ability, displayName, kind, cooldownTicks, count, damage, range, 0, false);
    }

    Shot(String ability, String displayName, Kind kind, int cooldownTicks, int count, double damage, double range, double speed, boolean stuns) {
        this.ability = ability;
        this.displayName = displayName;
        this.kind = kind;
        this.cooldownTicks = cooldownTicks;
        this.count = count;
        this.damage = damage;
        this.range = range;
        this.speed = speed;
        this.stuns = stuns;
    }

    // ---- which one -------------------------------------------------------------------------------------------

    /** The shot a body has, or empty. {@code abilities} is a profile's, which holds at most one ({@link #live}). */
    public static Optional<Shot> of(Collection<String> abilities) {
        for (Shot s : values()) if (abilities.contains(s.ability)) return Optional.of(s);
        return Optional.empty();
    }

    /** The shot a part gives, by its own abilities. */
    public static boolean isRanged(Collection<String> partAbilities) { return of(partAbilities).isPresent(); }

    public static boolean isShot(Kind k) { return k == Kind.EARTH || byKind(k).isPresent(); }

    /** The shot wound up as this move, or empty. */
    public static Optional<Shot> byKind(Kind k) {
        for (Shot s : values()) if (s.kind == k) return Optional.of(s);
        return Optional.empty();
    }

    /** One of the Space stage's weapon parts, with a bolt of its own look and a limit on what it does to players. */
    public boolean fromSpace() { return speed > 0; }

    /** What a part adds to a body that has {@code already}: everything, but no second shot. */
    public static Collection<String> live(Collection<String> already, Collection<String> partAbilities) {
        if (!isRanged(partAbilities) || !isRanged(already)) return partAbilities;
        return partAbilities.stream().filter(a -> already.contains(a) || !isRanged(List.of(a))).toList();
    }

    // ---- the shot itself -------------------------------------------------------------------------------------

    /** Ticks a shot flies before it is gone. */
    public static final int LIFE_TICKS = 30;
    /** Full damage to here, blocks; half from {@link #FAR} on. */
    public static final double FULL = 12, FAR = 24;
    /** Degrees between the quills of a fan. */
    public static final double FAN_DEG = 7;
    /** Quills are fast and flat, blocks per tick. */
    public static final double QUILL_SPEED = 1.7;
    /** The pool acid leaves: how wide (radius, blocks), how long, how often it burns and for what share of attack. */
    public static final double POOL_RADIUS = 1.6, POOL_DAMAGE = 0.4;
    public static final int POOL_TICKS = 60, POOL_EVERY = 10;
    /** The least one projectile does, so a weak body's shot still tells. */
    public static final double MIN_DAMAGE = 1;
    /** Slowness on the shooter lasts through the tell and this much longer, ticks (players; creatures stand still). */
    private static final int AFTER_TICKS = 8;

    /** That moment for this shot: a Space part is quick to fire again, until it overheats ({@link Strain}). */
    public int after() { return fromSpace() ? 4 : AFTER_TICKS; }

    public double hit(double attack) {
        return this == SPIT ? CombatRules.spitDamage(attack) : Math.max(MIN_DAMAGE, attack * damage);
    }

    /** What is left of a hit after flying {@code blocks}. */
    public static double falloff(double blocks) {
        return 1 - 0.5 * Math.max(0, Math.min(1, (blocks - FULL) / (FAR - FULL)));
    }

    /** What is left of this shot's hit after flying {@code blocks}: a rail spike loses nothing. */
    public double left(double blocks) { return this == RAIL ? 1 : falloff(blocks); }

    /** Ticks of warning from a player, the same as a pack creature's. */
    public int tell() { return kind.weight.tell(MoveRules.Tempo.TAME); }

    /** A hit taken in a heavy or longer tell spoils the shot. */
    public static boolean spoiledBy(Kind k, double damage) { return isShot(k) && k.weight != Weight.LIGHT && damage > 0; }

    /** Everything one shot does to a target that takes all of it, standing in the pool to the end. */
    public double full(double attack) {
        double hits = hit(attack) * count;
        return switch (this) {
            case SPIT -> hits + Math.min(cooldownTicks, CombatRules.SPIT_POISON_TICKS) / 25.0; // Poison I: 1 every 25 ticks
            case QUILLS, BEAM, RAIL, STUN, SPARKS -> hits;
            case ACID -> hits + Math.max(MIN_DAMAGE / 2, attack * POOL_DAMAGE) * (POOL_TICKS / POOL_EVERY);
        };
    }

    /**
     * The launch for a lob that comes down {@code flat} blocks away and {@code dy} up after {@code ticks}: [forward, up]
     * in blocks per tick, for a projectile that moves, then keeps 99% of its speed, then falls by {@link #GRAVITY}.
     */
    public static double[] lob(double flat, double dy, int ticks) {
        double share = 1, reach = 0, fall = 0, v = 0;
        for (int i = 0; i < ticks; i++) {
            reach += share;
            fall += v;
            share *= DRAG;
            v = v * DRAG - GRAVITY;
        }
        return new double[] {flat / reach, (dy - fall) / reach};
    }

    public static final double DRAG = 0.99, GRAVITY = 0.06;

    /** How long a lob over {@code flat} blocks hangs in the air: always long enough to walk out from under. */
    public static int lobTicks(double flat) { return (int) Math.round(Math.max(16, Math.min(LIFE_TICKS - 3, 14 + flat))); }

    // ---- shooters --------------------------------------------------------------------------------------------

    /** Of all the creatures fighting one target, how many may be winding up a shot at once. */
    public static final int TOKENS = 1;

    public static boolean tokenFree(int windingUp) { return windingUp < TOKENS; }

    /** Shooters stand this far from their target, back off when it is nearer than {@link #BACK_OFF}. */
    public static final double HOLD_MIN = 6, HOLD_MAX = 10, BACK_OFF = 4;
    /** Too close to shoot, a shooter bites. */
    public static final double CORNERED = 3;

    /** Where a shooter should be now: -1 back off, 0 stay, 1 come closer. */
    public static int step(double distance) { return distance < BACK_OFF ? -1 : distance > HOLD_MAX ? 1 : 0; }

    /** Distance from a point to the line a shot flies, all flat: friends nearer than {@code width} are in the way. */
    public static boolean blocks(double fx, double fz, double tx, double tz, double px, double pz, double width) {
        double dx = tx - fx, dz = tz - fz, len = dx * dx + dz * dz;
        if (len < 1e-6) return false;
        double t = ((px - fx) * dx + (pz - fz) * dz) / len;
        if (t <= 0 || t >= 1) return false;
        return Math.hypot(fx + t * dx - px, fz + t * dz - pz) < width;
    }

    /** Players' shots pull onto a target this near the middle of the view (degrees), so a thumb on glass is enough. */
    public static final double AIM_HELP_DEG = 10;
}
