package dev.primordia.core.civ.act;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * A town's vote on a last act. The members online when it was called may answer, and may change their answer until it is
 * settled. It passes as soon as more than half of them have said yes, and fails once that can't happen or time is up:
 * no answer counts as no.
 *
 * @param cities the cities it would take, as the card named them
 * @param ends   the game time it closes
 */
public record ActVote(GrandAct act, UUID caller, List<UUID> cities, Set<UUID> voters, Set<UUID> yes, Set<UUID> no, long ends) {
    public enum Result { OPEN, PASSED, FAILED }

    public ActVote {
        cities = List.copyOf(cities);
        voters = Set.copyOf(voters);
        yes = Set.copyOf(yes);
        no = Set.copyOf(no);
    }

    /** A vote called now. The caller is for it. */
    public static ActVote call(GrandAct act, UUID caller, List<UUID> cities, Set<UUID> online, long ends) {
        Set<UUID> voters = new HashSet<>(online);
        voters.add(caller);
        return new ActVote(act, caller, cities, voters, Set.of(caller), Set.of(), ends);
    }

    /** One member's answer. Someone who wasn't online at the call has none. */
    public ActVote answer(UUID who, boolean forIt) {
        if (!voters.contains(who)) return this;
        Set<UUID> y = new HashSet<>(yes), n = new HashSet<>(no);
        y.remove(who);
        n.remove(who);
        (forIt ? y : n).add(who);
        return new ActVote(act, caller, cities, voters, y, n, ends);
    }

    /** Yes answers it takes: more than half of those who may answer. */
    public int needed() {
        return voters.size() / 2 + 1;
    }

    public Result result(long now) {
        if (yes.size() >= needed()) return Result.PASSED;
        return now >= ends || voters.size() - no.size() < needed() ? Result.FAILED : Result.OPEN;
    }
}
