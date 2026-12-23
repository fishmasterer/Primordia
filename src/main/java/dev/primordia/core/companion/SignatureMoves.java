package dev.primordia.core.companion;

import dev.primordia.core.companion.MoveRules.Kind;

/**
 * Allies in the fight (combat-allies-reputation plan, A2): each pack member has one signature move, set by its
 * body, that it uses by itself and first on a target you point the Bone Whistle at. The move comes from the first
 * entry below the body has, so you can read it off the silhouette, the same way wild moves are read. A part gives
 * the same move to a wild creature, to an ally and to you. Pure rules.
 */
public final class SignatureMoves {
    private SignatureMoves() {}

    /** One signature move: the move it runs, its name and what it does for you. */
    public enum Signature {
        PIN(Kind.PIN, "Pin", "holds its target for 1.5 s: it can't turn, so its soft side is yours"),
        GORE_SWEEP(Kind.GORE_SWEEP, "Gore sweep", "throws its target up and back, and it lands spent"),
        CHARGE(Kind.CHARGE, "Charge", "knocks down ordinary creatures and fills a quarter of a big one's stagger bar"),
        TAIL_SLAM(Kind.TAIL_SLAM, "Tail slam", "clears everything behind it, so it guards your back"),
        STAND_GUARD(Kind.GUARD, "Stand guard", "bellows, and its target attacks it for 4 s instead of you"),
        SPIT(Kind.SPIT, "Spit", "slows its target"),
        ROAR(Kind.ROAR, "Roar", "fills a big creature's stagger bar and scatters small ones"),
        MAUL(Kind.MAUL, "Maul", "bites for 1.5x on an open or soft target"),
        NIP(Kind.NIP, "Nip", "nips, a light bite that pulls its target's attention for 2 s"),
        QUILL_FAN(Kind.QUILL_FAN, "Quill fan", "looses three quills, and up close all of them land"),
        ACID_LOB(Kind.ACID_LOB, "Acid lob", "lobs acid that leaves a burning pool"),
        BEAM(Kind.BEAM, "Beam", "fires a fast bolt of light"),
        RAIL(Kind.RAIL, "Rail spike", "winds up long and fires a spike that carries far"),
        STUN_BOLT(Kind.STUN_BOLT, "Stun bolt", "stuns from afar and never kills"),
        STUN_FAN(Kind.STUN_FAN, "Shock fan", "throws three sparks that stun and never kill"),
        CLEAVE(Kind.CLEAVE, "Cleave", "cuts across everything in front of it"),
        HAMMER(Kind.HAMMER, "Hammer blow", "knocks its target back"),
        STUN_JAB(Kind.STUN_JAB, "Stun jab", "stuns its target and never kills it"),
        STUN_SWEEP(Kind.STUN_SWEEP, "Shock sweep", "stuns everything in front of it and never kills");

        public final Kind kind;
        public final String displayName, effect;

        Signature(Kind kind, String displayName, String effect) {
            this.kind = kind;
            this.displayName = displayName;
            this.effect = effect;
        }

        /** A shot recharges on its own time and is fired by the body's own choice of moves, not on the signature's clock. */
        public boolean isShot() { return Shot.isShot(kind); }

        /** The signature that makes this move, or empty. */
        public static java.util.Optional<Signature> of(Kind k) {
            for (Signature s : values()) if (s.kind == k) return java.util.Optional.of(s);
            return java.util.Optional.empty();
        }

        public static Signature of(int ordinal) {
            Signature[] all = values();
            return ordinal >= 0 && ordinal < all.length ? all[ordinal] : NIP;
        }
    }

    /** Recharge between signature moves, ticks (10 s). */
    public static final int COOLDOWN_TICKS = 200;
    /** How long a pin holds, ticks. */
    public static final int PIN_TICKS = 30;
    /** How long a gored target lies spent, ticks. */
    public static final int GORE_SPENT_TICKS = 20;
    /** How long Stand guard and Nip hold the target's attention, ticks. */
    public static final int GUARD_TAUNT_TICKS = 80, NIP_TAUNT_TICKS = 40;
    /** An ally's charge fills this share of a big creature's stagger bar; an ordinary one is knocked down this long. */
    public static final double CHARGE_STAGGER_SHARE = 0.25;
    public static final int CHARGE_KNOCKDOWN_TICKS = 30;
    /** An ally's charge runs from this far, blocks. */
    public static final double CHARGE_MIN = 4, CHARGE_MAX = 12;

    /** The signature move a body has. */
    public static Signature of(MoveRules.Body body) {
        if (body.has(Kind.PIN)) return Signature.PIN;
        for (Kind k : WeaponRules.MELEE) if (body.has(k)) return Signature.of(k).orElseThrow();
        if (body.has(Kind.GORE_SWEEP)) return Signature.GORE_SWEEP;
        if (body.has(Kind.CHARGE)) return Signature.CHARGE;
        if (body.has(Kind.TAIL_SLAM)) return Signature.TAIL_SLAM;
        if (body.sides().front() || body.sides().rear()) return Signature.STAND_GUARD;
        var shot = Shot.of(body.abilities()).orElse(null);
        if (shot != null) return Signature.of(shot.kind).orElseThrow();
        if (body.abilities().contains(Abilities.INTIMIDATE)) return Signature.ROAR;
        if (body.abilities().contains(Abilities.BITE) || body.has(Kind.DOUBLE_SWIPE) || body.has(Kind.CRUNCH)) return Signature.MAUL;
        return Signature.NIP;
    }

    /** Whether the move can start at this distance (blocks between centres) given both bodies' half-widths. */
    public static boolean inRange(Signature s, double distance, double selfRadius, double targetRadius) {
        double gap = distance - selfRadius - targetRadius;
        return switch (s) {
            case CHARGE -> distance >= CHARGE_MIN && distance <= CHARGE_MAX;
            case SPIT, QUILL_FAN, ACID_LOB, BEAM, RAIL, STUN_BOLT, STUN_FAN ->
                    distance >= CreatureTactics.SPIT_MIN && distance <= Shot.byKind(s.kind).orElseThrow().range;
            case ROAR -> gap <= CreatureTactics.ROAR_RANGE;
            case STAND_GUARD -> gap <= 6;
            case TAIL_SLAM -> gap <= MoveRules.shape(Kind.TAIL_SLAM).reach();
            default -> gap <= MoveRules.shape(s.kind).reach() + 0.3;
        };
    }

    // ---- two attackers at a time (C1) ---------------------------------------------------------------------

    /** At most this many wild creatures may be in a tell or strike against one player or ally. */
    public static final int ATTACK_SLOTS = 2;
    /** Creatures waiting for a slot circle at this distance, blocks. */
    public static final double WAIT_MIN = 4, WAIT_MAX = 6;

    /** Whether another attacker may start a move on a target that already has {@code attacking} on it. */
    public static boolean slotFree(int attacking) {
        return attacking < ATTACK_SLOTS;
    }
}
