package dev.primordia.core.civ.rival;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.DoubleSupplier;
import java.util.function.ToDoubleBiFunction;

/**
 * Trade agreements between lands, by Bannerlord's rules (docs/trade-agreements.md): who makes one with whom, how long it lasts and
 * what breaks it. A land is a civilization, a city that stands alone, or a town of players, by its id. Money is a fifth of theirs. Pure.
 */
public final class TradePacts {
    private TradePacts() {}

    /** Agreements a land may have, the days one lasts, and the score that is enough. */
    public static final int MOST = 2, LASTS = 84;
    public static final double ENOUGH = 50;
    /** What the owner of a city gets for each visit of a partner's caravan. */
    public static final int VISIT = 100;
    /** What breaking one by war costs with the other side, and how long a rival side remembers that. The days are ours: with them it fades by itself. */
    public static final int BROKEN = -50, REMEMBERS = LASTS;
    /** What a war on a partner wins counts this much. */
    public static final double WAR_GAIN = 0.7;
    /** The first days of a world, in which nobody proposes any. */
    public static final int QUIET = 5;

    /** An agreement, and the day it is over. */
    public record Pact(UUID a, UUID b, long until) {
        public boolean has(UUID land) {
            return a.equals(land) || b.equals(land);
        }

        public boolean between(UUID x, UUID y) {
            return a.equals(x) && b.equals(y) || a.equals(y) && b.equals(x);
        }

        public UUID other(UUID land) {
            return a.equals(land) ? b : a;
        }
    }

    /** {@code by} went to war with {@code on} in spite of one, and {@code on} holds it against them. */
    public record Grudge(UUID by, UUID on, long until) {}

    public record State(List<Pact> pacts, List<Grudge> grudges) {
        public static final State NONE = new State(List.of(), List.of());

        public State {
            pacts = List.copyOf(pacts);
            grudges = List.copyOf(grudges);
        }

        public Optional<Pact> between(UUID x, UUID y) {
            return pacts.stream().filter(p -> p.between(x, y)).findFirst();
        }

        public List<Pact> of(UUID land) {
            return pacts.stream().filter(p -> p.has(land)).toList();
        }

        /** What {@code on} holds against {@code by} for an agreement they broke, 0 or under. */
        public int grudge(UUID by, UUID on, long day) {
            return grudges.stream().anyMatch(g -> g.by().equals(by) && g.on().equals(on) && day < g.until()) ? BROKEN : 0;
        }

        public State with(UUID a, UUID b, long day) {
            List<Pact> next = new ArrayList<>(pacts);
            next.removeIf(p -> p.between(a, b));
            next.add(new Pact(a, b, day + LASTS));
            return new State(next, grudges);
        }

        /** War between two ends what they agreed. {@code remembers}: whether the grudge is kept here, and not in a town's own standing. */
        public State war(UUID by, UUID on, long day, boolean remembers) {
            if (between(by, on).isEmpty()) return this;
            List<Grudge> held = new ArrayList<>(grudges);
            held.removeIf(g -> day >= g.until() || g.by().equals(by) && g.on().equals(on));
            if (remembers) held.add(new Grudge(by, on, day + REMEMBERS));
            return new State(pacts.stream().filter(p -> !p.between(by, on)).toList(), held);
        }

        /** Without those of lands that are no more. */
        public State only(Set<UUID> lands) {
            return new State(pacts.stream().filter(p -> lands.contains(p.a()) && lands.contains(p.b())).toList(),
                    grudges.stream().filter(g -> lands.contains(g.by()) && lands.contains(g.on())).toList());
        }

        State day(long day) {
            return new State(pacts.stream().filter(p -> day < p.until()).toList(), grudges.stream().filter(g -> day < g.until()).toList());
        }
    }

    /**
     * A land as its partners see it.
     *
     * @param places its cities, a town of players counted
     * @param wealth how prosperous they are on average, on Bannerlord's scale ({@link WorkshopRules#prosperity})
     * @param safety how safe they are on average, 0 to 100
     * @param town   whether it is a town of players, which answers and proposes for itself
     */
    public record Land(UUID id, int places, double wealth, double safety, boolean town) {}

    /**
     * What an agreement with them is worth to us, 0 to 100.
     *
     * @param border   of all foreign cities next to ours, the share that is theirs, 0 to 1
     * @param relation what our ruler thinks of them, -100 to 100
     */
    public static double score(Land us, Land them, double border, double relation) {
        double alike = 45 * Math.max(0, 2_500 - Math.abs(us.wealth() - them.wealth())) / 2_500, safe = Math.max(-5, Math.min(0, (them.safety() - 85) * 0.4));
        return Math.max(0, Math.min(100, alike + Math.min(30, border * 50) + safe + relation * 0.1 + 2.5));
    }

    /** Whether two may make one at all, but for a war between them. */
    public static boolean allowed(State s, Land us, Land them, double border) {
        return !us.id().equals(them.id()) && us.places() > 0 && them.places() > 0 && border > 0 && s.between(us.id(), them.id()).isEmpty()
                && s.of(us.id()).size() < MOST && s.of(them.id()).size() < MOST;
    }

    /** Whether the side that is asked says yes. */
    public static boolean agrees(double score) {
        return score >= ENOUGH;
    }

    /** How likely one of a land's cities is to propose on a day. In Bannerlord each clan does; ours have a city each. */
    public static double chance(int places) {
        return 0.25 * Math.min(0.33, 1.0 / (places + 2));
    }

    /** What a dawn brought. */
    public record Event(Kind kind, UUID by, UUID with) {
        public enum Kind {MADE, OVER, OFFERED}
    }

    public record Dawn(State state, List<Event> events) {}

    /**
     * A dawn: what is over ends, and each rival land may propose to one other land, picked by chance. A town of players gets an offer,
     * and answers for itself.
     *
     * @param may whether two could agree now for all else: at peace, and the town has met them
     */
    public static Dawn dawn(State was, List<Land> lands, ToDoubleBiFunction<UUID, UUID> border, ToDoubleBiFunction<UUID, UUID> relation, java.util.function.BiPredicate<UUID, UUID> may,
                            long day, DoubleSupplier luck) {
        State now = was.day(day);
        List<Event> events = new ArrayList<>();
        for (Pact p : was.pacts()) if (day >= p.until()) events.add(new Event(Event.Kind.OVER, p.a(), p.b()));
        if (day < QUIET) return new Dawn(now, events);
        for (Land us : lands) {
            if (us.town()) continue;
            for (int i = 0; i < us.places(); i++) {
                if (luck.getAsDouble() >= chance(us.places())) continue;
                List<Land> others = lands.stream().filter(o -> !o.id().equals(us.id())).toList();
                if (others.isEmpty()) break;
                Land them = others.get(Math.min(others.size() - 1, (int) (luck.getAsDouble() * others.size())));
                double near = border.applyAsDouble(us.id(), them.id());
                if (!allowed(now, us, them, near) || !may.test(us.id(), them.id()) || score(us, them, near, relation.applyAsDouble(us.id(), them.id())) <= ENOUGH) continue;
                if (them.town()) events.add(new Event(Event.Kind.OFFERED, us.id(), them.id()));
                else if (agrees(score(them, us, border.applyAsDouble(them.id(), us.id()), relation.applyAsDouble(them.id(), us.id())))) {
                    now = now.with(us.id(), them.id(), day);
                    events.add(new Event(Event.Kind.MADE, us.id(), them.id()));
                }
            }
        }
        return new Dawn(now, events);
    }
}
