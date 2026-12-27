package dev.primordia.core.companion;

import dev.primordia.core.companion.MoveRules.Guard;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Weight;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;

/**
 * Evade, the player's own defence on one key: tap it to sidestep, hold it to brace, and start holding just before a hit
 * lands to parry. All three run on stamina ({@link Stamina}). Which sidestep a body has and how good its brace is come
 * from its parts ({@link Build}). Pure rules; {@code neoforge.form.Evade} runs them. Every number is a starting point.
 */
public final class EvadeRules {
    private EvadeRules() {}

    // ---- stamina --------------------------------------------------------------------------------------------

    /** Stamina of a body as tall as a player; the smallest and largest bodies have less and more. */
    public static final double STAMINA = 100, STAMINA_SMALLEST = 70, STAMINA_LARGEST = 140;
    /** Stamina refilled each second by the same three bodies. */
    public static final double REFILL = 20, REFILL_SMALLEST = 26, REFILL_LARGEST = 15;
    /** The refill starts this long after the last spend (1 s). */
    public static final int REFILL_DELAY_TICKS = 20;
    /** At nothing left the body is Winded for this long (1.5 s): no sidestep and no brace. */
    public static final int WINDED_TICKS = 30;
    /** A fight goes on this long after the last blow between the player and a creature (10 s); the bar shows meanwhile. */
    public static final int FIGHT_TICKS = 200;
    /** The world setting "Relaxed fights" makes everything cost this share. */
    public static final double RELAXED_COST = 0.7;

    public static double maxStamina(double scale) {
        return bySize(scale, STAMINA_SMALLEST, STAMINA, STAMINA_LARGEST);
    }

    public static double refillPerTick(double scale) {
        return bySize(scale, REFILL_SMALLEST, REFILL, REFILL_LARGEST) / 20;
    }

    /** From the smallest body's value through a player-sized one's to the largest's. */
    private static double bySize(double scale, double smallest, double normal, double largest) {
        if (scale <= 1) {
            double t = Math.max(0, (scale - CombatRules.MIN_SCALE) / (1 - CombatRules.MIN_SCALE));
            return smallest + (normal - smallest) * t;
        }
        double t = Math.min(1, (scale - 1) / (CombatRules.MAX_SCALE - 1));
        return normal + (largest - normal) * t;
    }

    /** One player's stamina. Times are game ticks. */
    public static final class Stamina {
        private double left = STAMINA;
        private long lastSpend = Long.MIN_VALUE / 2, windedUntil = Long.MIN_VALUE / 2;

        public double left() { return left; }

        public boolean winded(long now) { return now < windedUntil; }

        /** Takes {@code cost}; at nothing left the body is Winded. */
        public void spend(double cost, long now) {
            left = Math.max(0, left - cost);
            lastSpend = now;
            if (left <= 0) windedUntil = now + WINDED_TICKS;
        }

        public void give(double amount, double max) { left = Math.min(max, left + amount); }

        /** Once a tick: refills, and keeps to the size of the body worn now. */
        public void tick(long now, double max, double refill) {
            if (now - lastSpend > REFILL_DELAY_TICKS) left += refill;
            left = Math.min(max, left);
        }

        public void fill(double max) {
            left = max;
            windedUntil = Long.MIN_VALUE / 2;
        }
    }

    // ---- parts ----------------------------------------------------------------------------------------------

    /** The sidestep a body has. */
    public enum Step {
        /** Any body: a short hop the way it is moving. */
        SIDESTEP(3, 6, 25, 0.15),
        /** Stout or armoured legs: shorter. */
        HEAVY(2, 6, 25, 0.12),
        /** Jumper legs: high enough to clear a stomp's ring and any sweep. */
        HOP(3, 6, 25, 0.55),
        /** Sprinting legs. */
        DASH(6, 10, 35, 0.15),
        /** Warp Gland: a teleport ({@code NetherRules.blinkDistance}), so {@code blocks} isn't used. */
        BLINK(6, 10, 35, 0);

        public final double blocks;
        /** Hits pass through the body for this many ticks from the start. */
        public final int untouchable;
        public final double cost;
        /** Upward speed at the start, blocks per tick. */
        public final double lift;

        Step(double blocks, int untouchable, double cost, double lift) {
            this.blocks = blocks;
            this.untouchable = untouchable;
            this.cost = cost;
            this.lift = lift;
        }
    }

    /**
     * What a body's parts do for Evade.
     *
     * @param armoured  shell, plates or armoured legs: a brace stops heavy hits
     * @param plated    shell or plates on the body: a brace costs half
     * @param rear      a shell: the brace covers the back too
     * @param sturdy    stout or armoured legs: a cheaper brace, and no push-back
     * @param horned    horns or tusks: a parry throws the attacker back
     * @param spiky     spikes or quills: a braced bite hurts the biter
     * @param winged    the sidestep works in the air
     */
    public record Build(Step step, boolean armoured, boolean plated, boolean rear, boolean sturdy, boolean horned, boolean spiky,
                        boolean winged) {
        public static final Build PLAIN = new Build(Step.SIDESTEP, false, false, false, false, false, false, false);

        /** The horn family has brow ridges and casques too; from this reach on it is a horn that can throw something. */
        private static final double LONG_HORN = 0.4;

        /** Read from what each part's JSON says (its slot, guard, moves, abilities and family), so new parts join in. */
        public static Build of(Genome genome, PartLookup parts) {
            boolean armoured = false, plated = false, rear = false, sturdy = false, horned = false, spiky = false;
            boolean winged = false, sprint = false, jump = false, blink = false;
            for (var placed : genome.parts()) {
                PartDefinition d = parts.get(placed.partId()).orElse(null);
                if (d == null) continue;
                boolean body = d.slot().is(PartSlot.BODY), leg = d.slot().is(PartSlot.LEG);
                if (d.guard() != Guard.NONE && (body || leg)) {
                    armoured = true;
                    plated |= body;
                    rear |= d.guard() == Guard.REAR;
                }
                sturdy |= leg && d.moves().contains(Kind.STOMP.id());
                horned |= d.moves().contains(Kind.CHARGE.id()) || d.moves().contains(Kind.GORE_SWEEP.id())
                        || d.family().equals("horn") && (d.abilities().contains(Abilities.INTIMIDATE) || !d.slot().is(PartSlot.MOUTH) && d.reach() >= LONG_HORN);
                // Tail weapons are of the quill family too, but they point the wrong way.
                spiky |= d.abilities().contains(Abilities.THORNS)
                        || d.family().equals("quill") && !body && !d.abilities().contains(Abilities.TAIL_SWIPE);
                winged |= d.abilities().contains(Abilities.GLIDE);
                sprint |= d.abilities().contains(Abilities.SPRINT);
                jump |= leg && d.abilities().contains(Abilities.POUNCE);
                blink |= d.abilities().contains(Abilities.BLINK);
            }
            Step step = blink ? Step.BLINK : sprint ? Step.DASH : jump ? Step.HOP : sturdy ? Step.HEAVY : Step.SIDESTEP;
            return new Build(step, armoured, plated, rear, sturdy, horned, spiky, winged);
        }

        /** Whether a brace covers a hit from {@code offDeg} degrees off the way the body faces: the front half, or all round. */
        public boolean covers(double offDeg) {
            return rear || Math.abs(MoveRules.wrap(offDeg)) <= 90;
        }
    }

    // ---- sidestep -------------------------------------------------------------------------------------------

    /** A body this small or smaller (about 1.1 blocks tall) sidesteps for {@link #SMALL_STEP_COST}. */
    public static final double SMALL_SCALE = 0.6;
    public static final double SMALL_STEP_COST = 15;
    /** A Dash or a winged sidestep off the ground goes this much of its distance, so it can't replace flying. */
    public static final double AIR_SHARE = 0.6;
    /** A Dash under water: this much faster at first, as the water soon stops it. */
    public static final double SWIM_BURST = 1.6;
    /** After a hop, sweeps and stomps pass underneath for this long, or until it lands. */
    public static final int HOP_CLEAR_TICKS = 16;

    public static double stepCost(Step step, double scale, boolean relaxed) {
        double cost = step != Step.DASH && step != Step.BLINK && scale <= SMALL_SCALE ? SMALL_STEP_COST : step.cost;
        return relaxed ? cost * RELAXED_COST : cost;
    }

    /** Whether a hop goes over this move. */
    public static boolean hopClears(Kind k) {
        return switch (k) {
            case STOMP, QUAKE, GORE_SWEEP, DOUBLE_SWIPE, TAIL_SLAM, WHIRL, SNARE, AVALANCHE, DUST_STEP, SHELL_DROP, HEAVY_STOMP -> true;
            default -> false;
        };
    }

    /**
     * The speed (blocks per tick) that carries a player {@code blocks} far, by vanilla's movement: ground drags hard, air
     * barely, and the hop's {@code lift} keeps it off the ground for a while.
     */
    public static double stepSpeed(double blocks, double lift, boolean onGround) {
        double v = 1, far = 0, up = lift, height = 0;
        boolean ground = onGround;
        for (int i = 0; i < 40 && (onGround || i < 12); i++) {
            far += v;
            height += up;
            v *= ground ? 0.6 * 0.91 : 0.91;
            up = (up - 0.08) * 0.98;
            ground = onGround && height <= 0;
            if (ground) { height = 0; up = 0; }
        }
        return blocks / far;
    }

    // ---- brace and parry ------------------------------------------------------------------------------------

    public static final double BRACE_LIGHT = 10, BRACE_HEAVY = 30;
    /** What shell or plates, and stout or armoured legs, leave of a brace's cost. */
    public static final double PLATED_COST = 0.5, STURDY_COST = 0.7;
    /** Share of a hit that gets through a brace that only slows it, or that breaks. */
    public static final double HALVED = 0.5;
    /** An attacker more than this many times the player's height hits one step heavier. */
    public static final double BIG_ATTACKER = 2;
    /** Walking speed while bracing. */
    public static final double BRACE_WALK = 0.4;
    /** How hard a braced hit pushes a body back, without sturdy legs. */
    public static final double PUSH_LIGHT = 0.2, PUSH_HEAVY = 0.5;
    /** What a braced body's spikes do to a biter. */
    public static final float SPIKE_DAMAGE = 3;

    /** The hold must begin this many ticks or fewer before the hit lands, plus the most a slow connection adds. */
    public static final int PARRY_TICKS = 6, PARRY_PING_TICKS = 4;
    /** The most the client setting "Timing help" adds. */
    public static final int MAX_HELP_TICKS = 4;
    /** A brace raised again sooner than this after the last one can't parry, unless the last one did: no drumming on the key. */
    public static final int PARRY_AGAIN_TICKS = 20;
    public static final double PARRY_STAMINA = 15;
    /** A parried attacker rests this much longer, open. */
    public static final int PARRY_REST_TICKS = 20;
    /** A parry fills this share of a boss's stagger bar. */
    public static final double PARRY_STAGGER = 0.10;
    /** How hard horns or tusks throw a parried attacker back. */
    public static final double PARRY_THROW = 1.2;

    public static int help(int asked) { return Math.max(0, Math.min(MAX_HELP_TICKS, asked)); }

    public static int parryWindow(int latencyMs, int help) {
        return PARRY_TICKS + Math.max(0, Math.min(PARRY_PING_TICKS, (latencyMs + 25) / 50)) + help(help);
    }

    public static boolean tooBig(double attackerHeight, double playerHeight) {
        return attackerHeight > playerHeight * BIG_ATTACKER;
    }

    public enum Result {
        /** The hold does nothing: the hit lands in full. */
        THROUGH,
        STOPPED,
        HALVED,
        /** Too little stamina left: half the damage, and Winded. */
        BROKEN,
        PARRIED
    }

    public record Outcome(Result result, double cost) {
        /** Share of the damage that still lands. */
        public double damage() {
            return switch (result) {
                case THROUGH -> 1;
                case HALVED, BROKEN -> HALVED;
                case STOPPED, PARRIED -> 0;
            };
        }
    }

    public static double braceCost(boolean heavy, Build b, boolean relaxed) {
        double cost = heavy ? BRACE_HEAVY : BRACE_LIGHT;
        if (b.plated()) cost *= PLATED_COST;
        if (b.sturdy()) cost *= STURDY_COST;
        return relaxed ? cost * RELAXED_COST : cost;
    }

    /** As below, for one of the {@code pieces} a move lands as (a fan's quills): each costs, or gives back, its part of the whole. */
    public static Outcome meet(Kind k, boolean big, boolean parry, Build b, double stamina, boolean relaxed, int pieces) {
        Outcome whole = meet(k, big, parry, b, stamina * pieces, relaxed);
        return new Outcome(whole.result(), whole.cost() / pieces);
    }

    /**
     * What a hold does to a hit from a side it covers.
     *
     * @param big    the attacker is {@link #tooBig}
     * @param parry  the hold began in time
     * @param stamina what the player has left
     */
    public static Outcome meet(Kind k, boolean big, boolean parry, Build b, double stamina, boolean relaxed) {
        if (MoveRules.breaksGuard(k)) return new Outcome(Result.BROKEN, stamina);
        if (!MoveRules.shape(k).blockable()) return new Outcome(Result.THROUGH, 0);
        if (parry) return new Outcome(Result.PARRIED, -PARRY_STAMINA);
        boolean heavy = k.weight != Weight.LIGHT;
        if (heavy && big) return new Outcome(Result.THROUGH, 0);
        heavy |= big;
        double cost = braceCost(heavy, b, relaxed);
        if (cost > stamina) return new Outcome(Result.BROKEN, stamina);
        return new Outcome(heavy && !b.armoured() ? Result.HALVED : Result.STOPPED, cost);
    }
}
