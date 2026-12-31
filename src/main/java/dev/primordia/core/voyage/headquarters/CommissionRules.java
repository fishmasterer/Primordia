package dev.primordia.core.voyage.headquarters;

import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.core.voyage.JobChain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Commissions: the chains of jobs ({@link JobChain}) an empire with a headquarters gives only there, face to face, and pays there.
 * A town has one at a time from each empire. Pure.
 */
public final class CommissionRules {
    private CommissionRules() {}

    /** The Standing from which a leader gives one, if there is no pact. */
    public static final int STANDING = 20;
    /** Days after a failed one before the next. */
    public static final int REST = 3;
    /** What one done adds to a bar of the empire's home, of a hundred. */
    public static final int WORTH = 25;

    /** What a town has done for an empire's home, one bar for each way to win it. */
    public enum Bar { TRADE, FORCE, INFLUENCE }

    /** Which bar a commission fills: what most of its steps are. Of as many, the first of influence, trade and force. Only a warlike empire respects force. */
    public static Bar bar(JobChain c) {
        int trade = 0, fight = 0;
        for (JobChain.Step s : c.steps()) switch (s.kind()) {
            case DELIVER, BRING, ROUND, ESCORT -> trade++;
            case CORSAIRS, DEFEND, STRIKE, CULL, ARMADA, SWEEP -> fight++;
            default -> { }
        }
        int other = c.steps().size() - trade - fight;
        if (fight > trade && fight > other) return c.temperament().equals(HqKind.WARLIKE.trait) ? Bar.FORCE : Bar.INFLUENCE;
        return trade > other ? Bar.TRADE : Bar.INFLUENCE;
    }

    /** The commissions an empire of a temperament could give next, best first: those never done, then the rest, so that they go round. */
    public static List<String> next(Map<String, JobChain> all, String temperament, Map<String, JobChain.State> had, int done) {
        List<String> fresh = new ArrayList<>(), again = new ArrayList<>();
        all.entrySet().stream().filter(e -> e.getValue().temperament().equals(temperament)).map(Map.Entry::getKey).sorted(Comparator.naturalOrder())
                .forEach(id -> (had.getOrDefault(id, JobChain.State.NEW).finished() ? again : fresh).add(id));
        for (List<String> l : List.of(fresh, again)) if (!l.isEmpty()) java.util.Collections.rotate(l, -Math.floorMod(done, l.size()));
        fresh.addAll(again);
        return fresh;
    }

    /** Days until the next may be given after the last failure. */
    public static long rest(Map<String, JobChain.State> had, Map<String, JobChain> all, String temperament, long day) {
        return all.entrySet().stream().filter(e -> e.getValue().temperament().equals(temperament)).map(e -> had.get(e.getKey())).filter(s -> s != null && !s.finished() && s.step() == 0)
                .mapToLong(s -> REST - (day - s.failed())).filter(d -> d > 0).max().orElse(0);
    }

    /** Whether a job may make room for a commission: nothing is under way in it, and nobody waits for it. */
    public static boolean yields(EmpireJob j) {
        return j.done() == 0 && j.chain().isEmpty() && j.text().isEmpty() && switch (j.kind()) {
            case DELIVER, SURVEY, CHART, CORSAIRS, CONTACT, STRIKE, CHEER, CULL -> true;
            default -> false;
        };
    }
}
