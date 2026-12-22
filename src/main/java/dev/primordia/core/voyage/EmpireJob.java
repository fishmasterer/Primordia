package dev.primordia.core.voyage;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;

/**
 * A job an empire's envoy, or your own town, has open for your town. Every job offered is open at once and has no
 * timer; it is handed in where it was offered, and only then does another take its place. Pure.
 *
 * @param target   what it is about: a spice, planet or empire id, or a star's address ({@link Kind})
 * @param need     how many
 * @param base     what the count stood at when the job was offered, for kinds that count on from there
 * @param done     how many so far, for kinds nothing else keeps count of
 * @param pay      money
 * @param standing what it adds to the meter with the empire that offered it
 * @param text     what the envoy says of it, or "" for the kind's own line
 */
public record EmpireJob(Kind kind, String target, int need, int base, int done, int pay, int standing, String text) {
    /** Jobs open at once, once the written favours are done. */
    public static final int OPEN = 3;

    public enum Kind {
        /** Bring {@code need} of a spice. */
        DELIVER("deliver", true),
        /** Survey {@code need} of a planet's species. */
        SURVEY("survey", true),
        /** Chart the target star, or with no target any {@code need} new ones. */
        CHART("chart", true),
        /** Bring down {@code need} Corsairs at a star, by address or by its {@code Star.Role} id. */
        CORSAIRS("corsairs", true),
        /** Meet an empire. */
        CONTACT("contact", true),
        /** Raise a planet of theirs in two steps, as in Spore: its climate to {@code base}'s level, then life to hold it there ({@code need} 2). */
        TERRAFORM("terraform", true),
        /** Cure the sickness on a planet ({@link Sickness}); it fails if the sickness does. */
        CURE("cure", true),
        /** Bring an animal, a plant or a spice to one of their planets: the target is "kind|what|to|from". Spore's relic is not offered yet. */
        FETCH("fetch", true),
        /**
         * Fly beside one of their ships from their home star to the target star. {@code base} is the first day it may
         * start, after one was lost.
         */
        ESCORT("escort", true);

        public final String id;
        /** Whether it is offered: a kind can be written before what it asks for is in the game. */
        public final boolean live;

        Kind(String id, boolean live) {
            this.id = id;
            this.live = live;
        }

        public static Optional<Kind> byId(String id) {
            for (Kind k : values()) if (k.id.equals(id)) return Optional.of(k);
            return Optional.empty();
        }
    }

    public EmpireJob(Kind kind, String target, int need, int pay, int standing) {
        this(kind, target, need, 0, 0, pay, standing, "");
    }

    public EmpireJob withBase(int b) {
        return new EmpireJob(kind, target, need, b, done, pay, standing, text);
    }

    public EmpireJob counted(int more) {
        return new EmpireJob(kind, target, need, base, Math.min(need, done + more), pay, standing, text);
    }

    public boolean same(EmpireJob o) {
        return kind == o.kind && target.equals(o.target);
    }

    /**
     * The next job to open: one of the live choices that isn't open already, of a kind that isn't open if there is one.
     *
     * @param serial how many jobs this giver has opened for this town, so each pick is a new draw
     */
    public static Optional<EmpireJob> next(long seed, int serial, List<EmpireJob> choices, List<EmpireJob> open) {
        List<EmpireJob> free = new ArrayList<>(), fresh = new ArrayList<>();
        for (EmpireJob c : choices) {
            if (!c.kind.live || open.stream().anyMatch(c::same)) continue;
            free.add(c);
            if (open.stream().noneMatch(o -> o.kind == c.kind)) fresh.add(c);
        }
        if (free.isEmpty()) return Optional.empty();
        SplittableRandom r = new SplittableRandom(seed * 31 + serial * 0x9E3779B97F4A7C15L);
        if (fresh.isEmpty()) return Optional.of(free.get(r.nextInt(free.size())));
        // By kind first, so a kind with many targets doesn't crowd out the rest.
        List<Kind> kinds = fresh.stream().map(EmpireJob::kind).distinct().sorted().toList();
        Kind k = kinds.get(r.nextInt(kinds.size()));
        List<EmpireJob> of = fresh.stream().filter(c -> c.kind == k).toList();
        return Optional.of(of.get(r.nextInt(of.size())));
    }
}
