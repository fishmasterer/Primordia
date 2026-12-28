package dev.primordia.core.voyage.ship;

import dev.primordia.core.voyage.ShipPart;

/**
 * How ships fight (parts-and-flight.md section 3): the Ward shield as a pool that takes hits and refills after a quiet
 * spell, weapons of kinds that are strong on shields or on hulls, missiles that must hold a lock, and hits that knock
 * pips out of the system nearest where they land until they mend. Pure; the game side is {@code ShipEntity.hurt} and
 * {@code ShipTools}.
 */
public final class Combat {
    private Combat() {}

    // ---- weapon kinds -----------------------------------------------------------------------------------------

    /**
     * What a weapon does to a shield and to a hull, as times its damage.
     *
     * @param vsShield times its damage against a raised shield's pool
     * @param vsHull   times its damage against the hull
     */
    public enum Kind {
        /** Light: strong on shields. */
        LASER(1.5, 0.85),
        /** Slugs and pulses: strong on hulls. */
        BALLISTIC(0.6, 1.15),
        /** Locks on, then chases. */
        MISSILE(1.0, 1.1),
        /** The late weapon: as hard on a shield as on a hull, from far off. */
        PARTICLE(1.0, 1.0),
        /** Hurts no hull and no shield: it knocks pips out of a system, to stop a ship. */
        EM(0, 0),
        /** Anything that isn't a ship's weapon: a creature's bite, a fall of rocks. */
        PLAIN(1, 1);

        public final double vsShield, vsHull;

        Kind(double vsShield, double vsHull) {
            this.vsShield = vsShield;
            this.vsHull = vsHull;
        }
    }

    /** The kind of a belt weapon: Spore's laser line is light, its pulse line and the bomb slugs, the Seeker a missile. */
    public static Kind kind(ShipPart weapon) {
        return switch (weapon) {
            case BEAM -> Kind.LASER;
            case PULSE_CANNON, GROUND_BOMB -> Kind.BALLISTIC;
            case SEEKER -> Kind.MISSILE;
            case STATIC_LANCE -> Kind.EM;
            case PARTICLE_BEAM -> Kind.PARTICLE;
            default -> Kind.PLAIN;
        };
    }

    // ---- the shield pool --------------------------------------------------------------------------------------

    /** Seconds without a hit before a raised shield starts to refill. */
    public static final int SHIELD_CALM_SECONDS = 6;
    /** A raised shield at full power refills this share of its pool a second. */
    public static final double SHIELD_REFILL = 0.08;

    /**
     * How much a shield's pool holds: the module's {@code shield} as hundredths of the hull. A Ward shield of 50 on a ship
     * of 80 hull holds 40.
     */
    public static float capacity(int shield, float maxHull) {
        return Math.max(0, shield) / 100f * Math.max(0, maxHull);
    }

    /** What a raised shield puts back in one second once it has been quiet, by the power the SHIELD system has. */
    public static float refill(float capacity, double share, int boost) {
        double s = Math.max(0, Math.min(1, share));
        return (float) (capacity * SHIELD_REFILL * (0.5 + 0.5 * s) * (1 + 0.25 * Math.max(0, Math.min(PowerRules.BOOST, boost))));
    }

    /** As above for a shield that refills at this many hundredths of the plain pace. */
    public static float refill(float capacity, double share, int boost, int pace) {
        return refill(capacity, share, boost) * Math.max(0, pace) / 100f;
    }

    /**
     * What one hit does.
     *
     * @param shield what it took off the pool
     * @param hull   what gets through to the hull
     * @param broke  it emptied the pool
     */
    public record Hit(float shield, float hull, boolean broke) {}

    /**
     * A hit on a ship: a raised pool takes it first, at the weapon's rate against shields, and only what the pool can't
     * hold gets through, at the rate against hulls. With the pool empty or down the hull takes it all.
     *
     * @param pool what the raised shield holds now, 0 when it is down
     */
    public static Hit hit(float amount, Kind k, float pool) {
        if (amount <= 0) return new Hit(0, 0, false);
        if (pool <= 0 || k.vsShield <= 0) return new Hit(0, (float) (amount * k.vsHull), false);
        float onShield = (float) (amount * k.vsShield);
        if (onShield <= pool) return new Hit(onShield, 0, false);
        float through = (onShield - pool) / onShield; // the share of the hit the pool couldn't hold
        return new Hit(pool, (float) (amount * through * k.vsHull), true);
    }

    /** What a player's ship weapon does to another player's ship, as a share: players' ships have far less hull than what else they fight, and a pair would end it before a shield could be of use. */
    public static final float BETWEEN_PLAYERS = 0.75f;

    // ---- missiles ---------------------------------------------------------------------------------------------

    /** Ticks a target must stay near the crosshair before a missile locks and goes. */
    public static final int LOCK_TICKS = 40;

    /** As above on a ship that takes this many hundredths of the time to lock onto, from one that takes {@code aim} hundredths to lock on. */
    public static int lockTicks(int lock, int aim) {
        return LOCK_TICKS * Math.max(100, lock) * Math.clamp(aim, 50, 100) / 10_000;
    }

    /** Hundredths of that time with an Aiming Scope aboard, whatever else helps. */
    public static final int SCOPED = 75;

    public static int lockTicks(int lock, int aim, boolean scope) {
        return lockTicks(lock, aim) * (scope ? SCOPED : 100) / 100;
    }

    // ---- turrets ----------------------------------------------------------------------------------------------

    /**
     * A turret fires by itself, at the ship's mark: what its crew last hit or locked, kept {@link #MARK_TICKS}, or what the
     * gunner looks at. Only with someone at the helm or the gunner's seat, never on a crippled ship, and only while the
     * WEAPONS system runs. All of a ship's turrets fire as one volley, so their hits add up instead of being lost to the
     * moment a struck thing can't be hurt again.
     */
    public static final int TURRET_COOLDOWN = 30, MARK_TICKS = 200;
    /** How far a turret reaches, what each turret adds to a volley, and the hundredths of energy each turret's shot costs. */
    public static final double TURRET_RANGE = 32;
    public static final float TURRET_DAMAGE = 2.5f;
    public static final int TURRET_ENERGY = 2;
    /** A Range Finder's: how many times as far every turret reaches, never past {@link #FARTHEST}. */
    public static final double FOUND = 1.25;

    /** How far a turret reaches. */
    public static double turretRange(double range, boolean finder) {
        return finder ? Math.min(Math.max(range, FARTHEST), range * FOUND) : range;
    }

    /** What a volley costs: half with a Shell Hoist, rounded up. */
    public static int volleyEnergy(int cost, boolean hoist) {
        return hoist ? (cost + 1) / 2 : cost;
    }
    /** Ticks after a hit before a struck thing can be hurt again: no gun fires faster. */
    public static final int HURT_TICKS = 10;
    /** The farthest any gun reaches. Ships are seen well past it, so nobody is shot by what their game doesn't show. */
    public static final double FARTHEST = 64;
    /** The most guns of one kind a ship fires together: a pair, both the same module. Each does its whole damage and costs its whole energy. */
    public static final int MOST_ALIKE = 2;
    /** The most turrets a ship has, of all makes together. */
    public static final int MOST_TURRETS = 4;
    /** How far below its own deck a top-mounted turret can point: about 15 degrees. */
    public static final double TURRET_DIP = 0.27;

    /** Whether a top-mounted turret can point at something this far off it: anywhere round, and from a little below level to straight up. */
    public static boolean turretSees(double dx, double dy, double dz) {
        return turretSees(dx, dy, dz, TURRET_RANGE);
    }

    /** As above for a turret with this range. */
    public static boolean turretSees(double dx, double dy, double dz, double range) {
        double flat = Math.sqrt(dx * dx + dz * dz), far = Math.sqrt(flat * flat + dy * dy);
        return far > 0 && far <= range && dy >= -TURRET_DIP * flat;
    }

    /** What a turret module fires with: its own gun, or the plain turret's pulses. */
    public static ModuleVariant.Gun turretGun(ModuleVariant v) {
        return v.gun() != null ? v.gun() : PLAIN_TURRET;
    }

    private static final ModuleVariant.Gun PLAIN_TURRET = new ModuleVariant.Gun(ShipPart.PULSE_CANNON,
            new dev.primordia.core.voyage.BeltRules.Tool(true, true, TURRET_ENERGY, TURRET_COOLDOWN, TURRET_RANGE, TURRET_DAMAGE));

    /**
     * Ticks to the next volley on a ship with this many kinds of turret. Turrets of one kind fire together and the kinds take
     * turns, sooner after each other, so mixed turrets do as much as ones of a kind, but never inside {@link #HURT_TICKS}.
     */
    public static int volleyTicks(int cooldown, int kinds) {
        return Math.max(HURT_TICKS, cooldown / Math.max(1, kinds));
    }

    /** What a volley from this many turrets that can see the mark does. */
    public static float volley(int turrets) {
        return Math.max(0, turrets) * TURRET_DAMAGE;
    }

    // ---- system damage ----------------------------------------------------------------------------------------

    /** Ticks a knocked-out pip stays out, and how much faster crew at the engine station mend it. */
    public static final int KNOCK_TICKS = 400, STATION_MENDS = 4;
    /** Ticks a knocked-out pip stays out on a ship whose reactor mends at this many hundredths of the plain pace. */
    public static int knockTicks(int mend) {
        return KNOCK_TICKS * 100 / Math.max(25, mend);
    }

    /** As above for a pip an EM weapon knocked out, on a ship where those stay out this many hundredths of the time. */
    public static int knockTicks(int mend, int em) {
        return knockTicks(mend) * Math.max(25, Math.min(100, em)) / 100;
    }

    /** Pips one system can lose at a time. */
    public static final int MOST_KNOCKED = 3;

    /**
     * The chance a hit that got through the shield knocks a pip out of the system nearest where it struck: a tenth, and
     * more for a big hit, never over half. An EM weapon always does.
     */
    public static double knockChance(Kind k, float hull, float maxHull) {
        if (k == Kind.EM) return 1;
        if (hull <= 0 || maxHull <= 0) return 0;
        return Math.min(0.5, 0.1 + 2.0 * hull / maxHull);
    }

    /** The pips an EM hit takes: one for each gun that fired, which is what its hit counts. */
    public static int pips(float amount) {
        return Math.max(1, Math.min(MOST_ALIKE, Math.round(amount)));
    }

    /** The pips a system runs on while some are knocked out: never under nothing. */
    public static int running(int pips, int knocked) {
        return Math.max(0, pips - Math.max(0, knocked));
    }

    /** Whether a ship whose ENGINES lost this many pips is stopped dead: all it wants (at most {@link #MOST_KNOCKED}), and at least one. */
    public static boolean stopped(int enginesWanted, int knocked) {
        return knocked >= Math.min(MOST_KNOCKED, Math.max(1, enginesWanted)); // a ship that wants more than can be knocked out stops at the most
    }

    /** As above for a ship whose ENGINES have this many pips: with fewer than they want, it stops once those are out. */
    public static boolean stopped(int enginesWanted, int enginesHave, int knocked) {
        return stopped(enginesWanted, knocked) || knocked > 0 && knocked >= enginesHave;
    }
}
