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
 * @param losses how many ships of a kind in a row an empire has lost on its turns' acts, whatever star they were for
 * @param words  the last thing each town did to each captain it met
 * @param missing captains whose ship never came home
 */
public record ErrandBook(long clock, long next, List<Errand> out, List<Landed> landed, List<Short> shorts, List<Loss> losses, List<Word> words, List<Missing> missing) {
    public static final ErrandBook EMPTY = new ErrandBook(0, 1, List.of(), List.of(), List.of());

    public ErrandBook(long clock, long next, List<Errand> out, List<Landed> landed, List<Short> shorts) {
        this(clock, next, out, landed, shorts, List.of(), List.of(), List.of());
    }

    public record Loss(String empire, Errand.Kind kind, int times) {}

    /** @param captain which of the empire's ({@link Captains#of}) */
    public record Word(String town, String empire, int captain, Captains.Deed deed) {}

    /** A captain whose ship was lost, of an errand of this kind and last heard from at that star. Until they are found, or given up, their place at the headquarters stands empty. */
    public record Missing(String empire, int captain, Errand.Kind kind, int from, int to, int star, long since) {}

    public record Landed(int star, long at) {}

    /** @param on whether the post is short of it still */
    public record Short(int star, String spice, long since, boolean on) {}

    public ErrandBook {
        out = List.copyOf(out);
        landed = List.copyOf(landed);
        shorts = List.copyOf(shorts);
        losses = List.copyOf(losses);
        words = List.copyOf(words);
        missing = List.copyOf(missing);
    }

    private ErrandBook with(List<Errand> out, List<Landed> landed, List<Short> shorts) {
        return new ErrandBook(clock, next, out, landed, shorts, losses, words, missing);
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
                shorts.stream().filter(s -> now - s.since() < ErrandRules.SHORT_LASTS).toList(), losses, words,
                missing.stream().filter(m -> now - m.since() < ErrandRules.MISSED).toList());
    }

    /** A new trip, which takes the next number: past those of its empire's captains who are missing, unless all of them are. */
    public ErrandBook start(Errand e) {
        long id = next;
        for (int i = 0; i < Captains.EACH && missing(e.empire(), Captains.of(id)).isPresent(); i++) id++;
        return start(e, id);
    }

    /** A new trip flown by this captain of its empire's. */
    public ErrandBook start(Errand e, int captain) {
        long id = next;
        while (Captains.of(id) != captain) id++;
        return start(e, id);
    }

    private ErrandBook start(Errand e, long id) {
        List<Errand> o = new ArrayList<>(out);
        o.add(e.numbered(id));
        return new ErrandBook(clock, id + 1, o, landed, shorts, losses, words, missing);
    }

    public ErrandBook change(long id, UnaryOperator<Errand> f) {
        return with(out.stream().map(e -> e.id() == id ? f.apply(e) : e).toList(), landed, shorts);
    }

    /** Called off: it changes nothing anywhere. */
    public ErrandBook drop(long id) {
        return with(out.stream().filter(e -> e.id() != id).toList(), landed, shorts);
    }

    /** It came in: a post is short of that spice no more, if it brought any. */
    public ErrandBook land(long id) {
        Errand e = errand(id).orElse(null);
        if (e == null) return this;
        if (!e.freight()) return drop(id);
        List<Landed> l = new ArrayList<>(landed);
        l.add(new Landed(e.to(), clock));
        ErrandBook b = drop(id).with(drop(id).out, l, shorts);
        return e.lots() > 0 ? b.filled(e.to(), e.spice()) : b;
    }

    /** An empire did what it set out to do: its next ship of that kind flies alone again. */
    public ErrandBook done(String empire, Errand.Kind kind) {
        return losses(empire, kind) == 0 ? this : lost(empire, kind, 0);
    }

    private ErrandBook lost(String empire, Errand.Kind kind, int times) {
        List<Loss> l = new ArrayList<>(losses);
        l.removeIf(x -> x.empire().equals(empire) && x.kind() == kind);
        if (times > 0) l.add(new Loss(empire, kind, times));
        return new ErrandBook(clock, next, out, landed, shorts, l, words, missing);
    }

    /** How many of an empire's ships of a kind were lost since one did what it set out to do. */
    public int losses(String empire, Errand.Kind kind) {
        return losses.stream().filter(x -> x.empire().equals(empire) && x.kind() == kind).mapToInt(Loss::times).findFirst().orElse(0);
    }

    /** How many ships fly a trip: with two lost before it, one that can't fight brings two that can. */
    public int ships(Errand e) {
        return e.kind().ships + (e.kind().guarded() && losses(e.empire(), e.kind()) >= ErrandRules.LOST_BEFORE_GUARDS ? ErrandRules.GUARDS : 0);
    }

    /** A captain remembers what a town did, over whatever it did before. */
    public ErrandBook remember(String town, Errand e, Captains.Deed deed) {
        List<Word> w = new ArrayList<>(words);
        w.removeIf(x -> x.town().equals(town) && x.empire().equals(e.empire()) && x.captain() == Captains.of(e));
        w.add(new Word(town, e.empire(), Captains.of(e), deed));
        return new ErrandBook(clock, next, out, landed, shorts, losses, w, missing);
    }

    public Optional<Captains.Deed> remembered(String town, Errand e) {
        return words.stream().filter(x -> x.town().equals(town) && x.empire().equals(e.empire()) && x.captain() == Captains.of(e)).map(Word::deed).findFirst();
    }

    /** Its captain is missing, last heard from at this star, or at -1: they were lost where everyone saw it. */
    public ErrandBook miss(Errand e, int star) {
        return missing(new Missing(e.empire(), Captains.of(e), e.kind(), e.from(), e.to(), star, clock));
    }

    public ErrandBook missing(Missing m) {
        List<Missing> l = new ArrayList<>(found(m.empire(), m.captain()).missing);
        l.add(m);
        return new ErrandBook(clock, next, out, landed, shorts, losses, words, l);
    }

    public Optional<Missing> missing(String empire, int captain) {
        return missing.stream().filter(m -> m.empire().equals(empire) && m.captain() == captain).findFirst();
    }

    /** A captain is home again. */
    public ErrandBook found(String empire, int captain) {
        return new ErrandBook(clock, next, out, landed, shorts, losses, words, missing.stream().filter(m -> !m.empire().equals(empire) || m.captain() != captain).toList());
    }

    /**
     * An empire lost its headquarters: what hasn't left stays where it is, and what is out drops what it was sent for. Ships that are
     * still leaving turn for another star of theirs, the rest fly on to where they were bound and are done.
     */
    public ErrandBook scatter(String empire, int refuge) {
        return with(out.stream().filter(e -> !e.empire().equals(empire) || clock >= e.leaves()).map(e -> !e.empire().equals(empire) || e.kind() == Errand.Kind.HOME ? e
                : e.homeward(ErrandRules.leg(e, clock).filter(l -> l.leaving() && refuge != e.from()).isPresent() ? refuge : e.to())).toList(), landed, shorts);
    }

    /** An empire has no star left: none of its ships is out any more. */
    public ErrandBook gone(String empire) {
        return with(out.stream().filter(e -> !e.empire().equals(empire)).toList(), landed, shorts);
    }

    /** Whether a captain is at home: not out, nor missing. */
    public boolean home(String empire, int captain) {
        return missing(empire, captain).isEmpty() && out.stream().noneMatch(e -> e.empire().equals(empire) && Captains.of(e) == captain);
    }

    /** It never came: the post is short of that spice, unless it ran short of something too lately. */
    public ErrandBook lose(long id) {
        Errand e = errand(id).orElse(null);
        if (e == null) return this;
        ErrandBook b = drop(id);
        if (!e.freight()) return e.kind().guarded() ? b.lost(e.empire(), e.kind(), losses(e.empire(), e.kind()) + 1) : b;
        if (shorts.stream().anyMatch(s -> s.star() == e.to())) return b;
        List<Short> s = new ArrayList<>(shorts);
        s.add(new Short(e.to(), e.spice(), clock, true));
        return b.with(b.out, landed, s);
    }

    /** The post has enough of that spice again. It can't run short anew until the old shortage would have passed. */
    public ErrandBook filled(int star, String spice) {
        if (!isShort(star, spice)) return this;
        return with(out, landed, shorts.stream()
                .map(s -> s.star() == star && s.spice().equals(spice) ? new Short(star, spice, s.since(), false) : s).toList());
    }

    public boolean isShort(int star, String spice) {
        return shorts.stream().anyMatch(s -> s.on() && s.star() == star && s.spice().equals(spice));
    }
}
