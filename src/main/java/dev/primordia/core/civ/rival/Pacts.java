package dev.primordia.core.civ.rival;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.DoubleSupplier;
import java.util.function.ToDoubleBiFunction;

/**
 * Alliances between rival civilizations (docs/alliances.md): two neighbours who both fear a stronger one stand together, and when one is attacked
 * the other goes to war for it. A side is a civilization, or a city that stands alone, by its id. Players' towns are none of these. Pure, and none
 * of the numbers is playtested.
 */
public final class Pacts {
    private Pacts() {}

    /** Dawns an alliance lasts before it is weighed anew. */
    public static final int LASTS = 10;
    /** The first days of a world, in which nobody looks for an ally. */
    public static final int QUIET = 5;
    /** The chance each dawn that a side without an ally looks for one. */
    public static final double LOOKS = 0.3;
    /** How large a threat somebody next door is before a side looks for help against them. */
    public static final double FEARS = 3.0;
    /** What an alliance has to be worth, and what adds to it: each step of either threat, the same threat, the same enemy, a trade agreement, and what they think of each other. */
    public static final double ENOUGH = 41, THREAT = 6.9, SAME_THREAT = 8, SAME_ENEMY = 8, TRADE = 4, LIKING = 0.16;
    /** What a side at peace is worth more as an ally, and one at war less. */
    public static final double AT_PEACE = 2, AT_WAR = -0.4;
    /** An enemy more than this many times as strong as both allies together is one nobody goes to war with for another. */
    public static final double HOPELESS = 2;
    /** What a war wins against an ally's enemy counts this much, and against an ally nothing. */
    public static final double WAR_GAIN = 1.3;

    public record Alliance(UUID a, UUID b, long until) {
        public boolean has(UUID side) {
            return a.equals(side) || b.equals(side);
        }

        public UUID other(UUID side) {
            return a.equals(side) ? b : a;
        }
    }

    /** {@code by} is at war with {@code on} for {@code ally}, for as long as that one is. */
    public record Call(UUID by, UUID ally, UUID on) {}

    public record State(List<Alliance> alliances, List<Call> calls) {
        public static final State NONE = new State(List.of(), List.of());

        public State {
            alliances = List.copyOf(alliances);
            calls = List.copyOf(calls);
        }

        /** The ally a side has. It never has two. */
        public Optional<UUID> ally(UUID side) {
            return alliances.stream().filter(p -> p.has(side)).findFirst().map(p -> p.other(side));
        }

        /** The calls whose cause is gone: the one they came for is not at war with that enemy any more, or is no more itself. */
        public List<Call> idle(BiPredicate<UUID, UUID> war) {
            return calls.stream().filter(c -> !war.test(c.ally(), c.on())).toList();
        }

        public boolean allies(UUID a, UUID b) {
            return ally(a).filter(b::equals).isPresent();
        }

        public State with(Alliance p) {
            List<Alliance> next = new ArrayList<>(alliances);
            next.add(p);
            return new State(next, calls);
        }

        public State with(Call c) {
            if (calls.contains(c)) return this;
            List<Call> next = new ArrayList<>(calls);
            next.add(c);
            return new State(alliances, next);
        }

        /** They are allies no longer. A war one fights for the other goes on until that one makes peace. */
        public State without(UUID a, UUID b) {
            return new State(alliances.stream().filter(p -> !(p.has(a) && p.has(b))).toList(), calls);
        }

        /** Those who fight one of two for the other, now that the two make peace: their wars are over too. */
        public List<Call> after(UUID a, UUID b) {
            return calls.stream().filter(c -> c.ally().equals(a) && c.on().equals(b) || c.ally().equals(b) && c.on().equals(a)).toList();
        }

        /** With only the calls there is still a war for: {@code war} says whether two sides are at war. */
        public State still(BiPredicate<UUID, UUID> war) {
            List<Call> kept = calls.stream().filter(c -> war.test(c.by(), c.on())).toList();
            return kept.size() == calls.size() ? this : new State(alliances, kept);
        }

        /** Without the sides that are no more. */
        public State only(Set<UUID> sides) {
            return new State(alliances.stream().filter(p -> sides.contains(p.a()) && sides.contains(p.b())).toList(),
                    calls.stream().filter(c -> sides.contains(c.by()) && sides.contains(c.ally()) && sides.contains(c.on())).toList());
        }

        public State renamed(java.util.function.UnaryOperator<UUID> id) {
            return new State(alliances.stream().map(p -> new Alliance(id.apply(p.a()), id.apply(p.b()), p.until())).toList(),
                    calls.stream().map(c -> new Call(id.apply(c.by()), id.apply(c.ally()), id.apply(c.on()))).toList());
        }
    }

    /**
     * A side as another weighs it.
     *
     * @param looks whether it may be an ally. A side of players may not, but others may fear it
     */
    public record Side(UUID id, double strength, boolean looks) {
        public Side(UUID id, double strength) {
            this(id, strength, true);
        }
    }

    public record Threat(UUID by, double size) {}

    /** How they stand to each other. */
    public interface World {
        /** Of all foreign cities next to the first side's, the share that is the second's. */
        double border(UUID us, UUID them);

        /** What the first thinks of the second, -100 to 100. */
        double opinion(UUID us, UUID them);

        boolean war(UUID a, UUID b);

        boolean trade(UUID a, UUID b);

        /** How many times as strong as it is the second looks to the first: more, if it could prey on it. */
        default double fear(UUID us, UUID them) {
            return 1;
        }
    }

    public record Event(boolean made, UUID a, UUID b) {}

    public record Dawn(State state, List<Event> events) {}

    /** How much a neighbour is to be feared: how much of the border is theirs, and how much stronger they are. */
    public static double threat(double border, double ours, double theirs) {
        return border <= 0 || ours <= 0 ? 0 : Math.min(1.7, 1 + border) + 0.4 + Math.min(3, theirs / ours);
    }

    /** Whom a side fears the most, if anybody enough. */
    public static Optional<Threat> feared(Side us, List<Side> all, ToDoubleBiFunction<UUID, UUID> border) {
        return feared(us, all, border, (a, b) -> 1);
    }

    /** The same, each other side looking {@code fear} times as strong as it is. */
    public static Optional<Threat> feared(Side us, List<Side> all, ToDoubleBiFunction<UUID, UUID> border, ToDoubleBiFunction<UUID, UUID> fear) {
        Threat most = null;
        for (Side o : all) {
            if (o.id().equals(us.id())) continue;
            double size = threat(border.applyAsDouble(us.id(), o.id()), us.strength(), o.strength() * fear.applyAsDouble(us.id(), o.id()));
            if (size >= FEARS && (most == null || size > most.size())) most = new Threat(o.id(), size);
        }
        return Optional.ofNullable(most);
    }

    /** What an alliance between two is worth, or less than nothing if either has nobody to fear, or fears the other. */
    public static double worth(Side a, Side b, List<Side> all, World w) {
        Threat fa = feared(a, all, w::border, w::fear).orElse(null), fb = feared(b, all, w::border, w::fear).orElse(null);
        if (fa == null || fb == null || fa.by().equals(b.id()) || fb.by().equals(a.id())) return Double.NEGATIVE_INFINITY;
        double sum = THREAT * (fa.size() + fb.size()) + LIKING * Math.min(w.opinion(a.id(), b.id()), w.opinion(b.id(), a.id()));
        if (fa.by().equals(fb.by())) sum += SAME_THREAT;
        if (all.stream().anyMatch(o -> w.war(a.id(), o.id()) && w.war(b.id(), o.id()))) sum += SAME_ENEMY;
        if (w.trade(a.id(), b.id())) sum += TRADE;
        return sum + (all.stream().anyMatch(o -> w.war(a.id(), o.id()) || w.war(b.id(), o.id())) ? AT_WAR : AT_PEACE);
    }

    /** One dawn: alliances that have run out end, and each side without one may look for an ally among its neighbours, one picked by chance. */
    public static Dawn dawn(State state, List<Side> sides, World w, long day, DoubleSupplier luck) {
        State now = state.still(w::war);
        List<Event> events = new ArrayList<>();
        for (Alliance p : state.alliances()) if (day >= p.until()) {
            now = now.without(p.a(), p.b());
            // Still worth it to both: they go on without a word.
            Side a = side(sides, p.a()), b = side(sides, p.b());
            if (a != null && b != null && !w.war(a.id(), b.id()) && worth(a, b, sides, w) >= ENOUGH) now = now.with(new Alliance(p.a(), p.b(), day + LASTS));
            else events.add(new Event(false, p.a(), p.b()));
        }
        for (Side us : sides) {
            if (!us.looks() || day < QUIET || luck.getAsDouble() >= LOOKS || now.ally(us.id()).isPresent()) continue;
            State at = now;
            List<Side> near = sides.stream().filter(o -> o.looks() && !o.id().equals(us.id()) && at.ally(o.id()).isEmpty() && w.border(us.id(), o.id()) > 0 && !w.war(us.id(), o.id())).toList();
            if (near.isEmpty()) continue;
            Side them = near.get(Math.min(near.size() - 1, (int) (luck.getAsDouble() * near.size())));
            if (worth(us, them, sides, w) < ENOUGH) continue;
            now = now.with(new Alliance(us.id(), them.id(), day + LASTS));
            events.add(new Event(true, us.id(), them.id()));
        }
        return new Dawn(now, events);
    }

    private static Side side(List<Side> all, UUID id) {
        return all.stream().filter(s -> s.id().equals(id)).findFirst().orElse(null);
    }

    /** What an ally says when the other is attacked. */
    public enum Answer {
        /** They go to war for them. */
        COMES,
        /** They have a war of their own or a truce with the attacker, and stay out of it. */
        EXCUSED,
        /** Nobody could win that war. They stay out of it, and the alliance is over. */
        AFRAID
    }

    /**
     * @param busy whether the ally has a war already, or may not fight the attacker now
     */
    public static Answer called(double attacked, double ally, double attacker, boolean busy) {
        return busy ? Answer.EXCUSED : attacker > HOPELESS * (attacked + ally) ? Answer.AFRAID : Answer.COMES;
    }

    /** What a side could win from another counts this much, by who is whose ally. */
    public static double gain(State s, UUID us, UUID them, BiPredicate<UUID, UUID> war) {
        Optional<UUID> ally = s.ally(us);
        return ally.isEmpty() ? 1 : ally.get().equals(them) ? 0 : war.test(ally.get(), them) ? WAR_GAIN : 1;
    }
}
