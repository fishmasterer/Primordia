package dev.primordia.core.voyage.fight;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;

/**
 * Spore's Planet Buster as our World breaker: from orbit, one bought charge ends a planet for good. For many players it
 * is refused wherever anybody built, lives, stands or has left something, so nobody's work can go with a planet, whether
 * they are online or not.
 */
public final class WorldBreaking {
    private WorldBreaking() {}

    /** What {@code ToolBadges} knows the charge by. */
    public static final String BADGES = "world_breaker";
    /** A charge's price: Spore's 5,000,000. */
    public static final int PRICE = dev.primordia.core.voyage.EmpireRules.fromSpore(5_000_000);
    /** Ticks it charges for, with the ship held still. */
    public static final int CHARGE = 10 * 20;
    /** How far the ship may drift while it charges, and how far off a planet's ground may be, in blocks. */
    public static final double DRIFT = 8, RANGE = 400;
    /** How far empires hear of it, on the galaxy map: Spore's 10 parsecs. */
    public static final double HEARD = 44;

    /** What is at the planet a breaker is aimed at. */
    public record Target(boolean on, boolean made, boolean colony, boolean claimed, boolean built, boolean someone, boolean anothersStar, boolean war, Optional<String> barred) {}

    /** Why a planet can't be broken, or empty: the end of a message's key. */
    public static Optional<String> refusal(Target t) {
        if (!t.on) return Optional.of("off");
        if (!t.made) return Optional.of("story");
        if (t.colony) return Optional.of("colony");
        if (t.claimed) return Optional.of("claimed");
        if (t.built) return Optional.of("built");
        if (t.someone) return Optional.of("someone");
        if (t.anothersStar) return Optional.of("anothers_star");
        if (!t.war) return Optional.of("no_war");
        return t.barred;
    }

    /** How far along a look a ball is first met, or -1. The look is one long. */
    public static double meets(double ex, double ey, double ez, double lx, double ly, double lz, double x, double y, double z, double radius) {
        double dx = x - ex, dy = y - ey, dz = z - ez, along = dx * lx + dy * ly + dz * lz;
        double off = dx * dx + dy * dy + dz * dz - along * along, r = radius * radius;
        if (off > r) return -1;
        double at = along - Math.sqrt(r - off);
        return at < 0 ? -1 : at;
    }

    /** A lump of what is left: its middle from the planet's, and its size. */
    public record Lump(int x, int y, int z, int radius) {}

    /** The rubble where a planet was. */
    public static List<Lump> rubble(double radius, long seed) {
        Random r = new Random(seed);
        List<Lump> out = new ArrayList<>();
        for (int i = 0; i < 24; i++) {
            double a = r.nextDouble() * 2 * Math.PI, far = radius * (0.2 + 0.8 * r.nextDouble());
            out.add(new Lump((int) (Math.cos(a) * far), (int) ((r.nextDouble() - 0.5) * radius * 0.5), (int) (Math.sin(a) * far), 2 + r.nextInt(3)));
        }
        return out;
    }
}
