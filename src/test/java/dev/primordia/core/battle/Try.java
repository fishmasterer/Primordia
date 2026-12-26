package dev.primordia.core.battle;
import dev.primordia.core.field.*;
public final class Try {
    // land hills water woods seed mixA mixB(or mob) fightseed from every count out [levelA boldA levelB boldB]
    public static void main(String[] v) throws Exception {
        FieldPlace p = new FieldPlace(FieldLand.valueOf(v[0]), Double.parseDouble(v[1]), v[2].equals("1"), Double.parseDouble(v[3]), Long.parseLong(v[4]));
        FieldPlan plan = FieldPlan.of(p);
        boolean mob = v[6].startsWith("mob"); String mixB = mob ? mix(v[6].substring(4)) : mix(v[6]);
        double[] n = {5, .5, 5, .3}; for (int i = 12; i < v.length; i++) n[i-12] = Double.parseDouble(v[i]);
        BattleSim s = Fights.of(p, new Fights.Side("a", mix(v[5]), (int) n[0], n[1], true, false), new Fights.Side("b", mixB, (int) n[2], n[3], false, mob), Long.parseLong(v[7]));
        String pa = System.getenv("PA"), pb = System.getenv("PB");
        if (pa != null) s.battle.plan(s.battle.armies().get(0), Plan.valueOf(pa));
        if (pb != null) s.battle.plan(s.battle.armies().get(1), Plan.valueOf(pb));
        System.out.println(plan.form());
        BattleReplay.sheet(new BattleReplay(s, plan, p.land() + " " + plan.form(), "Blue", "Red"), new java.io.File(v[11]), Integer.parseInt(v[8]), Integer.parseInt(v[9]), 4, Integer.parseInt(v[10]));
        System.out.println(Fights.run(s, true));
    }
    static String mix(String s) throws Exception { return s.contains(":") ? s.replace(',', ' ') : (String) Fights.class.getField(s).get(null); }
}
