package dev.primordia.core.anim;

import dev.primordia.core.anim.FightPose.Ch;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * One thing a body does, as an animator keys it (docs/holding.md): each {@link Ch} has its own keys at its own ticks, so the hips can lead
 * and the hand come last, and each key says how it is come to. It goes round from {@link #end} to {@link #from} for as long as it is done.
 */
public final class Clip {
    /** How a channel gets to a key: eased both ways, ever faster into it, fast and then slowing into it, or a little past it and back. */
    public enum Ease {
        SOFT, HIT, LAND, OVER;

        double at(double t) {
            return switch (this) {
                case SOFT -> t * t * (3 - 2 * t);
                case HIT -> t * t * t;
                case LAND -> 1 - (1 - t) * (1 - t) * (1 - t);
                case OVER -> 1 + 2.7 * Math.pow(t - 1, 3) + 1.7 * Math.pow(t - 1, 2);
            };
        }
    }

    private record Key(double at, double to, Ease by) {}

    /** The tick it begins again from, the one it does so at, and the one it may be left at once the blow has landed; 0 for any. */
    public final String name;
    public final double from, end, leave;
    private final Map<Ch, List<Key>> keys = new EnumMap<>(Ch.class);

    Clip(String name, double from, double end, double leave) {
        this.name = name;
        this.from = from;
        this.end = end;
        this.leave = leave;
    }

    /** Channels and where each is at that tick. In the order of time for any one channel. */
    Clip key(double at, Ease by, Object... to) {
        for (int i = 0; i < to.length; i += 2) keys.computeIfAbsent((Ch) to[i], c -> new ArrayList<>()).add(new Key(at, ((Number) to[i + 1]).doubleValue(), by));
        return this;
    }

    private static final Map<Ch, Ch> OTHER = Map.of(Ch.ARM, Ch.ARM_LEFT, Ch.OUT, Ch.OUT_LEFT, Ch.BEND, Ch.BEND_LEFT, Ch.IN, Ch.IN_LEFT,
            Ch.ARM_LEFT, Ch.ARM, Ch.OUT_LEFT, Ch.OUT, Ch.BEND_LEFT, Ch.BEND, Ch.IN_LEFT, Ch.IN);
    private static final java.util.Set<Ch> SIDEWAYS = java.util.EnumSet.of(Ch.TWIST, Ch.YAW, Ch.ROLL, Ch.SPIN, Ch.CURL);

    /** The same with the other hand. */
    public Clip mirrored() {
        Clip c = new Clip(name + "'", from, end, leave);
        keys.forEach((ch, on) -> c.keys.put(OTHER.getOrDefault(ch, ch), SIDEWAYS.contains(ch) ? on.stream().map(k -> new Key(k.at, -k.to, k.by)).toList() : on));
        return c;
    }

    /** How the body is at a tick. */
    public FightPose at(double t) {
        double[] out = new double[Ch.values().length];
        keys.forEach((c, on) -> out[c.ordinal()] = at(on, t));
        return new FightPose(out, 0);
    }

    private static double at(List<Key> on, double t) {
        Key was = on.getFirst();
        for (Key k : on) {
            if (t < k.at) return was == k ? k.to : was.to + (k.to - was.to) * k.by.at((t - was.at) / (k.at - was.at));
            was = k;
        }
        return was.to;
    }

    /** Which of its ticks it is at after so many. */
    double phase(double age) {
        return age < end ? age : from + (age - end) % (end - from);
    }
}
