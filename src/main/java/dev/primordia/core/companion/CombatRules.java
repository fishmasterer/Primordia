package dev.primordia.core.companion;

/**
 * Numbers for how fighting feels when you play as your creature: the three ability keys, body size in a
 * fight and hit feedback. Kept free of Minecraft so they are tested and tuned in one place.
 *
 * <p>Body size is the player scale ({@code 1.0} = a 1.8 block tall player, from about 0.28 to 1.39).
 * Size is a trade, never a lockout: big bodies reach further, hit harder in knockback and shrug off pushes;
 * small bodies keep vanilla reach, lunge and dash further for their size and are harder to hit.
 */
public final class CombatRules {
    /**
     * "No frustration" rule (0.12.0): a wild creature striking a player shows its attack for at least this many ticks
     * first (0.5 s; people react in about 0.25 s), so a player watching can step back, brace or raise a shield.
     * Heavier moves and bosses warn longer ({@link MoveRules.Weight#tell}).
     */
    public static final int WINDUP_TICKS = 10;
    /** A wound-up strike still lands if the target stepped this far past normal reach (blocks), no further. */
    public static final double WINDUP_REACH_GRACE = 0.5;

    private CombatRules() {}

    public static final double MIN_SCALE = 0.5 / 1.8, MAX_SCALE = 2.5 / 1.8;

    // ---- body size ------------------------------------------------------------------------------------------

    /** Extra entity reach in blocks over vanilla's 3: up to +1 for the biggest bodies, never below vanilla. */
    public static double reachBonus(double scale) {
        return clamp((scale - 1) * 2.5, 0, 1.0);
    }

    /** Knockback resistance (0..1, like the attribute): big bodies are hard to push, small ones are vanilla. */
    public static double knockbackResistance(double scale) {
        return clamp((scale - 1) * 1.2, 0, 0.45);
    }

    /** Extra attack knockback (attribute units, a Knockback I sword adds 0.5 per level) for big bodies. */
    public static double attackKnockback(double scale) {
        return clamp((scale - 1) * 1.5, 0, 0.6);
    }

    // ---- passives -------------------------------------------------------------------------------------------

    /**
     * primordia:sprint on a player: extra speed while sprinting, on top of vanilla's own 30%. Lower than a pack
     * creature's chase bonus so fast legs and sprinting together stay below a horse.
     */
    public static final double PLAYER_SPRINT_BONUS = 0.2;

    // ---- Lunge (needs bite) ---------------------------------------------------------------------------------

    /** Lunge damage is your attack times this; a lunge can't also roll a bite. */
    public static final double LUNGE_DAMAGE = 1.75;
    /** How many ticks the lunge stays "live" and bites the first thing you touch. */
    public static final int LUNGE_WINDOW_TICKS = 12;
    /** Share of the cooldown a missed lunge costs, so a whiff isn't punished as hard as a hit. */
    public static final double LUNGE_MISS_COOLDOWN = 0.5;
    /** Knockback a lunge hit deals (vanilla sprint hit is 0.5), before body size. */
    public static final double LUNGE_KNOCKBACK = 0.6;

    /** Horizontal leap speed (blocks per tick). Small bodies leap a little harder so they cover ground. */
    public static double lungeSpeed(double scale) {
        return 0.9 + 0.3 * (1 - normalised(scale));
    }

    /** Vertical part of the leap: a low hop, more if you look up, never into the ground. */
    public static double lungeLift(double lookY) {
        return clamp(0.25 + lookY * 0.5, 0.2, 0.6);
    }

    /** How far around you (blocks) the lunge looks for a target to bite while it is live. */
    public static double lungeHitRadius(double scale) {
        return 0.5 + 0.5 * scale;
    }

    // ---- Roar (needs intimidate) ----------------------------------------------------------------------------

    /** Roar radius: 6 blocks for a small body up to 10 for the biggest. */
    public static double roarRadius(double scale) {
        return 6 + 4 * normalised(scale);
    }

    /** How long roared mobs are weakened and slowed. */
    public static final int ROAR_EFFECT_TICKS = 100;
    /** Push on roared mobs at the centre, fading to nothing at the edge. Big bodies push harder. */
    public static double roarPush(double scale, double distance, double radius) {
        if (distance >= radius) return 0;
        return (0.5 + 0.5 * normalised(scale)) * (1 - distance / radius);
    }

    // ---- Dash (needs sprint) --------------------------------------------------------------------------------

    /** Horizontal burst speed (blocks per tick); a little less in the air so it can't replace flying. */
    public static double dashSpeed(boolean onGround) {
        return onGround ? 1.2 : 0.7;
    }

    public static final int DASH_SPEED_TICKS = 30;
    /** A dash is also a dodge: hits are ignored for this many ticks after it starts. */
    public static final int DASH_DODGE_TICKS = 5;

    // ---- Spit (needs a spit gland) -------------------------------------------------------------------------
    // Modelled on Spore's Spit (small impact hit plus 6 s of poison that armour doesn't stop, 4 s recharge, knocks
    // flyers out of the air) and ARK's Dilophosaur venom (a 50% slow on top of the damage).

    /** The least a glob's impact does, so a weak-jawed spitter still hurts poison-proof undead like skeletons. */
    public static final double SPIT_MIN_DAMAGE = 2;
    /** Impact damage as a share of your attack: a poke, well under a lunge. Most of spit's damage is the poison. */
    public static final double SPIT_DAMAGE = 0.4;
    /** Poison from a hit (vanilla Poison I: about 1 health every 1.25 s, ignores armour, never kills). */
    public static final int SPIT_POISON_TICKS = 120;
    /** Slowness from a hit, so a fleeing target or a skeleton you are closing on stays put. */
    public static final int SPIT_SLOW_TICKS = 60;
    /** Downward kick (blocks per tick) given to a flying mob that is hit, so it drops toward you. */
    public static final double SPIT_GROUND_FLYER = 0.8;
    /** Spread, in vanilla inaccuracy units (a player's bow shot is 1). */
    public static final float SPIT_INACCURACY = 1.0f;

    public static double spitDamage(double attack) {
        return Math.max(SPIT_MIN_DAMAGE, attack * SPIT_DAMAGE);
    }

    /** Launch speed (blocks per tick): about a snowball's, a little more for big bodies. Reaches ~25 blocks flat. */
    public static double spitSpeed(double scale) {
        return 1.5 + 0.4 * normalised(scale);
    }

    // ---- feedback -------------------------------------------------------------------------------------------

    /** Screen shake strength (0..1) for the attacker when a lunge lands, bigger for big bodies. */
    public static double lungeShake(double scale) {
        return 0.25 + 0.25 * normalised(scale);
    }

    /** Shake for a player at {@code distance} from a roar; the roarer feels it too. */
    public static double roarShake(double scale, double distance, double radius) {
        if (distance >= radius * 1.5) return 0;
        return (0.3 + 0.4 * normalised(scale)) * (1 - distance / (radius * 1.5));
    }

    /** How many ticks a shake of the given strength lasts. */
    public static int shakeTicks(double strength) {
        return (int) Math.round(4 + 8 * clamp(strength, 0, 1));
    }

    /** Camera kick in degrees for a shake strength, fading out over its duration (age 0 = full). None before it began: a server that lags sets the client's clock back. */
    public static double shakeDegrees(double strength, int age, int duration) {
        if (duration <= 0 || age < 0 || age >= duration) return 0;
        double fade = 1 - (double) age / duration;
        return 2.0 * clamp(strength, 0, 1) * fade * fade;
    }

    // ---- balance check --------------------------------------------------------------------------------------

    // ---- vanilla gear (0.8.1) -------------------------------------------------------------------------------

    // Minecraft is the world and your hands; your blow is your body's. Whoever has a creature's body strikes with that, whatever they hold,
    // and what they hold adds a little (Sky, 28 Dec 2026). Made weapons, skills and talents then multiply it.

    /** Share of what a held thing would add to a bare hand that it adds to a body's blow, enchantments and a mace's fall with it. */
    public static final double HELD_SHARE = 0.1;
    /** The most anything held adds to a body's blow: an iron sword's worth. */
    public static final double HELD_MOST = 0.5;

    /**
     * What a held thing adds to a body's blow.
     *
     * @param extra      what it adds to a bare hand: its own attack, its enchantments and a fall with a mace
     * @param madeWeapon a made weapon is worn, which takes its place
     */
    public static double held(double extra, boolean madeWeapon) {
        return madeWeapon ? 0 : clamp(extra * HELD_SHARE, 0, HELD_MOST);
    }

    /**
     * Body attack above a bare hand that counts in full on a player: about a set of fangs (Tribe playtest, Dec 2026).
     * Parts stack freely, so a body of horns, scythes and a crusher reached 20 or more and three-shot a rival chief.
     * Past this point each point of part attack counts for {@link #BODY_ATTACK_FALLOFF}.
     */
    public static final double BODY_ATTACK_FULL = 4;
    /** Share of part attack past {@link #BODY_ATTACK_FULL} that still counts on a player. */
    public static final double BODY_ATTACK_FALLOFF = 0.5;
    /** The most a player's body adds to a bare hand: a maxed-out body punches like a netherite sword (8), no harder. */
    public static final double BODY_ATTACK_CAP = 7;
    /** What a body with hardly any attack adds all the same, so that a new creature isn't lost without a sword. It is gone at {@link #BODY_ATTACK_FULL}. */
    public static final double BODY_ATTACK_FLOOR = 2;

    /** {@link #playerBodyAttack(double, double)} for a body with no weapon on it. */
    public static double playerBodyAttack(double raw) { return playerBodyAttack(raw, BODY_ATTACK_CAP); }

    /**
     * A player's attack from their body, above a bare hand: from {@link #BODY_ATTACK_FLOOR} up to {@link #BODY_ATTACK_FULL}, then at half
     * rate, never above {@code cap}. Pack and wild creatures keep their part attack as it is.
     *
     * @param raw the body's attack stat minus the bare hand's 1
     */
    public static double playerBodyAttack(double raw, double cap) {
        raw = Math.max(0, raw);
        if (raw <= BODY_ATTACK_FULL) return BODY_ATTACK_FLOOR + raw * (1 - BODY_ATTACK_FLOOR / BODY_ATTACK_FULL);
        return Math.min(cap, BODY_ATTACK_FULL + (raw - BODY_ATTACK_FULL) * BODY_ATTACK_FALLOFF);
    }

    /**
     * The most everything a player has learnt and wears (skills, talents, Prowess, books on their weapon) multiplies a blow by against a rival
     * chief, a giant or an apex. Without it a player who has finished the skills ends the last fights in 20 seconds.
     */
    public static final double LEARNT_MOST_AT_BOSSES = 1.6;

    /** What {@code by} may still multiply a blow at a boss by, when {@code already} is what the rest came to. */
    public static double learnt(double already, double by) { return by <= 1 ? by : Math.max(1, Math.min(by, LEARNT_MOST_AT_BOSSES / already)); }

    /** Share of the smaller of body defence and worn armour that still counts when both are present. */
    public static final double ARMOUR_OVERLAP = 0.5;

    /**
     * Worn armour and a body's hide don't simply stack: the bigger of the two counts in full, and only a share of the smaller.
     *
     * @param body the body's defence points
     * @param gear the worn armour's points
     * @return the body modifier to apply on top of the gear
     */
    public static double bodyBonusWithGear(double body, double gear, double overlap) {
        body = Math.max(0, body);
        gear = Math.max(0, gear);
        return Math.max(0, body - gear) + overlap * Math.min(body, gear);
    }

    /**
     * Creatures are tougher than their parts alone, so a player with tier-appropriate gear needs
     * 3 to 6 hits (checked against real wild designs in the game tests). A creature you befriend keeps it; a tribe's or
     * a town's members have their part stats.
     */
    public static final double WILD_HEALTH_MULTIPLIER = 2.2;

    /** Hits to kill a mob with {@code health} half-hearts and {@code armour} armour points (vanilla formula, no toughness). */
    public static int hitsToKill(double damage, double health, double armour) {
        if (damage <= 0) return Integer.MAX_VALUE;
        double reduced = damage * (1 - Math.min(20, Math.max(armour / 5, armour - damage / 2)) / 25);
        return (int) Math.ceil(health / reduced);
    }

    /** 0 for the smallest body, 1 for the biggest. */
    public static double normalised(double scale) {
        return clamp((scale - MIN_SCALE) / (MAX_SCALE - MIN_SCALE), 0, 1);
    }

    static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
}
