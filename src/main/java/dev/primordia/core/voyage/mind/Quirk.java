package dev.primordia.core.voyage.mind;

import dev.primordia.core.voyage.SpiceRules;

import java.util.Locale;
import java.util.Optional;

/**
 * The quirk an empire has on top of its temperament (brief I, "traits"; Spore keeps the same three as {@code cEmpire}'s
 * trait). About a quarter of empires have each, and a quarter none, drawn from the world seed. Spore's files show the
 * field but not where it is used, so what each does is ours. Pure.
 */
public enum Quirk {
    NONE(1, 1, 1, 1, 1),
    /** Gifts count for less, deals must be better, its jobs pay less. */
    STINGY(0.75, 1.25, 0.8, 1, 1),
    /** The reverse, and an ally of long standing gives a star twice as soon. */
    GENEROUS(1.25, 0.75, 1.2, 2, 1),
    /** One of its worlds falls sick about every {@link #SICK_DAYS} days, so it keeps asking for help; each cure is worth more. */
    ACCIDENT_PRONE(1, 1, 1, 1, 1.5);

    /** About how often a world of an accident-prone empire falls sick. */
    public static final int SICK_DAYS = 6;

    /** What a gift is worth to it, as a share of what it is worth to others. */
    public final double gifts;
    /** Where it accepts an offer, as a share of the fair line (H's offers read this). */
    public final double acceptance;
    /** What its jobs pay, as a share. */
    public final double jobPay;
    /** How much sooner an ally of long standing gives a star. */
    public final double allyGifts;
    /** What curing one of its worlds is worth, as a share. */
    public final double cures;
    public final String id = name().toLowerCase(Locale.ROOT);

    Quirk(double gifts, double acceptance, double jobPay, double allyGifts, double cures) {
        this.gifts = gifts;
        this.acceptance = acceptance;
        this.jobPay = jobPay;
        this.allyGifts = allyGifts;
        this.cures = cures;
    }

    public static Optional<Quirk> byId(String id) {
        for (Quirk q : values()) if (q.id.equals(id)) return Optional.of(q);
        return Optional.empty();
    }

    /** An empire's quirk from the world seed: a quarter each. */
    public static Quirk roll(long seed, String empireId) {
        long h = SpiceRules.mix(seed ^ SpiceRules.mix(empireId.hashCode() * 0x9E3779B97F4A7C15L + 0x51ED));
        return values()[(int) Math.floorMod(h >> 7, 4L)];
    }

    /** Whether one of an accident-prone empire's worlds falls sick today: about one day in {@link #SICK_DAYS}, the same however often asked. */
    public boolean sickToday(long seed, String empireId, long day) {
        if (this != ACCIDENT_PRONE) return false;
        long h = SpiceRules.mix(seed ^ SpiceRules.mix(empireId.hashCode() * 31L + day * 0x632BE59BD9B4E019L));
        return Math.floorMod(h, (long) SICK_DAYS) == 0;
    }
}
