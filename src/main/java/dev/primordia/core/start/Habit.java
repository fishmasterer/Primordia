package dev.primordia.core.start;

import dev.primordia.core.genome.Paint;

import java.util.Map;
import java.util.Optional;

/**
 * What a player did most while they were still human. The ship watched them do it ({@link dev.primordia.core.moment.Watch}), so the
 * body it gives them wears a coat to match and already knows one part that does that better. The part still costs DNA, as any other.
 */
public enum Habit {
    HUNTER("mouth_beak", new Paint(0x7A3B2A, 0xE0A04A, 0x2A1712, "solid")),
    FORAGER("mouth_grazer", new Paint(0x5E7A3A, 0xD9CF7A, 0x2C3A1E, "solid")),
    SWIMMER("leg_paddle", new Paint(0x2F6F7C, 0x8FD8C8, 0x17343E, "solid")),
    DIGGER("arm_grasper", new Paint(0x6E6A66, 0xC98F5A, 0x2B2827, "solid")),
    WANDERER("leg_insect", new Paint(0xA9834F, 0xF0DDB0, 0x4A3320, "solid"));

    /** The least anyone has to do of a thing for it to be seen: a kill, a dozen plants, and so on, each worth points below. */
    static final double SEEN = 30;

    /** The part they know of from the start, and the colours they hatch in. */
    public final String part;
    public final Paint coat;

    Habit(String part, Paint coat) {
        this.part = "primordia:" + part;
        this.coat = coat;
    }

    public String id() { return name().toLowerCase(java.util.Locale.ROOT); }

    public static Optional<Habit> byId(String id) {
        for (Habit h : values()) if (h.id().equals(id)) return Optional.of(h);
        return Optional.empty();
    }

    /**
     * How much of each thing a player did, in points: about as many as a minute of it gives.
     *
     * @param kills  animals and monsters killed
     * @param plants plants, leaves and crops taken, and logs felled
     * @param earth  stone, ore, sand and soil dug
     * @param swum   blocks swum or waded
     * @param walked blocks walked and run
     */
    public static Map<Habit, Double> points(int kills, int plants, int earth, double swum, double walked) {
        return Map.of(HUNTER, kills * 30.0, FORAGER, Math.max(0, plants - 15) * 3.0, DIGGER, earth * 1.5, SWIMMER, swum * 0.75,
                // Everyone walks to the shore and breaks grass for seeds, so that much of either says nothing about them.
                WANDERER, Math.max(0, walked - 200) * 0.12);
    }

    /** What they did most, if they did enough of anything to be known by it. */
    public static Optional<Habit> most(Map<Habit, Double> points) {
        Habit best = null;
        for (Habit h : values()) {
            double n = points.getOrDefault(h, 0.0);
            if (n >= SEEN && (best == null || n > points.get(best))) best = h;
        }
        return Optional.ofNullable(best);
    }
}
