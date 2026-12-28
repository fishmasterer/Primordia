package dev.primordia.core.civ.war;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * An army of rival lords (docs/lord-armies.md): one who gathered it and those they called. Every lord is named by their city, which
 * has one.
 *
 * @param leader   the city of whoever gathered it, who alone decides where it goes
 * @param called   the cities of the lords called, joined or still on the way
 * @param joined   those of them who have come and now stand with the leader
 * @param target   the city it was gathered to besiege
 * @param place    the city it gathers at
 * @param since    the tick it was called, and {@code clock} the tick the leader reached the place, 0 until then
 * @param marching whether it has set out; until then it waits for the called
 * @param cohesion how well it holds together, 100 at first, and {@code day} the day that was last counted down
 */
public record LordArmy(UUID leader, List<UUID> called, List<UUID> joined, UUID target, UUID place, long since, long clock, boolean marching, double cohesion, long day) {
    public LordArmy {
        called = List.copyOf(called);
        joined = List.copyOf(joined);
    }

    public boolean has(UUID city) {
        return leader.equals(city) || called.contains(city);
    }

    public boolean isJoined(UUID city) {
        return joined.contains(city);
    }

    public LordArmy join(UUID city) {
        if (!called.contains(city) || joined.contains(city)) return this;
        List<UUID> now = new ArrayList<>(joined);
        now.add(city);
        return new LordArmy(leader, called, now, target, place, since, clock, marching, cohesion, day);
    }

    /** Whoever went by one id goes by another. */
    public LordArmy renamed(UUID was, UUID now) {
        java.util.function.UnaryOperator<UUID> f = c -> c.equals(was) ? now : c;
        return new LordArmy(f.apply(leader), called.stream().map(f).toList(), joined.stream().map(f).toList(), target, place, since, clock, marching, cohesion, day);
    }

    public LordArmy without(UUID city) {
        return new LordArmy(leader, called.stream().filter(c -> !c.equals(city)).toList(), joined.stream().filter(c -> !c.equals(city)).toList(), target, place, since, clock, marching, cohesion, day);
    }

    public LordArmy clock(long tick) {
        return new LordArmy(leader, called, joined, target, place, since, tick, marching, cohesion, day);
    }

    public LordArmy march() {
        return new LordArmy(leader, called, joined, target, place, since, clock, true, cohesion, day);
    }

    public LordArmy cohesion(double now, long onDay) {
        return new LordArmy(leader, called, joined, target, place, since, clock, marching, Math.max(0, Math.min(ArmyRules.COHESION, now)), onDay);
    }
}
