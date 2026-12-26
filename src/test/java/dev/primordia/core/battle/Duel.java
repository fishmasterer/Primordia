package dev.primordia.core.battle;
import dev.primordia.core.field.*;
public final class Duel {
    public static void main(String[] v) {
        Ground g = Ground.level(FieldSize.LARGE);
        for (String m : (v.length > 0 ? v : new String[]{Fights.MIXED, Fights.RIDERS, Fights.SHOTS, Fights.WALL}) ) for (Plan p : new Plan[]{Plan.ALL_FORWARD, Plan.PUSH_TOGETHER, Plan.WALL_AND_SHOOT, Plan.HAMMER_AND_ANVIL, Plan.RIDERS_FIRST, Plan.WEAR_THEM_DOWN, Plan.RING}) {
            double w = 0, left = 0, fl = 0, fl1 = 0; int n = 12;
            for (int i = 0; i < n; i++) {
                Battle b = new Battle(g, FieldSize.LARGE, i); 
                Fights.bring(b, new Fights.Side("a", m, 5, .5, true, false), FieldSide.SOUTH); Fights.bring(b, new Fights.Side("b", m, 5, .5, true, true), FieldSide.NORTH);
                b.deploy(); b.plan(b.armies.get(0), p);
                BattleSim s = new BattleSim(b, i); while (!b.over()) s.tick();
                w += b.won() == null ? .5 : b.won().id == 0 ? 1 : 0; left += b.armies.get(0).up() - b.armies.get(1).up(); fl += s.dealt.entrySet().stream().filter(e -> e.getKey().startsWith("0")).mapToDouble(e -> e.getValue()).sum(); fl1 += s.dealt.entrySet().stream().filter(e -> e.getKey().startsWith("1")).mapToDouble(e -> e.getValue()).sum();
            }
            System.out.printf("%-60s %-16s won %3.0f%% margin %5.1f dealt %.0f taken %.0f%n", m, p, 100 * w / n, left / n, fl / n, fl1 / n);
        }
    }
}
