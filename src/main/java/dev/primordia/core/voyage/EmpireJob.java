package dev.primordia.core.voyage;

import dev.primordia.core.galaxy.Clues;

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
 * @param clues    for a hunt ({@link Kind#hunt}), what the giver told of where its target is; empty for any other job
 * @param hop      for a hunt of several steps, how many are done (none yet: every hunt so far has one step)
 */
public record EmpireJob(Kind kind, String target, int need, int base, int done, int pay, int standing, String text, List<Clues.Clue> clues, int hop) {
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
        /** Find what the giver lost on the planet {@code target} (a dimension id) by its clues, and bring it back: Spore's relic fetch. */
        FETCH("fetch", true),
        /** Raise a planet of theirs in two steps, as in Spore: its climate to {@code base}'s level, then life to hold it there ({@code need} 2). */
        TERRAFORM("terraform", true),
        /** Cure the sickness on a planet ({@link Sickness}); it fails if the sickness does. */
        CURE("cure", true),
        /**
         * Fly beside one of their ships from their home star to the target star. {@code base} is the first day it may
         * start, after one was lost.
         */
        ESCORT("escort", true),
        /** Carry one of their envoys from their home star to the target star (an address), in a free seat (parts-and-flight.md, passenger habs). */
        FERRY("ferry", true),
        /** Find a ship adrift at the star {@code target} (an address) by its clues, and bring back its log. */
        SEEK("seek", true),
        /** Bring an animal, a plant or a spice to one of their planets, Spore's other fetches: the target is "kind|what|to|from". */
        BRING("bring", true),
        /** Play an adventure for them on one of the planets they name: the target is "adventure|planet", and {@code base} the first day it may start. */
        ADVENTURE("adventure", true);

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

        /** Whether it is found by clues rather than by a name on the map. */
        public boolean hunt() {
            return this == FETCH || this == SEEK;
        }
    }

    public EmpireJob {
        clues = List.copyOf(clues);
    }

    public EmpireJob(Kind kind, String target, int need, int base, int done, int pay, int standing, String text) {
        this(kind, target, need, base, done, pay, standing, text, List.of(), 0);
    }

    public EmpireJob(Kind kind, String target, int need, int pay, int standing) {
        this(kind, target, need, 0, 0, pay, standing, "");
    }

    public EmpireJob withBase(int b) {
        return new EmpireJob(kind, target, need, b, done, pay, standing, text, clues, hop);
    }

    /** The job with its pay scaled, as an empire's quirk scales what its jobs pay ({@code mind.Quirk#jobPay}). */
    public EmpireJob paying(double share) {
        return new EmpireJob(kind, target, need, base, done, Math.max(1, (int) Math.round(pay * share)), standing, text, clues, hop);
    }

    public EmpireJob counted(int more) {
        return new EmpireJob(kind, target, need, base, Math.min(need, done + more), pay, standing, text, clues, hop);
    }

    public EmpireJob withClues(List<Clues.Clue> c) {
        return new EmpireJob(kind, target, need, base, done, pay, standing, text, c, hop);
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
