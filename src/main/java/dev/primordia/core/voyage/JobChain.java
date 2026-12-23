package dev.primordia.core.voyage;

import java.util.List;

/**
 * A chain of jobs one empire offers a town in turn, written as a small story in its temperament's voice
 * ({@code data/primordia/job_chains}). Each step is offered only once the last is done, and the reward comes at the
 * end. A failed step ends the chain; it can be offered again {@link #AGAIN} days later. Pure.
 *
 * @param title       what the journal and the hail call it
 * @param temperament the temperament of the empires that offer it
 * @param steps       three to five, in order
 * @param money       paid at the end, on top of each step's own pay
 * @param standing    the size of the job done the empire hears of at the end
 */
public record JobChain(String title, String temperament, List<Step> steps, int money, int standing) {
    public static final dev.primordia.core.content.ContentRegistry<JobChain> REGISTRY = new dev.primordia.core.content.ContentRegistry<>("job_chains");
    /** Days after a failed step before the chain is offered again. */
    public static final int AGAIN = 10;
    public static final int MIN_STEPS = 3, MAX_STEPS = 5;

    /** A step: a kind of job, drawn from what the empire could ask now, and what the envoy says of it. */
    public record Step(EmpireJob.Kind kind, String text) {}

    public JobChain {
        steps = List.copyOf(steps);
    }

    /** What is wrong with it, or "" if nothing. */
    public String problem() {
        if (steps.size() < MIN_STEPS || steps.size() > MAX_STEPS) return "a chain has " + MIN_STEPS + " to " + MAX_STEPS + " steps, not " + steps.size();
        for (Step s : steps) {
            if (!s.kind().live) return "step " + s.kind().id + " is not offered";
            if (s.kind().hunt()) return "a hunt can't be a step: its clues are drawn on their own";
            if (s.kind().crew()) return "a job for two ships can't be a step: a player alone could never go on";
            if (s.text().isBlank()) return "a step needs its line";
        }
        return money < 0 || standing < 0 ? "a reward can't be negative" : "";
    }

    /**
     * Where a town stands with a chain: the step it is on (0 before the first), and the day it failed, or a very
     * small number if it never did.
     */
    public record State(int step, long failed, boolean finished) {
        public static final State NEW = new State(0, Long.MIN_VALUE / 2, false);

        /** Whether its next step may be offered today. */
        public boolean open(JobChain c, long day) {
            return !finished && step < c.steps().size() && day - failed >= AGAIN;
        }

        /** A step was done: on to the next, or finished after the last. */
        public State done(JobChain c) {
            return step + 1 >= c.steps().size() ? new State(c.steps().size(), failed, true) : new State(step + 1, failed, false);
        }

        /** A step failed: back to the start, and not again for {@link #AGAIN} days. */
        public State failed(long day) {
            return new State(0, day, false);
        }
    }

    /** "id#step", as a job of the chain carries it. */
    public static String mark(String id, int step) {
        return id + "#" + step;
    }

    public static String idOf(String mark) {
        int i = mark.lastIndexOf('#');
        return i < 0 ? mark : mark.substring(0, i);
    }

    public static int stepOf(String mark) {
        int i = mark.lastIndexOf('#');
        try {
            return i < 0 ? 0 : Integer.parseInt(mark.substring(i + 1));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
