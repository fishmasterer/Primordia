package dev.primordia.core;

import dev.primordia.core.anim.Vec3;
import dev.primordia.core.civ.rival.RoadParties;
import dev.primordia.core.civ.vehicle.FrameStats;
import dev.primordia.core.civ.vehicle.PeopleCraft;
import dev.primordia.core.civ.vehicle.SeatFit;
import dev.primordia.core.civ.vehicle.VehicleCheck;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleLooks;
import dev.primordia.core.civ.vehicle.VehicleParts;
import dev.primordia.core.civ.vehicle.VehicleRules;
import dev.primordia.core.civ.vehicle.VehicleStarter;
import dev.primordia.core.craft.CraftRules;
import dev.primordia.core.craft.Rider;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.people.WayOfLife;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Dependency-free checks that a machine is built round the body inside it. Run with {@code ./gradlew craftTests}. */
public final class CraftTests {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }

    public static void main(String[] args) {
        fit();
        hands();
        bodies();
        editor();
        harness();
        peoples();
        cockpits();
        System.out.println("Craft tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** The same body at another height: its own shape, as big as it is told. */
    private static Rider tall(Rider r, double height) {
        return new Rider(r.rig(), r.raw(), height, r.arms(), r.longArms(), r.perception(), r.abilities());
    }

    private static FrameStats.Place seat(String id) {
        return SeatFit.place(id).orElseThrow();
    }

    private static void fit() {
        check("who sits properly loses nothing", CraftRules.turn(1) == 1 && CraftRules.turn(CraftRules.FITS) == 1 && CraftRules.loses(CraftRules.FITS) == 0);
        check("the worst fit still turns at " + CraftRules.LEAST_TURN, Math.abs(CraftRules.turn(0) - CraftRules.LEAST_TURN) < 1e-9 && CraftRules.loses(0.1) == 30);
        double was = 0;
        for (double s = 0.3; s <= 1; s += 0.05) {
            check("a better fit is never worse, " + s, CraftRules.turn(s) >= was);
            was = CraftRules.turn(s);
        }
        check("a person with no creature's body fits anywhere", Rider.PERSON.share(seat("v_bench")) == 1);
        check("seats that hold more weigh more", mass("v_pod") < mass("v_box_seat") && mass("v_box_seat") < mass("v_broad_seat") && mass("v_broad_seat") < mass("v_howdah") && mass("v_howdah") < mass("v_great_cabin"));
        check("a plain cockpit holds a body as tall as a person", CraftRules.inCockpit(1.8, CraftRules.PLAIN) == 1 && CraftRules.cramped(CraftRules.inCockpit(2.5, CraftRules.PLAIN)));
        check("a roomy one holds the biggest", CraftRules.inCockpit(2.5, CraftRules.ROOMY) == 1);
        check("a snug one holds a small body alone", CraftRules.inCockpit(1, CraftRules.SNUG) == 1 && CraftRules.cramped(CraftRules.inCockpit(1.8, CraftRules.SNUG)));
    }

    private static int mass(String id) {
        return VehicleParts.get(id).orElseThrow().look().mass();
    }

    private static void hands() {
        check("no arms, one job", CraftRules.jobs(0, 0) == 1);
        check("a pair of arms, one job", CraftRules.jobs(2, 0) == 1);
        check("three arms, two", CraftRules.jobs(3, 0) == 2);
        check("four arms: the controls, the map and the engine", CraftRules.jobs(4, 0) == 3 && CraftRules.engineHand(3));
        check("a pair of tentacles does as much", CraftRules.jobs(2, 2) == 3);
        check("nobody does more than " + CraftRules.MOST_JOBS, CraftRules.jobs(8, 8) == CraftRules.MOST_JOBS);
        check("a body that leans is slowest at the tools, and no slower with a gunner", CraftRules.toolWait(false, 1, false) > CraftRules.toolWait(true, 1, false)
                && CraftRules.toolWait(true, 1, false) > 1 && CraftRules.toolWait(true, 2, false) == 1 && CraftRules.toolWait(false, 1, true) == 1);
        check("plain eyes see the plain way, sharp ones half as far again", CraftRules.sight(4) == 1 && CraftRules.sight(8) == 1 && CraftRules.sight(40) == 1.5);
        check("wings in the air", CraftRules.escape(Set.of("primordia:glide", "primordia:dig"), true, false) == CraftRules.Escape.GLIDES);
        check("gills in the water", CraftRules.escape(Set.of("primordia:gills"), false, true) == CraftRules.Escape.SWIMS);
        check("claws on land, and not over a drop", CraftRules.escape(Set.of("primordia:dig"), false, false) == CraftRules.Escape.DIGS && CraftRules.escape(Set.of("primordia:dig"), true, false) == CraftRules.Escape.WALKS);
    }

    private static void bodies() {
        Genome g = SeatedTests.bodies().get(0);
        List<PartPlacement> bare = g.parts().stream().filter(p -> !p.partId().contains("arm_")).toList();
        check("a body without arms has none", Rider.of(g.withParts(bare), RealParts.PARTS).arms() == 0);
        List<PartPlacement> with = new ArrayList<>(bare);
        with.add(new PartPlacement("primordia:arm_ape", 0.7, 100, Vec3.ZERO, 1, true));
        check("a pair is two arms and one job", Rider.of(g.withParts(with), RealParts.PARTS).arms() == 2 && Rider.of(g.withParts(with), RealParts.PARTS).jobs() == 1);
        with.add(new PartPlacement("primordia:arm_ape", 0.5, 100, Vec3.ZERO, 1, true));
        check("two pairs work three jobs", Rider.of(g.withParts(with), RealParts.PARTS).jobs() == 3);
        bare = new ArrayList<>(bare);
        bare.add(new PartPlacement("primordia:arm_tentacle", 0.7, 100, Vec3.ZERO, 1, true));
        check("tentacles reach far", Rider.of(g.withParts(bare), RealParts.PARTS).jobs() == 3);

        int i = 0;
        for (Genome b : SeatedTests.bodies()) {
            Rider r = Rider.of(b, RealParts.PARTS);
            String on = "body " + i++ + ": ";
            check(on + "a small one sits whole on a bench, and may have a pod", r.rig().plan().legs().isEmpty() || tall(r, 0.6).share(seat("v_bench")) == 1 && !CraftRules.cramped(tall(r, 0.6).share(seat("v_pod"))));
            check(on + "a big one is cramped on a bench", CraftRules.cramped(tall(r, 2.5).share(seat("v_bench"))));
            for (double h : new double[]{0.6, 1.2, 1.8, 2.5}) {
                double bench = tall(r, h).share(seat("v_box_seat")), broad = tall(r, h).share(seat("v_broad_seat")), great = tall(r, h).share(seat("v_howdah"));
                check(on + "a broader seat never fits worse, at " + h, broad >= bench && great >= broad);
            }
            check(on + "some seat fits it as big as it is", SeatFit.smallest(r).isPresent());
            check(on + "a taller body never needs a lighter seat", !(r.rig().plan().legs().isEmpty()) ? weight(tall(r, 0.6)) <= weight(tall(r, 1.8)) : true);
        }
    }

    private static int weight(Rider r) {
        return SeatFit.smallest(r).map(CraftTests::mass).orElse(99);
    }

    private static void editor() {
        Rider small = tall(Rider.of(SeatedTests.bodies().get(1), RealParts.PARTS), 0.6), big = tall(small, 2.5);
        ShipLayout coach = VehicleStarter.CREW_WAGON.layout(VehicleLooks.DEFAULT);
        check("nothing is said to small ones", VehicleCheck.of(coach, false, small, small).equals(VehicleCheck.of(coach, false)));
        var said = VehicleCheck.of(coach, false, big, small);
        check("a big driver is told, and may build it", said.stream().anyMatch(i -> i.code() == VehicleCheck.Code.CRAMPED && !i.error()) && VehicleCheck.error(said).isEmpty()
                && said.stream().noneMatch(i -> i.code() == VehicleCheck.Code.CRAMPED_CREW));
        var crew = VehicleCheck.of(coach, false, small, big).stream().filter(i -> i.code() == VehicleCheck.Code.CRAMPED_CREW).findFirst();
        check("big Workers are told of", crew.isPresent());
        for (var i : said) if (i.code() == VehicleCheck.Code.CRAMPED) {
            var fix = VehicleCheck.fix(i, coach, big, small).orElseThrow();
            check("and offered a seat that fits: " + fix.says(), fix.ship() == null ? VehicleParts.get(fix.module()).isPresent() : !CraftRules.cramped(big.share(FrameStats.seats(fix.ship()).get(0))));
        }
        for (VehicleStarter s : VehicleStarter.values()) check(s.title + " has a seat with a place for each rider", SeatFit.shares(s.layout(VehicleLooks.DEFAULT), big, big).stream().allMatch(x -> x >= 0.35));
    }

    private static void harness() {
        List<Placed> parts = new ArrayList<>(VehicleStarter.CART_STARTER.layout(VehicleLooks.DEFAULT).modules());
        ShipLayout cart = new ShipLayout("Cart", parts, List.of(), ShipLayout.STOCK, ShipLayout.STOCK);
        ShipLayout drawn = cart.place(new Placed("v_harness", 2, 0, 4));
        check("a cart with a harness builds: " + VehicleCheck.error(VehicleCheck.of(drawn, false)), VehicleCheck.builds(drawn, false));
        FrameStats a = FrameStats.of(cart), b = FrameStats.of(drawn);
        check("it pulls 14 more, and whoever drives still sits", b.pull() == a.pull() + 14 && FrameStats.seats(drawn).get(0).pull() == 0);
        var at = FrameStats.seats(drawn).stream().filter(p -> p.pull() > 0).findFirst().orElseThrow();
        check("whoever wears it stands on the ground before the cart", at.stands() && at.z() > FrameStats.seats(drawn).get(0).z() && Math.abs(at.y()) < 0.6);
        check("a tall body pulls half as much again, a small one half", CraftRules.pulls(2.7) == 1.5 && CraftRules.pulls(1.8) == 1 && CraftRules.pulls(0.5) == 0.5);
        check("an empty harness is no help", FrameStats.of(drawn, -14).pull() == a.pull() && FrameStats.of(drawn, -14).speed() > 0);
        check("nobody is kept from driving a heavy one", !FrameStats.of(drawn).needsPull());
    }

    private static void peoples() {
        Rider one = Rider.of(SeatedTests.bodies().get(1), RealParts.PARTS);
        for (WayOfLife way : WayOfLife.values()) for (double h : new double[]{0.6, 1.4, 2.5}) {
            Rider r = tall(one, h);
            for (RoadParties.Kind k : RoadParties.Kind.values()) {
                VehicleDesign d = PeopleCraft.cart(k, way, r, 0x336699);
                String on = "the " + way + " " + k + " cart at " + h + ": ";
                FrameStats s = d.frame().stats();
                check(on + "builds, " + VehicleCheck.error(VehicleCheck.of(d.layout(), false)).map(VehicleCheck.Issue::text).orElse(""), VehicleCheck.builds(d.layout(), false));
                check(on + "keeps up over rough ground, " + s.on(VehicleRules.Ground.ROUGH) + " at weight " + s.weight() + " pull " + s.pull(), s.on(VehicleRules.Ground.ROUGH) > RoadParties.SPEED);
                check(on + "anybody drives it, weight " + s.weight(), !s.needsPull());
                check(on + "takes both of its crew", FrameStats.seats(d.layout()).size() >= 2);
                check(on + "its driver fits", !CraftRules.cramped(r.share(FrameStats.seats(d.layout()).get(0))));
                check(on + "is for what it is sent for, " + s.purpose(), s.purpose() == switch (k) {
                    case TRADE, GOODS -> FrameStats.Purpose.TRADER;
                    case PREACH -> FrameStats.Purpose.MISSIONARY;
                    case RAID -> s.purpose();
                });
                check(on + "reads back", VehicleDesign.decode(d.encode()).filter(x -> x.encode().equals(d.encode())).isPresent());
            }
            VehicleDesign boat = PeopleCraft.boat(way, r, 0x336699);
            check("the " + way + " boat at " + h + " builds, " + VehicleCheck.error(VehicleCheck.of(boat.layout(), false)).map(VehicleCheck.Issue::text).orElse(""), VehicleCheck.builds(boat.layout(), false));
            check("and its helm fits", !CraftRules.cramped(r.share(FrameStats.seats(boat.layout()).get(0))));
        }
        for (WayOfLife way : WayOfLife.values()) for (double h : new double[]{0.6, 1.4, 2.5}) {
            double last = -1;
            for (PeopleCraft.Load load : PeopleCraft.Load.values()) {
                VehicleDesign d = PeopleCraft.cart(RoadParties.Kind.GOODS, way, tall(one, h), 0x336699, load);
                FrameStats s = d.frame().stats();
                String on = "the " + way + " caravan's cart at " + h + ", " + load + ": ";
                check(on + "builds, " + VehicleCheck.error(VehicleCheck.of(d.layout(), false)).map(VehicleCheck.Issue::text).orElse(""), VehicleCheck.builds(d.layout(), false));
                check(on + "keeps up over rough ground, " + s.on(VehicleRules.Ground.ROUGH) + " at weight " + s.weight() + " pull " + s.pull(), s.on(VehicleRules.Ground.ROUGH) > RoadParties.SPEED);
                check(on + "anybody drives it", !s.needsPull());
                check(on + "takes both of its crew", FrameStats.seats(d.layout()).size() >= 2);
                check(on + "is heavier than with less on it", s.weight() > last);
                last = s.weight();
            }
        }
        check("the load shows in five steps", PeopleCraft.Load.of(0, 12) == PeopleCraft.Load.NONE && PeopleCraft.Load.of(1, 12) == PeopleCraft.Load.LIGHT && PeopleCraft.Load.of(4, 12) == PeopleCraft.Load.LIGHT
                && PeopleCraft.Load.of(5, 12) == PeopleCraft.Load.USUAL && PeopleCraft.Load.of(8, 12) == PeopleCraft.Load.USUAL && PeopleCraft.Load.of(9, 12) == PeopleCraft.Load.HEAVY
                && PeopleCraft.Load.of(11, 12) == PeopleCraft.Load.HEAVY && PeopleCraft.Load.of(12, 12) == PeopleCraft.Load.FULL && PeopleCraft.Load.of(14, 12) == PeopleCraft.Load.FULL);
        double tank = PeopleCraft.cart(RoadParties.Kind.RAID, WayOfLife.TANK, one, 0).frame().stats().hull(), wing = PeopleCraft.cart(RoadParties.Kind.RAID, WayOfLife.WING, one, 0).frame().stats().hull();
        check("tank people's are the toughest, wing people's the lightest: " + tank + " " + wing, tank > 2 * wing);
        check("a herd pulls its own", FrameStats.seats(PeopleCraft.cart(RoadParties.Kind.TRADE, WayOfLife.HERD, one, 0).layout()).stream().anyMatch(p -> p.pull() > 0));
    }

    private static void cockpits() {
        var dart = dev.primordia.core.voyage.ship.ShipLayout.starter(dev.primordia.core.voyage.Hull.DART);
        check("a plain cockpit holds a person", dev.primordia.core.voyage.ship.CockpitFit.issue(dart, 1.8).isEmpty());
        var i = dev.primordia.core.voyage.ship.CockpitFit.issue(dart, 2.5);
        check("the biggest are told of it, and may fly", i.isPresent() && !i.get().error());
        var fix = dev.primordia.core.voyage.ship.CockpitFit.fix(i.orElseThrow(), dart, 2.5, java.util.Set.of(), dart);
        check("and offered a bigger one: " + fix.map(dev.primordia.core.voyage.ship.ShipFixes.Fix::says).orElse("nothing"), fix.isPresent());
        for (var h : dev.primordia.core.voyage.Hull.values()) for (double high : new double[]{0.8, 1.8, 2.5}) {
            var l = dev.primordia.core.voyage.ship.ShipLayout.starter(h);
            var built = dev.primordia.core.voyage.ship.CockpitFit.built(l, high);
            check("a " + h + " for people " + high + " tall flies", dev.primordia.core.voyage.ship.FlightCheck.of(built, java.util.Set.of(), l, dev.primordia.core.voyage.ship.FlightCheck.Aboard.NOTHING).stream().noneMatch(dev.primordia.core.voyage.ship.FlightCheck.Issue::error));
            if (high <= 1.8) check("a " + h + " for people " + high + " tall holds them", !CraftRules.cramped(dev.primordia.core.voyage.ship.CockpitFit.share(built, high)));
        }
        check("glass is as it was under every cockpit there was", dev.primordia.core.voyage.ship.CockpitFit.room(dart) == 1);
    }
}
