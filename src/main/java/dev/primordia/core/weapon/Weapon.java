package dev.primordia.core.weapon;

import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * One weapon that exists. It is kept in its owner's {@link WeaponBook} and nowhere else: a body only shows it, so copying a
 * body never copies a weapon.
 *
 * @param from   who made it, or whose it was
 * @param won    taken in a fight by the one who has it, and so worth more to take apart; lost for good when it changes hands
 * @param wearer the player or creature that wears it now
 * @param enchants the books put on it, with their levels
 */
public record Weapon(UUID id, Design design, Quality quality, String from, boolean won, Optional<UUID> wearer, Map<Enchant, Integer> enchants) {
    public Weapon { enchants = Enchant.clean(enchants, design.family()); }

    /** With no books on it. */
    public Weapon(UUID id, Design design, Quality quality, String from, boolean won, Optional<UUID> wearer) { this(id, design, quality, from, won, wearer, Map.of()); }

    /** Credits a plain weapon of each tier is worth. */
    private static final double[] WORTH = {60, 165, 450, 1250};

    public Piece.Family family() { return design.family(); }

    /** For claws and jaws; a tail has {@link #tail} and a shooter {@link #shooter}. */
    public WeaponStats stats() { return WeaponStats.of(design, quality); }

    /** What it counts as against another player, unless the server is at war. */
    public WeaponStats heldStats() { return WeaponStats.of(design.heldTo(WeaponStats.PLAYER_TIER), quality); }

    public TailStats tail() { return TailStats.of(design, quality); }

    public TailStats heldTail() { return TailStats.of(design.heldTo(WeaponStats.PLAYER_TIER), quality); }

    public ShooterStats shooter() { return ShooterStats.of(design, quality); }

    public ShooterStats heldShooter() { return ShooterStats.of(design.heldTo(WeaponStats.PLAYER_TIER), quality); }

    public String title() { return (quality == Quality.PLAIN ? "" : quality.title + " ") + (quality == Quality.PLAIN ? design.title() : design.title().toLowerCase(java.util.Locale.ROOT)); }

    public int worth() { return worth(design, quality); }

    public static int worth(Design d, Quality q) { return (int) Math.round(worth(d) * q.worth); }

    /** What it is worth when it comes out plain. Between two tiers it rises by the same share for each step. */
    static double worth(Design d) {
        double t = d.tier() - 1;
        int low = Math.min(WORTH.length - 2, (int) t);
        return WORTH[low] * Math.pow(WORTH[low + 1] / WORTH[low], t - low);
    }

    Weapon wornBy(UUID who) { return new Weapon(id, design, quality, from, won, Optional.ofNullable(who), enchants); }

    /** As it is for whoever gets it next. */
    Weapon handedOver() { return new Weapon(id, design, quality, from, false, Optional.empty(), enchants); }

    /** With one more book on it. Only after {@link Enchant#bar}. */
    public Weapon with(Enchant e, int level) {
        Map<Enchant, Integer> now = new EnumMap<>(Enchant.class);
        now.putAll(enchants);
        now.put(e, Math.min(e.most, level));
        return new Weapon(id, design, quality, from, won, wearer, now);
    }
}
