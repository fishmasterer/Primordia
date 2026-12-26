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
 * The family living in one House, on offer in a city, or on its way from one (docs/town-families.md).
 *
 * @param days  days it had the wants its next {@link Step} takes; a day without them doesn't count, and takes none away
 * @param name  its own for good, wherever it lives
 * @param city  the city it came from, whose kind it is; empty for the town's own kind
 * @param young whether its young one has hatched
 * @param owed  whether the players have done it a favour, which it has to have to become {@link Step#ROOTED}
 * @param ask   the favour it waits for
 * @param unwilling whether it was taken by force ({@link FamilyForce}) and hasn't settled since
 */
public record Family(Trade trade, List<Want> wants, Step step, int days, HouseNames.Name name, Optional<UUID> city, boolean young, boolean owed, Optional<Favour.Ask> ask, boolean unwilling) {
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
        return new Family(trade, List.of(near, street, pick(r, Want.Kind.COMPANY)), Step.NEW, 0, name, city, false, false, Optional.empty(), false);
    }

    /** How many times longer an unwilling family takes to settle, and to do a piece of work. */
    public static final int SLOWER = 2;

    /** The same family, led away against its will. */
    public Family taken() {
        return new Family(trade, wants, step, days, name, city, young, owed, ask, true);
    }

    /** Days its wants must be met for its next step. */
    public int daysToNext() {
        return step.next().days * (unwilling ? SLOWER : 1);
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
        return dawn(met, 0);
    }

    /** The same, where the next step takes {@code fewer} days, though never less than one. */
    public Family dawn(int met, int fewer) {
        Step next = step.next();
        if (next == step || met < next.wants) return this;
        int needs = Math.max(1, next.days - fewer) * (unwilling ? SLOWER : 1);
        if (days + 1 >= needs && (next != Step.ROOTED || owed)) return new Family(trade, wants, next, 0, name, city, young, owed, ask, false);
        return days >= needs ? this : new Family(trade, wants, step, days + 1, name, city, young, owed, ask, unwilling);
    }

    /** Whether it may ask the players a favour: once it has settled, and until one was done. */
    public boolean mayAsk() {
        return step == Step.SETTLED && !owed && ask.isEmpty();
    }

    public Family asking(Optional<Favour.Ask> a) {
        return new Family(trade, wants, step, days, name, city, young, owed, a, unwilling);
    }

    /** The players did what it asked. */
    public Family thanked() {
        return new Family(trade, wants, step, days, name, city, young, true, Optional.empty(), unwilling);
    }

    public Family withYoung() {
        return new Family(trade, wants, step, days, name, city, true, owed, ask, unwilling);
    }

    /** Whether its young one waits for a free place. */
    public boolean expecting() {
        return !young && step.atLeast(Step.SETTLED);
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
