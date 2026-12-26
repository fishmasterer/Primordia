package dev.primordia.core.battle;

import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.field.FieldLand;
import dev.primordia.core.field.FieldPlace;
import dev.primordia.core.field.FieldPlan;
import dev.primordia.core.field.FieldSide;
import dev.primordia.core.field.FieldSize;

/** Battles worth trying, made of the game's own troops on its own battlefields. */
public final class Fights {
    private Fights() {}

    /** One side: its troops as {@code id:count} with spaces between, how good its commander is, and how bold. */
    public record Side(String name, String troops, int level, double bold, boolean attacks, boolean mob) {}

    public static BattleSim of(FieldPlace place, Side a, Side b, long seed) {
        return of(Ground.of(FieldPlan.of(place), FieldSize.of(count(a) + count(b))), a, b, seed);
    }

    public static BattleSim of(Ground ground, Side a, Side b, long seed) {
        Battle battle = new Battle(ground, FieldSize.of(count(a) + count(b)), seed);
        bring(battle, a, FieldSide.SOUTH);
        bring(battle, b, FieldSide.NORTH);
        battle.deploy();
        return new BattleSim(battle, seed);
    }

    static int count(Side s) {
        int n = 0;
        for (String t : s.troops.split(" ")) n += Integer.parseInt(t.split(":")[1]);
        return n;
    }

    static void bring(Battle battle, Side s, FieldSide home) {
        Army a = s.mob ? battle.mob(home) : battle.army(home, s.attacks, Plan.Nature.city(s.level, s.bold));
        for (String t : s.troops.split(" ")) {
            Troop troop = Troop.byId(t.split(":")[0]).orElseThrow();
            Battle.Body b = BattleSim.BODY;
            double wide = troop.tier() >= 5 ? 1.7 : b.wide() + (troop.role().has(Troop.Trait.HEAVY) ? 0.3 : 0);
            battle.group(a, troop, Integer.parseInt(t.split(":")[1]), new Battle.Body(b.health(), b.damage(), b.speed(), b.reach(), wide), true);
        }
        battle.leader(a, BattleSim.LEADER);
    }

    public static FieldPlace place(FieldLand land, double hills, boolean water, double woods, long seed) {
        return new FieldPlace(land, hills, water, woods, seed);
    }

    /** Runs one to its end and says how it went. */
    public static String run(BattleSim sim, boolean tell) {
        Battle b = sim.battle;
        while (!b.over()) sim.tick();
        StringBuilder s = new StringBuilder();
        if (tell) for (Battle.Note n : b.notes()) s.append(String.format("  %5.0fs side %d %-14s %s%n", n.tick() / 20.0, n.army().id, n.group() == null ? "" : n.group().type + "#" + n.group().id, n.text()));
        Army x = b.armies().get(0), y = b.armies().get(1);
        s.append(String.format("%4.0fs won by %s, up %d/%d and %d/%d, away %d and %d, blows %d (%.0f%% flank), shots %d, mind %.3f ms mean %.1f worst", b.now() / 20.0, b.won() == null ? "nobody" : "side " + b.won().id,
                x.up(), x.fighters().size(), y.up(), y.fighters().size(), x.fighters().stream().filter(Fighter::away).count(), y.fighters().stream().filter(Fighter::away).count(),
                sim.blows, 100.0 * sim.flanks / Math.max(1, sim.blows), sim.shots.size(), sim.minds / 1e6 / b.now(), sim.worst / 1e6));
        return s.toString();
    }

    /** 48 of every sort, and armies that lean one way. */
    public static final String MIXED = "platebearers:16 longhorns:8 maulers:8 sharpeyes:8 harriers:8";
    public static final String RIDERS = "platebearers:8 maulers:8 harriers:8 harriers:8 rams:8 rovers:8";
    public static final String SHOTS = "platebearers:8 longhorns:8 sharpeyes:8 sharpeyes:8 heavers:8 darters:8";
    public static final String WALL = "platebearers:12 platebearers:12 longhorns:8 longhorns:8 maulers:8";

    /** Many battles at once, to see who wins with what: {@code mix a, mix b, how many}. */
    public static void main(String[] args) {
        FieldPlace[] places = {place(FieldLand.MEADOW, 0.4, false, 0.4, 11), place(FieldLand.MEADOW, 0.3, true, 0.3, 21), place(FieldLand.SNOW, 0.6, false, 0.2, 3), place(FieldLand.FOREST, 0.5, false, 0.8, 5), place(FieldLand.SWAMP, 0.2, true, 0.4, 8), place(FieldLand.DESERT, 0.5, false, 0, 13)};
        String[] mixes = {MIXED, RIDERS, SHOTS, WALL};
        boolean tell = args.length > 0;
        for (int p = 0; p < places.length; p++) {
            Ground g = Ground.of(FieldPlan.of(places[p]), FieldSize.LARGE);
            System.out.println("== " + places[p].land() + " " + FieldPlan.of(places[p]).form());
            for (int m = 0; m < mixes.length; m++) for (int kind = 0; kind < 2; kind++) {
                Side a = new Side("a", mixes[m], 5, 0.5, true, false), b = kind == 0 ? new Side("b", mixes[(m + 1) % 4], 5, 0.3, false, false) : new Side("b", mixes[m], 1, 0.5, true, true);
                System.out.println((kind == 0 ? m + " v " + (m + 1) % 4 : m + " v mob") + ": " + run(of(g, a, b, 7 + p), tell));
            }
        }
    }
}
