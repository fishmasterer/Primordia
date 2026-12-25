package dev.primordia.core;

import dev.primordia.core.galaxy.Charting;
import dev.primordia.core.galaxy.CoreSpace;
import dev.primordia.core.galaxy.DriveRange;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.Routes;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.voyage.BeltRules;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ship.Combat;
import dev.primordia.core.voyage.ship.ShipClass;
import dev.primordia.core.voyage.ship.StarTravel;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Dependency-free checks for star travel, ship fighting parts and rooms (parts-and-flight.md sections 2 and 3). Run with
 * {@code ./gradlew starshipTests}.
 */
public final class StarshipTests {
    private static int passed, failed;

    public static void main(String[] args) {
        energyComesBack();
        refills();
        shortHops();
        spool();
        trips();
        routes();
        fighting();
        System.out.println("Starship tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void energyComesBack() {
        check("a class A reactor (10) gives a unit in 20 seconds", StarTravel.recharge(10, false) * 20 == 100);
        check("a class C reactor (22) gives a unit in about 9 seconds", Math.ceil(100.0 / StarTravel.recharge(22, false)) == 10
                && 100.0 / StarTravel.recharge(22, false) > 8.5);
        check("a Star scoop up high doubles it", StarTravel.recharge(10, true) == 2 * StarTravel.recharge(10, false));
        check("no reactor, nothing", StarTravel.recharge(0, true) == 0);
        check("nothing for 29 seconds after spending", !StarTravel.quiet(29));
        check("then it starts", StarTravel.quiet(30));
    }

    static void refills() {
        check("a full tank costs nothing", StarTravel.refillPrice(ShipClass.A, 300, 300) == 0);
        check("an empty tank costs the base", StarTravel.refillPrice(ShipClass.A, 0, 300) == StarTravel.REFILL);
        check("half empty, half the base (Spore: base x missing / max)", StarTravel.refillPrice(ShipClass.A, 150, 300) == StarTravel.REFILL / 2);
        check("a bigger class pays more", StarTravel.refillPrice(ShipClass.C, 0, 300) == 3 * StarTravel.REFILL);
        check("a nearly full tank still costs something", StarTravel.refillPrice(ShipClass.A, 299, 300) == 2);
        check("your own colony fills for free", StarTravel.refill(true, false, false) == StarTravel.Refill.FREE);
        check("an ally fills for free", StarTravel.refill(false, true, true) == StarTravel.Refill.FREE);
        check("a trading post sells it", StarTravel.refill(false, false, true) == StarTravel.Refill.PAID);
        check("a post at war refuses", StarTravel.refill(false, false, false) == StarTravel.Refill.REFUSED);
    }

    static void shortHops() {
        check("enough in the tank: the hull is untouched", StarTravel.hullAfter(2, 3, 50, 100).equals(Optional.of(50.0)));
        check("each unit short costs a tenth of the hull", StarTravel.hullAfter(3, 1, 80, 100).equals(Optional.of(60.0)));
        check("a hop that would leave under a tenth is refused", StarTravel.hullAfter(3, 0, 35, 100).isEmpty());
        check("exactly a tenth left is allowed", StarTravel.hullAfter(2, 0, 30, 100).equals(Optional.of(10.0)));
        check("a hull already low with a full tank still goes", StarTravel.hullAfter(1, 1, 5, 100).isPresent());
    }

    static void spool() {
        check("8 seconds with the drive at what it wants", StarTravel.spoolTicks(1, 0) == 160);
        check("14 with no power to the drive", StarTravel.spoolTicks(0, 0) == 280);
        check("5 with both boost pips", StarTravel.spoolTicks(1, 2) == 100);
        check("more power is never slower", StarTravel.spoolTicks(0.5, 0) < StarTravel.spoolTicks(0.25, 0) && StarTravel.spoolTicks(1, 1) < StarTravel.spoolTicks(1, 0));
        check("a hit halfway sets it back by half of what was charged", StarTravel.knocked(80, 160) == 120);
        check("a hit before any charge changes nothing", StarTravel.knocked(160, 160) == 160);
        check("a hit at the last tick loses half", StarTravel.knocked(0, 160) == 80);
    }

    static void trips() {
        check("a short trip takes two seconds", StarTravel.tripTicks(0) == 40);
        check("and a second more for each 15 of distance", StarTravel.tripTicks(30) == 80);
        check("never more than seven", StarTravel.tripTicks(1000) == 140);
    }

    static void routes() {
        Galaxy g = Galaxy.generate(42, 300);
        Map<Integer, Charting.State> all = new HashMap<>();
        for (Star s : g.stars()) all.put(s.address(), Charting.State.SEEN);
        Star home = g.home();
        double reach = DriveRange.of(3);
        Star far = g.stars().stream().filter(s -> s.distance(home) > reach * 2.5 && s.distance(home) < reach * 4)
                .min((a, b) -> Double.compare(a.distance(home), b.distance(home))).orElseThrow();
        Optional<Routes.Route> r = Routes.plot(g, home, far, all, reach, 3);
        check("a star past reach has a route through known stars", r.isPresent());
        if (r.isPresent()) {
            Star prev = home;
            boolean legs = true;
            for (int a : r.get().stars()) {
                Star s = g.star(a).orElseThrow();
                legs &= prev.distance(s) <= reach;
                prev = s;
            }
            check("every leg is in reach", legs);
            check("it ends where it was asked", r.get().stars().get(r.get().hops() - 1) == far.address());
            check("it takes more than one hop", r.get().hops() > 1);
            check("the costs add up", r.get().total() == r.get().costs().stream().mapToInt(Integer::intValue).sum());
            check("a tank pays for the hops it can, in order", r.get().paidFor(0) == 0 && r.get().paidFor(r.get().total()) == r.get().hops());
            check("the same route every time", Routes.plot(g, home, far, all, reach, 3).equals(r));
        }
        Map<Integer, Charting.State> onlyHome = new HashMap<>(Map.of(home.address(), Charting.State.CHARTED, far.address(), Charting.State.SEEN));
        check("no route through stars the team doesn't know", Routes.plot(g, home, far, onlyHome, reach, 3).isEmpty());
        check("no route to an unknown star", Routes.plot(g, home, far, Map.of(), reach, 3).isEmpty());
        check("no route to where you are", Routes.plot(g, home, home, all, reach, 3).isEmpty());
        check("the plot only stops at stars it was given", Routes.plot(g.stars().stream().filter(s -> Set.of(home.address(), far.address()).contains(s.address())).toList(),
                home, far, all, reach, 3, g.coreSpace()).isEmpty());
        kilnTrip();
    }

    /** The way to the Kiln goes star by star through the Gloam's space, and there is one in every galaxy. */
    static void kilnTrip() {
        for (int size : new int[]{Galaxy.MIN_SIZE, 300, Galaxy.MAX_SIZE}) kilnTrip(size);
        Galaxy g = Galaxy.generate(42, 300);
        check("elsewhere a drive goes as far as ever", g.coreSpace().reach(g.home(), g.home(), 44, 3) == 44);
    }

    private static void kilnTrip(int size) {
        boolean reached = true, legs = true, leaves = true, better = true;
        int stops = 0, least = 99, most = 0, n = size > 300 ? 12 : 40;
        for (int seed = 0; seed < n; seed++) {
            Galaxy g = Galaxy.generate(seed * 7919L + 1, size);
            var core = g.coreSpace();
            Map<Integer, Charting.State> all = new HashMap<>();
            for (Star s : g.stars()) all.put(s.address(), Charting.State.SEEN);
            Star centre = g.role(Star.Role.CENTRE);
            check("a level 3 drive can't get to the Kiln, however it goes: " + size + "/" + seed, Routes.plot(g, g.home(), centre, all, DriveRange.of(3), 3).isEmpty());
            Star mid = g.stars().stream().filter(x -> core.heart(x) && x.address() != centre.address()).findFirst().orElse(centre);
            leaves &= core.reach(centre, g.home(), 44, 1) > 0 && core.reach(mid, g.home(), 44, 1) > 0;
            for (int drive : new int[]{4, 5}) {
                Optional<Routes.Route> r = Routes.plot(g, g.home(), centre, all, DriveRange.of(drive), drive);
                if (r.isEmpty()) { reached = false; continue; }
                Star prev = g.home();
                int inside = 0;
                for (int a : r.get().stars()) {
                    Star s = g.star(a).orElseThrow();
                    if (core.holds(prev) || core.holds(s)) legs &= prev.distance(s) <= core.reach() * (drive == 5 ? CoreSpace.BEST_REACH : 1);
                    if (core.holds(s) && a != centre.address()) inside++;
                    prev = s;
                }
                if (drive == 4) { stops += inside; least = Math.min(least, inside); most = Math.max(most, inside); }
                else better &= r.get().total() <= 40 && inside <= most;
            }
        }
        check("the Kiln can be reached in every galaxy of " + size, reached);
        check("any drive may leave the heart in a galaxy of " + size, leaves);
        check("the best drive stops there no more than the rest in a galaxy of " + size, better);
        check("no drive leaps through the Gloam's space in a galaxy of " + size, legs);
        check("the way there stops at a few of the Gloam's stars in a galaxy of " + size + ", not " + least + " to " + most + ", " + stops + " over " + n, least >= 1 && most <= 5 && stops >= (size < 300 ? 1 : 2) * n); // the smallest galaxies have few stars there to stop at
    }

    static void fighting() {
        check("the Beam is light, the cannon and bomb slugs, the Seeker a missile, the lance EM",
                Combat.kind(ShipPart.BEAM) == Combat.Kind.LASER && Combat.kind(ShipPart.PULSE_CANNON) == Combat.Kind.BALLISTIC
                        && Combat.kind(ShipPart.GROUND_BOMB) == Combat.Kind.BALLISTIC && Combat.kind(ShipPart.SEEKER) == Combat.Kind.MISSILE
                        && Combat.kind(ShipPart.STATIC_LANCE) == Combat.Kind.EM);
        check("every belt weapon has a kind", java.util.Arrays.stream(ShipPart.values()).filter(p -> p.slot == ShipPart.Slot.BELT)
                .filter(p -> BeltRules.tool(p).weapon()).allMatch(p -> Combat.kind(p) != Combat.Kind.PLAIN));
        check("a Ward of 50 on 80 hull holds 40", Combat.capacity(50, 80) == 40f);
        check("no shield module, no pool", Combat.capacity(0, 80) == 0f);
        Combat.Hit soaked = Combat.hit(10, Combat.Kind.PLAIN, 40);
        check("a pool takes a hit it can hold, and the hull nothing", soaked.shield() == 10 && soaked.hull() == 0 && !soaked.broke());
        check("light is strong on shields", Combat.hit(10, Combat.Kind.LASER, 40).shield() > Combat.hit(10, Combat.Kind.BALLISTIC, 40).shield());
        check("slugs are strong on hulls", Combat.hit(10, Combat.Kind.BALLISTIC, 0).hull() > Combat.hit(10, Combat.Kind.LASER, 0).hull());
        Combat.Hit broke = Combat.hit(20, Combat.Kind.PLAIN, 5);
        check("what the pool can't hold reaches the hull", broke.shield() == 5 && broke.hull() == 15 && broke.broke());
        check("with the shield down the hull takes it all", Combat.hit(10, Combat.Kind.PLAIN, 0).hull() == 10);
        check("EM harms neither", Combat.hit(10, Combat.Kind.EM, 40).shield() == 0 && Combat.hit(10, Combat.Kind.EM, 0).hull() == 0);
        check("more power refills faster", Combat.refill(40, 1, 0) > Combat.refill(40, 0.5, 0) && Combat.refill(40, 1, 2) > Combat.refill(40, 1, 0));
        check("a full-power refill takes about 12 seconds", Math.abs(40 / Combat.refill(40, 1, 0) - 12.5) < 0.01);
        check("a small hit seldom knocks a pip out, a big one more, never over half",
                Combat.knockChance(Combat.Kind.PLAIN, 1, 100) < Combat.knockChance(Combat.Kind.PLAIN, 20, 100) && Combat.knockChance(Combat.Kind.PLAIN, 100, 100) == 0.5);
        check("EM always does", Combat.knockChance(Combat.Kind.EM, 0, 100) == 1);
        check("nothing through the shield, nothing knocked", Combat.knockChance(Combat.Kind.BALLISTIC, 0, 100) == 0);
        check("knocked pips are taken off, never below none", Combat.running(3, 1) == 2 && Combat.running(1, 3) == 0);
        check("engines that lost all they want are stopped", Combat.stopped(2, 2) && !Combat.stopped(2, 1) && Combat.stopped(0, 1));
        check("a ship with fewer engine pips than it wants stops once those are out", Combat.stopped(4, 2, 2) && !Combat.stopped(4, 2, 1) && !Combat.stopped(4, 0, 0) && Combat.stopped(2, 2, 2));

        // The particle beam: the late weapon, long and even-handed.
        var pb = BeltRules.tool(ShipPart.PARTICLE_BEAM);
        check("the particle beam is as hard on shields as on hulls", Combat.kind(ShipPart.PARTICLE_BEAM) == Combat.Kind.PARTICLE
                && Combat.hit(10, Combat.Kind.PARTICLE, 40).shield() == 10 && Combat.hit(10, Combat.Kind.PARTICLE, 0).hull() == 10);
        check("it reaches furthest of all weapons, and is the thirstiest", java.util.Arrays.stream(ShipPart.values()).filter(p -> p.slot == ShipPart.Slot.BELT && p != ShipPart.PARTICLE_BEAM)
                .filter(p -> BeltRules.tool(p).weapon()).allMatch(p -> BeltRules.tool(p).range() < pb.range() && (double) BeltRules.tool(p).energy() / BeltRules.tool(p).cooldown() < (double) pb.energy() / pb.cooldown() || !BeltRules.tool(p).held()));
        check("it does less a second than the Beam up close", pb.damage() / pb.cooldown() < BeltRules.tool(ShipPart.BEAM).damage() / BeltRules.tool(ShipPart.BEAM).cooldown());
        check("it opens late", dev.primordia.core.voyage.Ranks.toolRank("particle_beam") == 6);

        // Turrets.
        check("a turret sees all round and overhead", Combat.turretSees(10, 0, 0) && Combat.turretSees(-10, 0, 0) && Combat.turretSees(0, 20, 0) && Combat.turretSees(0, 0, -15));
        check("but not down through its deck, nor past its reach", !Combat.turretSees(5, -10, 0) && Combat.turretSees(10, -2, 0) && !Combat.turretSees(40, 0, 0) && !Combat.turretSees(0, 0, 0));
        check("a volley adds up its turrets", Combat.volley(3) == 3 * Combat.TURRET_DAMAGE && Combat.volley(0) == 0);
        check("three turrets do less than one pulse cannon in the same time", Combat.volley(3) / Combat.TURRET_COOLDOWN < BeltRules.tool(ShipPart.PULSE_CANNON).damage() / BeltRules.tool(ShipPart.PULSE_CANNON).cooldown());
        var turret = dev.primordia.core.voyage.ship.Modules.get("turret").orElseThrow();
        check("a turret is a hardpoint with no belt slot", turret.kind() == dev.primordia.core.voyage.ship.ModuleKind.HARDPOINT && turret.gives().turret() == 1 && turret.gives().belt() == 0);
        check("only modules called turrets are", dev.primordia.core.voyage.ship.Modules.ids().stream().filter(id -> !id.contains("turret"))
                .allMatch(id -> dev.primordia.core.voyage.ship.Modules.get(id).orElseThrow().gives().turret() == 0));
    }

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + name);
        }
    }
}
