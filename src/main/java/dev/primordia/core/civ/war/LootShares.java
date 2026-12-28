package dev.primordia.core.civ.war;

import java.util.ArrayList;
import java.util.List;

/**
 * Deals what a won field leaves to the friends who fought there, one thing at a time and each time to whoever is furthest behind their share
 * (docs/loot.md, "With friends"). A share is what somebody's troops were worth, never a head each. All of it is dealt, and nothing twice. Pure.
 */
public final class LootShares {
    private final double[] share;
    private final int[] got;
    private int dealt;

    /** @param worth what each one's troops were worth. Where nobody's were worth anything all have the same */
    public LootShares(List<Double> worth) {
        if (worth.isEmpty()) throw new IllegalArgumentException("Somebody has to have it");
        double all = worth.stream().mapToDouble(w -> Math.max(0, w)).sum();
        share = worth.stream().mapToDouble(w -> all <= 0 ? 1.0 / worth.size() : Math.max(0, w) / all).toArray();
        got = new int[share.length];
    }

    /** Who has the next one. */
    public int next() {
        dealt++;
        int who = 0;
        for (int i = 1; i < share.length; i++) if (share[i] * dealt - got[i] > share[who] * dealt - got[who] + 1e-9) who = i;
        got[who]++;
        return who;
    }

    /** How many of so many each has. */
    public int[] split(int n) {
        int[] out = new int[share.length];
        for (int i = 0; i < n; i++) out[next()]++;
        return out;
    }

    /** Each thing of a list goes to one of them. */
    public <T> List<List<T>> deal(List<T> what) {
        List<List<T>> out = new ArrayList<>();
        for (int i = 0; i < share.length; i++) out.add(new ArrayList<>());
        for (T t : what) out.get(next()).add(t);
        return out;
    }
}
