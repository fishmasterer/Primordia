package dev.primordia.core;

import dev.primordia.core.civ.road.Footing;
import dev.primordia.core.civ.road.Headway;
import dev.primordia.core.civ.road.RouteLine;
import dev.primordia.core.civ.road.Trails;
import dev.primordia.core.civ.road.WayPlan;
import dev.primordia.core.civ.clan.Clan;
import dev.primordia.core.civ.clan.ClanRules;
import dev.primordia.core.civ.clan.VoteRules;
import dev.primordia.core.civ.rival.CityUnrest;
import dev.primordia.core.civ.war.HeldRules;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.roam.PatrolRules;
import dev.primordia.core.civ.roam.Deserters;
import dev.primordia.core.civ.roam.Hideout;
import dev.primordia.core.civ.roam.HideoutRules;
import dev.primordia.core.civ.roam.LeaderRules;
import dev.primordia.core.civ.roam.RoamRules;
import dev.primordia.core.civ.roam.TargetRules;
import dev.primordia.core.civ.roam.RoamRules.Want;
import dev.primordia.core.civ.roam.Pack;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.civ.roam.StopRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.roam.Roamer.Goal;
import dev.primordia.core.civ.war.Roster;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Lords and robbers on the roads (docs/roaming-parties.md): what each does, and why. Run with the other Civilization rule tests. */
final class RoamTests {
    private RoamTests() {}

    private static final UUID HOME = new UUID(0, 1), SISTER = new UUID(0, 2), BAND = new UUID(0, 9);

    private static void check(String name, boolean ok) {
        CivTests.check("roaming: " + name, ok);
    }

    static void run() {
        numbers();
        needsComeFirst();
        threats();
        patrols();
        robbers();
        hideouts();
        deserters();
        unrest();
        ways();
        war();
        leaders();
        footing();
        headway();
        plans();
        townPatrols();
        stops();
        targets();
    }

    private static void targets() {
        check("a place among a lord's own is worth more to besiege than one deep in the enemy's land", TargetRules.border(0, 5) == 0.75 && TargetRules.border(1, 5) > 0.75 && TargetRules.border(3, 5) == 1.25 && TargetRules.border(0, 0) == 1);
        check("a rich place is worth more, within reason", TargetRules.rich(3, 3) == 1 && TargetRules.rich(6, 3) > 1.2 && TargetRules.rich(900, 3) == 1.5 && TargetRules.rich(0, 3) == 0.6 && TargetRules.richTribe(12, 8) > TargetRules.rich(12, 8));
        check("a poor city's lord raids more", TargetRules.poor(0, 10) == 1.5 && TargetRules.poor(20, 10) == 1.25 && TargetRules.poor(400, 10) == 1);
        check("liking the owner puts a lord off, a raid more than a siege", TargetRules.raidLiking(100) < 0.21 && TargetRules.siegeLiking(100) == 0.6 && TargetRules.raidLiking(0) == 1 && TargetRules.raidLiking(-100) == 1.1);
        check("a martial lord is the bolder", TargetRules.temper(RivalTrait.MARTIAL) > TargetRules.temper(RivalTrait.BUILDER) && TargetRules.temper(RivalTrait.BUILDER) > TargetRules.temper(RivalTrait.MERCHANT));
        check("a martial lord never spares a city, a devout one never razes it", dev.primordia.core.civ.war.LordSiegeRules.spoils(false, TargetRules.mercy(RivalTrait.MARTIAL), 0) != dev.primordia.core.civ.war.HeldRules.Spoils.MERCY
                && dev.primordia.core.civ.war.LordSiegeRules.spoils(false, TargetRules.mercy(RivalTrait.DEVOUT), 0.999) != dev.primordia.core.civ.war.HeldRules.Spoils.DEVASTATE);
        check("a road enemies were seen by comes first, but not before defending a city", TargetRules.seen(0, 10) == 0 && TargetRules.seen(5, 10) > 1 && TargetRules.seen(99, 10) == TargetRules.SEEN);
    }

    private static void townPatrols() {
        var stage = PatrolRules.STAGE;
        check("an unsafe city sends a larger patrol", PatrolRules.troops(stage, 0) == stage.full() && PatrolRules.troops(stage, 100) == stage.least() && PatrolRules.troops(stage, 30) > PatrolRules.troops(stage, 80));
        check("a garrison keeps half of what it is by itself, so a level 4 city can send one", PatrolRules.spares(14, 14) == 7 && PatrolRules.spares(21, 21) == 10 && PatrolRules.spares(7, 14) == 0 && PatrolRules.spares(14, 14) >= PatrolRules.STAGE.least());
        check("a patrol stays near its city", PatrolRules.range(100) == PatrolRules.NEAR && PatrolRules.range(500) == 250 && PatrolRules.range(3000) == PatrolRules.FAR);
        check("a patrol goes home after its days, or worn down", !PatrolRules.home(1, 10, 10, stage) && PatrolRules.home(PatrolRules.DAYS, 10, 10, stage) && PatrolRules.home(0, 2, 2, stage) && PatrolRules.home(0, 9, 6, stage));
        check("a patrol goes somewhere else next, if it can", PatrolRules.next(List.of(HOME, SISTER), HOME, 0) == 1 && PatrolRules.next(List.of(HOME, SISTER, BAND), SISTER, 0.99) == 2 && PatrolRules.next(List.of(HOME), HOME, 0.5) == 0);
    }

    private static void stops() {
        var home = new dev.primordia.core.claim.Claimant("city", HOME);
        Roster army = new Roster(List.of(Squad.trained(new UUID(1, 1), Squad.Rank.LEVY, Optional.empty(), 60, HOME, home), Squad.trained(new UUID(1, 2), Squad.Rank.GUARD, Optional.empty(), 20, HOME, home)));
        var luck = new java.util.Random(5);
        Roster after = StopRules.fall(army, 48, 10, luck::nextDouble);
        int dead = 80 - after.size(), hurt = after.size() - after.fit(10);
        check("those who fall are dead or hurt, and most are dead", dead + hurt == 48 && hurt > 3 && dead > hurt);
        check("the hurt are back after two days, or after one with a stop", after.fit(12) == after.size() && after.fit(11) == after.fit(10) && StopRules.eased(after, 10).fit(11) == after.size());
        check("one always stands", StopRules.fall(army, 500, 10, () -> 0).fit(10) == 1);
        var caught = StopRules.caught(after, 60, 0, 10);
        check("half the beaten side's hurt are caught, and nobody is lost between", caught.captives().size() == hurt / 2 && caught.left().size() + caught.captives().size() == after.size() && caught.left().fit(10) == after.fit(10));
        check("no more than the winner can guard", StopRules.caught(after, 60, 30, 10).captives().isEmpty());
        check("food by the crate", StopRules.crates(80, 7) == 6 && StopRules.dawns(6, 80) == 7 && StopRules.crates(80, 0) == 0);
        Pack p = Pack.NONE.withMoney(5).with("a", 2).with("a", -2).stopped(HOME, 3).stopped(SISTER, 4);
        check("a pack forgets yesterday's stops and goods that are gone", !p.laden() && p.stoppedAt(SISTER, 4) && !p.stoppedAt(HOME, 3) && p.stops().size() == 1);
        check("the winner has what the others carried", p.with(Pack.NONE.withMoney(7).with("b", 1)).money() == 12 && p.with(Pack.NONE.with("b", 1)).laden());
    }

    /** Land by its heights, dry unless it is below zero. */
    private static Footing.Ground land(java.util.function.IntBinaryOperator y) {
        return new Footing.Ground() {
            @Override public int y(int x, int z) { return y.applyAsInt(x, z); }
            @Override public boolean wet(int x, int z) { return y(x, z) < 0; }
        };
    }

    private static void footing() {
        Footing.Ground ravine = land((x, z) -> Math.abs(x) <= 4 ? 20 : 64), valley = land((x, z) -> 64 + Math.min(40, Math.abs(x))), flat = land((x, z) -> 64);
        Footing.Ground cliff = land((x, z) -> 64 - 4 * Math.max(0, Math.min(10, x))), wood = land((x, z) -> Math.floorMod(x, 5) == 0 && Math.floorMod(z, 5) == 0 && (x != 0 || z != 0) ? 80 : 64);
        check("the floor of a ravine is a hole, its rim, a valley, a wood and open land are none", Footing.hole(ravine, 0, 0) && Footing.hole(ravine, 4, 9) && !Footing.hole(ravine, 6, 0) && !Footing.hole(valley, 0, 0) && !Footing.hole(wood, 0, 0) && !Footing.hole(flat, 0, 0));
        var over = Footing.along(ravine, -10, 0.5, 100, 0.5, 6, 64).orElseThrow();
        check("one who is helped over a ravine comes down past it", over.x() > 4 && over.x() < 12);
        var out = Footing.near(ravine, 0.5, 0.5, 48).orElseThrow();
        check("and one at the bottom comes out beside it", Math.abs(out.x()) > 4 && Math.abs(out.x()) < 16);
        check("nobody is put on a cliff or on water", !Footing.firm(cliff, 5, 0) && Footing.firm(cliff, -3, 0) && !Footing.firm(land((x, z) -> -1), 0, 0));
        // Streets five wide between houses 9 wide and 8 high with parapets, a tall one among them, and a yard with a wall round it.
        Footing.Ground town = land((x, z) -> {
            int a = Math.floorMod(x, 14), b = Math.floorMod(z, 14);
            if (a >= 9 || b >= 9) return 64;
            boolean rim = a == 0 || b == 0 || a == 8 || b == 8;
            if (Math.floorDiv(x, 14) == 2) return rim ? 70 : 64;
            return (Math.floorDiv(x, 14) == 1 ? 84 : 72) + (rim ? 2 : 0);
        });
        check("a roof is no street, with a parapet too, and a yard is no roof", Footing.perched(town, 4, 4) && Footing.perched(town, 18, 4) && !Footing.perched(town, 32, 4) && !Footing.perched(town, 11, 4) && !Footing.perched(flat, 0, 0));
        check("beside a roof there is a street", Footing.street(town, 4, 4, 32, 64).filter(s -> town.y(s.x(), s.z()) == 64).isPresent() && Footing.street(town, 4, 4, 32, 72).filter(s -> town.y(s.x(), s.z()) == 64).isPresent());
        Footing.Ground wall = land((x, z) -> x >= 0 && x < 5 ? 74 : 64);
        check("and nobody is put on a city's wall", !Footing.street(wall, 2, 0, 64) && Footing.street(wall, 2, 0, 32, 64).filter(s -> wall.y(s.x(), s.z()) == 64).isPresent());
        check("what nobody has loaded is no place to stand", !Footing.firm(land((x, z) -> Footing.Ground.UNKNOWN), 0, 0));
        double[] runs = Footing.run(cliff, -3, 0, 29, 0), free = Footing.run(flat, -3, 0, 29, 0);
        check("one who runs doesn't run down a cliff, and runs straight where it can", runs[0] < 0 && Math.abs(Math.hypot(runs[0] + 3, runs[1]) - 32) < 1e-6 && free[0] == 29 && free[1] == 0);
    }

    /** Walks a plan with fresh ones as they fall due, in steps of 2 blocks. Returns where it went, or nothing if a step was no way to walk. */
    private static List<double[]> walk(Footing.Ground g, java.util.function.BiPredicate<Integer, Integer> road, double x, double z, double tx, double tz) {
        List<double[]> went = new ArrayList<>();
        WayPlan plan = null;
        for (int i = 0; i < 400 && Math.hypot(tx - x, tz - z) > 6; i++) {
            if (plan == null || plan.ends(x, z, tx, tz)) plan = WayPlan.of(g, road, x, z, tx, tz);
            if (plan == null) return List.of();
            var to = plan.next(g, x, z);
            double far = Math.max(2, Math.hypot(to.x() - x, to.z() - z));
            x += (to.x() - x) * 2 / far;
            z += (to.z() - z) * 2 / far;
            went.add(new double[]{x, z});
        }
        return went;
    }

    private interface IntBinaryRiver {
        Footing.Ground at(int ford);
    }

    private static void plans() {
        java.util.function.BiPredicate<Integer, Integer> none = (x, z) -> false;
        // A ravine 160 blocks long across the way, with a way round its near end 40 blocks off.
        Footing.Ground ravine = land((x, z) -> x >= 40 && x <= 52 && z <= 40 && z >= -120 ? 20 : 64);
        var round = walk(ravine, none, 0, 0, 200, 0);
        double[] end = round.isEmpty() ? new double[]{0, 0} : round.get(round.size() - 1);
        check("a party plans its way round a ravine, a stretch at a time", Math.hypot(end[0] - 200, end[1]) <= 8 && round.stream().noneMatch(p -> p[0] > 41 && p[0] < 52 && p[1] < 39));
        Footing.Ground flat = land((x, z) -> 64);
        var by = walk(flat, (x, z) -> z >= 12 && z < 16, 0, 0, 200, 0);
        Footing.Ground pocket = land((x, z) -> Math.abs(z) <= 28 && x >= 20 && x <= 22 || Math.abs(z) >= 26 && Math.abs(z) <= 28 && x >= 0 && x <= 22 ? 76 : 64);
        check("and out of a pocket with walls on three sides", walk(pocket, none, 0, 0, 200, 0).stream().anyMatch(p -> p[0] > 190) && walk(pocket, none, 0, 0, 200, 0).stream().noneMatch(p -> pocket.y((int) Math.floor(p[0]), (int) Math.floor(p[1])) > 64));
        // Water 30 blocks wide: swum where the way round is long, and gone round, by a ford or a bridge, where that is near.
        IntBinaryRiver river = ford -> new Footing.Ground() {
            @Override public int y(int x, int z) { return 64; }
            @Override public boolean wet(int x, int z) { return x >= 20 && x < 50 && Math.abs(z - ford) > 3; }
        };
        check("a wide river is swum rather than walked round for ever", walk(river.at(60), none, 0, 0, 200, 0).stream().allMatch(p -> Math.abs(p[1]) < 10) && walk(river.at(60), none, 0, 0, 200, 0).stream().anyMatch(p -> p[0] > 190));
        check("and crossed by a ford close by", walk(river.at(12), none, 0, 0, 200, 0).stream().filter(p -> p[0] > 24 && p[0] < 46).allMatch(p -> Math.abs(p[1] - 12) < 5));
        check("it goes by a road beside its way", by.stream().filter(p -> p[1] > 9 && p[1] < 19).count() > by.size() / 2);
        check("and in open country straight on", walk(flat, none, 0, 0, 200, 0).stream().allMatch(p -> Math.abs(p[1]) < 6));
        // Round the end of a wall, one that has come as near a corner as a wide body gets is sent on, and doesn't stand before it.
        Footing.Ground wall = land((x, z) -> x == 36 && z >= 21 && z <= 37 ? 70 : 64);
        WayPlan past = WayPlan.of(wall, none, 42.5, 27.9, 26.5, 29.5);
        Footing.Spot corner = past.next(wall, 39.3, 20.8);
        past.stopped(39.3, 20.8);
        Footing.Spot after = past.next(wall, 39.3, 20.8);
        check("near a corner it goes on past it: " + past.points() + ", " + corner + ", " + after, Math.hypot(after.x() + 0.5 - 39.3, after.z() + 0.5 - 20.8) > 3);
        check("shut in on every side there is no way", WayPlan.of(land((x, z) -> Math.max(Math.abs(x), Math.abs(z)) < 10 ? 20 : 64), none, 0, 0, 200, 0) == null);
        // A pillar as wide as a square on the very place, and a yard of 20 blocks behind a wall: it goes up to them, and not off round the country.
        for (int half : new int[]{4, 10}) {
            Footing.Ground yard = land((x, z) -> Math.max(Math.abs(x - 42), Math.abs(z - 2)) == half || half == 4 && Math.max(Math.abs(x - 42), Math.abs(z - 2)) < 4 ? 72 : 64);
            WayPlan up = WayPlan.of(yard, none, 2.5, 30.5, 42.5, 2.5);
            var last = up == null ? null : up.points().get(up.points().size() - 1);
            check("to a place that is shut in it goes as near as there is a way: " + (up == null ? "none" : up.points()), up != null && Math.hypot(last.x() - 42, last.z() - 2) < half + 8
                    && up.points().stream().allMatch(p -> p.x() >= 0 && p.x() < 60 && p.z() > -20 && p.z() < 36));
            check("and stays there", !up.ends(last.x(), last.z(), 42.5, 2.5));
        }
        check("and none over what nobody has loaded", WayPlan.of(land((x, z) -> Footing.Ground.UNKNOWN), none, 0, 0, 200, 0) == null);
        // A vehicle's wheels keep out of the water, however far round that is, and a boat keeps to it.
        Footing.Ground wheels = dev.primordia.core.civ.road.CrewGround.land(river.at(24), false);
        var dry = walk(wheels, none, 0, 0, 200, 0);
        check("a crew drives round to the ford and never into the river", dry.stream().anyMatch(p -> p[0] > 190) && dry.stream().noneMatch(p -> river.at(24).wet((int) Math.floor(p[0]), (int) Math.floor(p[1]))));
        // A bank of 2 across the way with a gap in it far to the side, for a vehicle that climbs 1 and one that climbs 2; and a ditch.
        java.util.function.IntFunction<Footing.Ground> bank = up -> new Footing.Ground() {
            public int y(int x, int z) { return x >= 16 && x < 20 && Math.abs(z - 24) > 4 ? 66 : 64; }
            public boolean wet(int x, int z) { return false; }
            public int up() { return up; }
        };
        check("one that climbs 2 goes straight over a bank, one that climbs 1 round it", Footing.walkable(bank.apply(2), 2.5, 0.5, 40.5, 0.5) && !Footing.walkable(bank.apply(1), 2.5, 0.5, 40.5, 0.5)
                && WayPlan.of(bank.apply(1), none, 2.5, 0.5, 40.5, 0.5).points().stream().anyMatch(p -> p.z() > 18));
        Footing.Ground ditch = land((x, z) -> x >= 16 && x < 19 ? 50 : 64);
        check("a gap is no gap to one long enough", Footing.walkable(dev.primordia.core.civ.road.CrewGround.spanned(ditch, 3), 2.5, 0.5, 40.5, 0.5) && !Footing.walkable(dev.primordia.core.civ.road.CrewGround.spanned(ditch, 2), 2.5, 0.5, 40.5, 0.5));
        check("one that is in the water gets out of it", WayPlan.of(dev.primordia.core.civ.road.CrewGround.land(river.at(24), true), none, 30, 0, 200, 0) != null);
        // A headland across a bay, open water beyond its tip.
        Footing.Ground bay = dev.primordia.core.civ.road.CrewGround.sea(new dev.primordia.core.civ.road.CrewGround.Level() {
            @Override public boolean known(int x, int z) { return true; }
            @Override public boolean floats(int x, int z) { return z > -40 && !(x >= 30 && x < 50 && z < 24); }
        }, 1);
        var sails = walk(bay, none, 0, 0, 120, 0);
        check("a boat goes round a headland and never over it", sails.stream().anyMatch(p -> p[0] > 112) && sails.stream().noneMatch(p -> p[0] >= 30 && p[0] < 50 && p[1] < 24));
        Footing.Ground rough = land((x, z) -> 64 + Math.floorMod(x * 31 + z * 17, 3));
        for (int i = 0; i < 200; i++) WayPlan.of(rough, none, 0, 0, 200, 0);
        long from = System.nanoTime();
        for (int i = 0; i < 200; i++) WayPlan.of(rough, none, 0, 0, 200, 0);
        System.out.printf("a stretch over rough ground takes %.2f ms%n", (System.nanoTime() - from) / 200e6);
        long wide = System.nanoTime();
        for (int i = 0; i < 200; i++) WayPlan.of(ravine, none, 0, -40, 200, -40);
        System.out.printf("one with a ravine across it %.2f ms%n", (System.nanoTime() - wide) / 200e6);
    }

    private static void headway() {
        Headway walks = new Headway(), stands = new Headway(), paces = new Headway(), behind = new Headway(), waits = new Headway();
        boolean moved = true;
        int stood = 0, paced = 0;
        for (int i = 1; i <= 400; i++) {
            moved &= walks.look(i * 1.5, 0, 1000, 0) == 0 && behind.look(i * 1.5, 0, i * 1.5 + 24, 0) == 0;
            if (stands.look(0, 0, 100, 0) > 0 && stood == 0) stood = i;
            if (paces.look(i % 4 < 2 ? 0 : 2, 0, 100, 0) > 0 && paced == 0) paced = i;
        }
        check("one who walks is not stuck, towards a place or after something that moves", moved);
        check("one who stands still is after 6 seconds, and one who paces after half a minute", stood > 10 && stood < 15 && paced > 55 && paced < 65);
        for (int i = 0; i < 30; i++) waits.look(0, 0, 100, 0);
        waits.reset();
        check("one who has been helped along begins anew", waits.look(0, 0, 100, 0) == 0);
    }

    private static void leaders() {
        var fallen = new dev.primordia.core.civ.roam.Leader(java.util.UUID.randomUUID(), java.util.UUID.randomUUID(), "Dreeg", 77, 0, dev.primordia.core.civ.rival.RivalTrait.MARTIAL, 0, false);
        check("a leader whose party is broken goes down, and one whose party lost nobody doesn't", LeaderRules.down(20, 3, true, 0.99) && !LeaderRules.down(20, 20, false, 0));
        check("otherwise by the share of their own who fell, squared", LeaderRules.down(20, 10, false, 0.24) && !LeaderRules.down(20, 10, false, 0.25) && LeaderRules.down(10, 3, false, 0.48) && !LeaderRules.down(10, 3, false, 0.5));
        check("one who goes down dies between 1.3 and 1.8 times in 100, the greater the city the seldomer", Math.abs(LeaderRules.dies(5) - 0.0131) < 0.0005 && Math.abs(LeaderRules.dies(1) - 0.0178) < 0.0005);
        check("towns keep seven tenths of what they thought, good and bad", LeaderRules.carried(50) == 35 && LeaderRules.carried(-40) == -28 && LeaderRules.carried(0) == 0);
        var kin = LeaderRules.heir(fallen, java.util.UUID.randomUUID(), "Marn", 5, 12, 0.5, 0.9);
        check("an heir of the family keeps the temperament and carries the look of the one before", kin.family() && kin.parentSeed() == 77 && kin.trait() == fallen.trait() && kin.since() == 12 && !kin.id().equals(fallen.id()) && kin.city().equals(fallen.city()));
        boolean own = true;
        for (double t = 0; t < 1; t += 0.05) {
            var other = LeaderRules.heir(fallen, java.util.UUID.randomUUID(), "Osk", 5, 12, 0.8, t);
            own &= !other.family() && other.trait() != fallen.trait() && other.trait() != dev.primordia.core.civ.rival.RivalTrait.HERMIT;
        }
        check("one who isn't kin brings a temperament of their own, never a hermit's", own);
        var city = java.util.UUID.randomUUID();
        check("a city's first leader looks as its id always made them", LeaderRules.firstSeed(city) == (city.getMostSignificantBits() ^ city.getLeastSignificantBits()));
    }

    private static void war() {
        check("a lord goes for an enemy lord they would dare to fight, and not for one they wouldn't", RoamRules.huntLord(30, 12, 0.2, 0, 1) > 0 && RoamRules.huntLord(12, 30, 0.2, 0, 1) == 0 && RoamRules.huntLord(20, 19, 0.2, 0, 1) == 0);
        check("more for the weaker enemy, and no more past half again as strong", RoamRules.huntLord(30, 25, 0.2, 0, 1) < RoamRules.huntLord(30, 20, 0.2, 0, 1) && RoamRules.huntLord(30, 20, 0.2, 0, 1) == RoamRules.huntLord(60, 20, 0.2, 0, 1));
        check("a slower lord tries half as hard, and nobody chases for ever", Math.abs(RoamRules.huntLord(30, 12, 0.2, 0, 0) - RoamRules.huntLord(30, 12, 0.2, 0, 1) / 2) < 1e-9 && RoamRules.huntLord(30, 12, 0.2, RoamRules.CHASE + 1, 1) == 0);
        check("a city is raided with three quarters of what stands there, not with less", RoamRules.raid(15, 20, 0.5) > 0 && RoamRules.raid(14, 20, 0.5) == 0 && RoamRules.raid(10, 0, 0.5) > 0);
        check("a tribe is raided from five gaps off at most, and never without food", RoamRules.raidTribe(20, 5, RoamRules.far(1900, 400), 1, false) > 0 && RoamRules.raidTribe(20, 5, RoamRules.far(2100, 400), 1, false) == 0 && RoamRules.raidTribe(20, 5, 0.5, 0, false) == 0);
        check("one who is at it stays at it", RoamRules.raidTribe(20, 5, 0.5, 1, true) > RoamRules.raidTribe(20, 5, 0.5, 1, false));
        check("a tribe is helped for less than a city, and not once it is over", RoamRules.defendTribe(100, 0.5, 4, 6000, 1) < RoamRules.defend(100, 0.5, 4, 6000, false, 1) && RoamRules.defendTribe(1000, 0.5, 4, 1200, 1) == 0);
        check("an empty city is worth more than a held one, and a near one more than a far one", RoamRules.raid(20, 5, 0.5) > RoamRules.raid(20, 20, 0.5) && RoamRules.raid(20, 5, 0.2) > RoamRules.raid(20, 5, 1));
        check("a lord runs from one who would dare to fight them, and from no other", RoamRules.runs(12, 30) && !RoamRules.runs(30, 12) && !RoamRules.runs(20, 20));
    }

    private static void numbers() {
        check("a village's lord has 30 troops, a great city's ruler 120, and nobody more", RoamRules.troops(1, false) == 30 && RoamRules.troops(5, true) == 120 && RoamRules.troops(9, true) == 120);
        for (int level = 1; level <= 5; level++)
            for (int n = RoamRules.LEAST; n <= RoamRules.FULL; n++) {
                int[] t = RoamRules.tiers(n, level);
                int sum = 0;
                boolean falls = true;
                for (int i = 0; i < t.length; i++) {
                    sum += t[i];
                    falls &= t[i] >= 0 && (i == 0 || t[i] <= t[0]);
                }
                if (sum != n || !falls || t.length != level) check(n + " troops of a level " + level + " city are all there, most of the lowest tier", false);
            }
        boolean sizes = true;
        for (long seed = -50; seed < 50; seed++) sizes &= RoamRules.band(seed) >= RoamRules.BAND_LEAST && RoamRules.band(seed) <= RoamRules.BAND_MOST;
        check("robbers come 4 to 8 strong", sizes);
        List<Roamer> out = new ArrayList<>();
        for (int i = 0; i < RoamRules.EACH; i++) out.add(party(Roamer.Kind.LORD, HOME, Goal.PATROL));
        check("a ruler with the usual cities has all their lords out, and nobody has more than twelve", !RoamRules.room(out, Roamer.Kind.LORD, List.of(HOME, SISTER)) && RoamRules.room(out, Roamer.Kind.LORD, List.of(new UUID(5, 5))));
        for (int i = 0; i < 2; i++) out.add(party(Roamer.Kind.BAND, HOME, Goal.LURK));
        check("and two bands", !RoamRules.room(out, Roamer.Kind.BAND, List.of()));
        while (out.size() < RoamRules.MOST) out.add(party(Roamer.Kind.LORD, new UUID(7, out.size()), Goal.PATROL));
        check("so many parties in a world, whoever they are", !RoamRules.room(out, Roamer.Kind.LORD, List.of(new UUID(8, 8))));
    }

    private static Roamer party(Roamer.Kind kind, UUID city, Goal goal) {
        return new Roamer(UUID.randomUUID(), kind, city, "", Roster.NONE, new Roamer.Purpose(goal, city, 0, 0, 0), "minecraft:overworld", 0, 0, 0, 0, 3, 0, 0, 0, Optional.empty());
    }

    private static Goal does(List<Want> wants) {
        return RoamRules.best(wants, Optional.empty()).map(Want::goal).orElse(null);
    }

    /** A lord 200 blocks from home with a road to patrol, and whatever else is asked of them. */
    private static List<Want> lord(int food, int troops, long daysOut, Want... more) {
        List<Want> wants = new ArrayList<>(List.of(more));
        wants.add(new Want(Goal.SUPPLY, HOME, 0, 0, RoamRules.supply(food, 200)));
        wants.add(new Want(Goal.RECRUIT, HOME, 0, 0, RoamRules.recruit(troops, 24, 200)));
        wants.add(new Want(Goal.HOME, HOME, 0, 0, RoamRules.home(daysOut, troops / 24.0)));
        wants.add(new Want(Goal.PATROL, SISTER, 400, 0, RoamRules.patrol(200, 1, Long.MAX_VALUE, 0, 0)));
        return wants;
    }

    private static void needsComeFirst() {
        check("fed, at full strength and newly out, a lord keeps a road", does(lord(3, 24, 0)) == Goal.PATROL);
        check("with one dawn of food left they go for more", does(lord(1, 24, 0)) == Goal.SUPPLY);
        check("with half their troops gone, or a third, they go for new ones, and with a few gone they keep a road", does(lord(3, 11, 0)) == Goal.RECRUIT && does(lord(3, 16, 0)) == Goal.RECRUIT && does(lord(3, 20, 0)) == Goal.PATROL);
        check("hunger comes before troops", does(lord(0, 5, 0)) == Goal.SUPPLY);
        check("no lord goes home after a few days, only after a month", does(lord(3, 24, RoamRules.TOUR - 1)) == Goal.PATROL && does(lord(3, 24, RoamRules.TOUR)) == Goal.HOME);
        check("one worn down hires where they can, and goes home where nobody is left to hire", does(lord(3, 5, 0)) == Goal.RECRUIT && RoamRules.home(0, 0.2) > RoamRules.recruit(5, 24, 900) && RoamRules.home(0, 0.5) == 0);
        check("but not hungry: they eat on the way", does(lord(0, 24, RoamRules.TOUR)) == Goal.SUPPLY);
        check("nothing is worth more for being far away", RoamRules.near(0) == 1 && RoamRules.near(300) == 0.5 && RoamRules.near(900) < RoamRules.near(600));
    }

    private static void threats() {
        Want raid = new Want(Goal.DEFEND, SISTER, 0, 0, RoamRules.defend(400, 400, 4.3, 3000, false, 2));
        check("raiders coming to a city of their ruler's call a lord there", does(lord(3, 24, 0, raid)) == Goal.DEFEND);
        check("even one who has lost some troops, but not one with half of them gone or one who starves", does(lord(3, 13, 0, raid)) == Goal.DEFEND && does(lord(3, 11, 0, raid)) == Goal.RECRUIT && does(lord(0, 24, 0, raid)) == Goal.SUPPLY);
        check("a lord who can't be there in time doesn't try", RoamRules.defend(300, 300, 4.3, 600, false, 2) == 0 && RoamRules.defend(120, 120, 4.3, 600, false, 2) > 0);
        check("the ruler's own city comes first", RoamRules.defend(300, 300, 4.3, 3000, true, 2) > RoamRules.defend(300, 300, 4.3, 3000, false, 2));
        Want robbers = new Want(Goal.HUNT, BAND, 0, 0, RoamRules.hunt(24, 6, 250, 100, 0, 1));
        check("robbers somebody saw are gone after", does(lord(3, 24, 0, robbers)) == Goal.HUNT);
        check("raiders come before robbers", does(lord(3, 24, 0, robbers, raid)) == Goal.DEFEND);
        check("a lord too weak for them leaves robbers be", RoamRules.hunt(8, 6, 100, 0, 0, 1) == 0 && RoamRules.hunt(9, 6, 100, 0, 0, 1) > 0);
        check("nobody looks for robbers a day after they were seen, or chases them for ever", RoamRules.hunt(24, 6, 100, RoamRules.FRESH + 1, 0, 1) == 0 && RoamRules.hunt(24, 6, 100, 0, RoamRules.CHASE + 1, 1) == 0);
        Want traders = new Want(Goal.ESCORT, HOME, 0, 0, RoamRules.escort(150, 1000));
        check("traders on a road that had trouble are guarded", does(lord(3, 24, 0, traders)) == Goal.ESCORT);
        check("on a quiet road they go alone", RoamRules.escort(150, RoamRules.TROUBLED + 1) == 0 && RoamRules.escort(150, Long.MAX_VALUE) == 0);
        check("robbers in sight come before the traders", does(lord(3, 24, 0, traders, robbers)) == Goal.HUNT);
    }

    private static void patrols() {
        check("a road nobody walked for days comes before one walked today", RoamRules.patrol(300, 4, Long.MAX_VALUE, 0, 0) > RoamRules.patrol(0, 0, Long.MAX_VALUE, 0, 0));
        check("and a troubled road before a quiet one", RoamRules.patrol(100, 1, 500, 0, 0) > RoamRules.patrol(100, 1, Long.MAX_VALUE, 0, 0));
        check("a road another lord walks already counts for half, so lords spread out", RoamRules.patrol(100, 1, Long.MAX_VALUE, 0, 1) == RoamRules.patrol(100, 1, Long.MAX_VALUE, 0, 0) / 2);
        check("a lord slower than robbers run goes after them less, never under half, and one as fast or faster goes as ever",
                RoamRules.hunt(24, 6, 100, 0, 0, 0.8) < RoamRules.hunt(24, 6, 100, 0, 0, 1) && RoamRules.hunt(24, 6, 100, 0, 0, 0.1) >= RoamRules.hunt(24, 6, 100, 0, 0, 1) / 2 && RoamRules.hunt(24, 6, 100, 0, 0, 1.4) == RoamRules.hunt(24, 6, 100, 0, 0, 1));
        check("no lord walks past robbers in sight: at 64 blocks they come before a patrol under way on a troubled road unwalked for days",
                RoamRules.hunt(24, 6, 64, 0, 0, 0.9) > RoamRules.patrol(0, 4, 0, 0, 0) * RoamRules.KEEPS && RoamRules.hunt(24, 6, 64, 0, 0, 1) < RoamRules.supply(0, 150) * RoamRules.KEEPS);
        check("a thin party thinks twice about defending: half as strong as the raiders, it counts a quarter of what a lord twice as strong does",
                RoamRules.defend(100, 100, 4.3, 3000, false, 0.5) == RoamRules.defend(100, 100, 4.3, 3000, false, 2) / 4 && RoamRules.defend(100, 100, 4.3, 3000, false, 5) == RoamRules.defend(100, 100, 4.3, 3000, false, 2));
        check("two too weak to help alone are enough together, and a third stays away once two are nearer",
                RoamRules.helps(6, 6, 0, 10) > RoamRules.helps(6, 0, 0, 10) && RoamRules.helps(6, 12, 6, 10) > 1 && RoamRules.helps(6, 12, 12, 10) == 0 && RoamRules.helps(30, 0, 0, 10) == 3);
        check("distance is weighed against the usual gap between cities: next door is as near on a wide map as on a small one",
                RoamRules.gap(List.of(new double[]{0, 0}, new double[]{600, 0}, new double[]{600, 900})) == 700 && RoamRules.far(700, 700) == RoamRules.HALVES && RoamRules.near(RoamRules.far(1000, 1000)) == 0.5
                        && RoamRules.gap(List.of(new double[]{0, 0})) == RoamRules.HALVES && RoamRules.gap(List.of(new double[]{0, 0}, new double[]{9000, 0})) == RoamRules.GAP_MOST);
        check("a friend close by counts whole in a fight, one further off for less, and none beyond three times the reach",
                RoamRules.beside(RoamRules.CATCH) == 1 && RoamRules.beside(2 * RoamRules.CATCH) == 0.5 && RoamRules.beside(3 * RoamRules.CATCH) == 0);
        check("a patrol is always worth something, so no lord is ever without a reason", RoamRules.patrol(RoamRules.REACH, 0, Long.MAX_VALUE, 0, 0) > 0);
        // What a party is about counts for more, so it doesn't turn round at every look.
        Want a = new Want(Goal.PATROL, HOME, 0, 0, 1.0), b = new Want(Goal.PATROL, SISTER, 0, 0, 1.2);
        check("a lord keeps to what they are about unless something is clearly better", RoamRules.best(List.of(a, b), Optional.of(new Roamer.Purpose(Goal.PATROL, HOME, 0, 0, 0))).orElseThrow() == a
                && RoamRules.best(List.of(a, b), Optional.empty()).orElseThrow() == b
                && RoamRules.best(List.of(a, new Want(Goal.PATROL, SISTER, 0, 0, 1.4)), Optional.of(new Roamer.Purpose(Goal.PATROL, HOME, 0, 0, 0))).orElseThrow() != a);
        check("of two things as good, always the same one", RoamRules.best(List.of(a, new Want(Goal.PATROL, SISTER, 0, 0, 1.0)), Optional.empty()).equals(RoamRules.best(List.of(new Want(Goal.PATROL, SISTER, 0, 0, 1.0), a), Optional.empty())));
        check("with nothing worth doing there is nothing to do", RoamRules.best(List.of(new Want(Goal.HOME, HOME, 0, 0, 0)), Optional.empty()).isEmpty());
    }

    private static void robbers() {
        double none = Double.MAX_VALUE;
        check("robbers wait by their road", RoamRules.band(false, none, none) == Goal.LURK);
        check("go for traders they see", RoamRules.band(false, none, 0) == Goal.AMBUSH);
        check("carry home what they took", RoamRules.band(true, none, 0) == Goal.CARRY);
        check("and run from a lord, whatever they were about", RoamRules.band(true, RoamRules.SEES, 0) == Goal.FLEE && RoamRules.band(false, RoamRules.SEES + 1, none) == Goal.LURK);
        RouteLine road = new RouteLine(RouteLine.straight(new RouteLine.Point(0, 0), new RouteLine.Point(600, 0)));
        boolean beside = true;
        for (double roll = 0; roll <= 1; roll += 0.1) {
            double[] h = RoamRules.hideout(road, roll);
            beside &= h[0] >= 199 && h[0] <= 401 && Math.abs(Math.abs(h[1]) - RoamRules.BESIDE) < 1.5;
        }
        check("they hide beside the middle third of a road", beside);
    }

    /** A city taken by force and left to live so, day after day: the first day it would rise, or -1 if it settles. */
    private static int rises(CityUnrest.City c, double mood) {
        for (int day = 1; day <= 90; day++) if ((c = CityUnrest.dawn(c, mood, day)).ready()) return day;
        return -1;
    }

    private static void unrest() {
        UUID by = new UUID(1, 1), home = new UUID(2, 2);
        CityUnrest.City own = CityUnrest.own(by), taken = CityUnrest.taken(Optional.empty(), Optional.of(home), false, by, HeldRules.Spoils.PILLAGE, 0);
        double[] start = java.util.Arrays.stream(HeldRules.Spoils.values()).mapToDouble(CityUnrest::start).toArray();
        check("a spared city stands by its ruler longest, a wrecked one is restless at once but doesn't rise yet", start[0] > start[1] && start[1] > start[2]
                && own.loyalty() >= start[0] && taken.loyalty() == start[1] && start[1] > CityUnrest.RESTLESS && start[2] <= CityUnrest.RESTLESS && start[2] > CityUnrest.RISES);
        check("a conquered city resents it, and less each day", taken.resents(0) == 1 && taken.resents(15) == 0.5 && taken.resents(CityUnrest.SETTLED) == 0 && own.resents(0) == 0);
        check("one that lives well settles", rises(taken, 60) == -1 && rises(taken, 55) == -1);
        check("one that lives badly is ready to within a week", rises(taken, 40) >= 4 && rises(taken, 40) <= 7 && rises(taken, 20) < rises(taken, 40));
        for (var how : HeldRules.Spoils.values()) {
            int day = rises(CityUnrest.taken(Optional.empty(), Optional.of(home), false, by, how, 0), 40);
            check("among people who live badly a spared city never rises, and a wrecked one first: " + how + " " + day, how == HeldRules.Spoils.MERCY ? day == -1 : how == HeldRules.Spoils.DEVASTATE ? day == 5 : day == 7);
        }
        check("one of the ruler's own only in misery, and later", rises(own, 40) == -1 && rises(own, 30) == -1 && rises(own, 10) > rises(taken, 10));
        CityUnrest.City c = taken;
        for (int day = 1; day <= CityUnrest.SETTLED; day++) c = CityUnrest.dawn(c, 60, day);
        check("after a month it is theirs", c.since() < 0 && c.home().isEmpty() && !c.restless());
        check("taken again before that, it still knows its home", CityUnrest.taken(Optional.of(taken), Optional.of(by), true, new UUID(3, 3), HeldRules.Spoils.PILLAGE, 5).home().equals(Optional.of(home)));
        check("and is glad to be back", CityUnrest.taken(Optional.of(taken), Optional.of(by), false, home, HeldRules.Spoils.PILLAGE, 5).equals(CityUnrest.own(home)));
        CityUnrest.City towns = CityUnrest.taken(Optional.empty(), Optional.of(home), true, by, HeldRules.Spoils.PILLAGE, 0);
        check("it knows that it was a town's, until it settles", towns.town() && CityUnrest.dawn(towns, 60, 5).town() && !CityUnrest.dawn(towns, 60, CityUnrest.SETTLED).town() && CityUnrest.taken(Optional.of(towns), Optional.of(by), false, new UUID(3, 3), HeldRules.Spoils.PILLAGE, 5).town());
        check("a month after it rose it may again", !new CityUnrest.Rose(3, by, Optional.empty(), false).over(32) && new CityUnrest.Rose(3, by, Optional.empty(), false).over(33));
        CityUnrest.City angry = new CityUnrest.City(10, by, Optional.empty(), false, -1);
        check("it rises some day, unless it is kept", CityUnrest.rises(angry, false, 0.1) && !CityUnrest.rises(angry, false, 0.9) && !CityUnrest.rises(angry, true, 0) && !CityUnrest.rises(own, false, 0));
        clans();
    }

    private static void clans() {
        // Families of lords (docs/clans.md).
        UUID one = new UUID(1, 1), two = new UUID(1, 2), city = new UUID(2, 1);
        check("a lord goes on for a side that still has a city, and can feed one more", ClanRules.goesOn(1, 0, false) && !ClanRules.goesOn(0, 0, false) && !ClanRules.goesOn(4, ClanRules.STAGE, false)
                && ClanRules.goesOn(4, ClanRules.STAGE, true) && !ClanRules.goesOn(4, ClanRules.CONQUEST, true));
        Clan small = new Clan(new UUID(3, 1), one, Optional.of(city), 1, 5), great = new Clan(new UUID(3, 2), one, Optional.empty(), 4, 9), older = new Clan(new UUID(3, 3), one, Optional.empty(), 4, 2);
        check("a city goes back to the family that had it", ClanRules.gets(List.of(great, small, older), city).equals(Optional.of(small)));
        check("else to the greatest, and of two to the one that waits longer", ClanRules.gets(List.of(great, small, older), two).equals(Optional.of(older)) && ClanRules.gets(List.of(), two).isEmpty());
        check("a family whose side is gone goes to the smallest", ClanRules.takesIn(Map.of(one, 3, two, 2, city, 0)).equals(Optional.of(two)) && ClanRules.takesIn(Map.of()).isEmpty());
        check("which it serves from then", great.serving(two).side().equals(two) && great.serving(two).id().equals(great.id()));
        check("a side of one city has no family without one, any other on the map one", ClanRules.due(1, 8, false) == 0 && ClanRules.due(5, 8, false) == 1);
        check("in the conquest some twenty in all, the big sides more and none past what it feeds", ClanRules.due(1, 53, true) == 0 && ClanRules.due(4, 53, true) == 2 && ClanRules.due(8, 53, true) == 3
                && ClanRules.due(30, 53, true) == ClanRules.CONQUEST);
        // Renown and sway, by the battles worked through in the notes.
        for (int level = 1; level <= 5; level++) check("a lord begins with the renown of their city's level " + level, ClanRules.tier(ClanRules.begins(level)) == level);
        check("tiers", ClanRules.tier(0) == 0 && ClanRules.tier(49.9) == 0 && ClanRules.tier(6150) == 6 && ClanRules.tier(1e9) == 6);
        double even = ClanRules.renown(ClanRules.Fight.FIELD, 60, 60), hard = ClanRules.renown(ClanRules.Fight.FIELD, 60, 30);
        check("a harder fight is worth more, and a wall more than a field", hard > even * 1.3 && ClanRules.renown(ClanRules.Fight.ASSAULT, 60, 60) > ClanRules.renown(ClanRules.Fight.CAMP, 60, 60)
                && ClanRules.renown(ClanRules.Fight.CAMP, 60, 60) > even && ClanRules.renown(ClanRules.Fight.FIELD, 0, 60) == 0);
        check("no odds are worth more than ten to one", ClanRules.renown(ClanRules.Fight.FIELD, 100, 10) == ClanRules.renown(ClanRules.Fight.FIELD, 100, 1));
        check("sway for an even fight of sixty", Math.abs(ClanRules.sway(60, 60) - 0.6 * Math.pow(60, 0.75)) < 1e-9 && ClanRules.sway(0, 5) == 0);
        int near = ClanRules.calls(60, 1, 0, 0.5), far = ClanRules.calls(60, 1, 1, 0.5), worn = ClanRules.calls(60, 0.6, 0, 0.5), big = ClanRules.calls(160, 1, 0, 0.5);
        check("calling one costs more from afar, worn down or with many troops: " + near + " " + far + " " + worn + " " + big, near > 0 && far > near && worn > near && big > near);
        check("nobody gathers with less than an army costs, and all begin with enough", ClanRules.begins(0.0) >= ClanRules.NEEDS && 3 * near < ClanRules.NEEDS);
        check("holding an army costs a quarter of calling it", ClanRules.holds(80, 0) == 20 && ClanRules.holds(80, 100) == 0);
        check("which nobody pays who can't", ClanRules.pays(5, 5, true) == 0 && ClanRules.pays(-3, 0, true) == 0 && ClanRules.pays(400, 4, true) == 1 && ClanRules.pays(16, 4, false) == 0.5);
        votes();
        var poor = new dev.primordia.core.civ.clan.Standing(10, 20).plus(5, -50);
        check("renown is never lost, sway may fall below nothing", poor.renown() == 15 && poor.sway() == -30 && new dev.primordia.core.civ.clan.Standing(-4, 9999).equals(new dev.primordia.core.civ.clan.Standing(0, dev.primordia.core.civ.clan.Standing.MOST)));
    }

    /** Who gets a place that a side took. */
    private static void votes() {
        UUID a = new UUID(5, 1), b = new UUID(5, 2), c = new UUID(5, 3), d = new UUID(5, 4), king = new UUID(5, 9);
        var due = new VoteRules.Vote(a, king, b, 4);
        check("a vote is held the day after", !due.due(4) && due.due(5) && due.renamed(b, c).took().equals(c) && due.renamed(a, c).equals(due));
        check("three stand, the best claim first", VoteRules.stand(List.of(new VoteRules.Stand(a, 1), new VoteRules.Stand(b, 5), new VoteRules.Stand(c, 3), new VoteRules.Stand(d, 2))).stream().map(VoteRules.Stand::family).toList().equals(List.of(b, c, d)));
        check("on a side of many nobody holds more than a third", VoteRules.may(1, 6) && !VoteRules.may(2, 6) && VoteRules.may(2, 9) && VoteRules.may(4, 5));
        List<VoteRules.Stand> stand = List.of(new VoteRules.Stand(a, 10), new VoteRules.Stand(b, 9));
        var rich = new VoteRules.Voter(king, 500, Map.of());
        var plain = VoteRules.hold(stand, List.of(new VoteRules.Voter(c, 500, Map.of()), new VoteRules.Voter(d, 10, Map.of(b, 2.0))), rich);
        check("a close one is backed for 20, and whoever can't pay has no vote: " + plain, plain.winner().equals(a) && plain.paid().equals(Map.of(c, 20.0)) && !plain.overruled());
        var liked = VoteRules.hold(stand, List.of(new VoteRules.Voter(c, 500, Map.of(b, 2.0))), rich);
        check("liking counts, and more of it is worth more: " + liked, liked.winner().equals(b) && liked.best().equals(a) && liked.paid().equals(Map.of(c, 100.0)));
        check("nobody gives more than the least vote if it leaves them too little for an army", VoteRules.hold(stand, List.of(new VoteRules.Voter(c, 170, Map.of(b, 2.0))), rich).paid().equals(Map.of(c, 60.0))
                && VoteRules.hold(stand, List.of(new VoteRules.Voter(c, 150, Map.of(b, 2.0))), rich).paid().equals(Map.of(c, 20.0)));
        var against = VoteRules.hold(stand, List.of(new VoteRules.Voter(c, 500, Map.of(b, 2.0))), new VoteRules.Voter(king, 500, Map.of(a, 2.0)));
        check("a ruler who thinks much more of another goes against it, and pays: " + against, against.winner().equals(a) && against.overruled() && against.paid().get(king) == 3 * VoteRules.POINT);
        check("but not without the sway for it", !VoteRules.hold(stand, List.of(new VoteRules.Voter(c, 500, Map.of(b, 2.0))), new VoteRules.Voter(king, 50, Map.of(a, 2.0))).overruled());
        check("with one who may there is no vote", VoteRules.hold(stand.subList(0, 1), List.of(new VoteRules.Voter(c, 500, Map.of())), rich).equals(new VoteRules.Result(a, a, a, Map.of())));
        // Who rules, once a ruler is dead.
        Map<UUID, Double> power = Map.of(king, 20.0, a, 60.0, b, 40.0, c, 21.0, d, 30.0);
        List<VoteRules.Voter> lords = new java.util.ArrayList<>();
        for (UUID v : power.keySet()) lords.add(new VoteRules.Voter(v, 200, Map.of(king, 0.5)));
        var next = VoteRules.crown(power, king, lords);
        check("a weak family that ruled doesn't stand, and the strongest wins: " + next, next.winner().equals(a) && !next.overruled() && next.paid().values().stream().allMatch(x -> x == 20 || x == 60));
        var stays = VoteRules.crown(Map.of(king, 55.0, a, 60.0, b, 20.0), king, List.of(new VoteRules.Voter(b, 300, Map.of(king, 1.0)), new VoteRules.Voter(c, 300, Map.of(king, 1.0)), new VoteRules.Voter(a, 0, Map.of())));
        check("nearly as strong, the family that ruled goes on: " + stays, stays.winner().equals(king) && stays.best().equals(a));
        check("without any votes too", VoteRules.crown(Map.of(king, 50.0, a, 60.0), king, List.of()).winner().equals(king) && VoteRules.crown(Map.of(a, 1.0, b, 2.0), king, List.of()).winner().equals(b));
        check("with one city left it rules", VoteRules.crown(Map.of(a, 1.0), king, lords).equals(new VoteRules.Result(a, a, a, Map.of())));
        check("the vote on that is told by its place", new VoteRules.Vote(a, a, b, 1).crown() && !due.crown());
        java.util.Random luck = new java.util.Random(5);
        int agree = 0, n = 2000;
        for (int i = 0; i < n; i++) {
            List<VoteRules.Stand> three = VoteRules.stand(List.of(new VoteRules.Stand(a, 1 + luck.nextDouble()), new VoteRules.Stand(b, 1 + luck.nextDouble()), new VoteRules.Stand(c, 1 + luck.nextDouble())));
            List<VoteRules.Voter> who = new java.util.ArrayList<>();
            for (UUID v : List.of(a, b, c, d, new UUID(6, 1), new UUID(6, 2))) {
                Map<UUID, Double> likes = new java.util.HashMap<>();
                for (UUID o : List.of(a, b, c)) likes.put(o, VoteRules.likes(luck.nextInt(6) == 0, luck.nextDouble()));
                who.add(new VoteRules.Voter(v, 40 + luck.nextInt(200), likes));
            }
            VoteRules.Result r = VoteRules.hold(three, who, rich);
            if (r.most().equals(r.best())) agree++;
        }
        check("most votes agree with the best claim, and not all: " + agree + " of " + n, agree > n * 0.6 && agree < n);
    }

    private static void deserters() {
        check("nobody runs from a small fight", Deserters.bands(Deserters.LOST - 1, true, 9, Deserters.FULL).isEmpty() && Deserters.bands(Deserters.LOST, true, 9, Deserters.FULL).equals(List.of(7)));
        check("a big one leaves two bands, and three where armies met", Deserters.bands(200, false, 9, Deserters.FULL).equals(List.of(12, 12)) && Deserters.bands(200, true, 9, Deserters.FULL).equals(List.of(12, 12, 12)));
        check("and never more than there is room for", Deserters.bands(200, true, 1, Deserters.FULL).size() == 1 && Deserters.bands(200, true, 0, Deserters.FULL).isEmpty() && Deserters.bands(200, true, -1, Deserters.FULL).isEmpty());
        for (int lost = Deserters.LOST; lost < 300; lost++) {
            var bands = Deserters.bands(lost, true, 9, Deserters.FULL);
            check("at most half of the lost have run", bands.stream().mapToInt(n -> n).sum() * 2 <= lost && bands.stream().allMatch(n -> n >= Deserters.LEAST && n <= Deserters.FULL));
        }
        var one = dev.primordia.core.civ.war.Squad.trained(new UUID(1, 1), dev.primordia.core.civ.war.Squad.Rank.LEVY, Optional.empty(), 20, HOME, new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SPECIES, HOME));
        var two = dev.primordia.core.civ.war.Squad.trained(new UUID(1, 2), dev.primordia.core.civ.war.Squad.Rank.VETERAN, Optional.empty(), 10, HOME, one.home());
        Roster before = new Roster(List.of(one, two)), after = new Roster(List.of(one.withSize(5)));
        var gone = Deserters.gone(before, after);
        check("whom a roster has lost", gone.stream().mapToInt(dev.primordia.core.civ.war.Squad::size).sum() == 25 && gone.stream().filter(s -> s.rank() == two.rank()).findFirst().orElseThrow().size() == 10 && Deserters.gone(before, before).isEmpty());
        Roster band = Deserters.band(gone, 12, new java.util.Random(4)::nextInt);
        check("they are still the troops they were, and stacks of their own", band.size() == 12 && band.stacks().size() == 2 && band.stacks().stream().noneMatch(s -> before.stack(s.id()).isPresent()));
        check("no more than there are", Deserters.band(gone, 99, n -> 0).size() == 25);
        check("fewer in a band before a conquest", Deserters.early(RoamRules.STAGE) && !Deserters.early(RoamRules.CONQUEST) && Deserters.bands(200, false, 9, Deserters.FULL_EARLY).equals(List.of(8, 8)));
        Roster mixed = Deserters.band(List.of(two, one.withSize(4)), 14, n -> 0), young = Deserters.early(mixed);
        check("and none that a new town's few couldn't stand against: the best trained are left out first", mixed.strength(0) > Deserters.WORTH_EARLY && young.strength(0) <= Deserters.WORTH_EARLY && young.strength(0) > 6
                && young.stacks().stream().filter(s -> s.rank() == one.rank()).mapToInt(dev.primordia.core.civ.war.Squad::size).sum() == 4 && Deserters.early(new Roster(List.of(one.withSize(8)))).size() == 8);
        check("few at once", Deserters.room(RoamRules.STAGE) == 1 && Deserters.room(RoamRules.CONQUEST) == 3);
        var run = new Roamer(BAND, Roamer.Kind.DESERTERS, HOME, "", band, new Roamer.Purpose(Goal.LURK, HOME, 0, 0, 0), "", 0, 0, 0, 0, 0, 0, 0, 0, Optional.empty());
        check("they are robbers, and fewer others come while they are out", run.band() && RoamRules.room(List.of(run), Roamer.Kind.BAND, List.of()) && !RoamRules.room(List.of(run, run), Roamer.Kind.BAND, List.of())
                && !RoamRules.room(List.of(run), Roamer.Kind.DESERTERS, List.of()));
        check("but they keep no lord at home", RoamRules.room(java.util.Collections.nCopies(20, run), Roamer.Kind.LORD, List.of(HOME)));
    }

    private static void hideouts() {
        check("more stay at home the bigger the city they rob", HideoutRules.guards(1) == 8 && HideoutRules.guards(5) == 16 && HideoutRules.guards(9) == 16);
        for (int level = 1; level <= 5; level++) {
            int[] t = HideoutRules.tiers(level);
            check("and all of them are of some tier, none above Veteran", java.util.Arrays.stream(t).sum() == HideoutRules.guards(level) && t.length <= 3 && t[0] * 2 > HideoutRules.guards(level));
        }
        check("ten go in, the best first", HideoutRules.goIn(List.of(20, 4, 3), List.of(1, 3, 2)).equals(List.of(3, 4, 3)) && HideoutRules.goIn(List.of(2), List.of(1)).equals(List.of(2)));
        check("a chief alone is tougher, most of all at level 5", HideoutRules.aloneHealth(1) > 1 && HideoutRules.aloneBlow(1) > 1 && HideoutRules.aloneHealth(5) > HideoutRules.aloneHealth(4) && HideoutRules.aloneBlow(5) > HideoutRules.aloneBlow(4));
        check("a few come with the chief, never more than a third", HideoutRules.about(8) == 2 && HideoutRules.about(16) == 3 && HideoutRules.about(2) == 0);
        var h = new Hideout(HOME, HOME, new UUID(9, 9), "", 0, 0, "", 1, dev.primordia.core.civ.war.Roster.NONE, HOME, java.util.Map.of(), 8, java.util.Set.of());
        check("it holds so many crates and no more", h.stashed("a", 5).stashed("b", 20).stashed("a", 1).stash().equals(java.util.Map.of("a", 5, "b", HideoutRules.STASH - 5)));
        check("it is by a road either way", h.on(new UUID(9, 9), HOME) && h.on(HOME, new UUID(9, 9)) && !h.on(HOME, HOME));
    }

    private static void ways() {
        RouteLine road = new RouteLine(List.of(new RouteLine.Point(0, 0), new RouteLine.Point(200, 0), new RouteLine.Point(200, 200)));
        double[] on = Trails.next(List.of(road), 20, 0, 200, 200, RoamRules.AHEAD);
        check("a party keeps to the road, round its bend", on[0] > 20 && on[0] <= 60 && on[1] == 0);
        double[] bend = Trails.next(List.of(road), 195, 3, 200, 200, RoamRules.AHEAD);
        check("and turns where the road turns", bend[1] > 3 && Math.abs(bend[0] - 200) <= 6);
        double[] back = Trails.next(List.of(road), 200, 150, 0, 0, RoamRules.AHEAD);
        check("either way", back[0] == 200 && back[1] < 150);
        double[] off = Trails.next(List.of(road), 20, 10, 200, 200, RoamRules.AHEAD);
        check("from beside it, it comes back to it further on", off[1] == 0 && off[0] > 25);
        double[] wild = Trails.next(List.of(road), 20, 300, 400, 300, RoamRules.AHEAD);
        check("where no road serves it goes straight", wild[0] == 400 && wild[1] == 300);
        double[] end = Trails.next(List.of(road), 200, 190, 200, 200, RoamRules.AHEAD);
        check("the last stretch is straight to the place", end[0] == 200 && end[1] == 200);
        RouteLine first = new RouteLine(List.of(new RouteLine.Point(0, 30), new RouteLine.Point(200, 30), new RouteLine.Point(400, 30))), second = new RouteLine(List.of(new RouteLine.Point(420, 40), new RouteLine.Point(600, 40), new RouteLine.Point(800, 40)));
        double[] over = Trails.next(List.of(first, second), 400, 30, 800, 0, 24), out = Trails.next(List.of(first, second), 0, 0, 800, 0, 24);
        check("a road a little aside is taken, and at its end the next one", out[1] == 30 && over[1] == 40 && over[0] >= 420);
        double[] away = RoamRules.away(10, 0, 0, 0, 5);
        check("running is straight away from whoever comes", away[0] == 15 && away[1] == 0);
    }
}
