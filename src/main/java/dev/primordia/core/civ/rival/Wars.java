package dev.primordia.core.civ.rival;

import dev.primordia.core.people.Chain;
import dev.primordia.core.people.WarWays;
import dev.primordia.core.people.WayOfLife;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.DoubleSupplier;
import java.util.function.ToDoubleBiFunction;

/**
 * Who is at war with whom, and each side's dawn: weigh war with one neighbour, weigh peace with one enemy ({@link WarRules},
 * docs/wars.md). A side is a civilization, or a city that stands alone, by its id. Pure.
 */
public final class Wars {
    private Wars() {}

    /**
     * A war. {@code a} began it. What each side lost, took and raided is counted for the peace.
     *
     * @param troops how many troops both sides had together when it began
     */
    public record War(UUID a, UUID b, long began, int troops, int lostA, int lostB, int tookA, int tookB, int raidsA, int raidsB) {
        /** The same war a day younger: a day it stood still doesn't count. */
        public War later() {
            return new War(a, b, began + 1, troops, lostA, lostB, tookA, tookB, raidsA, raidsB);
        }

        public boolean has(UUID side) {
            return a.equals(side) || b.equals(side);
        }

        public boolean between(UUID x, UUID y) {
            return a.equals(x) && b.equals(y) || a.equals(y) && b.equals(x);
        }

        public UUID other(UUID side) {
            return a.equals(side) ? b : a;
        }

        public int losses() {
            return lostA + lostB;
        }

        /** With so many more of a side's troops fallen, cities taken by it and raids done by it. */
        public War with(UUID side, int lost, int took, int raids) {
            return a.equals(side) ? new War(a, b, began, troops, lostA + lost, lostB, tookA + took, tookB, raidsA + raids, raidsB)
                    : new War(a, b, began, troops, lostA, lostB + lost, tookA, tookB + took, raidsA, raidsB + raids);
        }

        /** A side's score in it ({@link WarRules#tally}), by what the other has now. */
        public double tally(UUID side, int theirTroops, int theirCities) {
            boolean first = a.equals(side);
            return WarRules.tally(first ? lostB - lostA : lostA - lostB, theirTroops, first ? tookA - tookB : tookB - tookA, theirCities, first ? raidsA - raidsB : raidsB - raidsA);
        }
    }

    /** Two sides that made peace may not fight again before a day. */
    public record Truce(UUID a, UUID b, long until) {
        public boolean between(UUID x, UUID y) {
            return a.equals(x) && b.equals(y) || a.equals(y) && b.equals(x);
        }
    }

    public record State(List<War> wars, List<Truce> truces) {
        public static final State NONE = new State(List.of(), List.of());

        public State {
            wars = List.copyOf(wars);
            truces = List.copyOf(truces);
        }

        public Optional<War> war(UUID x, UUID y) {
            return wars.stream().filter(w -> w.between(x, y)).findFirst();
        }

        public List<War> of(UUID side) {
            return wars.stream().filter(w -> w.has(side)).toList();
        }

        public boolean truce(UUID x, UUID y, long day) {
            return truces.stream().anyMatch(t -> t.between(x, y) && day < t.until());
        }

        public State with(War w) {
            List<War> next = new ArrayList<>(wars);
            next.removeIf(o -> o.between(w.a(), w.b()));
            next.add(w);
            return new State(next, truces);
        }

        /** Peace between two, and a truce of {@link WarRules#REST} dawns. */
        public State peace(UUID x, UUID y, long day) {
            List<War> next = new ArrayList<>(wars);
            next.removeIf(o -> o.between(x, y));
            List<Truce> rest = new ArrayList<>(truces);
            rest.removeIf(t -> t.between(x, y) || day >= t.until());
            rest.add(new Truce(x, y, day + WarRules.REST));
            return new State(next, rest);
        }

        /** Without a side that is no more, and without truces that are over. */
        public State without(UUID side, long day) {
            return new State(wars.stream().filter(w -> !w.has(side)).toList(), truces.stream().filter(t -> !t.a().equals(side) && !t.b().equals(side) && day < t.until()).toList());
        }
    }

    /**
     * A side as its dawn sees it.
     *
     * @param troops how many troops it has, and {@code cities} how many cities
     * @param valour steps of valour of its ruler, and {@code caution}
     */
    public record Realm(UUID id, double land, double strength, double walls, int troops, int cities, int valour, int caution) {
        /** A side with nobody behind walls. */
        public Realm(UUID id, double land, double strength, int troops, int cities, int valour, int caution) {
            this(id, land, strength, 0, troops, cities, valour, caution);
        }

        WarRules.Side side() {
            return new WarRules.Side(land, strength);
        }

        /** As an enemy weighing peace sees it: {@code walls}, the part of its strength in garrisons, counts {@link WarRules#BEHIND_WALLS}. */
        WarRules.Side asEnemy() {
            return new WarRules.Side(land, strength - (1 - WarRules.BEHIND_WALLS) * Math.min(strength, walls));
        }
    }

    /** What a dawn brought. */
    public record Event(Kind kind, UUID by, UUID with) {
        /** OFFER: {@code by} would make peace with a side of players, who have to answer. */
        public enum Kind {WAR, PEACE, OFFER}
    }

    public record Dawn(State state, List<Event> events) {}

    /** The sides that are players' towns ({@code docs/town-wars.md}). They weigh nothing at dawn: their players decide. */
    public interface Towns {
        Towns NONE = new Towns() {
            @Override public boolean is(UUID side) { return false; }
            @Override public boolean open(UUID by, UUID town) { return false; }
            @Override public boolean still(War w) { return false; }
        };

        boolean is(UUID side);

        /** Whether {@code by} may declare war on this side of players now. */
        boolean open(UUID by, UUID town);

        /** Whether a war stands still, as it does while none of its players is there. */
        boolean still(War w);
    }

    /** What kind of people stands behind each side, by its capital: that decides who picks a fight ({@link WarWays}). */
    public interface Peoples {
        /** As if there were no bodies: everybody weighs war by the sum alone. */
        Peoples NONE = new Peoples() {
            @Override public WayOfLife way(UUID side) { return WayOfLife.WING; }
            @Override public Chain.Link link(UUID us, UUID them) { return Chain.Link.NONE; }
            @Override public boolean struck(UUID us, UUID by) { return false; }
        };

        WayOfLife way(UUID side);

        /** What the second side's people is to the first's. */
        Chain.Link link(UUID us, UUID them);

        /** Whether the second raided or besieged a place of the first's in the last {@link WarWays#remembers} dawns. */
        boolean struck(UUID us, UUID by);
    }

    /** A side with more than this share of all the cities there are begins no new war: nothing else stops the largest from taking everything. Ours. */
    public static final double ENOUGH_LAND = 0.5;

    /**
     * One dawn for every side, in the order given. Each weighs war with one neighbour picked by chance, and peace with one enemy.
     *
     * @param border  of all foreign cities next to the first side's, the share that is the second's
     * @param dislike how far under 0 the first side's opinion of the second is, 0 to 100
     * @param luck    0 to 1, asked for every throw
     */
    public static Dawn dawn(State state, List<Realm> realms, ToDoubleBiFunction<UUID, UUID> border, ToDoubleBiFunction<UUID, UUID> dislike, long day, DoubleSupplier luck) {
        return dawn(state, realms, border, dislike, (a, b) -> 1, day, luck);
    }

    /** The same. {@code gain}: how much of what the first side could win from the second counts, 1 for all of it. */
    public static Dawn dawn(State state, List<Realm> realms, ToDoubleBiFunction<UUID, UUID> border, ToDoubleBiFunction<UUID, UUID> dislike, ToDoubleBiFunction<UUID, UUID> gain, long day, DoubleSupplier luck) {
        return dawn(state, realms, border, dislike, gain, Towns.NONE, day, luck);
    }

    /** The same, with sides of players among them. War on one begins {@link TownWarRules#WARNING} later, and peace with one is only offered. */
    public static Dawn dawn(State state, List<Realm> realms, ToDoubleBiFunction<UUID, UUID> border, ToDoubleBiFunction<UUID, UUID> dislike, ToDoubleBiFunction<UUID, UUID> gain, Towns towns, long day, DoubleSupplier luck) {
        return dawn(state, realms, border, dislike, gain, towns, Peoples.NONE, day, luck);
    }

    /** The same, each side going about it by its people's way of life. */
    public static Dawn dawn(State state, List<Realm> realms, ToDoubleBiFunction<UUID, UUID> border, ToDoubleBiFunction<UUID, UUID> dislike, ToDoubleBiFunction<UUID, UUID> gain, Towns towns, Peoples peoples, long day, DoubleSupplier luck) {
        State now = state;
        List<Event> events = new ArrayList<>();
        int all = realms.stream().mapToInt(Realm::cities).sum();
        for (Realm us : realms) {
            if (us.cities() <= 0 || towns.is(us.id())) continue;
            WayOfLife way = peoples.way(us.id());
            // War, with one neighbour.
            boolean weighs = luck.getAsDouble() < WarRules.WEIGHS;
            // Ours: a side that has just made peace with anyone begins nothing until that truce is over, so that there are quiet days.
            boolean resting = now.truces().stream().anyMatch(t -> (t.a().equals(us.id()) || t.b().equals(us.id())) && day < t.until());
            if (weighs && !resting && us.cities() <= ENOUGH_LAND * all) {
                State at = now;
                List<Realm> near = realms.stream().filter(o -> !o.id().equals(us.id()) && o.cities() > 0 && border.applyAsDouble(us.id(), o.id()) > 0
                        && at.war(us.id(), o.id()).isEmpty() && !at.truce(us.id(), o.id(), day) && (!towns.is(o.id()) || towns.open(us.id(), o.id()))
                        && WarWays.begins(way, peoples.link(us.id(), o.id()), dislike.applyAsDouble(us.id(), o.id()), peoples.struck(us.id(), o.id()))).toList();
                if (!near.isEmpty()) {
                    Realm them = drawn(near, o -> WarWays.eyes(way, !at.of(o.id()).isEmpty()), luck.getAsDouble());
                    double score = WarRules.war(us.side(), them.side(), others(moving(now, towns), realms, us.id(), null), border.applyAsDouble(us.id(), them.id()), dislike.applyAsDouble(us.id(), them.id()), us.valour(), us.caution(), gain.applyAsDouble(us.id(), them.id()));
                    if (WarRules.declares(them.side(), score, WarWays.enough(way, peoples.link(us.id(), them.id()))) && luck.getAsDouble() < WarRules.GOES_AHEAD * WarWays.chance(way)) {
                        now = now.with(new War(us.id(), them.id(), towns.is(them.id()) ? day + TownWarRules.WARNING : day, us.troops() + them.troops(), 0, 0, 0, 0, 0, 0));
                        events.add(new Event(Event.Kind.WAR, us.id(), them.id()));
                    }
                }
            }
            // Peace, with one enemy.
            List<War> fights = now.of(us.id()).stream().filter(w -> day >= w.began() && !towns.still(w) && WarWays.hearsOfPeace(way, day - w.began())).toList();
            if (!fights.isEmpty() && luck.getAsDouble() < WarRules.WEIGHS) {
                War w = fights.get(Math.min(fights.size() - 1, (int) (luck.getAsDouble() * fights.size())));
                Realm them = realms.stream().filter(o -> o.id().equals(w.other(us.id()))).findFirst().orElse(null);
                if (them == null || them.cities() <= 0) {
                    now = now.peace(w.a(), w.b(), day);
                    continue;
                }
                if (towns.is(them.id())) {
                    // Players answer for themselves: the peace is offered to them.
                    if (WarRules.wantsPeace(us.side(), peace(moving(now, towns), realms, w, us, them, border, dislike, way, day))) events.add(new Event(Event.Kind.OFFER, us.id(), them.id()));
                    continue;
                }
                // Two that no longer border each other: the war is over as soon as either asks.
                if (border.applyAsDouble(us.id(), them.id()) <= 0 && border.applyAsDouble(them.id(), us.id()) <= 0) {
                    now = now.peace(w.a(), w.b(), day);
                    events.add(new Event(Event.Kind.PEACE, us.id(), them.id()));
                    continue;
                }
                double ours = peace(moving(now, towns), realms, w, us, them, border, dislike, way, day), theirs = peace(moving(now, towns), realms, w, them, us, border, dislike, peoples.way(them.id()), day);
                if (WarWays.hearsOfPeace(peoples.way(them.id()), day - w.began()) && WarRules.wantsPeace(us.side(), ours) && WarRules.granted(us.side(), them.side(), ours, theirs, day - w.began())) {
                    now = now.peace(w.a(), w.b(), day);
                    events.add(new Event(Event.Kind.PEACE, us.id(), them.id()));
                }
            }
        }
        return new Dawn(now, events);
    }

    /** One of them by chance, each as likely as {@code weight} says. With equal weights it is the one at that share of the list. */
    private static Realm drawn(List<Realm> of, java.util.function.ToDoubleFunction<Realm> weight, double luck) {
        double at = luck * of.stream().mapToDouble(weight).sum();
        for (Realm r : of) if ((at -= weight.applyAsDouble(r)) < 0) return r;
        return of.get(of.size() - 1);
    }

    /** The wars that go on: one that stands still holds nobody back from another, and nobody is weighed down by it. Ours. */
    public static State moving(State state, Towns towns) {
        return new State(state.wars().stream().filter(w -> !towns.still(w)).toList(), state.truces());
    }

    /** What peace in a war is worth to one side of it, whatever its people. */
    public static double peace(State state, List<Realm> realms, War w, Realm us, Realm them, ToDoubleBiFunction<UUID, UUID> border, ToDoubleBiFunction<UUID, UUID> dislike, long day) {
        return peace(state, realms, w, us, them, border, dislike, WayOfLife.WING, day);
    }

    /** The same to a side whose people lives this way. */
    public static double peace(State state, List<Realm> realms, War w, Realm us, Realm them, ToDoubleBiFunction<UUID, UUID> border, ToDoubleBiFunction<UUID, UUID> dislike, WayOfLife way, long day) {
        double ours = w.tally(us.id(), them.troops(), them.cities()), theirs = w.tally(them.id(), us.troops(), us.cities());
        double b = Math.min(1.4 * (0.8 + border.applyAsDouble(us.id(), them.id())), 0.8 + border.applyAsDouble(them.id(), us.id()));
        return WarRules.peace(us.side(), them.asEnemy(), others(state, realms, us.id(), them.id()), b, dislike.applyAsDouble(us.id(), them.id()),
                WarWays.tired(way, WarRules.tired(day - w.began(), w.losses(), w.troops()), (w.a().equals(us.id()) ? w.tookB() : w.tookA()) > 0), WarRules.going(ours, theirs));
    }

    public static boolean grants(State state, List<Realm> realms, War w, Realm town, Realm them, ToDoubleBiFunction<UUID, UUID> border, ToDoubleBiFunction<UUID, UUID> dislike, long day) {
        return grants(state, realms, w, town, them, border, dislike, Peoples.NONE, day);
    }

    /** Whether a side grants the peace a side of players asks for in their war. */
    public static boolean grants(State state, List<Realm> realms, War w, Realm town, Realm them, ToDoubleBiFunction<UUID, UUID> border, ToDoubleBiFunction<UUID, UUID> dislike, Peoples peoples, long day) {
        WayOfLife way = peoples.way(them.id());
        return WarWays.hearsOfPeace(way, day - w.began()) && WarRules.granted(town.side(), them.side(), peace(state, realms, w, town, them, border, dislike, day),
                peace(state, realms, w, them, town, border, dislike, way, day), day - w.began());
    }

    /** The strength of everyone a side is at war with, but for one. */
    public static double others(State state, List<Realm> realms, UUID side, UUID but) {
        double sum = 0;
        for (War w : state.of(side)) {
            UUID o = w.other(side);
            if (o.equals(but)) continue;
            for (Realm r : realms) if (r.id().equals(o)) sum += r.strength();
        }
        return sum;
    }
}
