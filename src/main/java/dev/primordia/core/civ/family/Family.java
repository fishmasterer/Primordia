package dev.primordia.core.civ.family;

import dev.primordia.core.civ.crew.HouseNames;
import dev.primordia.core.progress.Diet;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * The family living in one House, or waiting at the gate for one (docs/town-families.md).
 *
 * @param days  days it had the wants its next {@link Step} takes; a day without them doesn't count, and takes none away
 * @param name  its own for good, wherever it lives
 * @param city  the city it came from, whose kind it is; empty for the town's own kind
 * @param young whether its young one has hatched
 */
public record Family(Trade trade, List<Want> wants, Step step, int days, HouseNames.Name name, Optional<UUID> city, boolean young) {
    public Family {
        wants = List.copyOf(wants);
    }

    /** A family nobody has met yet: a trade its kind can do, and three wants that can all be had together. */
    public static Family roll(Random r, Diet diet, HouseNames.Name name, Optional<UUID> city) {
        List<Trade> trades = Trade.of(diet);
        return of(trades.get(r.nextInt(trades.size())), r, name, city);
    }

    /** The same with a known trade. */
    public static Family of(Trade trade, Random r, HouseNames.Name name, Optional<UUID> city) {
        Want near = pick(r, Want.Kind.NEAR);
        Want street = switch (near) {
            case WORKS -> Want.LIVELY; // a quiet street has no Works
            case MARKET, PLAYHOUSE -> Want.QUIET; // the lively one would be the same want twice
            default -> pick(r, Want.Kind.STREET);
        };
        return new Family(trade, List.of(near, street, pick(r, Want.Kind.COMPANY)), Step.NEW, 0, name, city, false);
    }

    private static Want pick(Random r, Want.Kind kind) {
        List<Want> of = java.util.stream.Stream.of(Want.values()).filter(w -> w.kind == kind).toList();
        return of.get(r.nextInt(of.size()));
    }

    /** How many of its wants a home like this has. */
    public int met(Street s) {
        return (int) wants.stream().filter(w -> w.met(s)).count();
    }

    /** The family at dawn, after a day with {@code met} wants met. */
    public Family dawn(int met) {
        Step next = step.next();
        if (next == step || met < next.wants) return this;
        return days + 1 < next.days ? new Family(trade, wants, step, days + 1, name, city, young) : new Family(trade, wants, next, 0, name, city, young);
    }

    public Family withYoung() {
        return new Family(trade, wants, step, days, name, city, true);
    }

    /** Whether its young one waits for a free place. */
    public boolean expecting() {
        return !young && step.atLeast(Step.SETTLED);
    }

    /** Which of two families suits a home better: the one with more wants met there, or the first. */
    public static int better(int first, int second) {
        return second > first ? 1 : 0;
    }

    /** The plots whose family gives its {@link Trade.Help}: the first {@link Trade#MOST} Rooted ones of each trade, in the order given. */
    public static Set<String> helping(Collection<Map.Entry<String, Family>> families) {
        Map<Trade, Integer> n = new EnumMap<>(Trade.class);
        Set<String> out = new LinkedHashSet<>();
        for (var f : families)
            if (f.getValue().step == Step.ROOTED && n.merge(f.getValue().trade, 1, Integer::sum) <= Trade.MOST) out.add(f.getKey());
        return out;
    }

    /** The trade most of a House's people already work at, for a House that was lived in before families had one. */
    public static Optional<Trade> tradeOf(List<String> jobs) {
        Map<Trade, Integer> n = new EnumMap<>(Trade.class);
        for (String job : jobs) Trade.byJob(job).ifPresent(t -> n.merge(t, 1, Integer::sum));
        return new ArrayList<>(n.entrySet()).stream().max(Map.Entry.<Trade, Integer>comparingByValue().thenComparing(e -> -e.getKey().ordinal())).map(Map.Entry::getKey);
    }
}
