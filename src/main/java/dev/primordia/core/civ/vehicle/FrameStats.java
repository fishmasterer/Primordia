package dev.primordia.core.civ.vehicle;

import dev.primordia.core.civ.vehicle.VehiclePart.Domain;
import dev.primordia.core.civ.vehicle.VehiclePartSpec.Group;
import dev.primordia.core.voyage.ship.ModuleVariant;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;
import dev.primordia.core.voyage.ship.Side;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static dev.primordia.core.civ.vehicle.VehicleTuning.*;

/**
 * What a vehicle built from parts can do: its parts added up. Whether it is any good is {@link VehicleCheck}'s to say.
 *
 * @param domain    land, sea or air, which its parts make it
 * @param weight    what it weighs
 * @param pull      the weight it moves at full speed: the crew's own and its engine's
 * @param speed     blocks a second on the ground it likes best: a road, a river, or for a plane the road or water it takes off from
 * @param openSea   the same out at sea, where a sail helps
 * @param airSpeed  the same in the air, 0 for one that doesn't fly
 * @param rough     the share of its speed it keeps on rough ground
 * @param carry     the weight its wheels or legs hold up
 * @param floats    the weight it keeps afloat
 * @param lift      the weight its wings or gas bags lift
 * @param hull      its hull
 * @param cargo     its cargo, in item slots before they are made up to whole rows
 * @param seats     riders, the driver with them
 * @param turn      degrees a second it turns, in the air for one that flies
 * @param steps     whether it steps up a whole block
 * @param rail      whether it runs on rails: its speed is what it does there
 * @param bore      whether it digs tunnels
 * @param crates    whether it carries cargo parts, which hold its speed down
 * @param heavy     whether it is over {@link VehicleTuning#HEAVY}
 * @param engine    whether it has an engine
 * @param power     its purpose parts' power
 * @param voice     loyalty a day it brings, on top of a mast's; none with a weapon aboard
 * @param purpose   what it is for
 * @param buildTicks how long the Workshop takes
 */
public record FrameStats(Domain domain, int weight, int pull, double speed, double openSea, double airSpeed, double rough, int carry, int floats, int lift,
                         int hull, int cargo, int seats, int turn, boolean steps, boolean rail, boolean bore, boolean crates, boolean heavy, boolean engine, int power, int voice, Purpose purpose,
                         int buildTicks) {

    /** What a vehicle is for. Its parts say: a weapon before all, then what sways, then what harvests, then what carries. */
    public enum Purpose {
        MILITARY("Military"), MISSIONARY("Missionary"), HARVESTER("Harvester"), TRADER("Trader"), NONE("No purpose yet");

        public final String title;

        Purpose(String title) {
            this.title = title;
        }
    }

    /** The cap of one without crates. */
    private static final double FREE = Double.MAX_VALUE;

    public static FrameStats of(ShipLayout l) {
        return of(l, 0);
    }

    /** The same with this much more pull, or less: whoever is in its harnesses is stronger than most, or nobody is. */
    public static FrameStats of(ShipLayout l, int more) {
        List<VehiclePartSpec> all = specs(l);
        Domain domain = domain(l);
        int weight = 0, pull = CREW_PULL + more, carry = 0, floats = 0, wing = 0, bag = 0, hull = 0, cargo = 0, seats = 0, power = 0, voice = 0, turn = 0, sail = 0;
        boolean burner = false, row = false, engine = false, crate = false, steps = false, rail = false, bore = false;
        double rough = 1;
        for (Placed p : l.modules()) weight += p.variant().map(ModuleVariant::mass).orElse(0);
        for (VehiclePartSpec s : all) {
            pull += s.pull();
            carry += s.carry();
            floats += s.floats();
            wing += s.wing();
            bag += s.bag();
            hull += s.hull();
            cargo += s.cargo();
            seats += s.seats();
            turn += s.turn();
            sail += s.sail();
            power += s.power();
            voice += s.voice();
            burner |= s.burner();
            row |= s.row();
            engine |= s.pull() > 0;
            crate |= s.onBed();
            steps |= s.step();
            rail |= s.rail();
            bore |= s.bore();
            if (s.group() == Group.WHEELS) rough = Math.min(rough, s.rough());
        }
        boolean armed = any(all, Group.FIGHT), flies = domain == Domain.AIR, heavy = weight > HEAVY;
        double over = Math.max(0, weight - pull) / OVER_A_SPEED;
        double cap = crate ? VehicleRules.CARGO_SPEED_CAP : FREE;
        double ground = switch (domain) {
            case SEA -> speed(top(all, Group.BOAT), over, cap, 1);
            case AIR -> top(all, Group.WHEELS) == 0 && floats > 0 && wing > 0 ? speed(FLOATS_TOP, over, cap, 1) : speed(top(all, Group.WHEELS), over, cap, steps ? VehicleRules.LEGS_FACTOR : 1);
            default -> {
                int top = top(all, Group.WHEELS), road = rail || steps || top == 0 ? 0 : VehicleRules.ROAD_BONUS;
                yield Math.min(speed(top, over, FREE, 1) + road, crate && !rail ? VehicleRules.CARGO_ROAD_CAP : FREE) * (steps ? VehicleRules.LEGS_FACTOR : 1);
            }
        };
        int air = 0;
        for (VehiclePartSpec s : all) if (s.group() == Group.AIR && s.moves()) air = Math.max(air, s.driven() && bag > 0 ? BALLOON_TOP : s.top());
        int crew = Math.min(MOST_SEATS, row ? seats - 1 : seats);
        Purpose purpose = armed ? Purpose.MILITARY : any(all, Group.SWAY) ? Purpose.MISSIONARY : any(all, Group.HARVEST) ? Purpose.HARVESTER : any(all, Group.TRADE) ? Purpose.TRADER : Purpose.NONE;
        return new FrameStats(domain, weight, pull, ground, domain == Domain.SEA && ground > 0 ? speed(top(all, Group.BOAT) + sail, over, cap, 1) : ground,
                flies ? speed(air, over, cap, 1) : 0, steps ? 1 : rough, carry, floats, wing > 0 ? wing : burner ? bag : 0,
                Math.min(MOST_HULL, (int) Math.round(hull * (domain == Domain.SEA ? SEA_HULL : domain == Domain.AIR ? AIR_HULL : 1))), cargo, Math.max(1, crew), !flies ? heavy ? TURN_HEAVY : TURN_LIGHT : wing > 0 ? TURN_PLANE + turn : TURN_BALLOON,
                steps, rail, bore, crate, heavy, engine, power, armed ? 0 : voice, purpose,
                flies ? AIR_BUILD_TICKS : heavy ? VehicleRules.HEAVY_BUILD_TICKS : VehicleRules.LIGHT_BUILD_TICKS);
    }

    /** Blocks a second with this top speed: a speed less for each {@link VehicleTuning#OVER_A_SPEED} over, never under the least, never over {@code cap}. */
    private static double speed(int top, double over, double cap, double share) {
        if (top == 0) return 0;
        double v = Math.max(VehicleRules.MIN_SPEED, top - over);
        return Math.min(v, cap) * share;
    }

    /** The top speed of what moves it this way: the slowest of them, or 0 with none. */
    private static int top(List<VehiclePartSpec> all, Group g) {
        return all.stream().filter(s -> s.group() == g && s.moves()).mapToInt(VehiclePartSpec::top).min().orElse(0);
    }

    private static boolean any(List<VehiclePartSpec> all, Group g) {
        return all.stream().anyMatch(s -> s.group() == g);
    }

    private static List<VehiclePartSpec> specs(ShipLayout l) {
        List<VehiclePartSpec> out = new ArrayList<>();
        for (Placed p : l.modules()) VehicleParts.spec(p).ifPresent(out::add);
        return out;
    }

    /** Air with anything that lifts, else sea with anything that floats, else land. */
    public static Domain domain(ShipLayout l) {
        List<VehiclePartSpec> all = specs(l);
        return all.stream().anyMatch(s -> s.wing() > 0 || s.bag() > 0) ? Domain.AIR : all.stream().anyMatch(s -> s.floats() > 0) ? Domain.SEA : Domain.LAND;
    }

    /** Blocks a second on this ground. */
    public double on(VehicleRules.Ground g) {
        if (rail && domain == Domain.LAND) return g == VehicleRules.Ground.RAIL ? speed : Math.min(speed, RailRules.CRAWL) * (g == VehicleRules.Ground.OPEN_SEA || g == VehicleRules.Ground.RIVER ? 0.25 : 1);
        boolean water = g == VehicleRules.Ground.OPEN_SEA || g == VehicleRules.Ground.RIVER;
        if (domain == Domain.SEA) return water ? g == VehicleRules.Ground.OPEN_SEA ? openSea : speed : g == VehicleRules.Ground.AIR ? speed : speed * 0.1;
        return switch (g) {
            case ROAD, RAIL -> speed;
            case AIR -> domain == Domain.AIR ? airSpeed : offRoad();
            case ROUGH -> offRoad() * (domain == Domain.LAND ? VehicleRules.offRoad(rough) : rough);
            case OPEN_SEA, RIVER -> domain != Domain.AIR ? offRoad() * 0.25 : floats > 0 ? speed : Math.max(1, speed * 0.25);
        };
    }

    /** What it does off a road before the ground slows it: wheels lose what a road gives them, and crates hold it to less. */
    private double offRoad() {
        if (domain != Domain.LAND || speed == 0) return speed;
        double plain = steps ? speed : speed - VehicleRules.ROAD_BONUS;
        return crates ? Math.min(plain, VehicleRules.CARGO_SPEED_CAP * (steps ? VehicleRules.LEGS_FACTOR : 1)) : plain;
    }

    /** Whether only a large body can drive it. */
    public boolean needsPull() {
        return heavy && !engine;
    }

    /** Spore's three bars, each from 0 to 1. */
    public double speedBar() {
        return Math.min(1, Math.max(airSpeed, Math.max(speed, openSea)) / FULL_SPEED);
    }

    public double healthBar() {
        return Math.min(1, hull / FULL_HEALTH);
    }

    public double powerBar() {
        return Math.min(1, power / FULL_POWER);
    }

    // ---- what its parts make of it, beyond sums ----------------------------------------------------------------

    /**
     * The share of a hit its plates let through on this mount: the front takes two that face ahead, the sides one each.
     * The better sort counts.
     */
    public static double armour(ShipLayout l, Mount m) {
        int front = 0, best = 0;
        boolean left = false, right = false;
        for (Placed p : l.modules()) {
            int a = VehicleParts.spec(p).map(VehiclePartSpec::armour).orElse(0);
            Side way = a == 0 ? null : p.open().orElse(null);
            if (way == null || (m == Mount.FRONT ? way != Side.FRONT : m != Mount.SIDES || way.x == 0)) continue;
            best = Math.max(best, a);
            if (way == Side.FRONT) front++;
            left |= way == Side.LEFT;
            right |= way == Side.RIGHT;
        }
        return front >= 2 || left && right ? 1 - best / 100.0 : 1;
    }

    /** What the build takes, by item or tag, in the order of its parts. */
    public static Map<String, Integer> cost(ShipLayout l) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (Placed p : l.modules()) p.variant().ifPresent(v -> v.cost().forEach((k, n) -> out.merge(k, n, Integer::sum)));
        return out;
    }

    /** How many blocks a cell of it is a side. */
    public static double size(ShipLayout l) {
        return specs(l).stream().anyMatch(s -> s.rail() || s.bore()) ? SMALL : BIG;
    }

    /** The same for any design. */
    public static double size(VehicleDesign d) {
        return d.frame() == null ? BIG : size(d.frame().layout());
    }

    /** Its size in the world, in blocks. */
    public record Box(double wide, double tall) {}

    /** The one box it moves as: its body, without what is only hung on it. */
    public static Box box(ShipLayout l) {
        int x0 = 9, x1 = -1, y0 = 9, y1 = -1;
        for (Placed p : l.modules()) if (!VehicleParts.spec(p).map(VehiclePartSpec::soft).orElse(true)) for (ShipLayout.Cell c : p.cells()) {
            x0 = Math.min(x0, c.x());
            x1 = Math.max(x1, c.x());
            y0 = Math.min(y0, c.y());
            y1 = Math.max(y1, c.y());
        }
        double size = size(l), tall = Math.clamp(size * (0.8 * (y1 - y0 + 1) + 0.3), LEAST_TALL, size == SMALL ? 1.5 : MOST_TALL);
        return new Box(Math.clamp(size * (x1 - x0 + 1 - 0.8), LEAST_WIDE, MOST_WIDE), domain(l) == Domain.SEA ? tall - 0.3 : tall);
    }

    /** How far its hull reaches behind and ahead of its middle, in blocks: for what it stirs up as it goes. */
    public static double[] length(ShipLayout l) {
        double z0 = 99, z1 = -99, size = size(l), o = dev.primordia.core.voyage.ShipMesh.model(l).origin()[2] / (double) ShipLayout.WIDE;
        for (Placed p : l.modules()) if (!VehicleParts.spec(p).map(VehiclePartSpec::soft).orElse(true)) for (ShipLayout.Cell c : p.cells()) {
            z0 = Math.min(z0, c.z() + o);
            z1 = Math.max(z1, c.z() + 1 + o);
        }
        return z0 > z1 ? new double[]{-1, 1} : new double[]{z0 * size, z1 * size};
    }

    /** What someone on foot walks on and into, in blocks from the middle of its floor: all of it but wheels, wings, sails, bags, banners and the like. */
    public static List<double[]> solid(ShipLayout l) {
        return dev.primordia.core.voyage.ship.HullWalk.boxes(l, size(l), size(l), p -> VehicleParts.spec(p).map(s -> !s.soft()).orElse(false));
    }

    /** The same for any design: one from before parts is its body, up to its deck. */
    public static List<double[]> solid(VehicleDesign d) {
        if (d.frame() != null) return solid(d.frame().layout());
        VehicleMesh.Frame f = VehicleMesh.frame(d.chassis());
        return List.of(new double[]{-f.hw() * BIG, 0, -f.hl() * BIG, f.hw() * BIG, f.deck() * BIG, f.hl() * BIG});
    }

    /** Whether it has a tap rig, which works a Claim Post it is parked by. */
    public static boolean taps(ShipLayout l) {
        return specs(l).stream().anyMatch(s -> s.group() == Group.HARVEST && !s.bore() && s.work() == null);
    }

    /**
     * A place to sit: across, up and along from the vehicle's foot in blocks, up being what is sat on.
     *
     * @param turn   the quarter turns to the right it faces
     * @param room   how high whoever sits there may be, in blocks: a cabin has a roof
     * @param wide   how wide they may be, beside the next one
     * @param floor  how far under it the feet have room to hang
     * @param stands whether it is a perch to stand on
     * @param closed whether it is in a closed cabin
     * @param edge   how far its front edge is from its middle
     * @param ahead  how far before its middle whoever sits there may reach
     * @param pull   for a harness, the weight a body of a person's height pulls in it, walking ahead on the ground; else 0
     */
    public record Place(double x, double y, double z, int turn, double room, double wide, double floor, boolean stands, boolean closed, double edge, double ahead, int pull) {
        /** What a body is fitted to. */
        public dev.primordia.core.anim.Seated.Seat seat() {
            return new dev.primordia.core.anim.Seated.Seat(edge, floor, room, wide, ahead);
        }
    }

    /** Where each animal in its pen stands, across, up and along from the vehicle's foot in blocks; empty without a pen. */
    public static List<double[]> stalls(ShipLayout l) {
        Placed pen = l.modules().stream().filter(p -> VehicleParts.spec(p).map(s -> s.work() == Work.PEN).orElse(false)).findFirst().orElse(null);
        if (pen == null) return List.of();
        float[] o = dev.primordia.core.voyage.ShipMesh.model(l).origin();
        double size = size(l), x = pen.cells().stream().mapToDouble(c -> c.x() + 0.5).average().orElse(0), z = pen.cells().stream().mapToDouble(c -> c.z() + 0.5).average().orElse(0);
        int y = pen.cells().stream().mapToInt(ShipLayout.Cell::y).min().orElse(0);
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < Work.PEN_ROOM; i++) {
            double[] at = Work.stall(i);
            out.add(new double[]{size * (x + at[0] + o[0] / ShipLayout.WIDE), size * (y + 2 / 16.0 + o[1] / ShipLayout.HIGH), size * (z + at[1] + o[2] / ShipLayout.WIDE)});
        }
        return out;
    }

    /** Where those who sleep in its bunks lie, across, up and along from the vehicle's foot in blocks; empty without a bunk. */
    public static List<double[]> bunks(ShipLayout l) {
        float[] o = dev.primordia.core.voyage.ShipMesh.model(l).origin();
        double size = size(l);
        List<double[]> out = new ArrayList<>();
        for (Placed bunk : l.modules()) {
            if (VehicleParts.spec(bunk).map(s -> s.comfort() != Comfort.BUNK).orElse(true)) continue;
            double x = bunk.cells().stream().mapToDouble(c -> c.x() + 0.5).average().orElse(0), z = bunk.cells().stream().mapToDouble(c -> c.z() + 0.5).average().orElse(0);
            int y = bunk.cells().stream().mapToInt(ShipLayout.Cell::y).min().orElse(0);
            for (int i = 0; i < Comfort.SLEEPERS; i++)
                out.add(new double[]{size * (x + o[0] / ShipLayout.WIDE), size * (y + BERTHS[i] / 16.0 + o[1] / ShipLayout.HIGH), size * (z + o[2] / ShipLayout.WIDE)});
        }
        return out;
    }

    /** How high the mattresses of a bunk are, in its file's pixels. */
    private static final double[] BERTHS = {6, 19};

    /** Where its riders sit, the driver first and then from the front back. */
    public static List<Place> seats(ShipLayout l) {
        Placed helm = VehicleParts.helm(l).orElse(null);
        List<Placed> benches = l.modules().stream().filter(p -> VehicleParts.spec(p).map(s -> s.seats() > 0).orElse(false))
                .sorted(java.util.Comparator.comparing((Placed p) -> p != helm).thenComparingInt(p -> -p.z()).thenComparingInt(Placed::y)).toList();
        List<Place> out = new ArrayList<>();
        float[] o = dev.primordia.core.voyage.ShipMesh.model(l).origin();
        double size = size(l), px = size / 16;
        for (Placed p : benches) {
            int n = VehicleParts.spec(p).orElseThrow().seats();
            if (VehicleParts.spec(p).orElseThrow().harness()) {
                out.add(harness(p, o, size));
                continue;
            }
            if (n == 1 && p.size().cells() > 1) {
                out.add(broad(p, o, size));
                continue;
            }
            for (int i = 0; i < n; i++) {
                List<ShipLayout.Cell> cells = p.cells();
                ShipLayout.Cell c = cells.get(cells.size() > 1 ? i % cells.size() : 0);
                // Two on a bench sit side by side, across the way it faces.
                boolean pair = n > 1 && cells.size() == 1;
                double side = pair ? i == 0 ? -SIDE : SIDE : 0;
                boolean across = p.turn() % 2 == 0;
                double[] high = high(p, side);
                out.add(new Place(size * (c.x() + 0.5 + (across ? side : 0) + o[0] / ShipLayout.WIDE), size * (c.y() + o[1] / ShipLayout.HIGH) + px * high[0],
                        size * (c.z() + 0.5 + (across ? 0 : side) + o[2] / ShipLayout.WIDE), p.turn(), high[1] < 0 ? ROOM : Math.min(ROOM, px * (high[1] - high[0])),
                        size * (pair ? 2 * SIDE + 0.1 : 0.9), px * high[0], high[0] <= PERCH,
                        VehicleParts.spec(p).orElseThrow().comfort() == Comfort.CABIN, EDGE * size, dev.primordia.core.anim.Seated.AHEAD, 0));
            }
        }
        return out;
    }

    /** The place in a harness: on its own feet between the shafts, with the vehicle behind it. */
    private static Place harness(Placed p, float[] o, double size) {
        double x = p.cells().stream().mapToDouble(c -> c.x() + 0.5).average().orElse(0), z = p.cells().stream().mapToDouble(c -> c.z() + 0.5).average().orElse(0);
        int y = p.cells().stream().mapToInt(ShipLayout.Cell::y).min().orElse(0);
        return new Place(size * (x + o[0] / ShipLayout.WIDE), size * (y + o[1] / ShipLayout.HIGH), size * (z + o[2] / ShipLayout.WIDE), p.turn(), GREAT_ROOM, size * 0.9, 0, true, false, EDGE * size,
                size, VehicleParts.spec(p).orElseThrow().pull());
    }

    /** The place on a seat for one of more than a cell: it is sat on in the middle of it all, and has all its room. */
    private static Place broad(Placed p, float[] o, double size) {
        List<ShipLayout.Cell> cells = p.cells();
        double x = cells.stream().mapToDouble(c -> c.x() + 0.5).average().orElse(0), z = cells.stream().mapToDouble(c -> c.z() + 0.5).average().orElse(0), px = size / 16;
        int y = cells.stream().mapToInt(ShipLayout.Cell::y).min().orElse(0), across = p.size().wide(), along = p.size().length();
        double[] high = high(p, 8 * across, 8 * along);
        return new Place(size * (x + o[0] / ShipLayout.WIDE), size * (y + o[1] / ShipLayout.HIGH) + px * high[0], size * (z + o[2] / ShipLayout.WIDE), p.turn(),
                high[1] < 0 ? GREAT_ROOM : Math.min(GREAT_ROOM, px * (high[1] - high[0])), size * (across - 0.1), px * high[0], high[0] <= PERCH,
                VehicleParts.spec(p).orElseThrow().comfort() == Comfort.CABIN, size * (EDGE + 0.2 * (along - 1)), size * (0.5 + 0.5 * along), 0);
    }

    /**
     * How high a part is sat on this far to the side of its middle, in its file's pixels (16 to a cell), and where its roof begins there, or -1
     * for none. It is sat on at the highest thing there that isn't a wall or a roof.
     */
    private static double[] high(Placed p, double side) {
        return high(p, 16 * (0.5 + side), 8);
    }

    private static double[] high(Placed p, double x, double z) {
        double seat = -1, floor = -1, roof = -1;
        for (var b : p.variant().map(dev.primordia.core.voyage.ship.ModuleVariant::boxes).orElse(List.of())) {
            if (b.x0() > x || b.x1() < x || b.z0() > z || b.z1() < z) continue;
            boolean glass = b.mat() == dev.primordia.core.voyage.ShipMesh.Mat.GLASS;
            if (!glass && b.y1() <= SAT) seat = Math.max(seat, b.y1());
            else if (!glass && b.y1() <= LOOKOUT) floor = Math.max(floor, b.y1());
            else roof = Math.max(roof, glass ? b.y1() : b.y0()); // a pane is drawn as a block, but there is room inside it
        }
        // One up on a pole, such as a lookout's nest, has nothing lower to sit on.
        return new double[]{seat >= 0 ? seat : floor >= 0 ? floor : 8, roof};
    }

    /** How far from the middle of a bench each of two sits, in cells, and the most room over a seat, in blocks. */
    private static final double SIDE = 0.24, ROOM = 2.2;
    /** How far the front edge of a seat one cell big is from its middle, in cells, and the most room over a broad one, in blocks. */
    public static final double EDGE = 0.28;
    private static final double GREAT_ROOM = 3.6;
    /** The highest a part's seat is, the highest a lookout's floor is and the highest a perch to stand on is, in its file's pixels. */
    private static final double SAT = 9, LOOKOUT = 14, PERCH = 2.5;

    /** The same for a design from before parts: its driver on the bench of a cart, or on the seat at a boat's helm, and the rest on its floor. */
    public static List<Place> seats(VehicleDesign d) {
        if (d.frame() != null) return seats(d.frame().layout());
        VehicleMesh.Frame f = VehicleMesh.frame(d.chassis());
        boolean sea = d.chassis().domain == VehiclePart.Domain.SEA;
        List<Place> out = new ArrayList<>();
        for (int i = 0; i < VehicleRules.stats(d).seats(); i++) {
            double x = i == 0 ? 0 : i % 2 == 1 ? -0.35 : 0.35, y, z, floor;
            if (sea) {
                boolean helm = i == 0, bow = d.chassis() == VehiclePart.BARGE && i <= 2;
                y = helm || bow ? f.deck() * 0.72 + 0.035 : 0.13;
                z = helm ? -f.hl() * 0.62 : bow ? f.hl() * 0.62 : 0.2;
                floor = helm || bow ? y - 0.13 : 0;
            } else {
                y = i == 0 ? f.deck() + 0.495 : f.deck() + 0.04;
                z = i == 0 ? f.hl() - 0.28 : f.hl() - 0.35 - (i + 1) / 2 * 0.9;
                floor = i == 0 ? 0.455 : 0;
            }
            out.add(new Place(BIG * x, BIG * y, BIG * z, 0, ROOM, BIG * (i == 0 ? 0.9 : 0.7), BIG * floor, false, false, BIG * EDGE, dev.primordia.core.anim.Seated.AHEAD, 0));
        }
        return out;
    }

    /** The first part that answers to one of the game's older rules' parts. */
    public static Optional<Placed> part(ShipLayout l, VehiclePart is) {
        return l.modules().stream().filter(p -> VehicleParts.spec(p).map(s -> s.is().equals(is.id)).orElse(false)).findFirst();
    }
}
