package dev.primordia.core.voyage;

import dev.primordia.core.galaxy.Clues;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.function.Predicate;

/**
 * A job an empire's envoy, or your own town, has open for your town. It is handed in where it was offered, and only
 * then does another take its place. Some kinds have a deadline ({@link #deadline}): days counted only when someone of
 * the town was online. A missed deadline, or a job dropped, fails it. Pure.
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
 * @param left     days left before it fails, counting only days someone of the town was online; -1 for none
 * @param chain    for a step of a chain ({@link JobChain}), its id and step as "id#step"; "" for any other job
 */
public record EmpireJob(Kind kind, String target, int need, int base, int done, int pay, int standing, String text, List<Clues.Clue> clues, int hop,
                        int left, String chain) {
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
        /** Raise a planet in two steps, as in Spore: its climate to {@code base}'s level, then life to hold it there ({@code need} 2). Theirs, or the town's own ({@link #raisesOwn}). */
        TERRAFORM("terraform", true),
        /** Cure the sickness on a planet ({@link Sickness}); it fails if the sickness does. */
        CURE("cure", true),
        /**
         * Fly beside one of their ships from their home star to the target star. {@code base} is the first day it may
         * start, after one was lost. With "star#trip" for a target it is a freighter that is flying already ({@code errand.ErrandRules#target}).
         */
        ESCORT("escort", true),
        /** Carry one of their envoys from their home star to the target star (an address), in a free seat (parts-and-flight.md, passenger habs). */
        FERRY("ferry", true),
        /** Find a ship adrift at the star {@code target} (an address) by its clues, and bring back its log. */
        SEEK("seek", true),
        /** Bring an animal, a plant or a spice to one of their planets, Spore's other fetches: the target is "kind|what|to|from". */
        BRING("bring", true),
        /** One of their posts will be raided on the last of its days: be on that planet then and beat the raiders. Target "planet|raider". */
        DEFEND("defend", true),
        /** Beat the garrison at a post of an empire they are at war with. Target "planet|victim". */
        STRIKE("strike", true),
        /** One of their worlds lacks a grazer, a hunter and a plant: release or drop one of each there. {@code base} holds which are done. */
        BALANCE("balance", true),
        /** A species is overrunning one of their worlds: bring down {@code need} of it there. Target "planet|species". */
        CULL("cull", true),
        /** The people at one of their posts are unhappy: do what they ask there. Target "planet|ask" ({@code Jobs#CHEER_ASKS}). */
        CHEER("cheer", true),
        /** A lot of spice to three planets in turn, each stop paying a part. Target "spice|first|second|third". */
        ROUND("round", true),
        /** Play an adventure for them on one of the planets they name: the target is "adventure|planet", and {@code base} the first day it may start. */
        ADVENTURE("adventure", true),
        /** Two ships of the town at the target star (an address) beat {@code need} waves of Corsairs that come for them. */
        ARMADA("armada", true),
        /** Two ships of the town fly side by side past each of three stars. Target "first|second|third"; {@code base} holds which are done. */
        SWEEP("sweep", true),
        /** One of their ships on an errand is under attack at a star: beat the raiders. Target "star#trip" ({@code errand.ErrandRules#target}). */
        DISTRESS("distress", true),
        /** Stop an enemy's settlers or war fleet at the star they are bound for. Target "star#trip". */
        HINDER("hinder", true),
        /** Bring down the Corsair flagship at the target star (an address), once the town has lit the Kiln ({@code fight.Bounties}). */
        BOUNTY("bounty", true);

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

        /** Whether it takes two ships of the town. One left alone with it may drop it, and nobody minds. */
        public boolean crew() {
            return this == ARMADA || this == SWEEP;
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
        this(kind, target, need, base, done, pay, standing, text, List.of(), 0, -1, "");
    }

    /** Days of online play a kind gives before it fails when offered, or -1 for no deadline. */
    public static int deadline(Kind kind) {
        return switch (kind) {
            case DELIVER, ROUND -> 6;
            case DEFEND -> DEFEND_DAYS;
            default -> -1;
        };
    }

    /** A Defend job's days: the raid comes on the last of them. */
    public static final int DEFEND_DAYS = 2;

    /** The job as offered: with its kind's deadline. */
    public EmpireJob offered() {
        return withLeft(deadline(kind));
    }

    public EmpireJob withLeft(int l) {
        return new EmpireJob(kind, target, need, base, done, pay, standing, text, clues, hop, l, chain);
    }

    public EmpireJob withChain(String c, String line) {
        return new EmpireJob(kind, target, need, base, done, pay, standing, line.isEmpty() ? text : line, clues, hop, left, c);
    }

    /**
     * A dawn: a day of its deadline goes if someone of the town was online for it. Empty when that was its last day
     * and it is not done: it has failed.
     */
    public Optional<EmpireJob> dawn(boolean seen) {
        if (left < 0 || !seen || done >= need) return Optional.of(this);
        return left - 1 <= 0 ? Optional.empty() : Optional.of(withLeft(left - 1));
    }

    /** Whether this is the last day of its deadline: a Defend job's raid day. */
    public boolean lastDay() {
        return left == 1;
    }

    public EmpireJob(Kind kind, String target, int need, int pay, int standing) {
        this(kind, target, need, 0, 0, pay, standing, "");
    }

    public EmpireJob withBase(int b) {
        return new EmpireJob(kind, target, need, b, done, pay, standing, text, clues, hop, left, chain);
    }

    /** The job with its pay scaled, as an empire's quirk scales what its jobs pay ({@code mind.Quirk#jobPay}). */
    public EmpireJob paying(double share) {
        return new EmpireJob(kind, target, need, base, done, Math.max(1, (int) Math.round(pay * share)), standing, text, clues, hop, left, chain);
    }

    public EmpireJob counted(int more) {
        return new EmpireJob(kind, target, need, base, Math.min(need, done + more), pay, standing, text, clues, hop, left, chain);
    }

    public EmpireJob withClues(List<Clues.Clue> c) {
        return new EmpireJob(kind, target, need, base, done, pay, standing, text, c, hop, left, chain);
    }

    /**
     * Whether it asks the town to raise a world of its own: a {@link Kind#TERRAFORM} to Sheltered or Settled. An empire's
     * own worlds are always raised to Living.
     */
    public boolean raisesOwn() {
        return kind == Kind.TERRAFORM && base > 0 && base < TerraRules.Stage.LIVING.ordinal();
    }

    public boolean same(EmpireJob o) {
        return kind == o.kind && target.equals(o.target);
    }

    /**
     * The next job to open: as below, but while no open job helps the town's goal, one that does if there is any. So of
     * three open jobs one helps, unless the giver has none to ask.
     */
    public static Optional<EmpireJob> next(long seed, int serial, List<EmpireJob> choices, List<EmpireJob> open, Predicate<EmpireJob> helps) {
        if (open.stream().noneMatch(helps)) {
            Optional<EmpireJob> one = next(seed, serial, choices.stream().filter(helps).toList(), open);
            if (one.isPresent()) return one;
        }
        return next(seed, serial, choices, open);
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
