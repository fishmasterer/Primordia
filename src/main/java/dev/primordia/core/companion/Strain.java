package dev.primordia.core.companion;

/**
 * How hot a player's shooting part has run (Sky, 23 Dec 2026): there is no recharge after a shot, but each heats the organ,
 * and at full heat it <b>overheats</b> and won't fire until it is cold again. Stop before that and it starts to cool by
 * itself after a breath, so short bursts keep it going. Winding up keeps the heat in. How many shots it takes and how long
 * it cools are the part's {@link FireRule}.
 *
 * <p>Creatures don't run hot: they pace their shots ({@link Shot#cooldownTicks}).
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
    public static int shots(Shot s) { return FireRule.of(s).shots(); }

    /** From full heat to cold, at the first level of a part, ticks. */
    public static int coolTicks(Shot s) { return FireRule.of(s).coolTicks(); }

    /** The most a whole burst does, in the shooter's attacks. */
    public static double burst(Shot s) { return shots(s) * FireRule.of(s).worth(s); }

    /** Attacks a second while firing without a pause. */
    public static double firing(Shot s) { return 20 * FireRule.of(s).worth(s) / FireRule.of(s).pace(); }

    /** Attacks a second from firing {@code shots} in a row and waiting until the part is cold. */
    public static double rate(Shot s, int shots) {
        double cools = shots >= shots(s) ? coolTicks(s) : BREATH_TICKS + coolTicks(s) * (double) shots / shots(s);
        return 20 * shots * FireRule.of(s).worth(s) / (shots * FireRule.of(s).pace() + cools);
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
        return shot(FireRule.of(s), now, share);
    }

    /** Heated by something else than a shot, by {@code more} of full. */
    public Strain warmed(double more, int cools, long now) {
        double h = Math.min(1, at(now) + more);
        return new Strain(h, h >= 1 ? now : now + BREATH_TICKS, Math.max(1, cools), h >= 1);
    }

    /** The same for any rule, such as the earth throw's ({@link EarthThrow}). */
    public Strain shot(FireRule rule, long now, double share) {
        double h = Math.min(1, at(now) + 1.0 / rule.shots());
        boolean out = h > 1 - 0.5 / rule.shots(); // a sliver of cooling between shots doesn't buy one more
        return new Strain(out ? 1 : h, out ? now : now + BREATH_TICKS, Math.max(1, (int) Math.round(rule.coolTicks() * share)), out);
    }
}
