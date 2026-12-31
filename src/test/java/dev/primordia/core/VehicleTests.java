package dev.primordia.core;

import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.civ.vehicle.VehicleStarter;
import dev.primordia.core.civ.vehicle.Handling;
import dev.primordia.core.civ.vehicle.Suspension;
import dev.primordia.core.civ.vehicle.WreckRules;
import dev.primordia.core.civ.Anthem;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.vehicle.FirstVehicle;
import dev.primordia.core.civ.vehicle.FleetRules;
import dev.primordia.core.civ.vehicle.Errand;
import dev.primordia.core.civ.vehicle.ErrandRules;
import dev.primordia.core.civ.vehicle.FleetTuning;
import dev.primordia.core.civ.vehicle.VehiclePad;
import dev.primordia.core.civ.vehicle.VehiclePay;
import dev.primordia.core.civ.vehicle.VehicleStages;
import dev.primordia.core.civ.vehicle.FrameStats.Purpose;
import dev.primordia.core.civ.vehicle.PreachRules;
import dev.primordia.core.civ.vehicle.PreachSets;
import dev.primordia.core.civ.vehicle.SiegeHooks;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Stockpile;
import dev.primordia.core.civ.vehicle.DesignEntry;
import dev.primordia.core.civ.vehicle.VehicleBook;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleLooks;
import dev.primordia.core.civ.vehicle.Mount;
import dev.primordia.core.civ.vehicle.VehicleMesh;
import dev.primordia.core.civ.vehicle.VehiclePart;
import dev.primordia.core.civ.vehicle.VehicleRules;
import dev.primordia.core.civ.vehicle.VehicleRules.Ground;

import dev.primordia.core.civ.rival.CoastRules;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.war.EngineMesh;
import dev.primordia.core.civ.war.EngineRules;
import dev.primordia.core.civ.war.HarbourRules;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.civ.war.SortieRules;

import java.util.List;

import static dev.primordia.core.civ.vehicle.VehiclePart.*;

/** Dependency-free checks for Civilization vehicles ({@code core.civ.vehicle}). Run with {@code ./gradlew vehicleTests}. */
public final class VehicleTests {
    private static int passed, failed;

    public static void main(String[] args) {
        flights();
        giantCharm();
        padCamera();
        wrecks();
        validation();
        stats();
        ground();
        looksChangeNoStat();
        costAndWreck();
        encoding();
        siege();
        warParty();
        sortie();
        harbour();
        coast();
        engines();
        mesh();
        crew();
        book();
        pad();
        fleet();
        preaching();
        sets();
        errands();
        first();
        System.out.println("Vehicle tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static VehicleDesign d(VehiclePart chassis, VehiclePart... parts) {
        return VehicleDesign.of("Test", chassis, List.of(parts), VehicleLooks.DEFAULT);
    }

    /** The pad before a Workshop, whichever way that faces, and who pays. */
    static void pad() {
        for (int[] way : new int[][]{{0, -1}, {0, 1}, {1, 0}, {-1, 0}}) {
            var pad = new VehiclePad(100, 64, -50, way[0], way[1]);
            var all = pad.columns();
            check("9 by 11 columns, none of them the Workshop's", all.size() == 99 && new java.util.HashSet<>(all).size() == 99 && !all.contains(new VehiclePad.Column(100, -50)));
            check("each is on it, and those behind it are not", all.stream().allMatch(c -> pad.holds(c.x() + 0.5, 64, c.z() + 0.5)) && !pad.holds(100.5 - way[0], 64, -49.5 - way[1]) && !pad.holds(100.5, 64, -49.5));
            var m = pad.middle();
            check("its middle is 6 before the Workshop", m.x() == 100 + 6 * way[0] && m.z() == -50 + 6 * way[1] && pad.from(m.x() + 0.5, m.z() + 0.5) == 0);
            var side = pad.at(3, 5);
            var off = pad.at(3, 6);
            check("a chest right beside it touches it, one farther off doesn't", pad.touches(side.x(), 64, side.z()) && !pad.touches(off.x(), 64, off.z()) && !pad.touches(side.x(), 67, side.z()) && !pad.holds(side.x() + 0.5, 64, side.z() + 0.5));
        }
        check("a tow takes as long as a walk, and never no time", VehiclePad.towTicks(432) == 20 * 101 && VehiclePad.towTicks(3) == 200 && VehiclePad.towTicks(-1) == 6000);

        var cost = new java.util.LinkedHashMap<String, Integer>();
        cost.put("#minecraft:logs", 3);
        cost.put("#minecraft:planks", 10);
        cost.put("minecraft:iron_ingot", 2);
        var plan = VehiclePay.plan(cost, java.util.Map.of("#minecraft:planks", 4, "minecraft:iron_ingot", 5), java.util.Map.of("#minecraft:planks", 3, "#minecraft:logs", 2), 7);
        check("pockets first, then chests, then the stockpile's wood", plan.paid() && plan.pockets().equals(java.util.Map.of("#minecraft:planks", 4, "minecraft:iron_ingot", 2))
                && plan.chests().equals(java.util.Map.of("#minecraft:planks", 3, "#minecraft:logs", 2)) && plan.stock() == 7);
        var no = VehiclePay.plan(cost, java.util.Map.of("#minecraft:planks", 4, "minecraft:iron_ingot", 5), java.util.Map.of("#minecraft:planks", 3, "#minecraft:logs", 2), 6);
        check("a log and the planks don't share the same materials", !no.paid() && no.lacks().equals("#minecraft:planks") && no.have() == 9 && no.pockets().isEmpty());
        check("the stockpile has no iron", VehiclePay.plan(java.util.Map.of("minecraft:iron_ingot", 1), java.util.Map.of(), java.util.Map.of(), 999).lacks().equals("minecraft:iron_ingot"));
        check("four stages, each a quarter of the time", VehicleStages.at(400, 400) == 1 && VehicleStages.at(300, 400) == 2 && VehicleStages.at(199, 400) == 3 && VehicleStages.at(1, 400) == 4 && VehicleStages.at(0, 400) == 4 && VehicleStages.at(900, 400) == 1);
    }

    static void fleet() {
        check("a crate is a trader, a ram a war vehicle and a mast a preacher, before the vehicle editor too",
                FleetRules.purpose(d(CART, WHEELS, CARGO_CRATE)) == Purpose.TRADER && FleetRules.purpose(d(WAGON, WHEELS, RAM, CARGO_CRATE)) == Purpose.MILITARY
                        && FleetRules.purpose(d(CART, WHEELS, BANNER_MAST)) == Purpose.MISSIONARY);
        check("6 vehicles of a kind for each city and its hall, 1 for each house, and 2 harvesters apart", FleetRules.most(false, 0, 0) == 6 && FleetRules.most(false, 1, 5) == 17 && FleetRules.most(true, 0, 9) == 2);
        check("never more than 36, but harvesters go on", FleetRules.most(false, 6, 30) == 36 && FleetRules.most(true, 6, 30) == 14);
        check("the last fits, one more doesn't, a town over its limit builds no more, and with no limit it always may", new FleetRules.Limit(6, 7).room() && !new FleetRules.Limit(7, 7).room() && !new FleetRules.Limit(30, 13).room() && new FleetRules.Limit(30, -1).room());
        check("carts go on land, boats at sea and planes in the air, before the vehicle editor too", FleetRules.domain(d(CART, WHEELS)) == VehiclePart.Domain.LAND && FleetRules.domain(d(SKIFF, SAIL)) == VehiclePart.Domain.SEA
                && FleetRules.domain(VehicleDesign.framed(VehicleStarter.PLANE.layout(VehicleLooks.DEFAULT))) == VehiclePart.Domain.AIR && FleetRules.domain(VehicleDesign.framed(VehicleStarter.BARGE_STARTER.layout(VehicleLooks.DEFAULT))) == VehiclePart.Domain.SEA);
        var crate = d(CART, WHEELS, CARGO_CRATE);
        var full = VehicleRules.cost(crate);
        var less = FleetRules.cost(crate, List.of(Purpose.TRADER));
        check("a Merchant city takes a quarter off a trader, rounded up, and never all of anything", less.keySet().equals(full.keySet())
                && full.entrySet().stream().allMatch(e -> less.get(e.getKey()) == (int) Math.ceil(e.getValue() * 0.75)) && !less.equals(full));
        check("and nothing off anything else", FleetRules.cost(crate, List.of(Purpose.MILITARY, Purpose.MISSIONARY)).equals(full));
        check("taking one apart never pays", full.entrySet().stream().allMatch(e -> VehicleRules.wreck(crate).getOrDefault(e.getKey(), 0) <= less.get(e.getKey())));
        check("each trait but the Hermit's is best at one thing", java.util.Arrays.stream(RivalTrait.values()).map(FleetRules::speciality).flatMap(java.util.Optional::stream).distinct().count() == 4
                && FleetRules.speciality(RivalTrait.HERMIT).isEmpty());
        List<String> problems = new java.util.ArrayList<>();
        float hull = 0;
        int seconds = 0;
        while (hull < 150 && seconds < 1000) {
            hull = dev.primordia.core.civ.war.EngineRules.mended(hull, 150);
            seconds++;
        }
        check("at home a hull mends in five minutes, and no further: " + seconds, Math.abs(seconds - 300) <= 1 && hull == 150);
        var t = FleetTuning.read(java.util.Map.of("per_city", 6.0, "nonsense", 1.0), problems);
        check("a data pack's numbers are read, and a wrong name is reported", t.perCity() == 6 && t.strength() == 0.15 && problems.size() == 1);
        var plain = dev.primordia.core.civ.vehicle.DriverSkill.of(0.2, 1, 8, 0);
        var best = dev.primordia.core.civ.vehicle.DriverSkill.of(0.6, 6, 32, 100);
        check("a plain body new to its owner adds nothing", plain.equals(dev.primordia.core.civ.vehicle.DriverSkill.NONE));
        check("nobody adds more than a tenth: " + best, best.equals(new dev.primordia.core.civ.vehicle.DriverSkill(0.1, 0.1, 0.1, 0.1)));
        check("a good driver turns a tenth quicker, across north too", Math.abs(best.turned(178, -178) - 182.4) < 1e-3 && Math.abs(best.turned(10, 6) - 5.6) < 1e-3);
        check("and doesn't swing past where it heads", best.turned(10, 10.5f) == 10.5f);
        check("a ram driven a tenth harder opens a gate a tenth sooner, and men on foot don't", Math.abs(dev.primordia.core.civ.war.SiegeRules.gateTick(0, true, true, true, 20, 0.1) / dev.primordia.core.civ.war.SiegeRules.gateTick(0, true, true, true, 20) - 1.1) < 1e-9
                && dev.primordia.core.civ.war.SiegeRules.gateTick(0, true, true, false, 20, 0.1) == dev.primordia.core.civ.war.SiegeRules.gateTick(0, true, true, false, 20));
    }

    /** A crew's flight over a land whose height is {@code land} at each x, from x 0 to {@code far} along x: where it lands, the least it cleared and the ticks it took. */
    private static double[] flight(dev.primordia.core.civ.vehicle.AirRules.Kind k, double top, double far, float yaw, java.util.function.IntToDoubleFunction land) {
        double x = 0, z = 0, y = land.applyAsDouble(0) + 0.5, v = k == dev.primordia.core.civ.vehicle.AirRules.Kind.PLANE ? 5 : 0, least = 99;
        var sight = new dev.primordia.core.civ.vehicle.AirPilot.Sight();
        for (int tick = 1; tick < 6000; tick++) {
            double rad = Math.toRadians(yaw), high = y - land.applyAsDouble((int) Math.floor(x)), rise = -99;
            for (int i = 0; i <= dev.primordia.core.civ.vehicle.AirPilot.looks(k); i++) rise = Math.max(rise, land.applyAsDouble((int) Math.floor(x - Math.sin(rad) * i)));
            rise = sight.see(rise) - y;
            var o = dev.primordia.core.civ.vehicle.AirPilot.fly(new dev.primordia.core.civ.vehicle.AirPilot.Air(k, far - x, -z, Math.hypot(far - x, z), true, yaw, v, high, rise, 4, 2));
            yaw = o.yaw();
            v += Math.max(-0.4, Math.min(0.4, dev.primordia.core.civ.vehicle.AirRules.ahead(k, top, o.on() ? 1 : 0, true, v) - v));
            x -= Math.sin(rad) * v / 20;
            z += Math.cos(rad) * v / 20;
            y += dev.primordia.core.civ.vehicle.AirRules.climb(k, v, high, o.lift(), true, false, false) / 20;
            double over = y - land.applyAsDouble((int) Math.floor(x));
            if (over <= 0) return new double[]{Math.hypot(far - x, z), least, tick, over};
            if (x > 30 && x < far - 60) least = Math.min(least, over);
        }
        return new double[]{999, least, 6000, 0};
    }

    private static void flights() {
        var balloon = dev.primordia.core.civ.vehicle.AirRules.Kind.BALLOON;
        var plane = dev.primordia.core.civ.vehicle.AirRules.Kind.PLANE;
        java.util.function.IntToDoubleFunction flat = x -> 64, hill = x -> 64 + 25 * Math.max(0, 1 - Math.abs(x - 150) / 60.0), wall = x -> x >= 140 && x < 150 ? 84 : 64;
        for (float yaw : new float[]{-90, 90, 0}) for (var land : List.of(flat, hill, wall)) {
            double[] b = flight(balloon, 6, 300, yaw, land), p = flight(plane, 12, 300, yaw, land);
            check("a balloon comes down where it was sent, over whatever is between: " + java.util.Arrays.toString(b), b[0] <= 4 && b[1] > 1 && b[3] > -0.5);
            check("a plane comes down near there, and hits nothing: " + java.util.Arrays.toString(p), p[0] < 30 && p[1] > 1 && p[3] > -0.5);
            check("and is the faster", p[2] < b[2]);
        }
        check("nobody takes off in a storm, under a shut sky or for next door", !dev.primordia.core.civ.vehicle.AirPilot.leaves(balloon, 99, true, false) && !dev.primordia.core.civ.vehicle.AirPilot.leaves(balloon, 99, false, true)
                && !dev.primordia.core.civ.vehicle.AirPilot.leaves(balloon, 10, false, false) && dev.primordia.core.civ.vehicle.AirPilot.leaves(balloon, 99, false, false));
        // Two cities' skies that lie across one another on the way.
        var skies = List.of(new dev.primordia.core.civ.vehicle.AirRules.Shut(100, 0, 40), new dev.primordia.core.civ.vehicle.AirRules.Shut(120, 50, 40, 30));
        double x = 0, z = 5, went = 0;
        boolean kept = true;
        while (Math.hypot(200 - x, 10 - z) > 1 && went < 1000) {
            double[] n = dev.primordia.core.civ.vehicle.AirPilot.next(skies, x, z, 200, 10);
            double d = Math.max(1e-6, Math.hypot(n[0] - x, n[1] - z));
            x += (n[0] - x) / d;
            z += (n[1] - z) / d;
            went++;
            kept &= !dev.primordia.core.civ.vehicle.AirRules.shut(skies, x, z);
        }
        check("it goes round shut skies the short way: " + went, kept && went > 200 && went < 245);
        double[] by = dev.primordia.core.civ.vehicle.AirPilot.outside(skies, 100, -30);
        check("for a place under one it lands just outside: " + java.util.Arrays.toString(by), !dev.primordia.core.civ.vehicle.AirRules.shut(skies, by[0], by[1]) && Math.hypot(by[0] - 100, by[1] + 30) < 16);
        check("and out of one it is in it may go any way", dev.primordia.core.civ.vehicle.AirPilot.next(List.of(skies.get(0)), 100, 0, 300, 0)[0] == 300);
    }

    static RivalCity city(int citizens, int foodDays, RivalTrait trait, List<TownBuilding> buildings, long beaten) {
        return new RivalCity(java.util.UUID.randomUUID(), "Listen", java.util.UUID.randomUUID(), 0, trait, "minecraft:overworld", 0, 64, 0, 2, 2, citizens, buildings,
                Stockpile.of(java.util.Map.of(Resource.FOOD, (long) citizens * 6 * foodDays), Stockpile.DEFAULT_CAP), 0, beaten, List.of(), "minecraft:wheat", 0, 0, true);
    }

    static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-9;
    }

    static void errands() {
        java.util.function.BiFunction<dev.primordia.core.civ.vehicle.FrameStats.Purpose, Errand, Boolean> can = (p, e) -> e.suits(p);
        var P = dev.primordia.core.civ.vehicle.FrameStats.Purpose.class;
        for (var p : P.getEnumConstants()) check(p + " can be sent anywhere and home", can.apply(p, Errand.MOVE) && can.apply(p, Errand.HOME));
        var military = dev.primordia.core.civ.vehicle.FrameStats.Purpose.MILITARY;
        var missionary = dev.primordia.core.civ.vehicle.FrameStats.Purpose.MISSIONARY;
        var trader = dev.primordia.core.civ.vehicle.FrameStats.Purpose.TRADER;
        check("only war vehicles attack and defend, only preachers sway, only traders trade", Errand.ATTACK_CITY.suits(military) && !Errand.ATTACK_CITY.suits(trader)
                && Errand.SWAY.suits(missionary) && !Errand.SWAY.suits(military) && Errand.TRADE.suits(trader) && !Errand.GIFT.suits(missionary));
        for (Errand e : Errand.values()) check(e + " is read back by its id", Errand.byId(e.id).filter(x -> x == e).isPresent());
        check("traders come home by themselves, preachers stay", !Errand.TRADE.stays() && Errand.SWAY.stays());

        for (int lane = -7; lane < 8; lane++) for (double[] from : new double[][]{{500, 30}, {-400, 410}, {12, -900}, {0, 0}}) {
            double[] at = ErrandRules.parkBy(0, 0, 40, from[0], from[1], lane);
            double edge = Math.max(Math.abs(at[0]), Math.abs(at[1])) - 40;
            check("it parks just outside, within a horn's reach: " + edge, edge == ErrandRules.GAP && edge < FleetTuning.now().reach());
        }
        check("on the side it comes from", ErrandRules.parkBy(100, 100, 40, 600, 100, 2)[0] == 148 && ErrandRules.parkBy(100, 100, 40, 100, -600, 2)[1] == 52);
        check("five that go together have places of their own", java.util.stream.IntStream.range(0, 5).mapToObj(i -> ErrandRules.parkBy(0, 0, 40, 500, 0, i)[1]).distinct().count() == 5);

        check("open sea stops wheels", ErrandRules.seaBetween(strip(200, 400), 0, 0, 1000, 0));
        check("a lake doesn't", !ErrandRules.seaBetween(strip(200, 290), 0, 0, 1000, 0));
        check("nor sea beyond where it goes", !ErrandRules.seaBetween(strip(200, 400), 0, 0, 150, 0));
        double[] berth = ErrandRules.lieBy(strip(50, 4000), 0, 0, 40, 900, 0);
        check("a boat lies on the sea by the city", berth != null && berth[0] >= 50 && berth[0] - 40 <= FleetTuning.now().reach());
        check("and nowhere by a city inland", ErrandRules.lieBy(strip(300, 4000), 0, 0, 40, 900, 0) == null);
        check("a longer way takes longer, a faster one less", ErrandRules.seconds(1000, 4) > ErrandRules.seconds(500, 4) && ErrandRules.seconds(1000, 8) < ErrandRules.seconds(1000, 4));
        check("it stops inside a bolt's range, and its leash is longer than its chase", ErrandRules.STAND_OFF < SiegeHooks.BOLT_RANGE && ErrandRules.LEASH >= ErrandRules.CHASE);
    }

    /** Sea between two lines of x. */
    private static dev.primordia.core.civ.rival.CoastRules.Land strip(int from, int to) {
        return new dev.primordia.core.civ.rival.CoastRules.Land() {
            @Override public boolean sea(int x, int z) { return x >= from && x < to; }
            @Override public int ground(int x, int z) { return 64; }
            @Override public int seaLevel() { return 63; }
        };
    }

    static void preaching() {
        check("one horn wins 0.15 a minute", near(PreachRules.strength(List.of(1), false), 0.15));
        check("each more vehicle makes all of them 15% stronger", near(PreachRules.strength(List.of(1, 1), false), 0.3 * 1.15) && near(PreachRules.strength(List.of(1, 1, 1, 1), false), 0.6 * 1.45));
        check("a stage is half as strong again as a horn, and a Devout city makes either a step better", near(PreachRules.strength(List.of(2), false), 0.225) && near(PreachRules.strength(List.of(1), true), 0.225));
        check("a vehicle with no voice adds nothing, nor to the others", PreachRules.strength(List.of(0), true) == 0 && near(PreachRules.strength(List.of(1, 0), false), 0.15));

        var homes = java.util.Collections.nCopies(4, TownBuilding.HOUSE);
        var content = city(24, 3, RivalTrait.MERCHANT, homes, -1);
        var hungry = city(40, 0, RivalTrait.MERCHANT, List.of(TownBuilding.HOUSE), 9);
        double glad = PreachRules.mood(content, 10), sad = PreachRules.mood(hungry, 10);
        check("a fed city is no angry one, a starved and beaten one is: " + glad + ", " + sad, PreachRules.crowd(glad) != PreachRules.Crowd.ANGRY && PreachRules.crowd(sad) == PreachRules.Crowd.ANGRY);
        check("an unhappy city is easier to win over", PreachRules.ease(sad) > PreachRules.ease(glad));
        double[] eased = {2, 1.6, 1.25, 1, 0.5, 0.2}, turn = {0, 0, 0.05, 0.15, 0.4, 0.7};
        boolean table = true;
        for (int pips = 0; pips <= 5; pips++) table &= near(PreachRules.ease(20 * pips), eased[pips]) && near(PreachRules.hostile(20 * pips), turn[pips]) && near(PreachRules.turnedBack(20 * pips), 0.06 + 0.05 * pips);
        check("how many are won, turn on the preachers and go back is by the lit pips of its Mood alone", table);
        check("a vehicle at 3 pips loses 3% of its hull in a minute, and 14% at 5", near(PreachRules.damage(60, 60), 0.03) && near(PreachRules.damage(100, 60), 0.14) && PreachRules.damage(20, 60) == 0);
        check("a crowd that is shut to preachers is proud, whatever it hears", PreachRules.crowd(80) == PreachRules.Crowd.PROUD && PreachRules.crowd(60) == PreachRules.Crowd.DANCING);
        check("a city at 3 pips listens to a player only", PreachRules.unattended(40) == 0.5 && PreachRules.unattended(60) == 0 && PreachRules.unattended(100) == 0);
        check("the best four vehicles count at a city", near(PreachRules.strength(List.of(1, 1, 1, 1, 2, 1), false), PreachRules.strength(List.of(2, 1, 1, 1), false)));
        for (int level = 1; level <= 5; level++) for (RivalTrait trait : RivalTrait.values()) {
            var s = RivalCityRules.start(level);
            int lit = dev.primordia.core.civ.mood.TownMood.lit(PreachRules.mood(city(s.citizens(), 9, trait, s.buildings(), -1), 10));
            boolean right = switch (trait) {
                case MARTIAL -> lit == 1 || lit == 2;
                case DEVOUT -> lit >= 4;
                default -> lit == 3 || lit == 4;
            };
            check("a " + trait + " city of level " + level + " shows " + lit + " pips", right);
        }
        check("its line says so", PreachRules.rows(city(12, 9, RivalTrait.DEVOUT, homes, -1), 10).stream().anyMatch(r -> r.source() == dev.primordia.core.civ.mood.TownMood.Source.WAYS && r.value() == 40));

        check("nobody preaching, they drift back, and never past none", PreachRules.after(100, 0, 1, 0, 9999) == 99 && PreachRules.after(1, 0, 1, 0, 9999) == 0);
        check("as many as still keep to their city are the whole bar", PreachRules.exact(1200, 24) == 10000 && PreachRules.exact(600, 24) == 5000 && PreachRules.exact(1, 24) == 8);
        check("what festivals won leaves less to preach for", PreachRules.room(4000, 0, 100, 24, 0) == 60 * 12 && PreachRules.room(5000, 600, 100, 24, 0) == 1200);
        check("somebody else's lead has to be won back first", PreachRules.room(0, 0, 100, 24, 3000) == 130 * 12);
        boolean fills = true;
        for (int people : new int[]{5, 12, 24, 37, 61}) for (int won = 0; won < 50 * people; won += 7) {
            int at = Math.max(9900, PreachRules.exact(won, people));
            fills &= at + PreachRules.exact(PreachRules.room(at, won, 100, people, 0), people) - PreachRules.exact(won, people) >= 10000;
        }
        check("the last of them always fill the bar", fills);
        boolean kept = true;
        for (int people : new int[]{5, 12, 24, 37, 61}) for (int n = 1; n <= 50 * people; n += 7) kept &= PreachRules.left(n, PreachRules.exact(n, people), people) == n;
        check("those won over stay so while nobody wins them back", kept);
        check("and go with the lead when somebody does", PreachRules.left(600, 2500, 24) == 300 && PreachRules.left(600, 0, 24) == 0);
        check("under a cap nobody more comes over, and nobody is thrown out", PreachRules.after(1200, 5, 1, 0, 600) == 1200);
        int swayed = 0, ticks = 0;
        double ease = PreachRules.ease(glad);
        while (PreachRules.exact(swayed, 24) < 10000 && ticks < 10000) {
            swayed = PreachRules.after(swayed, PreachRules.strength(List.of(1, 1, 1, 1), false), ease, 0, 2400);
            ticks++;
        }
        double minutes = ticks * FleetTuning.now().tickSeconds() / 60.0;
        check("four horns with someone playing win a town of 24 in about a day: " + minutes, minutes >= 10 && minutes <= 30);
        var a = java.util.UUID.nameUUIDFromBytes(new byte[]{1});
        var s = dev.primordia.core.civ.rival.CityStanding.fresh(a, a, 0).tallied(3, 1, "x", false).tallied(3, 2, "x", false).tallied(4, 1, "x", false);
        check("little gains share a line of the log each day", s.events().size() == 2 && s.events().get(1).amount() == 3);
    }

    static void sets() {
        check("two good calls are a star, three two and four three", PreachSets.stars(0) == 0 && PreachSets.stars(1) == 0 && PreachSets.stars(2) == 1 && PreachSets.stars(3) == 2 && PreachSets.stars(4) == 3);
        double one = PreachRules.strength(List.of(1), false);
        check("three stars from one horn are 2.25 citizens, and none are nothing", near(PreachSets.burst(3, one, 1, 0), 2.25) && PreachSets.burst(0, one, 1, 0) == 0);
        check("more vehicles and an easier city win more", near(PreachSets.burst(1, PreachRules.strength(List.of(1, 1), false), 1.5, 0), 0.75 * 2 * 1.15 * 1.5));
        check("a day's sets are worth less each time, and never less than a quarter", near(PreachSets.share(0), 1) && near(PreachSets.share(1), 0.75) && near(PreachSets.share(2), 0.5)
                && near(PreachSets.share(3), 0.25) && near(PreachSets.share(9), 0.25));
        check("a set is worth a quarter of an hour of a whole vehicle's preaching", near(PreachSets.burst(3, one, 1, 0), one * 15));
        check("what a set wins stops at the cap, as a tick's does", PreachRules.after(500, 4.5, 700) == 700 && PreachRules.after(800, 4.5, 700) == 800 && PreachRules.after(0, 4.5, 2400) == 450);
        check("a duel from half the bar on", !PreachSets.duel(49) && PreachSets.duel(50));
        check("a failed call there loses half a citizen, never more than there are", PreachSets.lost(1200) == 1150 && PreachSets.lost(30) == 0 && PreachSets.lost(0) == 0);

        int t = 0;
        for (int i = 0; i < 4; i++) t = PreachSets.afterCall(t, true, false);
        check("four failed calls and an angry crowd has had enough", t == PreachSets.FULL && PreachSets.afterCall(t, true, false) == PreachSets.FULL);
        check("another crowd bears ten, and good calls calm both", PreachSets.afterCall(0, false, false) == 1000 && PreachSets.afterCall(3000, true, true) == 2000 && PreachSets.afterCall(500, false, true) == 0);
        t = 0;
        int ticks = 0;
        while (t < PreachSets.FULL && ticks < 1000) {
            t = PreachSets.unattended(t, true, FleetTuning.now().tickSeconds());
            ticks++;
        }
        check("left to itself an angry crowd bears ten minutes, any other for ever: " + ticks, ticks == 60 && PreachSets.unattended(700, false, 600) == 700);
        check("half and three quarters are told once each", PreachSets.passed(4900, 5100) == 50 && PreachSets.passed(5100, 5300) == 0 && PreachSets.passed(6000, 8000) == 75 && PreachSets.passed(8000, 6000) == 0);
        check("the crowd shows it from half on, and all of it at the end", PreachSets.grumbling(4999, 10) == 0 && PreachSets.grumbling(5000, 10) == 5 && PreachSets.grumbling(PreachSets.FULL, 10) == 10 && PreachSets.grumbling(9000, 0) == 0);
        check("as many of them lean as the bar says", PreachSets.leaning(0, 10) == 0 && PreachSets.leaning(50, 10) == 5 && PreachSets.leaning(100, 7) == 7);

        var id = java.util.UUID.nameUUIDFromBytes(new byte[]{2});
        var s = PreachSets.withTemper(PreachSets.withPlayed(dev.primordia.core.civ.rival.CityStanding.fresh(id, id, 0), 0, 2), 0, 4000);
        check("the standing keeps the day's sets and temper", PreachSets.played(s, 0) == 2 && PreachSets.temper(s, 0) == 4000);
        check("and the next day begins afresh", PreachSets.played(s, 1) == 0 && PreachSets.temper(s, 1) == 0);

        boolean fits = true, notFew = true, own = true, whole = true, dull = false, harder = true;
        java.util.Set<String> bars = new java.util.HashSet<>();
        for (RivalTrait trait : RivalTrait.values()) for (int seed = 0; seed < 200; seed++) {
            Anthem a = Anthem.ofCity(seed, trait);
            var set = PreachSets.calls(a, false);
            var duel = PreachSets.calls(a, true);
            fits &= set.size() == PreachSets.CALLS && duel.size() == PreachSets.CALLS && set.get(0).steps() == 8 && set.get(1).steps() == 8 && set.get(2).steps() == 16 && set.get(3).steps() == 16 && duel.stream().allMatch(p -> p.steps() == 16);
            for (var p : set.subList(0, 2)) notFew &= p.noteCount() >= PreachSets.LEAST_NOTES && p.noteCount() <= PreachSets.MOST_NOTES;
            for (int i = 0; i < 2; i++) harder &= set.get(2 + i).noteCount() > set.get(i).noteCount() && duel.get(2 + i).noteCount() >= duel.get(i).noteCount();
            for (int i = 0; i < 16; i++) if (a.steps().get(i) == Anthem.REST) own &= set.get(i / 8).noteCount() == 3 || set.get(i / 8).at(i % 8).isEmpty();
            whole &= duel.get(0).notes().equals(set.get(0).notes() + set.get(1).notes()) && duel.get(1).notes().equals(set.get(1).notes() + set.get(0).notes());
            for (var p : duel) for (int i = 0; i < 16; i++) for (var k : p.at(i)) whole &= p.pitch(i, k) > 0.5f && p.pitch(i, k) <= 2;
            dull |= set.stream().allMatch(p -> p.uses().size() < 2);
            bars.add(set.get(0).notes());
            fits &= PreachSets.step(a, set.get(0)) >= dev.primordia.core.tribe.RhythmRules.STEP_TICKS && PreachSets.step(a, set.get(3)) == 4
                    && PreachSets.step(a, duel.get(0)) == 4 && PreachSets.step(a, duel.get(3)) == 3;
        }
        check("every city's anthem makes two bars and two of two, or four of two in a duel, each at its speed", fits);
        check("the later calls of a set are the harder ones", harder);
        check("each bar has 3 to 6 notes", notFew);
        check("where the tune rests so does the first playing of it", own);
        check("a duel's calls are the whole tune, from either end", whole);
        check("no city's set is all one instrument, and cities differ: " + bars.size(), !dull && bars.size() > 30);
        var low = Anthem.draft("a-m-y---a-------|slow|harp|walk|wind").orElseThrow();
        check("low notes are the drum's, middle ones the horn's and high ones the flute's", PreachSets.calls(low, false).get(0).notes().equals("D.H.F..."));
        check("a bar with too few is filled up with drums", PreachSets.calls(low, false).get(1).notes().equals("D.D.D..."));
        check("then the whole of it with drums where it rested, and under its beats", PreachSets.calls(low, false).get(2).notes().equals("DDH.f.D.D.D.D..."));
        var full = Anthem.draft("abcdefghijklmnop|quick|harp|walk|wind").orElseThrow();
        check("one with too many loses its off beats", PreachSets.calls(full, false).subList(0, 2).stream().allMatch(p -> p.noteCount() == 6 && !p.at(0).isEmpty() && !p.at(4).isEmpty()));
        var half = Anthem.draft("--------abcdefgh|quick|harp|walk|wind").orElseThrow();
        check("an empty bar borrows one of the chiefs' patterns", dev.primordia.core.tribe.RhythmRules.group(3).stream().anyMatch(p -> p.notes().equals(PreachSets.calls(half, false).get(0).notes())));
    }

    static void validation() {
        check("the starter cart is valid", VehicleRules.valid(VehicleDesign.starter(VehicleLooks.DEFAULT)));
        check("light chassis have 2 slots, heavy 4", VehicleRules.slots(CART) == 2 && VehicleRules.slots(SKIFF) == 2
                && VehicleRules.slots(WAGON) == 4 && VehicleRules.slots(BARGE) == 4);
        check("a third part on a cart is refused", !VehicleRules.valid(d(CART, WHEELS, CARGO_CRATE, CARGO_CRATE)));
        check("a land vehicle needs wheels or legs", !VehicleRules.valid(d(CART, CARGO_CRATE)));
        check("not both wheels and legs", !VehicleRules.valid(d(WAGON, WHEELS, LEGS)));
        check("a boat needs a sail or oars", !VehicleRules.valid(d(SKIFF, CARGO_CRATE)) && VehicleRules.valid(d(SKIFF, SAIL)));
        check("a boat may have a sail and oars", VehicleRules.valid(d(BARGE, SAIL, OARS, CARGO_CRATE)));
        check("no wheels on a boat, no sail on a cart", !VehicleRules.valid(d(SKIFF, WHEELS)) && !VehicleRules.valid(d(CART, WHEELS, SAIL)));
        check("a ram goes on a boat, a catapult doesn't", VehicleRules.valid(d(BARGE, OARS, RAM)) && VehicleRules.valid(d(SKIFF, OARS, RAM)) && !VehicleRules.valid(d(BARGE, OARS, CATAPULT)));
        check("a ram or a catapult, not both", !VehicleRules.valid(d(WAGON, WHEELS, RAM, CATAPULT, SPRING_ENGINE)));
        check("one ram per vehicle", !VehicleRules.valid(d(WAGON, WHEELS, RAM, RAM)));
        check("a light chassis needs no engine", !VehicleRules.valid(d(CART, WHEELS, SPRING_ENGINE)));
        check("plating goes on the front and the sides", VehicleRules.valid(d(WAGON, WHEELS, IRON_PLATING, IRON_PLATING))
                && d(WAGON, WHEELS, IRON_PLATING, IRON_PLATING).on(Mount.FRONT).equals(List.of(IRON_PLATING)));
        check("a ram takes the front, so plating can't", !VehicleRules.valid(d(WAGON, WHEELS, RAM, IRON_PLATING, IRON_PLATING)));
        mounts();
        check("a chassis isn't a part", !VehicleRules.valid(d(WAGON, WHEELS, CART)));
        check("switching to a boat swaps wheels for oars", d(CART, WHEELS, CARGO_CRATE).withChassis(SKIFF).parts().equals(List.of(OARS, CARGO_CRATE)));
        check("switching to a light chassis drops what doesn't fit", VehicleRules.valid(d(WAGON, WHEELS, CARGO_CRATE, CARGO_CRATE, CARGO_CRATE).withChassis(CART)));
    }

    static void suspension() {
        for (VehicleDesign d : List.of(VehicleDesign.framed(VehicleStarter.CREW_WAGON.layout(VehicleLooks.DEFAULT)), VehicleDesign.framed(VehicleStarter.CART_STARTER.layout(VehicleLooks.DEFAULT)),
                VehicleDesign.framed(VehicleStarter.BORING_WAGON.layout(VehicleLooks.DEFAULT)), d(CART, WHEELS))) {
            var wheels = Suspension.wheels(d);
            check("it has wheels to ride on", wheels.size() >= 4);
            var flat = Suspension.lie(wheels, Suspension.stands((x, z, from) -> 0, wheels, 1.5));
            check("it lies level on the level", Math.abs(flat.nose()) < 1e-6 && Math.abs(flat.lean()) < 1e-6 && Math.abs(flat.rise()) < 0.2);
            check("its nose goes up a hill and down one", Suspension.lie(wheels, Suspension.stands((x, z, from) -> 0.4 * z, wheels, 1.5)).nose() > 5
                    && Suspension.lie(wheels, Suspension.stands((x, z, from) -> -0.4 * z, wheels, 1.5)).nose() < -5);
            check("it leans away from the higher side", Suspension.lie(wheels, Suspension.stands((x, z, from) -> 0.3 * x, wheels, 1.5)).lean() > 3);
        }
        // Every shape of ground two blocks deep, however the body lies on it by then: no wheel is ever left in the ground.
        var coach = Suspension.wheels(VehicleDesign.framed(VehicleStarter.CREW_WAGON.layout(VehicleLooks.DEFAULT)));
        boolean clear = true;
        for (int k = 0; k < 625; k++) for (Handling.Lie lie : List.of(Handling.Lie.LEVEL, new Handling.Lie(-24, 12, -0.4), new Handling.Lie(20, -15, 0.3))) {
            double[] high = {k % 5 - 2, k / 5 % 5 - 2, k / 25 % 5 - 2, k / 125 - 2};
            var up = new Handling.Lie(lie.nose(), lie.lean(), lie.rise() + Suspension.sunk(coach, high, lie, 1));
            double[] by = Suspension.travel(coach, high, up, 1);
            for (int i = 0; i < 4; i++) clear &= Handling.tipped(up, 1, coach.get(i).x(), 0, coach.get(i).z())[1] + by[i] > high[i] - 1e-6;
        }
        check("no wheel is in the ground", clear && Suspension.sunk(coach, new double[4], Handling.Lie.LEVEL, 1) == 0);
        Suspension.Ground wall = (x, z, from) -> z > 1.5 ? Suspension.Ground.WALL : 0, hole = (x, z, from) -> z > 1.5 ? Suspension.Ground.HOLE : 0;
        check("a wall is no ground, and a wheel over a hole hangs", Suspension.under(wall, 0, 4) == 0 && Suspension.under(hole, 0, 4) == -Suspension.HANGS);
        check("uphill is slower, downhill faster", Suspension.pull(1) == Suspension.UPHILL && Suspension.pull(-1) == Suspension.DOWNHILL && Suspension.pull(0) == 1);
        Handling.Body b = new Handling.Body();
        double foot = 0, was = 0, jolt = 0, high = 0;
        for (int t = 0; t < 60; t++) {
            double from = foot;
            foot = t < 5 ? 0 : 1; // up a step all at once
            b.ride(Handling.Lie.LEVEL, from, foot);
            high = foot + b.at(1).rise();
            jolt = Math.max(jolt, Math.abs(high - was));
            check("between ticks it starts where it was", Math.abs(from + b.at(0).rise() - was) < 1e-9);
            was = high;
        }
        check("a step up is no jolt, and it comes to rest: " + jolt, jolt < 0.4 && Math.abs(high - 1) < 0.02);
    }

    static void stats() {
        var cart = VehicleRules.stats(d(CART, WHEELS));
        check("a cart runs 8 on a road with cargo 8 and 20 hull", cart.speed() == 8 && cart.cargo() == 8 && cart.hull() == 20);
        var wagon = VehicleRules.stats(d(WAGON, WHEELS, CARGO_CRATE, CARGO_CRATE, CARGO_CRATE));
        check("a cargo wagon: 6 on a road, 24 + 3 x 8 = 48 cargo", wagon.speed() == 6 && wagon.cargo() == 48);
        check("a skiff with a sail: 8, +2 at sea", VehicleRules.stats(d(SKIFF, SAIL)).seaSpeed() == 10 && VehicleRules.stats(d(SKIFF, SAIL)).speed() == 8);
        check("crates cap a skiff's sea speed at 6", VehicleRules.stats(d(SKIFF, SAIL)).seaSpeed() == 10
                && VehicleRules.stats(VehicleDesign.of("x", SKIFF, List.of(SAIL, CARGO_CRATE), VehicleLooks.DEFAULT)).seaSpeed() == 6);
        check("cargo boats stay at 6 or under", VehicleRules.stats(d(SKIFF, OARS, CARGO_CRATE)).speed() <= VehicleRules.CARGO_SPEED_CAP);
        var plated = VehicleRules.stats(d(WAGON, WHEELS, RAM, IRON_PLATING, DIAMOND_PLATING));
        check("plating: +20 and +40 hull, -1 speed each; the ram adds 10", plated.hull() == 40 + 20 + 40 + 10 && plated.speed() == 4);
        check("never slower than 1", VehicleRules.stats(d(WAGON, LEGS, IRON_PLATING, IRON_PLATING, IRON_PLATING, IRON_PLATING)
                .withParts(List.of(LEGS, IRON_PLATING, IRON_PLATING, IRON_PLATING))).speed() >= VehicleRules.MIN_SPEED * VehicleRules.LEGS_FACTOR);
        check("legs: nine tenths of the speed and a 1-block step", Math.abs(VehicleRules.stats(d(CART, LEGS)).speed() - 5.4) < 1e-9 && VehicleRules.stats(d(CART, LEGS)).stepHeight() == 1.0
                && VehicleRules.stats(d(CART, WHEELS)).stepHeight() < 1);
        check("heavy chassis need a pull unless engined", wagon.needsPull() && !VehicleRules.stats(d(WAGON, WHEELS, SPRING_ENGINE)).needsPull()
                && !cart.needsPull());
        check("a large body can pull a wagon, a small one can't", VehicleRules.canDrive(d(WAGON, WHEELS), 2.0) && !VehicleRules.canDrive(d(WAGON, WHEELS), 1.0)
                && VehicleRules.canDrive(d(WAGON, WHEELS, SPRING_ENGINE), 0.6) && VehicleRules.canDrive(d(CART, WHEELS), 0.5));
        check("seats: 2 light, 4 heavy, oars take one", cart.seats() == 2 && wagon.seats() == 4 && VehicleRules.stats(d(BARGE, OARS)).seats() == 3);
        check("build time: 20 seconds light, 40 heavy", cart.buildTicks() == 400 && wagon.buildTicks() == 800);
        check("hold slots round cargo up to rows", VehicleRules.holdSlots(8) == 9 && VehicleRules.holdSlots(24) == 27
                && VehicleRules.holdSlots(0) == 0 && VehicleRules.holdSlots(64) == 54);
        check("jobs show in the stats", VehicleRules.stats(d(CART, WHEELS, RAM)).ram() && VehicleRules.stats(d(CART, WHEELS, CATAPULT)).catapult()
                && VehicleRules.stats(d(CART, WHEELS, BANNER_MAST)).bannerMast());
    }

    static void ground() {
        suspension();
        var cart = d(CART, WHEELS);
        check("wheels: 2 more on roads, seven eighths off them", VehicleRules.speedOn(cart, Ground.ROAD) == 8 && VehicleRules.speedOn(cart, Ground.ROUGH) == 5.25);
        check("legs ignore the ground", VehicleRules.speedOn(d(CART, LEGS), Ground.ROUGH) == VehicleRules.speedOn(d(CART, LEGS), Ground.ROAD));
        check("a sail helps at sea, not in rivers", VehicleRules.speedOn(d(SKIFF, SAIL), Ground.OPEN_SEA) == 10 && VehicleRules.speedOn(d(SKIFF, SAIL), Ground.RIVER) == 8);
        check("oars are steady on any water", VehicleRules.speedOn(d(SKIFF, OARS), Ground.OPEN_SEA) == VehicleRules.speedOn(d(SKIFF, OARS), Ground.RIVER));
        check("a beached boat crawls, a cart wades", VehicleRules.speedOn(d(SKIFF, OARS), Ground.ROUGH) < 1 && VehicleRules.speedOn(cart, Ground.RIVER) == 1.5);
        check("no vehicle on a road is as fast as a horse", VehicleRules.speedOn(cart, Ground.ROAD) <= VehicleRules.CARGO_ROAD_CAP);
        var hauler = VehicleDesign.of("x", CART, List.of(WHEELS, CARGO_CRATE), VehicleLooks.DEFAULT);
        check("crates cost nothing on a road and hold it to 6 off one before the ground takes its share", VehicleRules.speedOn(hauler, Ground.ROAD) == 8 && VehicleRules.speedOn(hauler, Ground.ROUGH) == 5.25);
    }

    static void looksChangeNoStat() {
        var plain = d(WAGON, WHEELS, RAM, CARGO_CRATE);
        var dressed = plain.withLooks(new VehicleLooks(0x123456, 0xABCDEF, false, VehicleLooks.Trim.FIGUREHEAD)).withName("Gatebreaker");
        check("paint, crest, trim and name change no stat", VehicleRules.stats(plain).equals(VehicleRules.stats(dressed)));
        check("a trim costs a little", VehicleRules.cost(dressed).getOrDefault("#minecraft:planks", 0) == VehicleRules.cost(plain).get("#minecraft:planks") + 2);
    }

    static void costAndWreck() {
        var cart = VehicleDesign.starter(VehicleLooks.DEFAULT);
        var cost = VehicleRules.cost(cart);
        check("the starter cart costs 20 planks, 12 sticks and 2 chests", cost.get("#minecraft:planks") == 20 && cost.get("minecraft:stick") == 12
                && cost.get("minecraft:chest") == 2 && cost.size() == 3);
        var wreck = VehicleRules.wreck(cart);
        check("a wreck returns half, rounded down", wreck.get("#minecraft:planks") == 10 && wreck.get("minecraft:stick") == 6 && wreck.get("minecraft:chest") == 1);
        check("a single banner is lost in a wreck", !VehicleRules.wreck(d(CART, WHEELS, BANNER_MAST)).containsKey("#minecraft:banners"));
        check("a catapult needs redstone, plating diamonds", VehicleRules.cost(d(CART, WHEELS, CATAPULT)).containsKey("minecraft:redstone")
                && VehicleRules.cost(d(WAGON, WHEELS, DIAMOND_PLATING)).get("minecraft:diamond") == 4);
    }

    static void encoding() {
        var d = VehicleDesign.of("Gate|breaker§", WAGON, List.of(WHEELS, RAM, IRON_PLATING), new VehicleLooks(0x112233, 0xFFEEDD, false, VehicleLooks.Trim.LANTERN));
        check("names drop separators and formatting", d.name().equals("Gatebreaker"));
        check("a design survives encode and decode", VehicleDesign.decode(d.encode()).orElseThrow().equals(d));
        check("an empty part list survives", VehicleDesign.decode(d(SKIFF).encode()).orElseThrow().parts().isEmpty());
        check("junk decodes to nothing", VehicleDesign.decode("v1|x|nope||0|0|0|none").isEmpty() && VehicleDesign.decode("garbage").isEmpty()
                && VehicleDesign.decode("v1|x|cart|cart|0|0|0|none").isEmpty() && VehicleDesign.decode("v1|x|cart|wheels|zz|0|0|none").isEmpty());
        check("long names are cut to 24", VehicleDesign.of("x".repeat(40), CART, List.of(WHEELS), null).name().length() == VehicleDesign.MAX_NAME);
        check("a blank name becomes Vehicle", VehicleDesign.of("  ", CART, List.of(WHEELS), null).name().equals("Vehicle"));
    }

    /** A city's own engines, and what knocks engines and vehicles out. */
    static void engines() {
        var BALLISTA = EngineRules.Kind.BALLISTA;
        var WALL = EngineRules.Kind.WALL_CATAPULT;
        var POTS = EngineRules.Kind.FIRE_POTS;
        var plain = RivalTrait.MERCHANT;
        for (EngineRules.Kind k : EngineRules.Kind.values()) check("a village has no " + k.id, EngineRules.count(k, CitySize.VILLAGE, RivalTrait.MARTIAL) == 0);
        check("a town has 2 ballistae and nothing else", EngineRules.count(BALLISTA, CitySize.TOWN, plain) == 2
                && EngineRules.count(WALL, CitySize.TOWN, plain) == 0 && EngineRules.count(POTS, CitySize.TOWN, plain) == 0);
        check("a city has 4 ballistae, 2 catapults and pots on every gate", EngineRules.count(BALLISTA, CitySize.CITY, plain) == 4
                && EngineRules.count(WALL, CitySize.CITY, plain) == 2 && EngineRules.count(POTS, CitySize.CITY, plain) == 4);
        check("Martial: one more of each, but only four gates to hang pots on", EngineRules.count(BALLISTA, CitySize.TOWN, RivalTrait.MARTIAL) == 3
                && EngineRules.count(WALL, CitySize.CITY, RivalTrait.MARTIAL) == 3 && EngineRules.count(POTS, CitySize.TOWN, RivalTrait.MARTIAL) == 1
                && EngineRules.count(POTS, CitySize.CITY, RivalTrait.MARTIAL) == 4);
        var town = EngineRules.places(CitySize.TOWN, plain, false, 0, -90);
        check("the gate toward the banner gets the first ballista", town.size() == 2 && town.get(0).gate() == SiegeRules.Gate.NORTH && town.get(0).onGatehouse());
        check("a siege declared rushes one more", EngineRules.places(CitySize.TOWN, plain, true, 0, -90).size() == 3);
        var all = EngineRules.places(CitySize.CITY, RivalTrait.MARTIAL, true, 60, 80);
        check("every engine has a place of its own", all.stream().map(EngineRules.Place::key).distinct().count() == all.size() && all.size() == 6 + 3 + 4);
        check("the extra ballistae of a city stand on corner towers", all.stream().filter(p -> p.kind() == BALLISTA && !p.onGatehouse()).count() == 2);
        check("ballistae stand on wall posts, catapults inside the wall", all.stream().allMatch(p -> p.kind() == BALLISTA
                ? RivalCityLayout.wallAt(p.dx(), p.dz(), CitySize.CITY).isPresent()
                : p.kind() != WALL || !EngineRules.outside(p.dx(), p.dz(), dev.primordia.core.civ.CityGrid.WALL)));
        check("adding the rushed one moves no other", EngineRules.places(CitySize.CITY, plain, true, 9, 80).containsAll(EngineRules.places(CitySize.CITY, plain, false, 9, 80)));
        check("crews are the wall's guards, then citizens, never more than the city has", EngineRules.crews(6, 2, 40, 9) == 6
                && EngineRules.crews(6, 2, 14, 9) == 3 && EngineRules.crews(6, 2, 5, 9) == 2 && EngineRules.crews(2, 5, 40, 9) == 2);

        var s = EngineRules.State.FRESH;
        check("a whole engine is ready", s.ready(0));
        s = s.hit(100);
        check("a hit silences it for 8 seconds", !s.ready(259) && s.ready(260));
        s = s.hit(200).hit(300);
        check("three hits knock it out for good", s.out() && !s.ready(1_000_000));
        check("no mending at night", s.mend(false, 5000, 20, plain).equals(s));
        check("nor while stones still land on it", s.mend(true, 400, 20, plain).equals(s));
        check("mended in 60 s by day, in 30 by a Builder", mendTicks(s, plain) == 1200 && mendTicks(s, RivalTrait.BUILDER) == 600);
        check("another hit undoes the mending", s.mend(true, 5000, 600, plain).hit(6000).mended() == 0);

        for (EngineRules.Kind k : EngineRules.Kind.values()) check(k.id + " warns before it hits", EngineRules.release(k) + EngineRules.flight(k) >= 20);
        check("a stone's spot is marked 2 seconds ahead", EngineRules.release(WALL) + EngineRules.flight(WALL) == 40);
        check("fire burns a bare ram, not a plated one", EngineRules.burns(d(CART, WHEELS, RAM)) && !EngineRules.burns(d(WAGON, WHEELS, RAM, IRON_PLATING)));
        check("mending a vehicle takes a quarter of its cost, rounded up", EngineRules.repairCost(d(CART, WHEELS, CARGO_CRATE))
                .equals(java.util.Map.of("#minecraft:planks", 5, "minecraft:stick", 3, "minecraft:chest", 1)));
        check("and a quarter of its build time at a camp", EngineRules.vehicleRepairTicks(d(CART, WHEELS)) == VehicleRules.LIGHT_CAMP_TICKS / 4 && VehicleRules.LIGHT_CAMP_TICKS == 2400);
        for (EngineRules.Kind k : EngineRules.Kind.values())
            check(k.id + " has a shape, and another knocked out", EngineMesh.pieces(k, 0, false).size() > 5 && !EngineMesh.pieces(k, 0, false).equals(EngineMesh.pieces(k, 0, true)));
    }

    private static int mendTicks(EngineRules.State s, RivalTrait trait) {
        int t = 0;
        while (s.out() && t < 10_000) { s = s.mend(true, 5000 + t, 20, trait); t += 20; }
        return t;
    }

    static void siege() {
        check("a ram opens a palisade in 30 seconds, stone in 60", SiegeHooks.gateSeconds(RivalCityLayout.Wall.PALISADE, true) == 30
                && SiegeHooks.gateSeconds(RivalCityLayout.Wall.STONE, true) == 60);
        check("on foot it takes 2 and 4 minutes", SiegeHooks.gateSeconds(RivalCityLayout.Wall.PALISADE, false) == 120
                && SiegeHooks.gateSeconds(RivalCityLayout.Wall.STONE, false) == 240);
        check("a ram fills the gate meter four times as fast", Math.abs(SiegeHooks.gateFillPerSecond(RivalCityLayout.Wall.STONE, true)
                - 4 * SiegeHooks.gateFillPerSecond(RivalCityLayout.Wall.STONE, false)) < 1e-9);
        check("a catapult hit ducks a guard 8 seconds, every 5", SiegeHooks.CATAPULT_SUPPRESS_TICKS == 160 && SiegeHooks.CATAPULT_RELOAD_TICKS == 100);
        check("a village has no wall posts and no gate", SiegeHooks.wallPosts(CitySize.VILLAGE).isEmpty()
                && SiegeHooks.gateTouched(CitySize.VILLAGE, -100, -100, 100, 100) == null);
        int r = RivalCityLayout.wallRing(CitySize.TOWN);
        check("a town has 8 wall posts on its ring: 4 corner platforms and 4 gates", SiegeHooks.wallPosts(CitySize.TOWN).size() == 8
                && SiegeHooks.wallPosts(CitySize.TOWN).stream().allMatch(p -> RivalCityLayout.wallAt(p[0], p[1], CitySize.TOWN).isPresent())
                && SiegeHooks.wallPosts(CitySize.TOWN).stream().filter(SiegeHooks::gatePost).count() == 4);
        check("a city adds two towers along each side: 16 posts", SiegeHooks.wallPosts(CitySize.CITY).size() == 16
                && SiegeHooks.wallPosts(CitySize.CITY).stream().allMatch(p -> RivalCityLayout.wallAt(p[0], p[1], CitySize.CITY).isPresent()));
        check("a ram outside the north gate touches it", SiegeHooks.gateTouched(CitySize.TOWN, -0.8, -r - 2.6, 0.8, -r - 0.6) != null);
        check("a ram 3 blocks out does not", SiegeHooks.gateTouched(CitySize.TOWN, -0.8, -r - 5, 0.8, -r - 3) == null);
        check("a ram against plain wall does not", SiegeHooks.gateTouched(CitySize.TOWN, 6, -r - 2.6, 7.6, -r - 0.6) == null);
        int[] t = SiegeHooks.catapultTarget(CitySize.TOWN, 0, -r - 12);
        check("a catapult 12 out targets the gatehouse", t != null && t[0] == 0 && t[1] == -r);
        check("an ally sends half its guards, at least one", dev.primordia.core.civ.war.SiegeRules.relief(8) == 4
                && dev.primordia.core.civ.war.SiegeRules.relief(1) == 1 && dev.primordia.core.civ.war.SiegeRules.relief(0) == 0);
        check("allies: a trade partner, an absorber or absorbed city, or the same species",
                dev.primordia.core.civ.war.SiegeRules.allied(true, false, false) && dev.primordia.core.civ.war.SiegeRules.allied(false, true, false)
                        && dev.primordia.core.civ.war.SiegeRules.allied(false, false, true) && !dev.primordia.core.civ.war.SiegeRules.allied(false, false, false));
        check("no relief from a held, besieged, treaty-bound, guardless or distant ally",
                dev.primordia.core.civ.war.SiegeRules.sends(false, false, false, 4, 100)
                        && !dev.primordia.core.civ.war.SiegeRules.sends(true, false, false, 4, 100)
                        && !dev.primordia.core.civ.war.SiegeRules.sends(false, true, false, 4, 100)
                        && !dev.primordia.core.civ.war.SiegeRules.sends(false, false, true, 4, 100)
                        && !dev.primordia.core.civ.war.SiegeRules.sends(false, false, false, 0, 100)
                        && !dev.primordia.core.civ.war.SiegeRules.sends(false, false, false, 4, 300));
        check("relief comes to the gate facing its city", dev.primordia.core.civ.war.SiegeRules.gateToward(200, 30) == dev.primordia.core.civ.war.SiegeRules.Gate.EAST
                && dev.primordia.core.civ.war.SiegeRules.gateToward(-10, -90) == dev.primordia.core.civ.war.SiegeRules.Gate.NORTH);
        check("relief arrives 4 minutes after the alarm, 6 at most", dev.primordia.core.civ.war.SiegeRules.RELIEF_DELAY == 4800
                && dev.primordia.core.civ.war.SiegeRules.RELIEF_CAP == 6);
        check("a catapult 20 out is out of range", SiegeHooks.catapultTarget(CitySize.TOWN, 0, -r - 20) == null);
    }

    /** The parts of a war party's vehicles: the bolt thrower, the siege tower and what counts as built for war. */
    static void warParty() {
        check("a war party brings three vehicles", SiegeHooks.WAR_PARTY_VEHICLES == 3 && dev.primordia.core.civ.war.GuardRules.VEHICLES == 3);
        check("a bolt thrower goes on a cart", VehicleRules.valid(d(CART, WHEELS, BOLT_THROWER)) && VehicleRules.stats(d(CART, WHEELS, BOLT_THROWER)).boltThrower());
        check("a siege tower needs a wagon", VehicleRules.valid(d(WAGON, WHEELS, SIEGE_TOWER)) && !VehicleRules.valid(d(CART, WHEELS, SIEGE_TOWER))
                && VehicleRules.stats(d(WAGON, WHEELS, SIEGE_TOWER)).siegeTower());
        check("neither goes to sea", !VehicleRules.valid(d(BARGE, OARS, BOLT_THROWER)) && !VehicleRules.valid(d(BARGE, OARS, SIEGE_TOWER)));
        check("one siege job per vehicle", !VehicleRules.valid(d(WAGON, WHEELS, BOLT_THROWER, SIEGE_TOWER)) && !VehicleRules.valid(d(WAGON, WHEELS, RAM, BOLT_THROWER)));
        check("built for war: a siege job or plating", VehicleRules.warVehicle(d(CART, WHEELS, RAM)) && VehicleRules.warVehicle(d(CART, WHEELS, IRON_PLATING))
                && VehicleRules.warVehicle(d(WAGON, WHEELS, SIEGE_TOWER)) && !VehicleRules.warVehicle(d(CART, WHEELS, CARGO_CRATE)));
        check("the new parts survive encode and decode", VehicleDesign.decode(d(WAGON, WHEELS, SIEGE_TOWER).encode()).orElseThrow().has(SIEGE_TOWER));
        check("a rider aims where they look, 20 degrees either way", SiegeHooks.inLook(10, 0, 3, 1, 0, 0) && !SiegeHooks.inLook(10, 0, 4, 1, 0, 0) && !SiegeHooks.inLook(-10, 0, 0, 1, 0, 0));
        int r = RivalCityLayout.wallRing(CitySize.TOWN);
        check("a tower docks against its side of the wall", SiegeHooks.towerDocks(CitySize.TOWN, 20, -r - 3).equals(java.util.Optional.of(SiegeRules.Gate.NORTH))
                && SiegeHooks.towerDocks(CitySize.TOWN, r + 6, 0).equals(java.util.Optional.of(SiegeRules.Gate.EAST)));
        check("not from farther out, inside, or at a village", SiegeHooks.towerDocks(CitySize.TOWN, 0, -r - 7).isEmpty() && SiegeHooks.towerDocks(CitySize.TOWN, 0, -r + 1).isEmpty()
                && SiegeHooks.towerDocks(CitySize.VILLAGE, 0, -r - 3).isEmpty());
        check("at most two engines on one person", EngineRules.mayAim(0) && EngineRules.mayAim(1) && !EngineRules.mayAim(2));
    }

    /** The city's war wagon: what brings it out, by which gate, and its way round the wall. */
    static void sortie() {
        int r = RivalCityLayout.wallRing(CitySize.TOWN);
        check("a ram at the wall brings it out", SortieRules.threat(0, -r - 2, r) && SortieRules.threat(r + SortieRules.THREAT, 5, r));
        check("not one farther off, or already inside", !SortieRules.threat(0, -r - SortieRules.THREAT - 1, r) && !SortieRules.threat(0, 5, r));
        check("it comes from the side gate nearer the attacker", SortieRules.sideGate(10, -r - 2) == SiegeRules.Gate.EAST && SortieRules.sideGate(-10, -r - 2) == SiegeRules.Gate.WEST
                && SortieRules.sideGate(r + 2, 10) == SiegeRules.Gate.SOUTH);
        boolean arrives = true, outside = true;
        for (double[] foe : new double[][]{{0, -r - 3}, {-r - 3, 4}, {6, r + 3}, {r + 3, -20}}) {
            double x = r + SortieRules.OUT, z = 0;
            for (int i = 0; i < 2000 && Math.hypot(foe[0] - x, foe[1] - z) > 1; i++) {
                double[] to = SortieRules.way(x, z, foe[0], foe[1], r);
                double len = Math.max(1e-6, Math.hypot(to[0] - x, to[1] - z)), step = Math.min(0.5, len);
                x += (to[0] - x) / len * step;
                z += (to[1] - z) / len * step;
                outside &= Math.max(Math.abs(x), Math.abs(z)) > r;
            }
            arrives &= Math.hypot(foe[0] - x, foe[1] - z) <= 1;
        }
        check("it drives round the city to any side", arrives);
        check("and never through the wall", outside);
    }

    /** Where a city's harbour is, by the water round it, and what lies against its chain. */
    static void harbour() {
        var sea = HarbourRules.find((g, out, along) -> g == SiegeRules.Gate.EAST && out >= 10).orElseThrow();
        check("water outside a gate makes a harbour there", sea.gate() == SiegeRules.Gate.EAST && sea.quay() == 10 && sea.docks() == 9);
        check("no water, a pond or water too far off makes none", HarbourRules.find((g, out, along) -> false).isEmpty()
                && HarbourRules.find((g, out, along) -> out >= 10 && out < 14).isEmpty() && HarbourRules.find((g, out, along) -> out > HarbourRules.REACH).isEmpty());
        check("nor water up to the wall: a harbour has docks", HarbourRules.find((g, out, along) -> true).isEmpty());
        check("the nearer water wins", HarbourRules.find((g, out, along) -> g == SiegeRules.Gate.WEST ? out >= 6 : out >= 12).orElseThrow().gate() == SiegeRules.Gate.WEST);
        int r = RivalCityLayout.wallRing(CitySize.TOWN), chain = r + 10 + HarbourRules.CHAIN_OUT;
        check("a boat against the chain touches it, from either side", sea.atChain(chain + 1.5, -1, chain + 3.5, 1, r, 1) && sea.atChain(chain - 3, -1, chain - 0.5, 1, r, 1));
        check("one farther off, or past its end, does not", !sea.atChain(chain + 3, -1, chain + 5, 1, r, 1) && !sea.atChain(chain, 9, chain + 2, 11, r, 1));
        var west = new HarbourRules.Harbour(SiegeRules.Gate.WEST, 5, 6);
        check("the same on the other side of the city", west.atChain(-r - 13, -1, -r - 11.5, 1, r, 1) && !west.atChain(r + 11, -1, r + 12, 1, r, 1));
        check("a barge lands at the quay, not out at the chain's far side", sea.lands(r + 12, 0, r) && !sea.lands(r + 17, 0, r) && !sea.lands(r + 12, 12, r));
        var docks = EngineRules.docks(sea);
        check("two ballistae stand on the docks", docks.size() == 2 && docks.stream().allMatch(p -> p.onDocks() && !p.onGatehouse() && p.dx() == r + 9));
        check("no other engine does", EngineRules.places(CitySize.CITY, RivalTrait.MARTIAL, true, 0, -90).stream().noneMatch(EngineRules.Place::onDocks));
    }

    /** Cities that prefer the sea: how many, and where one stands by a straight shore. */
    static void coast() {
        int n = 0;
        for (long i = 0; i < 3000; i++) if (CoastRules.prefers(i * 0x9E3779B97F4A7C15L)) n++;
        check("about one city in three prefers the sea: " + n, n > 850 && n < 1150);
        class Shore implements CoastRules.Land {
            final int at;
            Shore(int at) { this.at = at; }
            public boolean sea(int x, int z) { return x >= at; }
            public int ground(int x, int z) { return x >= at ? 50 : 66; }
            public int seaLevel() { return 63; }
        }
        int r = RivalCityLayout.wallRing(CitySize.TOWN);
        int[] site = CoastRules.site(new int[]{0, 0}, new Shore(200), (x, z) -> true).orElseThrow();
        check("it stands so the water begins outside its east gate: " + site[0], site[0] == 200 - r - CoastRules.SHORE && Math.abs(site[1]) <= CoastRules.STEP);
        var harbour = HarbourRules.find((g, out, along) -> new Shore(200).sea(site[0] + g.dx * (r + out), site[1] + g.dz * (r + out)));
        check("and has its harbour there", harbour.isPresent() && harbour.get().gate() == SiegeRules.Gate.EAST);
        check("a shore too far off, or ground that doesn't fit, leaves it be", CoastRules.site(new int[]{0, 0}, new Shore(900), (x, z) -> true).isEmpty()
                && CoastRules.site(new int[]{0, 0}, new Shore(200), (x, z) -> false).isEmpty());
    }

    static void mesh() {
        var ram = VehicleMesh.pieces(d(WAGON, WHEELS, RAM, IRON_PLATING), 0, false, 0);
        var plain = VehicleMesh.pieces(d(WAGON, WHEELS), 0, false, 0);
        check("a ram and plating are drawn in iron", ram.stream().filter(p -> p.role() == VehicleMesh.Role.IRON).count()
                > plain.stream().filter(p -> p.role() == VehicleMesh.Role.IRON).count());
        check("the ram reaches past the bow", ram.stream().anyMatch(p -> p.z() > VehicleMesh.frame(WAGON).hl()));
        var crest = VehicleMesh.pieces(d(SKIFF, SAIL), 0, false, 0);
        var noCrest = VehicleMesh.pieces(d(SKIFF, SAIL).withLooks(new VehicleLooks(0, 0, false, VehicleLooks.Trim.NONE)), 0, false, 0);
        check("the crest shows on the sail only when set", crest.stream().anyMatch(p -> p.role() == VehicleMesh.Role.CREST)
                && noCrest.stream().noneMatch(p -> p.role() == VehicleMesh.Role.CREST));
        check("legs move while it moves", !VehicleMesh.pieces(d(CART, LEGS), 3, true, 0).equals(VehicleMesh.pieces(d(CART, LEGS), 3, false, 0)));
        check("every box has size", VehicleMesh.pieces(d(BARGE, SAIL, OARS, BANNER_MAST, CARGO_CRATE), 0, false, 0).stream()
                .allMatch(p -> p.hx() > 0 && p.hy() > 0 && p.hz() > 0));
        check("plating is drawn as plates", ram.stream().anyMatch(p -> p.role() == VehicleMesh.Role.PLATE));
        check("wheels are spoked discs", plain.stream().anyMatch(p -> p.role() == VehicleMesh.Role.WHEEL && p.role().disc));
        check("wheels turn while it moves", !VehicleMesh.pieces(d(CART, WHEELS), 5, true, 0).equals(VehicleMesh.pieces(d(CART, WHEELS), 5, false, 0)));
        check("a boat's planks bend round the bow", VehicleMesh.pieces(d(SKIFF, SAIL), 0, false, 0).stream()
                .anyMatch(p -> p.role() == VehicleMesh.Role.HULL && p.yaw() != 0));
        check("a cart with nothing to drive it has shafts", VehicleMesh.pieces(d(CART, WHEELS), 0, false, 0).stream()
                .anyMatch(p -> p.z() > VehicleMesh.frame(CART).hl() + 0.5));
        check("an engine replaces the shafts", VehicleMesh.pieces(d(CART, WHEELS, SPRING_ENGINE), 0, false, 0).stream()
                .noneMatch(p -> p.z() > VehicleMesh.frame(CART).hl() + 0.5));
        var thrown = VehicleMesh.pieces(d(CART, WHEELS, CATAPULT), 0, false, 1);
        check("a thrown catapult arm stands higher than a cocked one", thrown.stream().mapToDouble(VehicleMesh.Piece::y).max().orElse(0)
                > VehicleMesh.pieces(d(CART, WHEELS, CATAPULT), 0, false, 0).stream().mapToDouble(VehicleMesh.Piece::y).max().orElse(0));
        for (VehiclePart part : VehiclePart.values()) {
            if (part.chassis()) continue;
            VehiclePart c = part.domain == VehiclePart.Domain.SEA ? SKIFF : CART;
            check(part.title + " shows on the vehicle", VehicleMesh.pieces(d(c, part), 0, false, 0).size() > VehicleMesh.pieces(d(c), 0, false, 0).size());
        }
    }

    static void mounts() {
        check("parts know their mounts", RAM.mounts().equals(List.of(Mount.FRONT)) && CATAPULT.mounts().equals(List.of(Mount.DECK))
                && SAIL.mounts().equals(List.of(Mount.MAST)) && OARS.mounts().equals(List.of(Mount.SIDES)));
        check("a heavy deck holds two, a light one one", Mount.DECK.room(WAGON) == 2 && Mount.DECK.room(CART) == 1);
        check("boats have nothing under them", Mount.UNDER.room(SKIFF) == 0 && Mount.UNDER.room(CART) == 1);
        check("a crate goes on the deck first", d(WAGON, WHEELS, CARGO_CRATE, CARGO_CRATE, CATAPULT).on(Mount.REAR).isEmpty()
                && d(CART, WHEELS, CARGO_CRATE).on(Mount.DECK).equals(List.of(CARGO_CRATE)));
        check("a catapult and two deck crates don't fit a wagon's deck", !VehicleRules.valid(
                d(WAGON, WHEELS).withFitted(List.of(new VehicleDesign.Fitted(WHEELS, Mount.UNDER), new VehicleDesign.Fitted(CATAPULT, Mount.DECK),
                        new VehicleDesign.Fitted(CARGO_CRATE, Mount.DECK), new VehicleDesign.Fitted(CARGO_CRATE, Mount.DECK)))));
        check("a crate can ride at the rear instead", VehicleRules.valid(d(WAGON, WHEELS).withFitted(List.of(new VehicleDesign.Fitted(WHEELS, Mount.UNDER),
                new VehicleDesign.Fitted(CATAPULT, Mount.DECK), new VehicleDesign.Fitted(CARGO_CRATE, Mount.DECK), new VehicleDesign.Fitted(CARGO_CRATE, Mount.REAR)))));
        check("a boat's mast takes a sail or a banner, not both", !VehicleRules.valid(d(BARGE, SAIL, BANNER_MAST, OARS))
                && VehicleRules.valid(d(BARGE, OARS, BANNER_MAST)));
        check("a boat's sides take oars or plating, not both", !VehicleRules.valid(d(BARGE, SAIL, OARS, IRON_PLATING).withFitted(List.of(
                new VehicleDesign.Fitted(SAIL, Mount.MAST), new VehicleDesign.Fitted(OARS, Mount.SIDES), new VehicleDesign.Fitted(IRON_PLATING, Mount.SIDES)))));
        check("a part on a mount it doesn't fit is refused", !VehicleRules.valid(d(CART, WHEELS).withMount(Mount.REAR, 0, RAM)));
        check("withMount fills and empties a place", d(CART, WHEELS).withMount(Mount.DECK, 0, CARGO_CRATE).on(Mount.DECK).equals(List.of(CARGO_CRATE))
                && d(CART, WHEELS, CARGO_CRATE).withMount(Mount.DECK, 0, null).on(Mount.DECK).isEmpty());
        var front = d(WAGON, WHEELS, IRON_PLATING).withFitted(List.of(new VehicleDesign.Fitted(WHEELS, Mount.UNDER), new VehicleDesign.Fitted(IRON_PLATING, Mount.FRONT)));
        check("front plating turns hits from ahead, not from the side", VehicleRules.damageFactor(front, 10) == VehicleRules.IRON_ARMOUR
                && VehicleRules.damageFactor(front, 90) == 1.0 && VehicleRules.damageFactor(front, -20) == VehicleRules.IRON_ARMOUR);
        var sides = d(WAGON, WHEELS, DIAMOND_PLATING);
        check("side plating turns hits from the side, not from ahead or behind", VehicleRules.damageFactor(sides, 100) == VehicleRules.DIAMOND_ARMOUR
                && VehicleRules.damageFactor(sides, -80) == VehicleRules.DIAMOND_ARMOUR && VehicleRules.damageFactor(sides, 0) == 1.0
                && VehicleRules.damageFactor(sides, 180) == 1.0);
        check("facing wraps round", VehicleRules.facing(350).orElse(null) == Mount.FRONT && VehicleRules.facing(-170).isEmpty()
                && VehicleRules.facing(450).orElse(null) == Mount.SIDES);
        // Looks.
        var l = VehicleLooks.DEFAULT.with(VehicleLooks.Anchor.FRONT, VehicleLooks.Trim.FIGUREHEAD).with(VehicleLooks.Anchor.LEFT, VehicleLooks.Trim.SHIELDS)
                .with(VehicleLooks.Anchor.TOP, VehicleLooks.Trim.BUNTING).with(VehicleLooks.Anchor.BACK, VehicleLooks.Trim.LANTERN);
        check("three trims at most", l.trims().size() == VehicleLooks.MAX_TRIMS && l.at(VehicleLooks.Anchor.BACK) == VehicleLooks.Trim.NONE);
        check("a trim only goes on an anchor it fits", VehicleLooks.DEFAULT.with(VehicleLooks.Anchor.TOP, VehicleLooks.Trim.SHIELDS).trims().isEmpty());
        check("one trim per anchor", VehicleLooks.DEFAULT.with(VehicleLooks.Anchor.LEFT, VehicleLooks.Trim.SHIELDS)
                .with(VehicleLooks.Anchor.LEFT, VehicleLooks.Trim.LANTERN).trims().equals(List.of(new VehicleLooks.Placed(VehicleLooks.Trim.LANTERN, VehicleLooks.Anchor.LEFT))));
        var looked = d(WAGON, WHEELS, CARGO_CRATE).withLooks(l);
        check("trims change no stat", VehicleRules.stats(looked).equals(VehicleRules.stats(d(WAGON, WHEELS, CARGO_CRATE))));
        check("each trim adds its cost", VehicleRules.cost(looked).get("#minecraft:wool") == 2
                && VehicleRules.cost(looked).get("minecraft:iron_nugget") == 4);
        for (VehicleLooks.Trim t : VehicleLooks.Trim.values()) {
            if (t == VehicleLooks.Trim.NONE) continue;
            for (VehicleLooks.Anchor a : t.anchors)
                for (VehiclePart c : List.of(CART, WAGON, SKIFF, BARGE)) {
                    var base = c.domain == VehiclePart.Domain.SEA ? d(c, OARS) : d(c, WHEELS);
                    check(t.title + " shows on the " + a.title + " of a " + c.title, VehicleMesh.pieces(base.withLooks(VehicleLooks.DEFAULT.with(a, t)), 0, false, 0).size()
                            > VehicleMesh.pieces(base, 0, false, 0).size());
                }
        }
        // Refits.
        var cargoCart = d(CART, WHEELS, CARGO_CRATE);
        var catCart = d(CART, WHEELS, CATAPULT);
        check("a refit pays only for new parts", VehicleRules.refitCost(cargoCart, catCart).equals(CATAPULT.cost));
        check("taking a part off pays nothing back and costs nothing", VehicleRules.refitCost(d(WAGON, WHEELS, CARGO_CRATE, CARGO_CRATE), d(WAGON, WHEELS, CARGO_CRATE)).isEmpty());
        check("a refit keeps the chassis", !VehicleRules.refitProblems(cargoCart, d(WAGON, WHEELS)).isEmpty());
        check("a refit must change something", !VehicleRules.refitProblems(cargoCart, cargoCart).isEmpty()
                && VehicleRules.refitProblems(cargoCart, catCart).isEmpty());
        check("a new trim is a refit too", VehicleRules.refitProblems(cargoCart, cargoCart.withLooks(VehicleLooks.DEFAULT.with(VehicleLooks.Anchor.FRONT, VehicleLooks.Trim.BELL))).isEmpty()
                && VehicleRules.refitCost(cargoCart, cargoCart.withLooks(VehicleLooks.DEFAULT.with(VehicleLooks.Anchor.FRONT, VehicleLooks.Trim.BELL))).equals(VehicleLooks.Trim.BELL.cost));
        check("an unbuildable refit is refused", !VehicleRules.refitProblems(cargoCart, d(CART, CARGO_CRATE)).isEmpty());
        check("a refit takes half a build", VehicleRules.refitTicks(catCart) == VehicleRules.LIGHT_BUILD_TICKS / 2);
        check("the ram strikes back then forward", VehicleMesh.pieces(d(WAGON, WHEELS, RAM), 0, false, 0.5).stream().mapToDouble(VehicleMesh.Piece::z).max().orElse(0)
                < VehicleMesh.pieces(d(WAGON, WHEELS, RAM), 0, false, 1.0).stream().mapToDouble(VehicleMesh.Piece::z).max().orElse(0));
        check("the sail ripples in the wind, even at rest", !VehicleMesh.pieces(d(SKIFF, SAIL), 3, false, 0).equals(VehicleMesh.pieces(d(SKIFF, SAIL), 13, false, 0)));
        // Share codes.
        var full = d(WAGON, WHEELS, CATAPULT, CARGO_CRATE, IRON_PLATING).withLooks(l).withName("Stone thrower");
        check("a design round-trips through its share code", VehicleDesign.decode(full.encode()).orElse(null) != null
                && VehicleDesign.decode(full.encode()).get().equals(full));
        check("a pasted code may carry spaces round it", VehicleDesign.decode("  " + full.encode() + "\n").isPresent());
        check("an old v1 line still reads, mounts chosen", VehicleDesign.decode("v1|Old|wagon|wheels,ram,iron_plating|9b2f2f|e8dcc0|1|lantern")
                .map(x -> x.on(Mount.FRONT).equals(List.of(RAM)) && x.looks().at(VehicleLooks.Anchor.FRONT) == VehicleLooks.Trim.LANTERN).orElse(false));
        check("junk codes are refused", VehicleDesign.decode("v2|x|wagon|wheels@sky|0|0|1|").isEmpty()
                && VehicleDesign.decode("v2|x|wagon|wheels|0|0|1|").isEmpty() && VehicleDesign.decode("hello").isEmpty()
                && VehicleDesign.decode("v2|x|wagon|" + "wheels@under,".repeat(60) + "|0|0|1|").isEmpty()
                && VehicleDesign.decode("v2|x|wagon|wheels@under|0|0|1|bell@sky").isEmpty());
        check("a decoded code with parts on the wrong mounts is not buildable", VehicleDesign.decode("v2|x|cart|wheels@under,ram@rear|0|0|1|")
                .map(x -> !VehicleRules.valid(x)).orElse(false));
    }

    private static DesignEntry entry(VehicleDesign d) {
        return new DesignEntry(java.util.UUID.randomUUID(), d.name(), d.encode(), "Ann", java.util.Optional.empty(), 3, 3, false);
    }

    private static List<String> names(List<DesignEntry> book) {
        return book.stream().map(DesignEntry::name).toList();
    }

    /** A garage and a town's shelf never lose a design that wasn't given up. */
    static void book() {
        var one = d(CART, WHEELS).withName("Cart");
        var two = d(CART, WHEELS, CARGO_CRATE).withName("cart");
        int most = 60;
        var kept = VehicleBook.keep(List.of(entry(one)), most, entry(two));
        check("a design with a taken name gets a number", names(kept.book()).equals(List.of("cart 2", "Cart")) && kept.as().get().design().get().equals(two.withName("cart 2")));
        check("the same vehicle again only moves to the front", names(VehicleBook.keep(kept.book(), most, entry(one)).book()).equals(List.of("Cart", "cart 2")));
        check("so does one that got a number", VehicleBook.keep(kept.book(), most, entry(two)).book().equals(kept.book()));
        check("a free name is kept as it is given", VehicleBook.keep(kept.book(), most, entry(one.withName("Cart 7"))).as().get().name().equals("Cart 7"));
        check("a numbered name counts on", VehicleBook.keep(kept.book(), most, entry(d(WAGON, WHEELS).withName("Cart 2"))).as().get().name().equals("Cart 3"));
        String wide = "W".repeat(VehicleDesign.MAX_NAME);
        var cut = VehicleBook.keep(List.of(entry(one.withName(wide))), most, entry(two.withName(wide)));
        check("a long name is cut to fit its number", cut.as().get().name().equals("W".repeat(VehicleDesign.MAX_NAME - 2) + " 2")
                && VehicleBook.keep(cut.book(), most, entry(two.withName(wide))).book().size() == 2);
        List<DesignEntry> full = new java.util.ArrayList<>();
        for (int i = 0; i < most; i++) full.add(entry(one.withName("No " + i)));
        var no = VehicleBook.keep(full, most, entry(two));
        check("a full one takes no more and keeps all it has", no.as().isEmpty() && no.book().equals(full));
        check("a full one still finds what it has", VehicleBook.keep(full, most, entry(full.get(50).design().get())).as().get().equals(full.get(50)));
        List<DesignEntry> all = List.of();
        for (int i = 0; i < 40; i++) all = VehicleBook.keep(all, most, entry(one.withLooks(new VehicleLooks(i, 0, false, List.of())))).book();
        check("forty of one name are forty designs", all.size() == 40 && names(all).stream().distinct().count() == 40);

        check("another vehicle of the same name is asked about", VehicleBook.clash(kept.book(), "CART", d(WAGON, WHEELS).encode()).get().equals(kept.book().get(1)));
        check("the same one isn't, nor a free name", VehicleBook.clash(kept.book(), "Cart", one.encode()).isEmpty() && VehicleBook.clash(kept.book(), "Van", two.encode()).isEmpty());
        var first = kept.book().get(1);
        var over = VehicleBook.replace(kept.book(), first.id(), d(WAGON, WHEELS).withName("Cart"), 9);
        check("one put in its place keeps its id, author and first day", over.book().size() == 2 && over.as().get().id().equals(first.id()) && over.as().get().author().equals("Ann")
                && over.as().get().created() == 3 && over.as().get().updated() == 9 && over.as().get().design().get().chassis() == WAGON);
        check("and takes no name from a third", names(VehicleBook.replace(kept.book(), first.id(), one.withName("cart 2"), 9).book()).equals(List.of("cart 3", "cart 2")));
        var swap = VehicleBook.swap(full, most, full.get(3).id(), entry(two));
        check("one let go makes room for another", swap.book().size() == most && swap.as().isPresent() && !swap.book().contains(full.get(3)) && swap.book().containsAll(full.subList(4, most)));
        check("nothing goes for a design that isn't there", VehicleBook.swap(full, most, java.util.UUID.randomUUID(), entry(two)).book().equals(full));
        var locked = VehicleBook.lock(kept.book(), first.id(), true);
        check("a locked design is neither changed nor deleted", VehicleBook.delete(locked, first.id()).equals(locked) && VehicleBook.replace(locked, first.id(), two, 9).as().isEmpty()
                && VehicleBook.swap(locked, most, first.id(), entry(two)).as().isEmpty());
        check("an open one is deleted", names(VehicleBook.delete(kept.book(), first.id())).equals(List.of("cart 2")));

        var later = new DesignEntry(java.util.UUID.randomUUID(), "Later", "v9|Later|from a later version", "", java.util.Optional.empty(), 0, 0, false);
        check("one that can't be read has its name and stays", later.design().isEmpty() && DesignEntry.nameIn(later.code()).equals("Later")
                && VehicleBook.keep(List.of(later), most, entry(one)).book().contains(later) && VehicleBook.keep(List.of(later), most, entry(one.withName("Later"))).as().get().name().equals("Later 2"));
        String framed = VehicleDesign.framed(one.layout().withName("Van")).encode();
        check("a design of parts has its name in its line too", DesignEntry.nameIn(framed).equals("Van") && entry(one).same(one.withName("Other").encode()) && !entry(one).same(two.encode()));
    }

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }

    static void crew() {
        check("the whistle cycles follow, work, climb down", dev.primordia.core.civ.vehicle.CrewOrders.Mode.NONE.next().id.equals("follow")
                && dev.primordia.core.civ.vehicle.CrewOrders.Mode.FOLLOW.next().id.equals("work")
                && dev.primordia.core.civ.vehicle.CrewOrders.Mode.WORK.next().id.equals("none"));
        check("crew modes round-trip by id", dev.primordia.core.civ.vehicle.CrewOrders.Mode.byId("work").id.equals("work")
                && dev.primordia.core.civ.vehicle.CrewOrders.Mode.byId("junk").id.equals("none"));
        var close = dev.primordia.core.civ.vehicle.CrewOrders.follow(0, 3, 0);
        check("a crew stops close to its leader", close.throttle() == 0);
        var ahead = dev.primordia.core.civ.vehicle.CrewOrders.follow(0, 20, 0);
        check("a crew drives at a leader straight ahead", ahead.throttle() == 1.0 && ahead.yaw() == 0f);
        var behind = dev.primordia.core.civ.vehicle.CrewOrders.follow(0, -20, 0);
        check("a crew turns slowly toward a leader behind it", behind.throttle() < 1.0 && Math.abs(behind.yaw()) == 4f);
        var left = dev.primordia.core.civ.vehicle.CrewOrders.follow(-20, 0, 0);
        check("a leader at −x (yaw 90) turns it positive", left.yaw() == 4f);
        check("yawTowards matches Minecraft (−x is 90)", Math.abs(dev.primordia.core.civ.vehicle.CrewOrders.yawTowards(-1, 0) - 90) < 1e-4);
        check("a lost leader stops the crew", dev.primordia.core.civ.vehicle.CrewOrders.follow(0, 100, 0).throttle() == 0);
        check("a working ram creeps until blocked", dev.primordia.core.civ.vehicle.CrewOrders.work(true, false, 0).throttle() > 0
                && dev.primordia.core.civ.vehicle.CrewOrders.work(true, true, 0).throttle() == 0);
        check("a working catapult stays parked", dev.primordia.core.civ.vehicle.CrewOrders.work(false, false, 0).throttle() == 0);
    }


    private static void giantCharm() {
        var a = new java.util.UUID(0, 1);
        var b = new java.util.UUID(0, 2);
        dev.primordia.core.civ.vehicle.GiantCharm c = null;
        for (int i = 0; i < 3; i++) c = dev.primordia.core.civ.vehicle.GiantCharm.sung(c, a, dev.primordia.core.civ.vehicle.GiantCharm.song(1), 100);
        check("three songs of 10 don't charm a giant", c.points() == 30 && !c.holds(100));
        var other = dev.primordia.core.civ.vehicle.GiantCharm.sung(c, b, 10, 100);
        check("another town starts from nothing", other.points() == 10);
        c = dev.primordia.core.civ.vehicle.GiantCharm.sung(c, a, 10, 100);
        check("the fourth does, for 90 seconds", c.holds(a, 100) && !c.holds(b, 100) && c.holds(100 + 1799) && !c.holds(100 + 1800));
        for (int i = 0; i < 2; i++) c = dev.primordia.core.civ.vehicle.GiantCharm.sung(c, a, dev.primordia.core.civ.vehicle.GiantCharm.song(2), 1000);
        check("singing on starts them anew", c.holds(a, 2799));
        for (int i = 0; i < 4; i++) c = dev.primordia.core.civ.vehicle.GiantCharm.sung(c, b, 10, 1000);
        check("another town can take it over", c.holds(b, 1000) && !c.holds(a, 1000));
        check("no voice, no song", dev.primordia.core.civ.vehicle.GiantCharm.song(0) == 0);
    }

    /** The camera beside a pad stands on the right side of the vehicle, looks at it, and backs off until all of it fits. */
    private static void wrecks() {
        long day = WreckRules.DAY;
        check("a new wreck stays 7 days", WreckRules.daysLeft(WreckRules.STAYS, 0) == 7);
        check("the last day counts", WreckRules.daysLeft(day, 1) == 1 && WreckRules.daysLeft(day, day) == 0 && WreckRules.daysLeft(day, 5 * day) == 0);
        check("owners open it at once, enemies later, others never", WreckRules.mayOpen(true, false, 0) && !WreckRules.mayOpen(false, true, WreckRules.ENEMY_WAITS - 1)
                && WreckRules.mayOpen(false, true, WreckRules.ENEMY_WAITS) && !WreckRules.mayOpen(false, false, WreckRules.STAYS));
        for (boolean parked : new boolean[]{true, false}) for (boolean home : new boolean[]{true, false}) {
            String at = (parked ? " parked" : " with riders") + (home ? " at home" : " away");
            check("no stranger hurts one" + at, !WreckRules.hurts(WreckRules.Striker.PLAYER, false, false, home, parked) && !WreckRules.hurts(WreckRules.Striker.PLAYER, true, false, home, parked));
            check("an enemy only away from its land, or in a siege" + at, WreckRules.hurts(WreckRules.Striker.PLAYER, false, true, home, parked) == !home && WreckRules.hurts(WreckRules.Striker.PLAYER, true, true, home, parked));
            check("creatures only one with riders" + at, WreckRules.hurts(WreckRules.Striker.CREATURE, false, false, home, parked) == !parked && WreckRules.hurts(WreckRules.Striker.CREATURE, true, false, home, parked));
            check("fire too only one with riders" + at, WreckRules.hurts(WreckRules.Striker.NOBODY, false, false, home, parked) == !parked && WreckRules.hurts(WreckRules.Striker.NOBODY, true, false, home, parked)
                    && WreckRules.hurts(WreckRules.Striker.NOBODY, false, true, home, parked) == !(parked && home));
        }
        for (VehicleStarter k : VehicleStarter.values()) {
            VehicleDesign d = VehicleDesign.framed(k.layout(VehicleLooks.DEFAULT));
            ShipLayout husk = WreckRules.husk(d.frame().layout());
            int all = d.frame().layout().modules().size(), left = husk.modules().size();
            check(k + " leaves a husk", left > 0 && (all < 3 || left < all) && d.frame().layout().modules().containsAll(husk.modules()) && husk.equals(WreckRules.husk(d.frame().layout())));
            var mend = WreckRules.mend(d);
            int cost = VehicleRules.cost(d).values().stream().mapToInt(n -> n).sum();
            check(k + " is mended with what it is made of, for about a quarter", VehicleRules.cost(d).containsKey(mend.getKey()) && mend.getValue() * 10 >= cost / 4 && mend.getValue() * 10 <= cost / 4 + 11);
        }
    }

    /** The guide's three frames: taking each part it offers, where the editor puts it, ends with a vehicle that can be built and pulled. */
    private static void first() {
        check("an empty pad asks for a frame", FirstVehicle.next(ShipLayout.empty("")) == FirstVehicle.Step.FRAME);
        for (FirstVehicle.Frame f : FirstVehicle.Frame.values()) for (boolean mirror : new boolean[]{true, false}) {
            ShipLayout l = f.layout(VehicleLooks.DEFAULT);
            for (FirstVehicle.Step s : List.of(FirstVehicle.Step.MOVE, FirstVehicle.Step.SEAT, FirstVehicle.Step.JOB)) {
                check(f + " asks for " + s, FirstVehicle.next(l) == s);
                l = f.fitted(l, s, mirror);
            }
            var stats = dev.primordia.core.civ.vehicle.FrameStats.of(l);
            check(f + " is ready to build", FirstVehicle.next(l) == FirstVehicle.Step.BUILD && stats.purpose() == f.purpose);
            if (mirror) check(f + " isn't called heavy", dev.primordia.core.civ.vehicle.VehicleCheck.of(l, false).stream().noneMatch(i -> i.code() == dev.primordia.core.civ.vehicle.VehicleCheck.Code.SLOW));
            if (mirror) check(f + " is what its picture shows", l.equals(f.whole(VehicleLooks.DEFAULT)));
            if (mirror) check(f + " is sound and light: " + dev.primordia.core.civ.vehicle.VehicleCheck.of(l, false) + " " + stats, dev.primordia.core.civ.vehicle.VehicleCheck.builds(l, false) && !stats.needsPull() && stats.speed() >= 5);
        }
        for (var e : java.util.Map.of(VehicleStarter.CART_STARTER, 1000, VehicleStarter.BARGE_STARTER, 1500, VehicleStarter.PLANE, 3000, VehicleStarter.FARM_WAGON, 1000).entrySet())
            check(e.getKey() + " costs " + e.getValue(), FleetRules.price(VehicleDesign.framed(e.getKey().layout(VehicleLooks.DEFAULT)), List.of()) == e.getValue());
        String told = String.join(" ", dev.primordia.core.journal.JournalGuide.page("vehicles").paragraphs());
        check("the Journal says what they cost here: " + FleetRules.costs(told), told.contains("[cost:land]") && !told.contains("1,000") && FleetRules.costs(told).contains("cost 1,000 [money], 1,500 at sea, 3,000 in the air, then 50 a day") && !FleetRules.costs(told).contains("[cost:"));
        FleetTuning usual = FleetTuning.now();
        FleetTuning.use(FleetTuning.read(java.util.Map.of("price_land", 1200.0), new java.util.ArrayList<>()));
        check("and follows a server that changes them", FleetRules.costs("[cost:land]").equals("1,200"));
        FleetTuning.use(usual);
        check("a city best at it takes a quarter off the money too", FleetRules.price(VehicleDesign.framed(VehicleStarter.CART_STARTER.layout(VehicleLooks.DEFAULT)), List.of(Purpose.TRADER)) == 750);
        check("iron short by what is lacking", FirstVehicle.smelt(java.util.Map.of("minecraft:iron_ingot", 8), 3) == 5 && FirstVehicle.smelt(java.util.Map.of("minecraft:iron_ingot", 8), 9) == 0 && FirstVehicle.smelt(java.util.Map.of(), 0) == 0);
    }

    private static void padCamera() {
        for (double facing : new double[]{0, 90, 180, -90, 37}) {
            var c = new dev.primordia.core.civ.vehicle.PadCamera(100, 64, -20, facing);
            for (double yaw = 0; yaw < 360; yaw += 45) {
                double[] e = c.eye(yaw, 30, 8);
                double dx = 100 - e[0], dy = 64 - e[1], dz = -20 - e[2], look = Math.toRadians(c.look(yaw)), down = Math.toRadians(30);
                check("8 blocks off at " + facing + ", " + yaw, Math.abs(Math.sqrt(dx * dx + dy * dy + dz * dz) - 8) < 1e-9 && e[1] > 64);
                // The game's own way from its angles to a direction.
                double[] way = {-Math.sin(look) * Math.cos(down), -Math.sin(down), Math.cos(look) * Math.cos(down)};
                check("looks at it from " + facing + ", " + yaw, Math.abs(way[0] * 8 - dx) + Math.abs(way[1] * 8 - dy) + Math.abs(way[2] * 8 - dz) < 1e-6);
            }
            double f = Math.toRadians(facing);
            double[] behind = c.eye(0, 0, 5);
            check("from behind at 0, facing " + facing, Math.abs(behind[0] - (100 + 5 * Math.sin(f))) + Math.abs(behind[2] - (-20 - 5 * Math.cos(f))) < 1e-6);
        }
        double wide = dev.primordia.core.civ.vehicle.PadCamera.fit(4, 16 / 9.0, 1), half = dev.primordia.core.civ.vehicle.PadCamera.fit(4, 8 / 9.0, 1);
        check("half a screen stands further off", half > wide && wide > 4);
        check("zoom goes nearer, but never into it", dev.primordia.core.civ.vehicle.PadCamera.fit(4, 16 / 9.0, 2) < wide && dev.primordia.core.civ.vehicle.PadCamera.fit(1, 16 / 9.0, 50) >= 2);
    }
}
