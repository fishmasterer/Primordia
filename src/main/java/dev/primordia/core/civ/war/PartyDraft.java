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
 */
public record PartyDraft(Roster party, Roster other, boolean road, List<Step> steps) {
    public enum What {
        /** To the other side. */
        MOVE,
        /** To a better troop. */
        RAISE,
        /** Out of anyone's service. */
        DISMISS
    }

    /**
     * One step. A stack is named by its species and troop, of which a roster never has two, because it gets a new id whenever it is split.
     *
     * @param mine whether it is done to one of the player's own stacks
     * @param kind what they are ({@link #kind})
     * @param to   the troop they are raised to, or ""
     */
    public record Step(What what, boolean mine, UUID species, String kind, String to, int n) {}

    /** The most steps one screen may send. */
    public static final int MOST_STEPS = 256;

    public PartyDraft {
        steps = List.copyOf(steps);
    }

    public static PartyDraft of(Roster party, Roster other) {
        return of(party, other, false);
    }

    public static PartyDraft of(Roster party, Roster other, boolean road) {
        return new PartyDraft(party, other, road, List.of());
    }

    /** What a stack's troops are: the troop, or the rank of some who aren't one yet. */
    public static String kind(Squad s) {
        return s.troop().map(Troop::id).orElse("rank." + s.rank().name());
    }

    public Roster side(boolean mine) {
        return mine ? party : other;
    }

    public Optional<Squad> stack(boolean mine, UUID species, String kind) {
        return side(mine).stacks().stream().filter(s -> s.species().equals(species) && kind(s).equals(kind)).findFirst();
    }

    /** With one more step, on {@code day}; the same if it does nothing. */
    public PartyDraft with(Step step, long day) {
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
            case DISMISS -> from = from.change(s.id(), x -> RosterRules.fewer(x, step.n()));
        }
        List<Step> all = new ArrayList<>(steps);
        all.add(step);
        return new PartyDraft(step.mine() ? from : to, step.mine() ? to : from, road, all);
    }

    /** How many of a stack one step of raising would raise. */
    public int raises(Step step) {
        return stack(step.mine(), step.species(), step.kind()).map(s -> Math.min(step.n(), SquadRules.raises(s))).orElse(0);
    }

    public boolean changed() {
        return !steps.isEmpty();
    }
}
