package dev.primordia.core.companion;

/**
 * How hot a player's Space weapon part has run (Sky, 23 Dec 2026): no wait after each shot, but each heats the organ, and
 * at full heat it <b>overheats</b> and won't fire until it is cold again. Stop before that and it starts to cool by itself
 * after a breath, so short bursts keep it going. Winding up and holding to aim keep the heat in.
 *
 * <p>Creatures don't run hot: they pace their shots ({@link Shot#cooldownTicks}) to about the same over time.
 *
 * @param heat 0 to 1, as of {@code coolsFrom}
 * @param coolsFrom when it starts to cool, or {@link #HELD} while a shot is being wound up
 * @param coolTicks how long it takes from full to cold
 * @param overheated it won't fire until it is cold
 */
public record Strain(double heat, long coolsFrom, int coolTicks, boolean overheated) {
    public static final Strain COLD = new Strain(0, 0, 1, false);
    /** The breath it takes before it starts to cool, unless it overheated. */
    public static final int BREATH_TICKS = 20;
    private static final long HELD = Long.MAX_VALUE;

    /** How many shots in a row it takes to overheat. */
    public static int shots(Shot s) {
        return switch (s) {
            case BEAM -> 6;
            case RAIL -> 3;
            default -> 4;
        };
    }

    /** From full heat to cold, at the first level of a part, ticks. */
    public static int coolTicks(Shot s) {
        return switch (s) {
            case BEAM -> 210;
            case RAIL -> 320;
            case STUN -> 190;
            default -> 280;
        };
    }

    /** The most a whole burst does, in the shooter's attacks: no part goes over 6. */
    public static double burst(Shot s) { return shots(s) * s.count * s.damage; }

    /** Attacks a second from firing {@code shots} in a row and waiting until the part is cold. The most any part gives is 0.3. */
    public static double rate(Shot s, int shots) {
        double cools = shots >= shots(s) ? coolTicks(s) : BREATH_TICKS + coolTicks(s) * (double) shots / shots(s);
        return 20 * shots * s.count * s.damage / (shots * (s.tell() + s.after()) + cools);
    }

    public double at(double now) {
        return coolsFrom == HELD || now <= coolsFrom ? heat : Math.max(0, heat - (now - coolsFrom) / coolTicks);
    }

    /** Too hot to fire. */
    public boolean spent(long now) { return overheated && at(now) > 0; }

    /** Ticks until an overheated part will fire again. */
    public int left(long now) { return overheated ? (int) Math.ceil(at(now) * coolTicks) : 0; }

    /** A shot is being wound up: the heat stays in. */
    public Strain wind(long now) { return new Strain(at(now), HELD, coolTicks, false); }

    /** A shot left, or was lost: either way it cost its heat. A better part cools faster, by {@code share}. */
    public Strain shot(Shot s, long now, double share) {
        double h = Math.min(1, at(now) + 1.0 / shots(s));
        boolean out = h > 1 - 0.5 / shots(s); // a sliver of cooling between shots doesn't buy one more
        return new Strain(out ? 1 : h, out ? now : now + BREATH_TICKS, Math.max(1, (int) Math.round(coolTicks(s) * share)), out);
    }
}
