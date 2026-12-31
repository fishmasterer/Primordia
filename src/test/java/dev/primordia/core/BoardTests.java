package dev.primordia.core;

import dev.primordia.core.companion.BossHide;
import dev.primordia.core.companion.BossPhases;
import dev.primordia.core.companion.CloseRules;
import dev.primordia.core.companion.EvadeRules;
import dev.primordia.core.companion.PackPlaces.Place;
import dev.primordia.core.voyage.fight.BoardRules;
import dev.primordia.core.voyage.fight.CrewPlan;
import dev.primordia.core.voyage.fight.CrewPlan.Job;
import dev.primordia.core.voyage.fight.CrewPlan.Post;
import dev.primordia.core.voyage.fight.DropRules;
import dev.primordia.core.voyage.fight.NpcShip;
import dev.primordia.core.voyage.fight.PrizeRules;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.core.voyage.ship.Rooms.Spot;
import dev.primordia.core.voyage.ship.ShipClass;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.Yards;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Dependency-free checks for the fight aboard a boarded ship: who its crew are and where they stand in every ship that is
 * flown against players, the rules of close quarters, and how long taking a ship lasts. Run with {@code ./gradlew boardTests}.
 */
public final class BoardTests {
    private static int passed, failed;

    static void check(boolean ok, String what) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }

    public static void main(String[] args) throws IOException {
        crews();
        places();
        closeQuarters();
        lengths();
        prizes();
        System.out.println("Board tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** Every kind of ship that can be boarded, some of each. */
    private static List<ShipLayout> ships() {
        List<ShipLayout> out = new ArrayList<>();
        Random r = new Random(7);
        for (int i = 0; i < 10; i++) out.add(i % 2 == 0 ? Yards.corsair(r) : Yards.gloam(r));
        for (String maker : dev.primordia.core.voyage.ship.Makers.ids()) for (int seed = 0; seed < 4; seed++) out.addAll(Yards.offers(seed, maker, maker, 0));
        return out;
    }

    private static void crews() {
        check(CrewPlan.crew(ShipClass.A).size() == 4 && CrewPlan.crew(ShipClass.B).size() == 6 && CrewPlan.crew(ShipClass.C).size() == 11, "3, 5 and 10 crew and a captain");
        for (ShipClass c : ShipClass.values()) check(CrewPlan.crew(c).stream().filter(j -> j == Job.CAPTAIN).count() == 1 && CrewPlan.crew(c).stream().filter(j -> j == Job.ENGINEER).count() == 1, "One captain and one engineer");
        check(CrewPlan.grown(1) == 1 && CrewPlan.grown(8) == CrewPlan.STRONGEST && CrewPlan.grown(3) > 1 && CrewPlan.grown(3) < CrewPlan.STRONGEST && CrewPlan.grown(20) == CrewPlan.STRONGEST, "A crew grows with its owners, far less than their ships do");
        check(CrewPlan.shotRange(true) == CrewPlan.shotRange(false) - 4, "Holding the Core takes four blocks off a marksman's reach");
        for (ShipClass c : ShipClass.values()) check(BoardRules.mostSeconds(c) >= 4 * CrewPlan.engineSeconds(c) && BoardRules.mostSeconds(c) >= BoardRules.MOST_SECONDS, "Nobody who keeps at it runs out of time: " + c);
        check(BoardRules.returns(false) == 1 && BoardRules.returns(true) == 2, "Back once after a fall, and twice with a medic");
    }

    private static void places() {
        for (ShipLayout l : ships()) {
            Rooms.Shell sh = Rooms.of(l);
            String who = l.name() + " " + l.shipClass();
            var plan = CrewPlan.of(sh, l.shipClass());
            check(plan.equals(CrewPlan.of(sh, l.shipClass())), "The same rooms, the same places: " + who);
            Set<Spot> taken = new HashSet<>();
            for (Post p : plan.posts()) {
                check(sh.at(p.at().x(), p.at().y(), p.at().z()) == Rooms.Piece.FREE && plan.steps().containsKey(p.at()), who + ": the " + p.job() + " stands on open floor that can be walked to");
                check(taken.add(p.at()), who + ": nobody stands in another");
                check(plan.steps().get(p.at()) >= 6, who + ": nobody waits right inside the door: " + p + " " + plan.steps().get(p.at()));
                Spot back = plan.back(p.at(), List.of());
                check(level(sh, p.at()).contains(back), who + ": falling back needs no ladder");
            }
            check(plan.posts().stream().map(Post::job).toList().equals(CrewPlan.crew(l.shipClass()).stream().sorted().toList()), who + ": everyone has a place");
            check(plan.posts().getLast().job() == Job.CAPTAIN && plan.posts().getLast().at().equals(plan.helm()), who + ": the captain is at the helm");
            check(plan.engines() != null && plan.core() != null, who + ": there are engines and a Core to hold");
            check(plan.steam().size() >= 2 && !plan.steam().contains(plan.engines()) && plan.steam().size() <= 4, who + ": the pipe bursts along one side, and there is floor beside it");
            for (var d : plan.doorways()) check(d.spots().size() == 6 && d.floor().size() == 2 && d.spots().stream().allMatch(s -> sh.at(s.x(), s.y(), s.z()) == Rooms.Piece.FREE), who + ": a door is two wide and three high, in an opening");
            var by = plan.around(plan.helm(), 9);
            check(new HashSet<>(by).size() == by.size() && by.size() >= 3 && !by.contains(plan.helm()) && level(sh, plan.helm()).containsAll(by), who + ": there is room round the helm for a crew that is called, without a ladder: " + by.size());
            // Running to the engines with every deckhand on the way beaten first still leaves time to stop the engineer.
            double run = plan.steps().get(plan.engines()) / WALK;
            check(run <= CrewPlan.engineSeconds(l.shipClass()) / 2.0, who + ": the engines can be reached in half of the engineer's time: " + run);
            check(!plan.doorways().isEmpty(), who + ": there is a door to shut");
        }
    }

    /** Blocks a second of someone who walks and looks where they go. */
    private static final double WALK = 3;

    /** Every place joined to one by floor alone, one block up or down a step at most, worked out here from the rooms and not by the plan. */
    private static Set<Spot> level(Rooms.Shell sh, Spot from) {
        Set<Spot> out = new HashSet<>(Set.of(from));
        List<Spot> todo = new ArrayList<>(List.of(from));
        while (!todo.isEmpty()) {
            Spot s = todo.removeLast();
            for (int[] w : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) for (int up = -1; up <= 1; up++) {
                Spot n = new Spot(s.x() + w[0], s.y() + up, s.z() + w[1]);
                var under = sh.at(n.x(), n.y() - 1, n.z());
                if (sh.at(n.x(), n.y(), n.z()) == Rooms.Piece.FREE && under != null && !under.open() && under != Rooms.Piece.LADDER && out.add(n)) todo.add(n);
            }
        }
        return out;
    }

    private static void closeQuarters() {
        check(CloseRules.reaches(false, false) && !CloseRules.reaches(true, false) && CloseRules.reaches(true, true), "A wall stops a wide move in close quarters, and only there");
        check(CloseRules.staggers(true, 0.6, true, 100) && !CloseRules.staggers(false, 0.6, true, 100) && !CloseRules.staggers(true, 0.4, true, 100) && !CloseRules.staggers(true, 0.6, false, 100) && !CloseRules.staggers(true, 0.6, true, 20), "A hard knock into a wall staggers, in close quarters, now and then");
        double dash = EvadeRules.Step.DASH.cost;
        check(CloseRules.dashCost(false, dash, 6, 0) == dash && CloseRules.dashCost(true, dash, 6, 6) == dash && CloseRules.dashCost(true, dash, 6, 0) == dash / 2 && CloseRules.dashCost(true, dash, 6, 4.5) == dash * 0.75, "A dash a wall cuts short costs less");
        // What can't be braced in a room of four blocks can still be stepped through, wall or no wall.
        for (EvadeRules.Step step : EvadeRules.Step.values()) check(step.untouchable > 0, step + " can't be touched for a moment, however short it is cut");
    }

    // ---- what it is worth -----------------------------------------------------------------------------------------

    /** Spice sold in a day by whoever flies it in the second beat and in the last (space-remaster/balance.md, 4). */
    private static final int SPICE_EARLY = 3_000, SPICE_LATE = 12_000;

    private static double box(int step) {
        return DropRules.BOX_TIMES * (DropRules.least(step) + DropRules.most(step)) / 2.0;
    }

    /** What a hunter who takes so many ships of a class every day earns a day, once the yards have had their fill. */
    private static double daily(ShipClass c, int step, int aDay) {
        List<Long> sold = new ArrayList<>();
        double all = 0;
        for (long day = 0; day < 20; day++) for (int i = 0; i < aDay; i++) {
            int lately = PrizeRules.lately(sold, day);
            if (day >= 10) all += box(step) + (i == 0 ? PrizeRules.price(c, 0.75, false, lately) : PrizeRules.scrap(c, 0.75, lately));
            sold.add(day);
        }
        return all / 10;
    }

    private static void prizes() {
        for (ShipClass c : ShipClass.values()) {
            int fresh = Yards.SHIP * (c.ordinal() + 1);
            check(PrizeRules.price(c, 1, true, 0) < fresh / 2, "A prize never fetches half of a new ship's price: " + c);
            check(PrizeRules.price(c, 0.1, false, 0) >= PrizeRules.scrap(c, 1, 0), "A yard pays at least what scrappers do, whatever is left of the hull: " + c);
            check(PrizeRules.price(c, 1, true, 0) > PrizeRules.price(c, 1, false, 0) && PrizeRules.price(c, 1, false, 0) > PrizeRules.price(c, 0.5, false, 0), "An enemy of its owner pays more, and a sound hull brings more: " + c);
        }
        check(PrizeRules.glut(0) == 1 && PrizeRules.glut(1) == 0.8 && PrizeRules.glut(50) == PrizeRules.GLUT_LEAST, "Each one sold takes a fifth off the next, down to two fifths");
        check(PrizeRules.lately(List.of(1L, 5L, 8L), 8) == 2, "A week clears it");
        check(PrizeRules.buys(false, false, false, false, false) && !PrizeRules.buys(true, false, false, false, false) && !PrizeRules.buys(false, true, false, false, false)
                && !PrizeRules.buys(false, false, true, false, false) && !PrizeRules.buys(false, false, false, true, false) && !PrizeRules.buys(false, false, false, false, true), "Who buys");
        for (int step = 0; step <= DropRules.MAX_STEP; step++) check(DropRules.BOX_TIMES * DropRules.least(step) > DropRules.size(DropRules.BOX_TIMES * DropRules.least(step)) && box(step) > (DropRules.least(step) + DropRules.most(step)) / 2.0 * 2, "Taking a ship pays more than sinking the same one: " + step);
        double early = daily(ShipClass.A, 0, 2), late = daily(ShipClass.B, DropRules.MAX_STEP, 2);
        System.out.printf("two prizes a day: %.0f early, %.0f late%n", early, late);
        check(early >= SPICE_EARLY / 2.0 && early <= SPICE_EARLY && late >= SPICE_LATE / 2.0 && late <= SPICE_LATE, "Two prizes a day earn between half of a spice run and all of it: " + early + " " + late);
    }

    // ---- how long it takes -----------------------------------------------------------------------------------------

    /** Seconds of getting about for each room gone through: doors, corners, looking round. */
    private static final double ROOM = 4;
    /** The share of the time in a fight with ordinary crew that blows land: they come in ones and twos, and step out. */
    private static final double LANDS = 0.55;

    private static double crewSeconds(FightModel.Side side, ShipClass c, double grown) {
        double t = 0;
        for (Job j : CrewPlan.crew(c)) {
            if (j == Job.CAPTAIN) continue;
            double through = 1 - Math.min(0.8, Math.max(CrewPlan.armour(j, c) / 5, CrewPlan.armour(j, c) - side.hit() / 2) / 25);
            double rate = side.hit() / side.interval() * through;
            for (var a : side.pack()) rate += a.bite() * through;
            t += CrewPlan.health(j, c) * grown / (rate * LANDS);
        }
        return t;
    }

    private static double captainSeconds(FightModel.Side side, ShipClass c, double grown) throws IOException {
        double t = 0;
        int n = 0;
        for (var like : FightModel.chiefs()) {
            boolean two = like.plan() == BossPhases.Plan.CITY_CHAMPION;
            if (two != (c == ShipClass.C)) continue;
            double health = CrewPlan.health(Job.CAPTAIN, c) * grown * (two ? 1 : 1 - CrewPlan.CAPTAIN_YIELDS); // the model ends a city's at a quarter itself
            t += FightModel.fight(new FightModel.Boss(like.name(), like.plan(), BossHide.Body.PARTS, like.sides(), like.moves(), like.signature(), health, CrewPlan.armour(Job.CAPTAIN, c), 0, CrewPlan.attack(Job.CAPTAIN, c) * grown), List.of(side)).seconds();
            n++;
        }
        return t / n;
    }

    private static void lengths() throws IOException {
        // Who meets them: a new pilot at the weakest owners, one with all they can learn and wear at the strongest.
        FightModel.Side early = FightModel.player(12, 3, 150, 1, 4, Place.FRONT, Place.FLANK), late = FightModel.finished(Place.FRONT, Place.FLANK);
        double[][] captain = {{25, 50}, {25, 50}, {45, 80}}, whole = {{70, 180}, {110, 300}, {220, 480}};
        int[] rooms = {5, 9, 20};
        for (ShipClass c : ShipClass.values()) for (boolean first : new boolean[]{true, false}) {
            double grown = CrewPlan.grown(first ? NpcShip.strength(0) : 8);
            double cap = captainSeconds(first ? early : late, c, grown), crew = crewSeconds(first ? early : late, c, grown), all = cap + crew + ROOM * rooms[c.ordinal()] + 2 * CrewPlan.HOLD_SECONDS;
            String who = "class " + c + (first ? " early" : " late");
            System.out.printf("%s: captain %.0f s, crew %.0f s, in all %.0f s%n", who, cap, crew, all);
            check(cap >= captain[c.ordinal()][0] && cap <= captain[c.ordinal()][1], who + ": the captain's fight is a short one: " + cap);
            check(all >= whole[c.ordinal()][0] && all <= whole[c.ordinal()][1], who + ": taking the ship lasts as long as it should: " + all);
        }
    }
}
