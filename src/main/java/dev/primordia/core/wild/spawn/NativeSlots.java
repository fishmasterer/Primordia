package dev.primordia.core.wild.spawn;

import java.util.ArrayList;
import java.util.List;

/**
 * Matches a biome's four original species to the land niches of its habitat, so the species a world already has
 * keep living there (with their reputations) and simply gain a rarity, a time of day and a rhythm.
 *
 * <p>Only land niches of the biome's base habitat with no slot of their own take part. Each original species is
 * described by its body plan and diet; a niche's body limits score it (3 for a listed plan, 3 for a listed diet, 1
 * where the niche sets no limit), and the assignment with the highest total wins, ties going to the earlier niche
 * and lower slot. Niches left over (more niches than species) get a species of their own.
 */
public final class NativeSlots {
    private NativeSlots() {}

    /** What the matcher knows about one original species. */
    public record Traits(String plan, String diet) {}

    /** Fills in slots: {@code natives.get(i)} is slot i. Niches that aren't eligible pass through unchanged. */
    public static List<Niche> assign(List<Niche> niches, java.util.Set<String> baseIds, List<Traits> natives) {
        List<Integer> eligible = new ArrayList<>();
        boolean[] taken = new boolean[natives.size()];
        for (int i = 0; i < niches.size(); i++) {
            Niche n = niches.get(i);
            if (n.slot() >= 0 && n.slot() < taken.length) taken[n.slot()] = true;
            else if (n.slot() < 0 && !n.newcomer() && n.context() == Niche.Context.LAND && baseIds.contains(n.id())) eligible.add(i);
        }
        int[] best = new int[eligible.size()];
        java.util.Arrays.fill(best, -1);
        search(niches, eligible, natives, taken, 0, new int[eligible.size()], 0, best, new int[]{-1});
        List<Niche> out = new ArrayList<>(niches);
        for (int k = 0; k < eligible.size(); k++)
            if (best[k] >= 0) out.set(eligible.get(k), niches.get(eligible.get(k)).withSlot(best[k]));
        return out;
    }

    /** Depth-first over assignments (four species, a handful of niches): keeps the first best total found. */
    private static void search(List<Niche> niches, List<Integer> eligible, List<Traits> natives, boolean[] taken, int k,
                               int[] cur, int score, int[] best, int[] bestScore) {
        if (k == eligible.size()) {
            if (score > bestScore[0]) {
                bestScore[0] = score;
                System.arraycopy(cur, 0, best, 0, cur.length);
            }
            return;
        }
        Niche n = niches.get(eligible.get(k));
        boolean any = false;
        for (int s = 0; s < natives.size(); s++) {
            if (taken[s]) continue;
            any = true;
            taken[s] = true;
            cur[k] = s;
            search(niches, eligible, natives, taken, k + 1, cur, score + score(n, natives.get(s)), best, bestScore);
            taken[s] = false;
        }
        if (!any || eligible.size() - k > remaining(taken)) { // more niches than species left: this one may go without
            cur[k] = -1;
            search(niches, eligible, natives, taken, k + 1, cur, score, best, bestScore);
        }
    }

    private static int remaining(boolean[] taken) {
        int r = 0;
        for (boolean t : taken) if (!t) r++;
        return r;
    }

    static int score(Niche n, Traits t) {
        int s = n.body().plans().isEmpty() ? 1 : n.body().plans().contains(t.plan()) ? 3 : 0;
        s += n.body().diet().isEmpty() ? 1 : n.body().diet().contains(t.diet()) ? 3 : 0;
        return s;
    }
}
