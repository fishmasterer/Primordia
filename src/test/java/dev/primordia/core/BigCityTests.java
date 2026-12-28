package dev.primordia.core;

import dev.primordia.core.civ.BigCityBuilder;
import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.CityGrid;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.CityShape;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.GreatHall;
import dev.primordia.core.civ.PlanTidy;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownForms;
import dev.primordia.core.civ.rival.CityGround;
import dev.primordia.core.civ.rival.CitySites;
import dev.primordia.core.civ.rival.CoastRules;
import dev.primordia.core.civ.rival.RivalActRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.rival.Rings;
import dev.primordia.core.civ.vehicle.AirRules;
import dev.primordia.core.civ.war.AssaultRules;
import dev.primordia.core.civ.war.EngineRules;
import dev.primordia.core.civ.war.SiegeLock;
import dev.primordia.core.civ.war.Walls;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/** Dependency-free checks for the plans of big rival cities. Run with {@code ./gradlew bigCityTests}. */
public final class BigCityTests {
    private static int passed, failed;
    private static final List<String> LANDS = List.of("", "desert", "snow", "taiga", "savanna", "jungle", "swamp");

    public static void main(String[] args) {
        shapes();
        rings();
        // Every look, every land and every shape at least twice, without building all 216.
        List<Runnable> cities = new ArrayList<>();
        for (CityShape shape : CityShape.values())
            for (CityKit.Look look : CityKit.Look.values()) {
                String land = LANDS.get((shape.ordinal() + look.ordinal()) % LANDS.size());
                cities.add(() -> city(shape, look, land, 7 + look.ordinal()));
            }
        cities.parallelStream().forEach(Runnable::run);
        cities.clear();
        for (CityShape shape : CityShape.values())
            for (CityKit.Look look : CityKit.Look.values())
                for (CitySize size : List.of(CitySize.VILLAGE, CitySize.TOWN))
                    cities.add(() -> stage(shape, look, LANDS.get((shape.ordinal() + look.ordinal() + 3) % LANDS.size()), 7 + look.ordinal(), size, (shape.ordinal() + look.ordinal()) % 4));
        for (CityShape shape : List.of(CityShape.HILL, CityShape.HARBOUR_FORT, CityShape.RIVER)) cities.add(() -> walled(shape));
        cities.parallelStream().forEach(Runnable::run);
        cities.clear();
        for (CityKit.Look look : CityKit.Look.values())
            for (String land : LANDS)
                for (CitySize size : List.of(CitySize.VILLAGE, CitySize.TOWN, CitySize.CITY, CitySize.CASTLE))
                    cities.add(() -> sound(size + " " + look + " in " + land, CityBuilder.build(kit(look, land), size, 11)));
        for (CityShape shape : CityShape.values())
            for (CityKit.Look look : List.of(CityKit.Look.BUILDER, CityKit.Look.MERCHANT, CityKit.Look.MARTIAL))
                cities.add(() -> {
                    String land = LANDS.get((shape.ordinal() * 2 + look.ordinal()) % LANDS.size());
                    CitySize size = shape.ordinal() % 2 == 0 ? CitySize.CITY : CitySize.TOWN;
                    sound(shape + " " + look + " in " + land + " as a " + size, BigCityBuilder.build(CityGround.on(shape, 0), kit(look, land), 11, size));
                });
        for (CityKit.Look look : CityKit.Look.values()) for (String land : LANDS) cities.add(() -> castleHall(look, land));
        cities.parallelStream().forEach(Runnable::run);
        halls();
        corners();
        townForms();
        banks();
        same();
        square();
        ground();
        roadsAndSkies();
        sites();
        for (CityShape shape : CityShape.values()) for (int turn = 0; turn < 4; turn++) siege(shape, turn);
        System.out.println("Big city tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static boolean air(CityBuilder.Plan p, int x, int y, int z) {
        String b = p.get(x, y, z);
        return b == null || b.equals("air");
    }

    /** What a siege reckons with stands where the plan's blocks have it, however the plan is turned. */
    private static void siege(CityShape shape, int turn) {
        String name = shape + " turned " + turn + ": ";
        CityGround on = CityGround.on(shape, turn);
        CityKit kit = kit(CityKit.Look.MARTIAL, "");
        CityBuilder.Plan p = BigCityBuilder.build(on, kit, 9, CitySize.CITY);
        Walls w = Walls.of(on, CitySize.CITY);
        var gate = w.gates().getFirst();
        CityGround.Gate road = on.gates(CitySize.CITY).getFirst();
        int[] f = w.face(gate, 0), in = w.innerFace(gate, 0);
        check(name + "one gate, where the road comes in", w.gates().size() == 1 && Math.hypot(f[0] - road.dx(), f[1] - road.dz()) <= 2 && gate.dx == road.outX() && gate.dz == road.outZ());
        boolean open = true;
        for (int[] at : List.of(f, in)) for (int a = -CityGrid.AVENUE; a <= CityGrid.AVENUE; a++) {
            int x = at[0] + (gate.dx == 0 ? a : 0), z = at[1] + (gate.dz == 0 ? a : 0);
            open &= air(p, x, 1, z) || a == CityGrid.AVENUE || a == -CityGrid.AVENUE;
            open &= !air(p, x, 8, z) || !air(p, x, 6, z) || !air(p, x, 5, z);
        }
        check(name + "bars drop across both passages and under a lintel", open);
        for (int r : new int[] {w.ring, w.innerRing()}) {
            int[] winch = w.winch(gate, r), lever = w.lever(gate, r);
            check(name + "a winch and a lever at " + r, String.valueOf(p.get(winch[0], 1, winch[1])).contains("grindstone") && String.valueOf(p.get(lever[0], lever[2], lever[1])).contains("lever"));
        }
        for (Walls.Post at : w.posts()) {
            int up = w.perch(kit, at.gatehouse());
            check(name + "a floor to stand on at post " + at, air(p, at.dx(), up, at.dz()) && air(p, at.dx(), up + 1, at.dz()) && !air(p, at.dx(), up - 1, at.dz()));
        }
        check(name + "posts by the gate", w.posts().size() >= 4 && w.posts().getFirst().gatehouse());
        for (int side : new int[] {-1, 1}) {
            int[] b = w.breach(gate, side);
            boolean weak = true;
            int foot = 0;
            for (int a = -AssaultRules.BREACH_HALF; a <= AssaultRules.BREACH_HALF; a++) {
                int x = b[0] + (gate.dx == 0 ? a : 0), z = b[1] + (gate.dz == 0 ? a : 0);
                weak &= !air(p, x + gate.dx, 3, z + gate.dz) && !air(p, x + 2 * gate.dx, 3, z + 2 * gate.dz) && air(p, x - gate.dx, 1, z - gate.dz);
                if (w.ladderAt(x + 3 * gate.dx, z + 3 * gate.dz, true).isEmpty()) foot++;
            }
            check(name + "a breach goes through the wall and into the street", weak);
            check(name + "and a ladder can stand there", foot == 2 * AssaultRules.BREACH_HALF + 1);
        }
        check(name + "no ladder at the gate, nor round the back", w.ladderAt(f[0] + 3 * gate.dx, f[1] + 3 * gate.dz, true).isPresent()
                && w.ladderAt(f[0] - 60 * gate.dx, f[1] - 60 * gate.dz, true).isPresent());
        check(name + "a tower docks before the gate's wall", w.towerDocks(f[0] + 5 * gate.dx, f[1] + 5 * gate.dz).filter(gate::equals).isPresent()
                && w.towerDocks(f[0] + 12 * gate.dx, f[1] + 12 * gate.dz).isEmpty() && w.towerDocks(0, 0).isEmpty());
        int[] s = w.stand();
        boolean floor = true;
        for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) floor &= (air(p, s[0] + x, s[2] + 1, s[1] + z) || p.get(s[0] + x, s[2] + 1, s[1] + z).endsWith("_carpet")) && air(p, s[0] + x, s[2] + 2, s[1] + z) && !air(p, s[0] + x, s[2], s[1] + z);
        check(name + "the last stand has a floor, and a bell", floor && String.valueOf(p.get(s[0], s[2] + 8, s[1])).startsWith("bell"));
        CityShape.Rect box = on.bounds(CitySize.CITY);
        boolean sides = true, bars = true;
        for (int x = box.x0() - 6; x <= box.x1() + 6; x++) for (int z = box.z0() - 6; z <= box.z1() + 6; z++) {
            int[] at = CityGround.turned(x, z, -turn);
            boolean has = shape.has(at[0], at[1]);
            SiegeLock.Side side = SiegeLock.side(x, z, w);
            sides &= has ? side != SiegeLock.Side.OUTSIDE : side != SiegeLock.Side.INSIDE;
            if (has && w.barred(x, z)) bars &= shape.open() != CityShape.Edge.WALL;
        }
        check(name + "inside is inside, all over", sides && SiegeLock.side(0, 0, w) == SiegeLock.Side.INSIDE);
        check(name + "barred only where it has no wall", bars && !w.barred(f[0], f[1]));
        if (shape.open() == CityShape.Edge.QUAY) {
            int[] quay = CityGround.turned(shape.bounds().x0(), 0, turn);
            check(name + "its quay is barred", w.barred(quay[0], quay[1]));
        }
        var engines = EngineRules.places(w, RivalTrait.MARTIAL, true, f[0] + 30 * gate.dx, f[1] + 30 * gate.dz);
        check(name + "engines on the attacked side", engines.size() >= 5 && engines.stream().allMatch(e -> e.gate() == gate) && engines.stream().map(EngineRules.Place::key).distinct().count() == engines.size());
        for (CitySize size : List.of(CitySize.VILLAGE, CitySize.TOWN)) {
            Walls stage = Walls.of(on, size);
            check(name + "before it is a city it is a square", !stage.oneGate() && !stage.keep() && stage.gates().size() == 4 && stage.ring <= on.reach(size));
        }
        CityBuilder.Plan town = BigCityBuilder.build(on, kit, 9, CitySize.TOWN);
        Walls t = Walls.of(on, CitySize.TOWN);
        for (Walls.Post at : t.posts()) {
            int up = t.perch(kit, at.gatehouse());
            check(name + "a town's posts " + at, air(town, at.dx(), up, at.dz()) && !air(town, at.dx(), up - 1, at.dz()));
        }
        for (var g : t.gates()) check(name + "a town's winch " + g, String.valueOf(town.get(t.winch(g, t.ring)[0], 1, t.winch(g, t.ring)[1])).contains("grindstone"));
    }

    static CityKit kit(CityKit.Look look, String land) {
        return land.isEmpty() ? CityKit.of(look, null, null) : TownForms.kit(TownForms.paletteOn(land, look, null));
    }

    static void shapes() {
        for (CityShape s : CityShape.values()) {
            CityShape.Rect b = s.bounds();
            int w = b.x1() - b.x0() + 1, d = b.z1() - b.z0() + 1, area = 0;
            for (int x = b.x0(); x <= b.x1(); x++) for (int z = b.z0(); z <= b.z1(); z++) if (s.has(x, z)) area++;
            check(s + " is between 190 and 430 by 190 and 430: " + w + " x " + d, Math.min(w, d) >= 190 && Math.max(w, d) <= 430);
            check(s + " isn't a rectangle", area < 0.9 * w * d);
            check(s + "'s gate is on its south edge", s.has(s.gateX, s.gateZ) && !s.has(s.gateX, s.gateZ + 1) && s.edgeTowards(s.gateX, s.gateZ + 1) == CityShape.Edge.WALL);
            check(s + " has wall over both weak stretches", Stream.of(-1, 1).allMatch(side -> {
                for (int i = 0; i <= BigCityBuilder.WEAK_TO; i++) if (!s.has(s.gateX + side * i, s.gateZ) || s.has(s.gateX + side * i, s.gateZ + 1)) return false;
                return true;
            }));
            check(s + " counts how far outside from its outline", s.outside(0, 0) == 0 && s.outside(s.gateX, s.gateZ + 7) == 7 && s.outside(b.x0() - 5, b.z0() - 9) >= 9);
            List<CityShape.Rect> apart = new ArrayList<>(s.places().stream().map(CityShape.Spot::ground).toList());
            apart.add(s.keepGround());
            apart.add(new CityShape.Rect(-CityShape.OLD_TOWN, -CityShape.OLD_TOWN, CityShape.OLD_TOWN, CityShape.OLD_TOWN));
            List<CityShape.Spot> arenas = s.places().stream().filter(o -> o.kind() == CityShape.Place.ARENA).toList();
            check(s + " has room for one colosseum", arenas.size() == 1);
            CityShape.Rect a = arenas.get(0).ground();
            int ax = (a.x0() + a.x1()) / 2, az = (a.z0() + a.z1()) / 2, front = arenas.get(0).front();
            int fx = front == 1 ? a.x0() - 5 : front == 3 ? a.x1() + 5 : ax, fz = front == 0 ? a.z1() + 5 : front == 2 ? a.z0() - 5 : az;
            check(s + "'s colosseum opens onto a street", s.streets().stream().anyMatch(r -> r.outside(fx, fz) <= 2));
            boolean clear = true;
            for (int x = a.x0() - 6; x <= a.x1() + 6; x++) for (int z = a.z0() - 6; z <= a.z1() + 6; z++) clear &= s.has(x, z);
            check(s + "'s colosseum stands clear of the wall street", clear);
            for (int i = 0; i < apart.size(); i++) {
                CityShape.Rect r = apart.get(i);
                boolean inside = true;
                for (int x = r.x0(); x <= r.x1(); x++) for (int z = r.z0(); z <= r.z1(); z++) inside &= s.has(x, z);
                check(s + " holds " + r, inside);
                for (CityShape.Rect o : apart.subList(i + 1, apart.size()))
                    check(s + " keeps " + r + " off " + o, r.x0() > o.x1() || o.x0() > r.x1() || r.z0() > o.z1() || o.z0() > r.z1());
            }
        }
    }

    /**
     * The square city's blocks, for every look on every land at every size. Cities in people's worlds are half built from
     * them, and go on row by row after an update.
     */
    static void square() {
        int sum = java.util.stream.IntStream.range(0, LANDS.size() * CityKit.Look.values().length).parallel().map(i -> {
            CityKit k = kit(CityKit.Look.values()[i % CityKit.Look.values().length], LANDS.get(i / CityKit.Look.values().length));
            int h = 0;
            for (CitySize size : List.of(CitySize.VILLAGE, CitySize.TOWN, CitySize.CITY)) h = 31 * h + String.join("\n", blocks(CityBuilder.build(k, size, 7))).hashCode();
            return h * (2 * i + 1);
        }).sum();
        check("the square city's blocks have changed (" + sum + "): if that is meant, raise RivalCityLayout.PLAN_VERSION, so that cities being built start over, and put the new sum here", sum == SQUARE_SUM);
    }

    private static final int SQUARE_SUM = -1980845761;

    /** The rings of a world whose cities are on plans, and what the rules make of the distances in it. */
    static void rings() {
        List<RivalCityRules.Band> old = Rings.USUAL.bands(), wide = Rings.WIDE.bands();
        check("an old world keeps its rings", old == RivalCityRules.BANDS && Rings.USUAL.wide(1500) == 1500 && Rings.USUAL.usual(77.5) == 77.5);
        boolean same = old.size() == wide.size();
        for (int i = 0; i < old.size(); i++) {
            same &= old.get(i).level() == wide.get(i).level() && old.get(i).share() == wide.get(i).share() && wide.get(i).to() > old.get(i).to()
                    && (i == 0 || wide.get(i).from() == wide.get(i - 1).to());
        }
        check("a wide one has the same bands, further out and with no gap", same && Rings.WIDE.at(399).isEmpty() && Rings.WIDE.at(1449).isPresent() && Rings.WIDE.edge() == 1450);
        check("the far cities stand past the last band of either", java.util.Arrays.stream(Rings.values()).allMatch(r -> r.far().from() == r.edge() && r.far().has(r.edge()) && r.at(r.edge()).isEmpty() && !r.far().has(r.far().to()))
                && Rings.WIDE.far().to() == 2050 && Rings.WIDE.far().share() == RivalCityRules.FAR_CITIES);
        check("a rule's distance is a quarter further there", Rings.WIDE.wide(1500) == 1875 && Rings.WIDE.usual(1875) == 1500);
        RivalCity a = city(0, CityGround.SQUARE), b = city(256, CityGround.SQUARE);
        check("two square cities are as far apart as ever", Rings.USUAL.neighbours(a, b) == 256 && a.wider() == 0 && a.within(96, 0, 96) && !a.within(70, 70, 96));
        for (CityShape s : CityShape.values()) {
            RivalCity c = city(0, CityGround.on(s, 1));
            int half = c.ground().reach(CitySize.CITY);
            RivalCity d = city(2 * half + RivalCityRules.BETWEEN, CityGround.on(s, 3));
            check("the nearest two cities on the plan " + s + " may stand are neighbours: " + Rings.WIDE.neighbours(c, d), Rings.WIDE.neighbours(c, d) <= RivalActRules.RANGE);
            var r = c.ground().bounds(CitySize.CITY);
            check("one meets " + s + " outside its wall", c.within(r.x1() + 50, 0, RivalCityRules.MEET_RANGE) && !c.within(r.x1() + 60, 0, RivalCityRules.MEET_RANGE));
        }
    }

    private static RivalCity city(int x, CityGround g) {
        RivalCityRules.Start s = RivalCityRules.start(4);
        return new RivalCity(new java.util.UUID(x, 1), "Testham", new java.util.UUID(0, 0), 0, RivalTrait.BUILDER, "minecraft:overworld", x, RivalCity.UNPLACED, 0, 4, 4,
                s.citizens(), s.buildings(), s.stock(), 0, -1, List.of(), "", 0, 0, false).on(g);
    }

    /** What a city covers, at each size and turn. */
    static void ground() {
        for (CitySize size : CitySize.values()) {
            if (size == CitySize.CASTLE) continue; // a castle has an outline of its own (CivTests)
            int half = RivalCityLayout.footprint(size);
            boolean same = CityGround.SQUARE.reach(size) == half;
            for (int x = -100; x <= 100; x += 3) for (int z = -100; z <= 100; z += 3)
                same &= CityGround.SQUARE.beyond(x + 0.5, z, size) == Math.max(Math.abs(x + 0.5), Math.abs(z)) - half && CityGround.SQUARE.wayOut(x, z, size) == half;
            check("the square city reaches as far as it always has as a " + size, same);
        }
        for (CityShape s : CityShape.values())
            for (int turn = 0; turn < 4; turn++) {
                CityGround g = CityGround.on(s, turn);
                String name = s + " turned " + turn;
                CityShape.Rect b = s.bounds();
                boolean whole = true, grows = true, edge = true;
                for (int x = b.x0() - 9; x <= b.x1() + 9; x += 2)
                    for (int z = b.z0() - 9; z <= b.z1() + 9; z += 2) {
                        int[] w = CityGround.turned(x, z, turn);
                        boolean city = g.beyond(w[0], w[1], CitySize.CITY) <= 0, town = g.beyond(w[0], w[1], CitySize.TOWN) <= 0, village = g.beyond(w[0], w[1], CitySize.VILLAGE) <= 0;
                        whole &= city == s.has(x, z);
                        grows &= (!town || city) && (!village || town);
                        if (city) edge &= g.wayOut(w[0], w[1], CitySize.CITY) >= Math.hypot(w[0], w[1]) - 1e-6;
                    }
                check(name + " covers its plan", whole);
                check(name + " only grows, from village to town to city", grows);
                check(name + ": the way out is past everything on that way", edge);
                boolean gates = true;
                for (CitySize size : List.of(CitySize.VILLAGE, CitySize.TOWN, CitySize.CITY))
                    for (CityGround.Gate a : g.gates(size)) gates &= g.beyond(a.dx(), a.dz(), size) <= 0 && g.beyond(a.dx() + 2 * a.outX(), a.dz() + 2 * a.outZ(), size) > 0;
                check(name + "'s gates are on its edge and lead out", gates);
                CityGround.Gate great = g.gates(CitySize.CITY).get(0);
                check(name + ": the road to the great gate ends there", great.equals(g.gateTowards(great.dx() + 300 * great.outX(), great.dz() + 300 * great.outZ(), CitySize.CITY)));
            }
        check("turn 1 has the great gate west", CityGround.on(CityShape.HILL, 1).gates(CitySize.CITY).get(0).outX() == -1);
        CityGround fort = CityGround.on(CityShape.HARBOUR_FORT, 5);
        check("turns go round", fort.turn() == 1);
        check("its open edge is seen once", fort.open() == CityGround.Open.UNSEEN && fort.seen(true).open() == CityGround.Open.KEPT && fort.seen(false).open() == CityGround.Open.WALLED);
    }

    static void roadsAndSkies() {
        List<AirRules.Shut> old = AirRules.over(10.5, -4.5, CityGround.SQUARE.covers(CitySize.CITY), AirRules.BY_WALL);
        check("the sky over the square city is as it was", old.equals(List.of(AirRules.over(10.5, -4.5, RivalCityLayout.footprint(CitySize.CITY), false))));
        CityGround g = CityGround.on(CityShape.LONG, 1);
        List<AirRules.Shut> sky = AirRules.over(0, 0, g.covers(CitySize.CITY), 20);
        boolean same = true, held = true;
        for (int x = -260; x <= 260; x += 7) for (int z = -260; z <= 260; z += 7) {
            double off = g.beyond(x, z, CitySize.CITY);
            same &= AirRules.shut(sky, x, z) == off < 20;
            if (off < 20) continue;
            for (double[] by : new double[][] {{9, 0}, {-9, 0}, {0, 9}, {0, -9}, {6, 6}, {-6, 6}}) {
                double[] to = AirRules.slide(sky, x, z, by[0], by[1]);
                held &= g.beyond(x + to[0], z + to[1], CitySize.CITY) >= 20 - 1e-2;
            }
        }
        check("the sky over a big city follows its outline", same);
        check("and nothing slides into it", held);
        check("the pilot's game hears of it", AirRules.decode(AirRules.encode(sky)).equals(sky));
    }

    private static CoastRules.Land land(java.util.function.IntBinaryOperator ground) {
        return new CoastRules.Land() {
            @Override public boolean sea(int x, int z) { return ground(x, z) < 63; }
            @Override public int ground(int x, int z) { return ground.applyAsInt(x, z); }
            @Override public int seaLevel() { return 63; }
        };
    }

    /** Which plan a city is given, by the land. */
    static void sites() {
        java.util.function.Predicate<CityShape> any = s -> true, usual = s -> s != CityShape.GREAT;
        java.util.Map<CityShape, Integer> plain = new java.util.EnumMap<>(CityShape.class);
        CoastRules.Land flat = land((x, z) -> 70);
        for (int seed = 0; seed < 300; seed++) CitySites.choose(flat, 0, 0, seed * 7919L, usual).ifPresent(g -> plain.merge(g.shape().get(), 1, Integer::sum));
        check("a plain takes walled towns, wide ones more often than deep: " + plain, plain.keySet().equals(Set.of(CityShape.CROSSROADS, CityShape.LONG)) && plain.get(CityShape.CROSSROADS) > plain.get(CityShape.LONG) && plain.get(CityShape.LONG) > 30);
        check("the great city only where it may stand", Stream.iterate(0L, i -> i + 1).limit(50).anyMatch(i -> CitySites.choose(flat, 0, 0, i * 7919, any).get().shape().get() == CityShape.GREAT));
        // Water 150 blocks off on each side in turn, then a cliff there.
        for (int[] side : new int[][] {{1, 0}, {0, 1}, {-1, 0}, {0, -1}}) {
            int quay = 0, faced = 0, drop = 0;
            for (int seed = 0; seed < 40; seed++) {
                CityGround w = CitySites.choose(land((x, z) -> x * side[0] + z * side[1] > 132 ? 50 : 68), 0, 0, seed * 7919L, usual).orElseThrow();
                if (w.shape().get().open() == CityShape.Edge.QUAY) {
                    quay++;
                    int[] p = CityGround.turned(-140, 0, w.turn());
                    if (p[0] * side[0] + p[1] * side[1] == 140) faced++;
                }
                if (CitySites.choose(land((x, z) -> x * side[0] + z * side[1] > 146 ? 64 : 80), 0, 0, seed * 7919L, usual).orElseThrow().shape().get() == CityShape.HILL) drop++;
            }
            check("by water a city has a quay, and it is on the water: " + quay + ", " + faced, quay > 30 && faced == quay);
            check("by a cliff it stands on it: " + drop, drop > 10);
        }
        check("none in the sea", CitySites.choose(land((x, z) -> 40), 0, 0, 1, any).isEmpty());
        check("none on an island too small", CitySites.choose(land((x, z) -> Math.hypot(x, z) < 80 ? 66 : 40), 0, 0, 1, any).isEmpty());
        check("none in the mountains", CitySites.choose(land((x, z) -> 90 + (int) (30 * Math.sin(x / 40.0) * Math.cos(z / 40.0))), 0, 0, 1, any).isEmpty());
        CoastRules.Land hills = land((x, z) -> 75 + (int) (9 * Math.sin(x / 90.0) * Math.cos(z / 70.0)));
        check("the same spot always takes the same", CitySites.choose(hills, 300, -200, 5, any).equals(CitySites.choose(hills, 300, -200, 5, any)));
        int[] looks = {0};
        CitySites.choose(land((x, z) -> { looks[0]++; return 70; }), 0, 0, 3, any);
        check("it reads few columns: " + looks[0], looks[0] < 1800);
    }

    /** A great hall in a city or a castle: its floor is clear, its way in open, and everybody in it has a place to stand that can be walked to. */
    static void greatHall(String name, CityBuilder.Plan p, GreatHall.Place at, Set<Long> walked) {
        name += ": the great hall's ";
        List<String> on = new ArrayList<>();
        GreatHall.Spot a = GreatHall.CLEAR_FROM, b = GreatHall.CLEAR_TO;
        for (int x = a.x(); x <= b.x(); x++) for (int z = a.z(); z <= b.z(); z++) for (int y = 0; y <= 6; y++) {
            int[] o = at.of(new GreatHall.Spot(x, y, z));
            String is = p.get(o[0], o[1], o[2]);
            if (y == 0 ? air(p, o[0], o[1], o[2]) : !air(p, o[0], o[1], o[2]) && !(y == 1 && is.endsWith("_carpet"))) on.add(x + "," + y + "," + z + " " + is);
        }
        check(name + "floor is clear: " + on.stream().limit(4).toList(), on.isEmpty());
        List<GreatHall.Spot> stand = new ArrayList<>(List.of(GreatHall.DOOR, GreatHall.DOORSTEP, GreatHall.SEAT, GreatHall.COMING, GreatHall.HOLDING));
        for (List<GreatHall.Spot> l : List.of(GreatHall.SHOOTERS, GreatHall.BESIDE, GreatHall.GUESTS, GreatHall.GUARDS)) stand.addAll(l);
        List<String> no = new ArrayList<>();
        for (GreatHall.Spot s : stand) {
            int[] o = at.of(s);
            if (!walked.contains(CityBuilder.Plan.keyOf(o[0], o[1], o[2])) || !air(p, o[0], o[1] + 1, o[2])) no.add(s + " " + p.get(o[0], o[1], o[2]));
        }
        check(name + "places can be walked to: " + no, no.isEmpty());
    }

    /** A castle's great hall, from the road to its gallery. */
    static void castleHall(CityKit.Look look, String land) {
        CityBuilder.Plan p = CityBuilder.build(kit(look, land), CitySize.CASTLE, 11);
        greatHall("castle " + look + " in " + land, p, GreatHall.place(CityGround.SQUARE, CitySize.CASTLE, RivalCityLayout.CASTLE_PLAN_VERSION).orElseThrow(),
                walk(p, (x, z) -> Math.max(0, Math.max(Math.abs(x), Math.abs(z)) - p.half), 0, 25));
    }

    /** Which places have one, and that one built before there were any is told apart. */
    static void halls() {
        CityGround big = CityGround.on(CityShape.HILL, 1);
        int v = RivalCityLayout.BIG_PLAN_VERSION;
        check("a city on a plan has a great hall, a town of it doesn't, nor a square city", GreatHall.place(big, CitySize.CITY, v).isPresent() && GreatHall.place(big, CitySize.TOWN, v).isEmpty()
                && GreatHall.place(CityGround.SQUARE, CitySize.CITY, v).isEmpty());
        check("nor one not yet mended", GreatHall.place(big, CitySize.CITY, 3).isEmpty() && GreatHall.place(CityGround.SQUARE, CitySize.CASTLE, 3).isEmpty());
        for (int turn = 0; turn < 4; turn++) {
            GreatHall.Place at = GreatHall.place(CityGround.on(CityShape.HILL, turn), CitySize.CITY, v).orElseThrow();
            CityBuilder.Plan p = BigCityBuilder.build(CityGround.on(CityShape.HILL, turn), kit(CityKit.Look.MERCHANT, ""), 7, CitySize.CITY);
            int[] step = at.of(new GreatHall.Spot(0, 1, -GreatHall.STEP)), lintel = at.of(new GreatHall.Spot(0, 5, 0));
            check("turned " + turn + ", its places turn along", p.get(step[0], step[1], step[2]).contains("_stairs") && p.get(lintel[0], lintel[1], lintel[2]).startsWith("iron_bars"));
        }
    }

    /** Walks in from the road and looks for what can't be reached. */
    static void city(CityShape s, CityKit.Look look, String land, int seed) {
        String name = s + " " + look + (land.isEmpty() ? "" : " in " + land);
        CityBuilder.Plan p = BigCityBuilder.build(s, kit(look, land), seed);
        Set<Long> walked = walk(p, s::outside, s.gateX, s.gateZ + 3);
        Set<String> far = new java.util.TreeSet<>();
        int[] doors = new int[1], blocks = new int[1], out = new int[1];
        List<String> shut = new ArrayList<>();
        p.forEach((x, y, z, b) -> {
            if (!b.equals("air")) blocks[0]++;
            boolean jetty = s.open() == CityShape.Edge.QUAY && y == 0 && s.outside(x, z) <= BigCityBuilder.JETTY;
            if (s.outside(x, z) > (y > BigCityBuilder.WALL_HEIGHT ? 4 : 2) && !jetty) { out[0]++; far.add(s.outside(x, z) + ":" + b.split("\\[")[0] + "@" + x + "," + y + "," + z); }
            if (y != 1 || !b.contains("_door[") || !b.contains("half=lower")) return;
            doors[0]++;
            if (!walked.contains(CityBuilder.Plan.keyOf(x, y, z))) shut.add(x + " " + z);
        });
        check(name + ": every door can be reached from the gate, not " + shut.size() + " of " + doors[0] + ": " + shut.stream().limit(6).toList(), shut.isEmpty() && doors[0] > 100);
        check(name + ": the square can", walked.contains(CityBuilder.Plan.keyOf(2, 1, 2)));
        check(name + ": the keep's hall can", walked.contains(CityBuilder.Plan.keyOf(s.keepX, s.keepRise + 1, s.keepZ)));
        greatHall(name, p, GreatHall.place(CityGround.on(s, 0), CitySize.CITY, RivalCityLayout.BIG_PLAN_VERSION).orElseThrow(), walked);
        for (CityShape.SideGate g : s.sideGates())
            check(name + ": the side gate at " + g.x() + " can", walked.contains(CityBuilder.Plan.keyOf(g.x() + (g.east() ? 5 : -5), 1, g.z())));
        check(name + ": nothing stands outside but the tops of its towers: " + out[0] + far.stream().limit(5).toList(), out[0] == 0);
        yard(name, p, s);
        check(name + ": no bare ground 16 across: " + bare(p, s), bare(p, s).isEmpty());
        check(name + ": within its cost: " + blocks[0], blocks[0] > 120_000 && blocks[0] < 480_000);
    }

    /** The yard before the great hall: nothing of it can fall in, and one walks from the gate to the door on paving, on the level (29 Dec playtest: "whats with the ground in front of the castle?"). */
    private static void yard(String name, CityBuilder.Plan p, CityShape s) {
        List<String> loose = new ArrayList<>(), hollow = new ArrayList<>(), rough = new ArrayList<>();
        p.forEach((x, y, z, b) -> { if (y > 0 && PlanTidy.falls(b) && air(p, x, y - 1, z)) loose.add(x + " " + y + " " + z + " " + b); });
        int r = CityShape.KEEP, top = s.keepRise;
        for (int x = s.keepX - r; x <= s.keepX + r; x++) for (int z = s.keepZ - r; z <= s.keepZ + r; z++) for (int y = 1; y <= top; y++) if (air(p, x, y, z)) hollow.add(x + " " + y + " " + z);
        GreatHall.Place at = GreatHall.place(CityGround.on(s, 0), CitySize.CITY, RivalCityLayout.BIG_PLAN_VERSION).orElseThrow();
        for (int x = -2; x <= 2; x++) for (int z = at.z() + 2; z <= s.keepZ + r; z++) if (air(p, at.x() + x, top, z) || !air(p, at.x() + x, top + 1, z) || id(p.get(at.x() + x, top, z)).matches("gravel|.*sand|.*dirt|dirt_path|grass_block")) rough.add(at.x() + x + " " + z);
        check(name + ": nothing of it falls in: " + loose.size() + " " + loose.stream().limit(4).toList(), loose.isEmpty());
        check(name + ": the keep stands on solid ground: " + hollow.size() + " " + hollow.stream().limit(4).toList(), hollow.isEmpty());
        check(name + ": the way to the great hall is level and clear: " + rough.stream().limit(4).toList(), rough.isEmpty());
    }

    /** A city that isn't one yet: the middle of its plan inside its own edge. */
    static void stage(CityShape s, CityKit.Look look, String land, int seed, CitySize size, int turn) {
        String name = s + " " + look + (land.isEmpty() ? "" : " in " + land) + " as a " + size + " turned " + turn;
        CityGround on = CityGround.on(s, turn);
        CityBuilder.Plan p = BigCityBuilder.build(on, kit(look, land), seed, size), whole = BigCityBuilder.build(on, kit(look, land), seed, CitySize.CITY);
        java.util.function.IntBinaryOperator outside = (x, z) -> (int) Math.max(0, on.beyond(x, z, size));
        int half = on.reach(size), edge = (size == CitySize.VILLAGE ? BigCityBuilder.FENCE : BigCityBuilder.PALISADE) - 5;
        // The old town stands as in a square city, whichever way the plan is turned: its houses, trades and ruins are told by where they are.
        int[] same = {0, 0};
        BigCityBuilder.oldTown(CityBuilder.build(kit(look, land), CitySize.CITY, seed), (x, z) -> look).forEach((x, y, z, b) -> {
            if (y < 0 || size == CitySize.VILLAGE && Math.max(Math.abs(x), Math.abs(z)) >= edge) return;
            same[b.equals(p.get(x, y, z)) ? 0 : 1]++;
        });
        check(name + ": its old town is a square city's: " + same[1] + " of " + same[0] + " aren't", same[1] * 200 < same[0]);
        boolean fits = true;
        for (int i = -half; i <= half; i++) for (int j : new int[] {-half, half}) fits &= on.beyond(i, j, CitySize.CITY) <= 0 && on.beyond(j, i, CitySize.CITY) <= 0;
        check(name + ": the plan has room for it", fits);
        CityGround.Gate great = on.gates(size).get(0);
        Set<Long> walked = walk(p, outside, great.dx() + 3 * great.outX(), great.dz() + 3 * great.outZ());
        List<String> shut = new ArrayList<>(), moved = new ArrayList<>();
        int[] doors = {0}, out = {0};
        p.forEach((x, y, z, b) -> {
            if (outside.applyAsInt(x, z) > 0) out[0]++;
            if (y != 1 || !b.contains("_door[") || !b.contains("half=lower")) return;
            doors[0]++;
            if (!walked.contains(CityBuilder.Plan.keyOf(x, y, z))) shut.add(x + " " + z);
            if (Math.max(Math.abs(x), Math.abs(z)) < edge && !b.equals(whole.get(x, y, z))) moved.add(x + " " + z);
        });
        check(name + ": every door can be reached, not " + shut.size() + " of " + doors[0] + ": " + shut.stream().limit(6).toList(), shut.isEmpty() && doors[0] > 10);
        for (int[] at : List.of(dev.primordia.core.civ.rival.RivalCityLayout.CHIEF_HALL, dev.primordia.core.civ.rival.RivalCityLayout.NIGHT_DESK))
            check(name + ": the way into the Hall for the night at " + at[0] + " " + at[1] + " is open", walked.contains(CityBuilder.Plan.keyOf(at[0], 1, at[1])));
        check(name + ": there is room for lords in the Hall, not for " + CivTests.hallSeats(p), CivTests.hallSeats(p) >= 2);
        check(name + ": it keeps its houses as it grows: " + moved, moved.isEmpty());
        check(name + ": nothing stands outside: " + out[0], out[0] == 0);
        List<String> hanging = floating(p), open = new ArrayList<>();
        p.forEach((x, y, z, b) -> {
            // A house by the lantern over its table: whatever wall it has as a city, it has already.
            if (y != CityBuilder.STOREY - 1 || !b.equals("lantern[hanging=true]") || Math.max(Math.abs(x), Math.abs(z)) >= edge) return;
            int mid = CityGrid.LOT / 2;
            for (int i = -mid; i <= mid; i++) for (int j = -mid; j <= mid; j++)
                if (Math.max(Math.abs(i), Math.abs(j)) == mid) for (int h = 1; h <= y; h++)
                    if (!air(whole, x + i, h, z + j) && air(p, x + i, h, z + j)) { open.add(x + " " + z); return; }
        });
        check(name + ": no awning hangs in the air: " + hanging, hanging.isEmpty());
        check(name + ": no house has a hole in its walls: " + open, open.isEmpty());
        for (CityGround.Gate g : on.gates(size))
            check(name + ": the gate at " + g.dx() + " " + g.dz() + " can be reached", walked.contains(CityBuilder.Plan.keyOf(g.dx() + 3 * g.outX(), 1, g.dz() + 3 * g.outZ()))
                    && walked.contains(CityBuilder.Plan.keyOf(g.dx() - 8 * g.outX(), 1, g.dz() - 8 * g.outZ())));
    }

    /** What people saw in towns that no builder would leave (28 Dec): each kind of fault, wherever it is. */
    static void sound(String name, CityBuilder.Plan p) {
        java.util.Map<String, List<String>> found = new java.util.TreeMap<>();
        p.forEach((x, y, z, b) -> {
            if (y < 1) return;
            String id = id(b), fault = null;
            if (PlanTidy.falls(b) && air(p, x, y - 1, z)) found.computeIfAbsent("sand or gravel over a hollow", k -> new ArrayList<>()).add(x + " " + y + " " + z);
            int[] f = facing(b);
            if (id.endsWith("lantern") && b.contains("hanging=true") && air(p, x, y + 1, z) || id.equals("bell") && b.contains("ceiling") && air(p, x, y + 1, z)) fault = "a lamp or bell hung from nothing";
            else if (id.endsWith("_carpet") && air(p, x, y - 1, z)) fault = "cloth lying on air";
            else if (id.endsWith("_bed")) {
                boolean head = b.contains("part=head");
                int way = head ? -1 : 1;
                String other = p.get(x + way * f[0], y, z + way * f[1]);
                if (other == null || !id(other).equals(id) || other.contains("part=head") == head) fault = "half a bed";
            } else if (id.equals("ladder")) {
                String behind = p.get(x - f[0], y, z - f[1]), over = p.get(x, y + 1, z);
                if (air(p, x - f[0], y, z - f[1]) || id(behind).endsWith("_fence")) fault = "a ladder on nothing it holds to";
                else if (over != null && (id(over).endsWith("_fence") || over.equals("snow_block"))) fault = "a ladder shut at the top";
            } else if (id.endsWith("_door") && y == 1 && b.contains("half=lower")) {
                for (int way : new int[] {-1, 1}) if ("water".equals(p.get(x + way * f[0], 0, z + way * f[1]))) fault = "a door onto water";
            } else if (id.equals("glass_pane") || id.equals("iron_bars")) {
                boolean ns = bricks(p.get(x, y, z - 1)) || bricks(p.get(x, y, z + 1)), ew = bricks(p.get(x - 1, y, z)) || bricks(p.get(x + 1, y, z));
                if (ns && ew) fault = "a window onto a wall";
            }
            if (fault != null) found.computeIfAbsent(fault, k -> new ArrayList<>()).add(x + " " + y + " " + z);
        });
        found.values().removeIf(List::isEmpty);
        check(name + ": built as a builder would: " + found.entrySet().stream().map(e -> e.getValue().size() + " times " + e.getKey() + ", as at " + e.getValue().get(0)).toList(), found.isEmpty());
    }

    /** What a player's town raises now is as sound as a rival's; what stands there from before keeps its id, and its blocks. */
    static void townForms() {
        for (CityKit.Look look : CityKit.Look.values()) for (TownBuilding kind : TownBuilding.values()) for (boolean ward : new boolean[] {false, true}) {
            if (ward ? !TownForms.wardSized(kind) : !TownForms.plotForm(kind)) continue;
            for (int variant = 0; variant < (ward ? 1 : 4); variant++) {
                TownForms.Form was = new TownForms.Form(kind, TownForms.palette(look, "oak"), ward, variant, TownForms.STOREYS), now = new TownForms.Form(kind, was.palette(), ward, variant, TownForms.STOREYS, true);
                check("Each has its own id: " + now.id(), !was.id().equals(now.id()) && TownForms.parse(was.id()).filter(was::equals).isPresent() && TownForms.parse(now.id()).filter(now::equals).isPresent());
                CityBuilder.Plan p = new CityBuilder.Plan(64);
                var form = now.blueprint();
                form.cells().forEach(c -> {
                    String b = c.block().replace("minecraft:", "");
                    p.set(c.x(), c.y(), c.z(), b);
                    int[] f = facing(b);
                    if (id(b).endsWith("_bed")) p.set(c.x() + f[0], c.y(), c.z() + f[1], b.replace("part=foot", "part=head")); // whoever lays it lays both halves
                });
                sound(now.id(), p);
            }
        }
    }

    /** The land beside a city: level at its foot, never past the land's own height, and gentle land stays as it is. */
    static void banks() {
        int width = RivalCityLayout.WIDE_BANK, steepest = 0, past = 0, moved = 0, sheer = 0;
        for (int land : new int[] {34, 50, 64, 70, 94}) for (int at = 0; at < 200; at++) {
            int before = 64;
            for (int d = 1; d <= width + 1; d++) {
                int h = RivalCityLayout.bankHeight(64, land, d, width, at + d, 7);
                if (h < Math.min(64, land) || h > Math.max(64, land)) past++;
                steepest = Math.max(steepest, Math.abs(h - before));
                if (d == 1 && Math.abs(h - 64) > 1) sheer++;
                if (land == 70 && d > 20 && h != land) moved++;
                before = h;
            }
        }
        check("A bank thirty blocks high beside a city is a slope one can climb: " + steepest, steepest <= 3);
        check("It lies between the city and its land, and level at the wall: " + past + ", " + sheer, past == 0 && sheer == 0);
        check("Land a few blocks higher is left alone further out: " + moved, moved == 0);
    }

    /** The corner towers of a palisade, and the walk behind it, can be climbed onto; the Builder's corner houses can be walked to. */
    static void corners() {
        for (CityKit.Look look : List.of(CityKit.Look.HEARTH, CityKit.Look.MARTIAL)) {
            CityBuilder.Plan p = CityBuilder.build(kit(look, ""), CitySize.TOWN, 11);
            Set<Long> walked = walk(p, (x, z) -> Math.max(0, Math.max(Math.abs(x), Math.abs(z)) - p.half), 0, p.half, true);
            int c = CityGrid.WALL;
            for (int sx : new int[] {-1, 1}) for (int sz : new int[] {-1, 1}) {
                check(look + ": the corner tower at " + sx + " " + sz + " can be climbed", walked.contains(CityBuilder.Plan.keyOf(sx * (c - 1), 6, sz * (c - 1))));
                check(look + ": and the walk beside it", walked.contains(CityBuilder.Plan.keyOf(sx * (c - 6), 4, sz * c)));
            }
        }
        for (String land : LANDS) {
            CityBuilder.Plan p = CityBuilder.build(kit(CityKit.Look.BUILDER, land), CitySize.CITY, 11);
            Set<Long> walked = walk(p, (x, z) -> Math.max(0, Math.max(Math.abs(x), Math.abs(z)) - p.half), 0, p.half);
            List<String> shut = new ArrayList<>();
            p.forEach((x, y, z, b) -> { if (y == 1 && b.contains("_door[") && b.contains("half=lower") && !walked.contains(CityBuilder.Plan.keyOf(x, y, z))) shut.add(x + " " + z); });
            check("a Builder city" + (land.isEmpty() ? "" : " in " + land) + ": every door can be reached, not " + shut, shut.isEmpty());
        }
    }

    private static String id(String b) {
        return b == null ? "" : b.split("\\[")[0];
    }

    private static int[] facing(String b) {
        return b.contains("facing=north") ? new int[] {0, -1} : b.contains("facing=south") ? new int[] {0, 1} : b.contains("facing=east") ? new int[] {1, 0} : new int[] {-1, 0};
    }

    /** The plainest of what walls are made of: enough to tell a window that looks onto one. */
    private static boolean bricks(String b) {
        return id(b).matches(".*(_planks|bricks|cobblestone|_log|bookshelf|sandstone|terracotta|andesite|deepslate|snow_block)");
    }

    /** The awnings with no shop behind them. */
    private static List<String> floating(CityBuilder.Plan p) {
        List<String> out = new ArrayList<>();
        p.forEach((x, y, z, b) -> {
            if (!b.contains("_trapdoor[") || !b.contains("open=false")) return;
            int dx = b.contains("facing=east") ? -1 : b.contains("facing=west") ? 1 : 0, dz = b.contains("facing=south") ? -1 : b.contains("facing=north") ? 1 : 0;
            if (air(p, x + dx, y, z + dz)) out.add(x + " " + y + " " + z);
        });
        return out;
    }

    /** A plan whose water or cliff wasn't there has its wall all the way round. */
    static void walled(CityShape s) {
        CityBuilder.Plan p = BigCityBuilder.build(CityGround.on(s, 0).seen(false), kit(CityKit.Look.MERCHANT, ""), 7, CitySize.CITY);
        check(s + " without its " + s.open() + " can still be walked", walk(p, s::outside, s.gateX, s.gateZ + 3).contains(CityBuilder.Plan.keyOf(s.keepX, s.keepRise + 1, s.keepZ)));
        for (int i = -5; i <= 5; i++)
            for (int y = 1; y <= 6; y++) {
                p.set(s.gateX + i, y, s.gateZ - 2, "stone");
                for (CityShape.SideGate g : s.sideGates()) p.set(g.x(), y, g.z() + i, "stone");
            }
        Set<Long> round = walk(p, s::outside, s.gateX, s.gateZ + 3);
        CityShape.Rect b = s.bounds();
        check(s + " without its " + s.open() + " lets nobody in but by its gates", round.contains(CityBuilder.Plan.keyOf(s.gateX, 1, b.z0() - 4)) && !round.contains(CityBuilder.Plan.keyOf(2, 1, 2)));
    }

    /** The first square of 16 with nothing on it, off the square, the keep and the open places. */
    static String bare(CityBuilder.Plan p, CityShape s) {
        CityShape.Rect b = s.bounds();
        int side = 16;
        for (int x0 = b.x0(); x0 <= b.x1() - side; x0 += 4)
            next:
            for (int z0 = b.z0(); z0 <= b.z1() - side; z0 += 4) {
                for (int x = x0; x < x0 + side; x++)
                    for (int z = z0; z < z0 + side; z++) {
                        int px = x, pz = z;
                        if (!s.has(x, z) || p.get(x, 1, z) != null || s.keepGround().has(x, z) || Math.max(Math.abs(x), Math.abs(z)) <= CityGrid.SQUARE
                                || s.places().stream().anyMatch(o -> o.ground().has(px, pz))) continue next;
                    }
                return x0 + " " + z0;
            }
        return "";
    }

    /** Every spot a person can stand on foot from here: steps of one up and three down, two high. */
    static Set<Long> walk(CityBuilder.Plan p, java.util.function.IntBinaryOperator outside, int x0, int z0) {
        return walk(p, outside, x0, z0, false);
    }

    /** @param climb whether up and down ladders too */
    static Set<Long> walk(CityBuilder.Plan p, java.util.function.IntBinaryOperator outside, int x0, int z0, boolean climb) {
        Set<Long> seen = new HashSet<>();
        ArrayDeque<int[]> open = new ArrayDeque<>();
        open.add(new int[] {x0, 1, z0});
        seen.add(CityBuilder.Plan.keyOf(x0, 1, z0));
        while (!open.isEmpty()) {
            int[] c = open.poll();
            if (climb) for (int y : new int[] {c[1] - 1, c[1] + 1})
                if (("ladder".equals(id(p.get(c[0], Math.min(y, c[1]), c[2])))) && clear(p.get(c[0], y, c[2])) && clear(p.get(c[0], y + 1, c[2]))
                        && seen.add(CityBuilder.Plan.keyOf(c[0], y, c[2]))) open.add(new int[] {c[0], y, c[2]});
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int x = c[0] + d[0], z = c[2] + d[1];
                if (outside.applyAsInt(x, z) > 8) continue;
                for (int y = c[1] + 1; y >= Math.max(1, c[1] - 3); y--) {
                    if (!stands(p, outside, x, y, z)) continue;
                    if (y > c[1] && !clear(p.get(c[0], c[1] + 2, c[2]))) continue;
                    if (seen.add(CityBuilder.Plan.keyOf(x, y, z))) open.add(new int[] {x, y, z});
                    break;
                }
            }
        }
        return seen;
    }

    private static boolean stands(CityBuilder.Plan p, java.util.function.IntBinaryOperator outside, int x, int y, int z) {
        if (!clear(p.get(x, y, z)) || !clear(p.get(x, y + 1, z))) return false;
        String under = p.get(x, y - 1, z);
        if (under == null) return y == 1 && outside.applyAsInt(x, z) > 0;
        return !clear(under) && !under.equals("water") && !under.contains("_fence") && !under.contains("_wall");
    }

    private static boolean clear(String b) {
        if (b == null) return true;
        String id = b.contains("[") ? b.substring(0, b.indexOf('[')) : b;
        return id.equals("air") || id.endsWith("_carpet") || id.endsWith("_door") || id.endsWith("_fence_gate") || id.endsWith("_banner") || id.endsWith("torch")
                || id.equals("ladder") || id.equals("bamboo_sapling") || id.equals("snow") || id.equals("vine")
                || Set.of("poppy", "dandelion", "orange_tulip", "cornflower", "white_tulip", "lily_of_the_valley", "allium", "fern", "short_grass", "oxeye_daisy",
                "blue_orchid", "red_mushroom", "dead_bush").contains(id);
    }

    static void same() {
        CityKit k = kit(CityKit.Look.MERCHANT, "");
        List<String> one = blocks(BigCityBuilder.build(CityShape.HARBOUR_FORT, k, 3)), two = blocks(BigCityBuilder.build(CityShape.HARBOUR_FORT, k, 3));
        check("the same city always gets the same blocks", one.equals(two));
        check("another seed cuts its streets another way", !one.equals(blocks(BigCityBuilder.build(CityShape.HARBOUR_FORT, k, 4))));
    }

    private static List<String> blocks(CityBuilder.Plan p) {
        List<String> out = new ArrayList<>(p.size());
        p.forEach((x, y, z, b) -> out.add(x + " " + y + " " + z + " " + b));
        return out;
    }

    private static synchronized void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }

    private BigCityTests() {}
}
