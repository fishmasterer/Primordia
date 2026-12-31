package dev.primordia.core.voyage.errand;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;

/**
 * Every errand under way and what past ones left behind. An immutable value: each change is a new book.
 *
 * @param clock  ticks this server has run with someone on it: the errands' own clock, which stands still while nobody is on
 * @param next   the next errand's number
 * @param landed where a load landed lately, and when
 * @param shorts posts that lost a load lately: short of it still, or only too soon to run short again
 */
public record ErrandBook(long clock, long next, List<Errand> out, List<Landed> landed, List<Short> shorts) {
    public static final ErrandBook EMPTY = new ErrandBook(0, 1, List.of(), List.of(), List.of());

    public record Landed(int star, long at) {}

    /** @param on whether the post is short of it still */
    public record Short(int star, String spice, long since, boolean on) {}

    public ErrandBook {
        out = List.copyOf(out);
        landed = List.copyOf(landed);
        shorts = List.copyOf(shorts);
    }

    public Optional<Errand> errand(long id) {
        return out.stream().filter(e -> e.id() == id).findFirst();
    }

    /** Time passes for everyone; a trip that is held up starts as much later. What is too old to matter is forgotten. */
    public ErrandBook pass(long ticks, java.util.Set<Long> held) {
        long now = clock + ticks;
        List<Errand> o = out;
        if (!held.isEmpty()) o = out.stream().map(e -> held.contains(e.id()) ? e.later(ticks) : e).toList();
        return new ErrandBook(now, next, o, landed.stream().filter(l -> now - l.at() < ErrandRules.REST).toList(),
                shorts.stream().filter(s -> now - s.since() < ErrandRules.SHORT_LASTS).toList());
    }

    /** A new trip, which takes the next number. */
    public ErrandBook start(Errand e) {
        List<Errand> o = new ArrayList<>(out);
        o.add(new Errand(next, e.empire(), e.from(), e.to(), e.spice(), e.lots(), e.leaves(), e.trouble(), e.waited()));
        return new ErrandBook(clock, next + 1, o, landed, shorts);
    }

    public ErrandBook change(long id, UnaryOperator<Errand> f) {
        return new ErrandBook(clock, next, out.stream().map(e -> e.id() == id ? f.apply(e) : e).toList(), landed, shorts);
    }

    /** Called off: it changes nothing anywhere. */
    public ErrandBook drop(long id) {
        return new ErrandBook(clock, next, out.stream().filter(e -> e.id() != id).toList(), landed, shorts);
    }

    /** It came in: the post is short of that spice no more, if it brought any. */
    public ErrandBook land(long id) {
        Errand e = errand(id).orElse(null);
        if (e == null) return this;
        List<Landed> l = new ArrayList<>(landed);
        l.add(new Landed(e.to(), clock));
        ErrandBook b = new ErrandBook(clock, next, drop(id).out, l, shorts);
        return e.lots() > 0 ? b.filled(e.to(), e.spice()) : b;
    }

    /** It never came: the post is short of that spice, unless it ran short of something too lately. */
    public ErrandBook lose(long id) {
        Errand e = errand(id).orElse(null);
        if (e == null) return this;
        ErrandBook b = drop(id);
        if (shorts.stream().anyMatch(s -> s.star() == e.to())) return b;
        List<Short> s = new ArrayList<>(shorts);
        s.add(new Short(e.to(), e.spice(), clock, true));
        return new ErrandBook(clock, next, b.out, landed, s);
    }

    /** The post has enough of that spice again. It can't run short anew until the old shortage would have passed. */
    public ErrandBook filled(int star, String spice) {
        if (!isShort(star, spice)) return this;
        return new ErrandBook(clock, next, out, landed, shorts.stream()
                .map(s -> s.star() == star && s.spice().equals(spice) ? new Short(star, spice, s.since(), false) : s).toList());
    }

    public boolean isShort(int star, String spice) {
        return shorts.stream().anyMatch(s -> s.on() && s.star() == star && s.spice().equals(spice));
    }
}
