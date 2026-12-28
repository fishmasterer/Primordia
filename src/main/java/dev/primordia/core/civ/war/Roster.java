package dev.primordia.core.civ.war;

import dev.primordia.core.util.Ids;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * The troops of a party or a garrison, as in Bannerlord: stacks of one troop of one species each, with how many are hurt and what
 * they have learnt. Nobody in it has a name, and none of them is a citizen of a town. A stack is a {@link Squad} of any size.
 * Immutable; what it earns, eats and may hold is in {@link RosterRules}.
 */
public record Roster(List<Squad> stacks) {
    public static final Roster NONE = new Roster(List.of());

    public Roster {
        stacks = stacks.stream().filter(s -> s.size() > 0).toList();
    }

    /** What is left of a roster, and what was taken from it; nothing taken is a stack of nobody. */
    public record Split(Roster left, Optional<Squad> taken) {}

    public int size() {
        return stacks.stream().mapToInt(Squad::size).sum();
    }

    public int fit(long day) {
        return SquadRules.fit(stacks, day);
    }

    public double strength(long day) {
        return SquadRules.strength(stacks, day);
    }

    public boolean isEmpty() {
        return stacks.isEmpty();
    }

    public Optional<Squad> stack(UUID id) {
        return stacks.stream().filter(s -> s.id().equals(id)).findFirst();
    }

    /** Whether two stacks are of one kind: the same troop, of the same species. */
    public static boolean alike(Squad a, Squad b) {
        return a.rank() == b.rank() && a.troop().equals(b.troop()) && a.species().equals(b.species());
    }

    /** With these in it. They join a stack of their own kind, or are a new one. */
    public Roster with(Squad s) {
        if (s.size() == 0) return this;
        List<Squad> out = new ArrayList<>(stacks);
        for (int i = 0; i < out.size(); i++) if (alike(out.get(i), s)) {
            Squad a = out.get(i);
            List<Long> hurt = new ArrayList<>(a.hurt());
            hurt.addAll(s.hurt());
            out.set(i, new Squad(a.id(), a.rank(), a.troop(), a.size() + s.size(), hurt, a.species(), a.home(), a.xp() + s.xp(), Math.max(a.unpaid(), s.unpaid())));
            return new Roster(out);
        }
        // Two stacks never go by the same name, even where one came back to what is left of itself as something else.
        out.add(stack(s.id()).isEmpty() ? s : new Squad(Ids.next(), s.rank(), s.troop(), s.size(), s.hurt(), s.species(), s.home(), s.xp(), s.unpaid()));
        return new Roster(out);
    }

    public Roster with(Collection<Squad> more) {
        Roster r = this;
        for (Squad s : more) r = r.with(s);
        return r;
    }

    public Roster without(UUID stack) {
        return new Roster(stacks.stream().filter(s -> !s.id().equals(stack)).toList());
    }

    public Roster each(UnaryOperator<Squad> f) {
        return new Roster(stacks.stream().map(f).toList());
    }

    public Roster change(UUID stack, UnaryOperator<Squad> f) {
        return each(s -> s.id().equals(stack) ? f.apply(s) : s);
    }

    /** Takes up to {@code n} of a stack, those who are well on {@code day} first. They take along their share of what the stack learnt. */
    public Split take(UUID stack, int n, long day) {
        Squad s = stack(stack).orElse(null);
        int go = s == null ? 0 : Math.min(n, s.size());
        if (go <= 0) return new Split(this, Optional.empty());
        if (go == s.size()) return new Split(without(stack), Optional.of(s));
        List<Long> hurt = new ArrayList<>(s.stillHurt(day));
        Collections.sort(hurt);
        int ill = Math.max(0, go - (s.size() - hurt.size())), xp = (int) ((long) s.xp() * go / s.size());
        Squad went = new Squad(Ids.next(), s.rank(), s.troop(), go, hurt.subList(0, ill), s.species(), s.home(), xp, s.unpaid());
        Squad stay = new Squad(s.id(), s.rank(), s.troop(), s.size() - go, hurt.subList(ill, hurt.size()), s.species(), s.home(), s.xp() - xp, s.unpaid());
        return new Split(change(stack, x -> stay), Optional.of(went));
    }

    /**
     * Up to {@code n} of a stack, as many as have learnt enough, become {@code to}. Those already in the roster who are that take them
     * in. What was learnt beyond that stays with those who stay, or goes along if nobody does.
     */
    public Roster raise(UUID stack, Troop to, int n, long day) {
        Squad s = stack(stack).orElse(null);
        int up = s == null ? 0 : Math.min(n, SquadRules.raises(s));
        if (up <= 0) return this;
        Squad paid = s.withXp(s.xp() - up * s.rank().lesson());
        // They leave with none of it, unless nobody is left to keep it.
        Split split = change(stack, x -> up == s.size() ? paid : paid.withXp(0)).take(stack, up, day);
        Roster left = up == s.size() ? split.left : split.left.change(stack, x -> x.withXp(paid.xp()));
        return left.with(split.taken.orElseThrow().withTroop(to));
    }

    /** Up to {@code n} of a stack's hurt are gone: the other side has them. */
    public Roster captured(UUID stack, int n, long day) {
        return change(stack, s -> {
            List<Long> hurt = s.stillHurt(day);
            int go = Math.min(Math.max(0, n), hurt.size());
            return RosterRules.fewer(s, go).withHurt(hurt.subList(go, hurt.size()));
        });
    }

    /** One of a stack fell on {@code day}: lost for good, or hurt until {@code back}. */
    public Roster fell(UUID stack, boolean killed, long day, long back) {
        return change(stack, s -> {
            List<Long> hurt = new ArrayList<>(s.stillHurt(day));
            if (hurt.size() >= s.size()) return s; // nobody of it was standing
            if (!killed) hurt.add(back);
            return s.withSize(killed ? s.size() - 1 : s.size()).withHurt(hurt);
        });
    }
}
