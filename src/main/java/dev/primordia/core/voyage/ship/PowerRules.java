package dev.primordia.core.voyage.ship;

import dev.primordia.core.voyage.ship.ShipLayout.Placed;

import java.util.Optional;

/**
 * How a ship's power is shared out in flight. Each system wants a pip for each point its modules draw. With all of them it
 * runs as the ship's numbers say; with fewer it slows, never to less than half; and up to {@link #BOOST} pips more push it
 * past full. The pips given never add up to more than the reactor makes. The server decides; a client only asks.
 */
public final class PowerRules {
    private PowerRules() {}

    /** Pips a system takes past what it wants. */
    public static final int BOOST = 2;
    /** Bits for each system in a packed sharing. */
    private static final int BITS = 6;
    private static final int SET = 1 << 30;
    private static final int COUNT = PowerSystem.values().length;

    /** Pips given to each system, in {@link PowerSystem} order. Immutable. */
    public record Sharing(int engines, int shield, int weapons, int tools, int drive) {
        public int of(PowerSystem s) {
            return switch (s) {
                case ENGINES -> engines;
                case SHIELD -> shield;
                case WEAPONS -> weapons;
                case TOOLS -> tools;
                case DRIVE -> drive;
            };
        }

        public Sharing with(PowerSystem s, int n) {
            int[] v = {engines, shield, weapons, tools, drive};
            v[s.ordinal()] = n;
            return of(v);
        }

        private static Sharing of(int[] v) {
            return new Sharing(v[0], v[1], v[2], v[3], v[4]);
        }

        public int sum() {
            return engines + shield + weapons + tools + drive;
        }

        /** As one number, for the ship's body to sync and save. Never 0. */
        public int pack() {
            int out = SET;
            for (PowerSystem s : PowerSystem.values()) out |= Math.min((1 << BITS) - 1, of(s)) << BITS * s.ordinal();
            return out;
        }

        /** The sharing in a number from {@link #pack}, or empty for 0: nobody has shared this ship's power out yet. */
        public static Optional<Sharing> unpack(int packed) {
            if ((packed & SET) == 0) return Optional.empty();
            int[] v = new int[COUNT];
            for (int i = 0; i < COUNT; i++) v[i] = packed >>> BITS * i & (1 << BITS) - 1;
            return Optional.of(of(v));
        }
    }

    /** What each system wants to run in full. */
    public static Sharing wants(ShipLayout l) {
        int[] v = new int[COUNT];
        for (Placed p : l.modules()) p.variant().ifPresent(m -> PowerSystem.of(m).ifPresent(s -> v[s.ordinal()] += m.power()));
        for (int i = 0; i < COUNT; i++) v[i] = Math.min(v[i], (1 << BITS) - 1 - BOOST);
        return Sharing.of(v);
    }

    /** Every system filled to what it wants, the most needed first, until the power runs out. */
    public static Sharing standard(Sharing wants, int made) {
        Sharing out = new Sharing(0, 0, 0, 0, 0);
        for (PowerSystem s : PowerSystem.FIRST) out = out.with(s, Math.min(wants.of(s), Math.max(0, made - out.sum())));
        return out;
    }

    /** Everything to one system: as many pips as it takes, and none to any other. */
    public static Sharing all(PowerSystem s, Sharing wants, int made) {
        return new Sharing(0, 0, 0, 0, 0).with(s, Math.min(Math.max(0, made), wants.of(s) + BOOST));
    }

    /** Whether a sharing is one this ship could have. */
    public static boolean allowed(Sharing now, Sharing wants, int made) {
        for (PowerSystem s : PowerSystem.values()) if (now.of(s) < 0 || now.of(s) > wants.of(s) + BOOST) return false;
        return now.sum() <= made;
    }

    /** One pip into a system from what is spare, or out of it. The same sharing when that can't be done. */
    public static Sharing move(Sharing now, Sharing wants, int made, PowerSystem s, boolean up) {
        Sharing next = now.with(s, now.of(s) + (up ? 1 : -1));
        return allowed(next, wants, made) ? next : now;
    }

    /**
     * How the systems run under a sharing.
     *
     * @param speed    times the ship's speed and turning
     * @param warp     times the wait before a warp
     * @param mending  times how fast a raised Ward shield mends the hull; its upkeep goes down by as much
     * @param cooldown times each weapon's cooldown
     * @param range    times how far the Lift beam and the scanner reach
     */
    public record Effect(double speed, double warp, double mending, double cooldown, double range) {
        public static final Effect PLAIN = new Effect(1, 1, 1, 1, 1);
    }

    public static Effect effect(Sharing now, Sharing wants) {
        return new Effect(half(now, wants, PowerSystem.ENGINES) * (1 + 0.08 * boost(now, wants, PowerSystem.ENGINES)),
                wait(now, wants, PowerSystem.DRIVE), 1 / wait(now, wants, PowerSystem.SHIELD),
                (1 - 0.1 * boost(now, wants, PowerSystem.WEAPONS)) / half(now, wants, PowerSystem.WEAPONS),
                half(now, wants, PowerSystem.TOOLS) * (1 + 0.1 * boost(now, wants, PowerSystem.TOOLS)));
    }

    /** How much of what a system wants it has, 0 to 1; a system that wants nothing has all of it. */
    public static double share(Sharing now, Sharing wants, PowerSystem s) {
        return wants.of(s) == 0 ? 1 : Math.min(1, now.of(s) / (double) wants.of(s));
    }

    /** Pips a system has past what it wants. */
    public static int boost(Sharing now, Sharing wants, PowerSystem s) {
        return Math.max(0, now.of(s) - wants.of(s));
    }

    private static double half(Sharing now, Sharing wants, PowerSystem s) {
        return 0.5 + 0.5 * share(now, wants, s);
    }

    private static double wait(Sharing now, Sharing wants, PowerSystem s) {
        return (2 - share(now, wants, s)) * (1 - 0.2 * boost(now, wants, s));
    }
}
