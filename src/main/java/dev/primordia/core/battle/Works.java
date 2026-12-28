package dev.primordia.core.battle;

import dev.primordia.core.field.FieldSide;
import dev.primordia.core.field.FieldSize;
import dev.primordia.core.field.FieldWork;

import java.util.ArrayList;
import java.util.List;

/** What an army that no player leads lays before the horn, by what comes at it (docs/battle-ai.md, "Defences"). Pure. */
public final class Works {
    private Works() {}

    /** Blocks from the front of the zone at which they stand, and from the middle of one to the next: its own line walks through between. */
    static final int BEFORE = 2, APART = 7;

    /** How many it lays: half of what it may, and all of it only where a strong city was come at. A player who lays none should still meet much the fight they would without any. */
    static int many(Army a) {
        int most = FieldWork.most(a.commander.battle().size);
        return !a.attacks && a.nature.masters() ? most : most / 2;
    }

    /** So many of each kind out of {@code n}, by who comes. */
    static int[] kinds(Army a, int n) {
        double all = 0, fast = 0, shots = 0;
        for (Group g : a.enemy.groups) {
            all += g.came();
            if (g.fast()) fast += g.came();
            else if (g.shooters()) shots += g.came();
        }
        if (all == 0 || fast + shots == 0) return new int[]{0, Math.min(2, n)};
        int stakes = (int) Math.round(n * fast / (fast + shots));
        if (fast > 0) stakes = Math.max(1, stakes);
        if (shots > 0) stakes = Math.min(n - 1, stakes);
        return new int[]{stakes, n - stakes};
    }

    /** Where it lays them, in one row before its line: the barricades in the middle and stakes at the wings. */
    public static List<FieldWork> choose(Army a) {
        return choose(a, many(a));
    }

    static List<FieldWork> choose(Army a, int n) {
        Battle battle = a.commander.battle();
        int[] kinds = kinds(a, n);
        int all = kinds[0] + kinds[1];
        FieldSide home = a.home;
        List<FieldWork> out = new ArrayList<>();
        for (int i = 0; i < all; i++) {
            int aside = (i + 1) / 2 * (i % 2 == 0 ? 1 : -1) * APART;
            FieldWork.Kind kind = i < kinds[1] ? FieldWork.Kind.BARRICADE : FieldWork.Kind.STAKES;
            for (int k = 0; k < 5; k++) { // a little to a side where it can't stand
                int along = aside + (k + 1) / 2 * (k % 2 == 0 ? 1 : -1), deep = battle.size.between / 2 + BEFORE;
                FieldWork w = new FieldWork(kind, home, home.x * deep + home.z * along, home.z * deep + home.x * along, home.across());
                if (!w.inZone(battle.size) || !stands(battle.ground, w)) continue;
                out.add(w);
                break;
            }
        }
        return out;
    }

    /** Whether the ground under one is dry, open and level enough. */
    public static boolean stands(Ground ground, FieldWork w) {
        double low = 1e9, top = -1e9;
        for (int i = 0; i < FieldWork.LONG; i++) {
            double x = w.x(i) + 0.5, z = w.z(i) + 0.5;
            if (ground.wet(x, z) || ground.solid(x, z) || ground.staked(x, z)) return false;
            low = Math.min(low, ground.height(x, z));
            top = Math.max(top, ground.height(x, z));
        }
        return top - low <= 1;
    }
}
