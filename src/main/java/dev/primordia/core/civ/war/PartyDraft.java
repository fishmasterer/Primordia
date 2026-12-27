package dev.primordia.core.civ.war;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * What a player has changed on the Party screen and not settled yet: both rosters as they would be, and every step that led
 * there. The screen shows it; the server does the same steps over again once the player is done, and asks for the money. Pure
 * and immutable.
 *
 * @param party the player's own troops
 * @param other the garrison they stand beside, the party of a hero with them, or nobody
 * @param road  whether those others are on the road as well, where wounds take longer
 * @param held  the captives with the player's party
 * @param jail  those in the town's Jail, or those a city is to buy
 */
public record PartyDraft(Roster party, Roster other, boolean road, Captives held, Captives jail, List<Step> steps) {
    public enum What {
        /** To the other side. */
        MOVE,
        /** To a better troop. */
        RAISE,
        /** Out of anyone's service. */
        DISMISS,
        /** Captives to the other side, those who would serve last. */
        HAND_OVER,
        /** Captives who would serve join the troops who hold them. */
        ENLIST,
        /** Captives go free, those who would serve last. */
        FREE,
        /** Beaten troops of a city that was just taken become the captives of the player's party. */
        CAPTURE,
        /** Given one of the player's crafted weapons to learn from: {@code to} is its id and {@code n} what it teaches. */
        ARM;

        /** Whether it is done to captives. */
        public boolean captives() {
            return this == HAND_OVER || this == ENLIST || this == FREE;
        }
    }

    /**
     * One step. A stack is named by its species and troop, of which a roster never has two, because it gets a new id whenever it is split.
     *
     * @param mine whether it is done to one of the player's own stacks
     * @param kind what they are ({@link #kind})
     * @param to   the troop they are raised to, the weapon they are given, or ""
     */
    public record Step(What what, boolean mine, UUID species, String kind, String to, int n) {}

    /** The most steps one screen may send. */
    public static final int MOST_STEPS = 256;

    public PartyDraft {
        steps = List.copyOf(steps);
    }

    public static PartyDraft of(Roster party, Roster other) {
        return of(party, other, Captives.NONE, Captives.NONE);
    }

    public static PartyDraft of(Roster party, Roster other, Captives held, Captives jail) {
        return new PartyDraft(party, other, false, held, jail, List.of());
    }

    /** Beside the party of a hero, who takes no captives over. */
    public static PartyDraft road(Roster party, Roster other, Captives held) {
        return new PartyDraft(party, other, true, held, Captives.NONE, List.of());
    }

    /** What a stack's troops are: the troop, or the rank of some who aren't one yet. */
    public static String kind(Squad s) {
        return s.troop().map(Troop::id).orElse("rank." + s.rank().name());
    }

    public Roster side(boolean mine) {
        return mine ? party : other;
    }

    public Captives captives(boolean mine) {
        return mine ? held : jail;
    }

    public Optional<Squad> stack(boolean mine, UUID species, String kind) {
        return side(mine).stacks().stream().filter(s -> s.species().equals(species) && kind(s).equals(kind)).findFirst();
    }

    /** With one more step, on {@code day}; the same if it does nothing. */
    public PartyDraft with(Step step, long day) {
        if (step.what().captives()) return captives(step);
        Squad s = stack(step.mine(), step.species(), step.kind()).orElse(null);
        if (s == null || step.n() <= 0 || steps.size() >= MOST_STEPS) return this;
        Roster from = side(step.mine()), to = side(!step.mine());
        switch (step.what()) {
            case MOVE -> {
                Roster.Split split = from.take(s.id(), step.n(), day);
                from = split.left();
                to = to.with(step.mine() && !road ? RosterRules.resting(split.taken().orElseThrow(), day) : RosterRules.marching(split.taken().orElseThrow(), day));
            }
            case RAISE -> {
                Troop next = Troop.byId(step.to()).filter(t -> s.troop().filter(x -> x.next().contains(t)).isPresent()).orElse(null);
                if (next == null || SquadRules.raises(s) == 0) return this;
                from = from.raise(s.id(), next, step.n(), day);
            }
            case CAPTURE -> {
                if (step.mine()) return this;
                Roster.Split split = from.take(s.id(), step.n(), day);
                return new PartyDraft(party, split.left(), road, held.with(CaptiveRules.captive(split.taken().orElseThrow())), jail, and(step));
            }
            case ARM -> {
                if (!SquadRules.learns(s) || armed(step.to())) return this;
                from = from.change(s.id(), x -> SquadRules.learnt(x, step.n()));
            }
            default -> from = from.change(s.id(), x -> RosterRules.fewer(x, step.n()));
        }
        return new PartyDraft(step.mine() ? from : to, step.mine() ? to : from, road, held, jail, and(step));
    }

    private PartyDraft captives(Step step) {
        if (step.n() <= 0 || steps.size() >= MOST_STEPS) return this;
        Captives from = captives(step.mine()), to = captives(!step.mine());
        Captives.Split split = step.what() == What.ENLIST ? from.one(step.species(), step.kind(), step.n(), true) : from.take(step.species(), step.kind(), step.n(), false);
        if (split.taken().isEmpty()) return this;
        if (step.what() == What.HAND_OVER) to = to.with(split.taken());
        Roster join = side(step.mine());
        if (step.what() == What.ENLIST) join = join.with(split.taken().willing().stacks());
        return new PartyDraft(step.mine() ? join : party, step.mine() ? other : join, road, step.mine() ? split.left() : to, step.mine() ? to : split.left(), and(step));
    }

    private List<Step> and(Step step) {
        List<Step> all = new ArrayList<>(steps);
        all.add(step);
        return all;
    }

    /** How many of a stack one step of raising would raise. */
    public int raises(Step step) {
        return stack(step.mine(), step.species(), step.kind()).map(s -> Math.min(step.n(), SquadRules.raises(s))).orElse(0);
    }

    /**
     * How many of a kind on the other side are still its own, where {@code before} is who was there: neither captured nor let go. The
     * rest of the kind came from the party.
     */
    public int theirs(Roster before, UUID species, String kind) {
        int n = before.stacks().stream().filter(s -> s.species().equals(species) && kind(s).equals(kind)).mapToInt(Squad::size).sum();
        for (Step s : steps) if (!s.mine() && s.species().equals(species) && s.kind().equals(kind) && (s.what() == What.CAPTURE || s.what() == What.DISMISS)) n -= Math.min(n, s.n());
        return n;
    }

    /** Whether somebody has been given this weapon already. */
    public boolean armed(String weapon) {
        return steps.stream().anyMatch(s -> s.what() == What.ARM && s.to().equals(weapon));
    }

    public boolean changed() {
        return !steps.isEmpty();
    }
}
