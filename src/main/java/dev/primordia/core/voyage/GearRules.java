package dev.primordia.core.voyage;

import java.util.List;
import java.util.Optional;

/**
 * Captain's gear (Spore parity F2): what a captain wears on foot beside their armour, one piece in each of three slots,
 * in three tiers. Every number of it is here. The weapons a captain fights with are body parts, not gear. Pure.
 *
 * <p>Gear fills gaps, it doesn't replace iron and diamond: a shield soaks a hit or two and then needs quiet, a jump pack
 * climbs a ledge, a mender is slower than eating well.
 */
public final class GearRules {
    private GearRules() {}

    public static final int TIERS = 3;

    public enum Slot { SHIELD, MOVEMENT, HELPER }

    /** The pieces. Ids are saved, and name the items ({@code gear_<id>}). {@code badge} is the badge whose tiers give it. */
    public enum Kind {
        SHIELD_BAND("shield_band", Slot.SHIELD, "planet_surveyed"),
        JUMP_PACK("jump_pack", Slot.MOVEMENT, "waymark_taken"),
        GLIDER("glider", Slot.MOVEMENT, "planet_landed"),
        STRIDERS("striders", Slot.MOVEMENT, "relic_set"),
        MENDER("mender", Slot.HELPER, "species_surveyed"),
        PACK_CALLER("pack_caller", Slot.HELPER, "apex_dealt");

        public final String id;
        public final Slot slot;
        public final String badge;

        Kind(String id, Slot slot, String badge) {
            this.id = id;
            this.slot = slot;
            this.badge = badge;
        }

        public static Optional<Kind> byId(String id) {
            for (Kind k : values()) if (k.id.equals(id)) return Optional.of(k);
            return Optional.empty();
        }
    }

    public static int tier(int t) {
        return Math.max(1, Math.min(TIERS, t));
    }

    private static int at(int tier, int a, int b, int c) {
        return switch (tier(tier)) {
            case 1 -> a;
            case 2 -> b;
            default -> c;
        };
    }

    // ---- the shield --------------------------------------------------------------------------------------------

    /** Ticks without being hurt before a shield fills again, and ticks to each point after that. */
    public static final int SHIELD_QUIET = 200, SHIELD_EVERY = 20;

    /** The damage a full shield takes, after armour. */
    public static int shield(int tier) {
        return at(tier, 4, 6, 8);
    }

    /**
     * How much of a hit the shield takes.
     *
     * @param pierces  damage armour doesn't stop either (hunger, the void, magic)
     * @param byPlayer another player's doing
     * @param pvp      the server's creature PvP option
     */
    public static float soaks(float damage, float charge, boolean pierces, boolean byPlayer, boolean pvp) {
        if (pierces || byPlayer && !pvp) return 0;
        return Math.max(0, Math.min(damage, charge));
    }

    // ---- movement ----------------------------------------------------------------------------------------------

    /** The most of a fall one air jump breaks, in blocks: enough for a ledge, never for a drop from any height. */
    public static final float JUMP_BREAKS = 8;

    /** How far a wearer counts as having fallen once they jump in the air. */
    public static float fallAfterJump(float fallen) {
        return Math.max(0, fallen - JUMP_BREAKS);
    }

    /** Jumps in the air before the pack must touch ground again. */
    public static int jumps(int tier) {
        return at(tier, 1, 1, 2);
    }

    /** How fast a jump in the air goes up, in blocks a tick: a plain jump is 0.42. */
    public static double lift(int tier) {
        return at(tier, 50, 62, 62) / 100.0;
    }

    /** The fastest a glider falls, and how fast it carries, in blocks a tick. */
    public static double sink(int tier) {
        return at(tier, 26, 21, 16) / 100.0;
    }

    public static double carry(int tier) {
        return at(tier, 28, 34, 40) / 100.0;
    }

    /** How much faster striders sprint. */
    public static double stride(int tier) {
        return at(tier, 10, 15, 20) / 100.0;
    }

    // ---- the helper --------------------------------------------------------------------------------------------

    /** Health a mender gives its wearer and the friends within {@link #MEND_RANGE}. */
    public static int mends(int tier) {
        return at(tier, 4, 6, 8);
    }

    public static final double MEND_RANGE = 6;

    /** How long a called pack is quickened and toughened, in ticks. */
    public static int rally(int tier) {
        return at(tier, 200, 240, 300);
    }

    /** Ticks before a helper can be used again. */
    public static int rest(Kind k, int tier) {
        return k == Kind.MENDER ? at(tier, 1200, 1000, 800) : k == Kind.PACK_CALLER ? at(tier, 1800, 1500, 1200) : 0;
    }

    // ---- where it comes from -----------------------------------------------------------------------------------

    /** The highest tier empires sell: the third is only earned. */
    public static final int SOLD = 2;

    /** The piece an empire of this temperament sells, if any. */
    public static Optional<Kind> soldBy(String temperament) {
        return Optional.ofNullable(switch (temperament) {
            case "warden", "builder" -> Kind.SHIELD_BAND;
            case "warlike" -> Kind.JUMP_PACK;
            case "scholar" -> Kind.GLIDER;
            case "trader", "hoarder" -> Kind.STRIDERS;
            case "envoy", "devout" -> Kind.MENDER;
            case "minstrel" -> Kind.PACK_CALLER;
            default -> null;
        });
    }

    /** What a tier costs from an empire, and the standing it takes. */
    public static int price(int tier) {
        return EmpireRules.EMBASSY_PRICE * tier(tier);
    }

    public static int standing(int tier) {
        return tier(tier) * 20;
    }

    /** The pieces a badge gives as its tiers are reached. */
    public static List<Kind> from(String badge) {
        return java.util.Arrays.stream(Kind.values()).filter(k -> k.badge.equals(badge)).toList();
    }
}
