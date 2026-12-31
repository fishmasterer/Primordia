package dev.primordia.core.voyage.headquarters;

import dev.primordia.core.civ.CityBuilder;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

/**
 * A headquarters as its model gives it: the blocks, and the named spots and boxes that rules hang on, so that who stands
 * where and what is used by hand never depends on its shape. Every place is counted from the middle of the plan, east,
 * up and south, in blocks; block (0, 0, 0) spans 0 to 1 each way. In a city y 0 is the ground, in a station it is
 * whatever the model likes.
 *
 * @param blocks the blocks, as a city's are ({@link CityBuilder.Plan}): x, y, z and a block's id, with its state if need be.
 *               In a station, what is left out is open space
 * @param places the box of each of the six places. They may touch, and none may overlap
 * @param air    a station's boxes of air, inside its hull: there one breathes and walks. Empty in a city
 */
public record HqPlan(HqKind.Form form, CityBuilder.Plan blocks, List<Spot> spots, List<Room> places, List<Box> air) {
    public HqPlan {
        spots = List.copyOf(spots);
        places = List.copyOf(places);
        air = List.copyOf(air);
    }

    /** What a spot is for. */
    public enum Use {
        /**
         * Where a visitor's ship docks at a station: the middle of a doorway's sill in the hull, 2 wide and 2.6 high,
         * facing out ({@code ShipDoor.Frame}). There is floor behind it.
         */
        BERTH(4, 0),
        /** Where a visitor's ship lands before a city: the middle of a pad for one ship, facing the gate. */
        PAD(0, 4),
        /** Where one of the empire's own ships waits: at a berth of its own, or on a pad. */
        WAITING(0, 0),
        /** Where the leader is, facing whoever comes in. In {@link HqPlace#SEAT}. */
        LEADER(1, 1),
        /** Who keeps a place: one in each of the other five. The keeper of {@link HqPlace#DOCK} is the dock master. */
        KEEPER(5, 5),
        /** A guard. The first two stand by the leader. */
        GUARD(2, 2),
        /** Someone who lives or works there. */
        PERSON(6, 6),
        /** An envoy's door on Envoys' Row, for an empire each. */
        ENVOY(3, 3),
        /** The board of what is out and what is wanted, on the wall of the Seat or the Dock. The spot is where one stands to read it. */
        BOARD(1, 1),
        /** One of the four great guns: the middle of its foot, facing the way it points at rest. */
        GUN(4, 4),
        /** Where a town's own Embassy goes, on Envoys' Row. */
        EMBASSY(1, 1),
        /** Where a banner hangs: the empire's own, or whoever's has won the place. */
        BANNER(2, 2),
        /** Where the white flag goes up. */
        FLAG(1, 1);

        /** The fewest a station and a city have. */
        public final int station, city;

        Use(int station, int city) {
            this.station = station;
            this.city = city;
        }

        /** Whether it is somebody's place to stand: with floor under it, room to stand, and a way there on foot. */
        public boolean stands() {
            return this == LEADER || this == KEEPER || this == GUARD || this == PERSON || this == ENVOY || this == BOARD;
        }
    }

    /**
     * @param x   the middle of it, as its feet are
     * @param yaw the way it faces, in the game's degrees: 0 south, 90 west, 180 north, 270 east
     */
    public record Spot(Use use, double x, double y, double z, float yaw) {}

    /** Whole blocks, both ends counted in. */
    public record Box(int x0, int y0, int z0, int x1, int y1, int z1) {
        public Box {
            if (x0 > x1 || y0 > y1 || z0 > z1) throw new IllegalArgumentException("a box is given from its lowest corner to its highest");
        }

        public boolean holds(double x, double y, double z) {
            return x >= x0 && x < x1 + 1 && y >= y0 && y < y1 + 1 && z >= z0 && z < z1 + 1;
        }

        public boolean meets(Box b) {
            return x0 <= b.x1 && b.x0 <= x1 && y0 <= b.y1 && b.y0 <= y1 && z0 <= b.z1 && b.z0 <= z1;
        }

        public Box wider(int by) {
            return new Box(x0 - by, y0 - by, z0 - by, x1 + by, y1 + by, z1 + by);
        }

        /** The same after so many quarter turns clockwise, seen from above. */
        public Box turned(int turns) {
            return switch (Math.floorMod(turns, 4)) {
                case 1 -> new Box(-z1, y0, x0, -z0, y1, x1);
                case 2 -> new Box(-x1, y0, -z1, -x0, y1, -z0);
                case 3 -> new Box(z0, y0, -x1, z1, y1, -x0);
                default -> this;
            };
        }

        public Box moved(int x, int y, int z) {
            return new Box(x0 + x, y0 + y, z0 + z, x1 + x, y1 + y, z1 + z);
        }
    }

    public record Room(HqPlace place, Box box) {}

    /** The room a station keeps, whatever model stands there. Each keeps the room it was given when its place was chosen: making this larger gives those that stand no more. */
    public static final Box STATION = new Box(-108, -76, -96, 108, 92, 96);
    /** The ground a city keeps, with its landing field to the south, and how deep and high it may be. */
    public static final Box CITY = new Box(-88, -16, -88, 88, 96, 148);

    public Stream<Spot> all(Use use) {
        return spots.stream().filter(s -> s.use() == use);
    }

    public Optional<Box> box(HqPlace place) {
        return places.stream().filter(r -> r.place() == place).map(Room::box).findFirst();
    }

    /** Which of the six places somewhere is in, if any. */
    public Optional<HqPlace> placeAt(double x, double y, double z) {
        return places.stream().filter(r -> r.box().holds(x, y, z)).map(Room::place).findFirst();
    }

    /** Whether somewhere is in a station's air. */
    public boolean airAt(double x, double y, double z) {
        for (Box b : air) if (b.holds(x, y, z)) return true;
        return false;
    }

    /**
     * The same plan after so many quarter turns clockwise about its middle block, seen from above.
     *
     * @param block turns one block's own state the same way
     */
    public HqPlan turned(int turns, UnaryOperator<String> block) {
        int t = Math.floorMod(turns, 4);
        if (t == 0) return this;
        CityBuilder.Plan to = new CityBuilder.Plan(blocks.half);
        Map<String, String> made = new HashMap<>();
        blocks.forEach((x, y, z, b) -> to.set(t == 1 ? -z : t == 2 ? -x : z, y, t == 1 ? x : t == 2 ? -z : -x, made.computeIfAbsent(b, block)));
        return new HqPlan(form, to, spots.stream().map(s -> new Spot(s.use(), t == 1 ? 1 - s.z() : t == 2 ? 1 - s.x() : s.z(), s.y(),
                t == 1 ? s.x() : t == 2 ? 1 - s.z() : 1 - s.x(), (s.yaw() + 90 * t) % 360)).toList(),
                places.stream().map(r -> new Room(r.place(), r.box().turned(t))).toList(), air.stream().map(b -> b.turned(t)).toList());
    }

    /** The blocks a plan stands on, as a box one high: what the land is made level for. */
    public Box ground() {
        int[] b = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        blocks.forEach((x, y, z, id) -> {
            if (y != 0) return;
            b[0] = Math.min(b[0], x);
            b[1] = Math.min(b[1], z);
            b[2] = Math.max(b[2], x);
            b[3] = Math.max(b[3], z);
        });
        return new Box(b[0], 0, b[1], b[2], 0, b[3]);
    }

    // ---- whether a model will do ------------------------------------------------------------------------------

    /** What is wrong with a model, a line each; empty when the rules can use it. */
    public List<String> problems() {
        List<String> out = new ArrayList<>();
        for (HqPlace p : HqPlace.values()) if (places.stream().filter(r -> r.place() == p).count() != 1) out.add("needs one box for " + p);
        for (int i = 0; i < places.size(); i++) for (int j = i + 1; j < places.size(); j++)
            if (places.get(i).box().meets(places.get(j).box())) out.add(places.get(i).place() + " and " + places.get(j).place() + " overlap");
        for (Use u : Use.values()) {
            long n = all(u).count(), least = form == HqKind.Form.STATION ? u.station : u.city;
            if (n < least) out.add("has " + n + " of " + u + ", needs " + least);
        }
        for (HqPlace p : HqPlace.values())
            if (p != HqPlace.SEAT && all(Use.KEEPER).filter(s -> placeAt(s.x(), s.y(), s.z()).orElse(null) == p).count() != 1) out.add("needs one KEEPER in " + p);
        if (all(Use.LEADER).anyMatch(s -> placeAt(s.x(), s.y(), s.z()).orElse(null) != HqPlace.SEAT)) out.add("the LEADER is not in SEAT");
        Box room = form == HqKind.Form.STATION ? STATION : CITY;
        blocks.forEach((x, y, z, b) -> {
            if (!room.holds(x, y, z) && out.stream().noneMatch(s -> s.startsWith("reaches"))) out.add("reaches " + x + ", " + y + ", " + z + ", out of the room it has");
        });
        if (out.isEmpty()) walk(out);
        return out;
    }

    /** Everyone's place can be walked to from every berth, or in a city from every pad; at a station through air all the way. */
    private void walk(List<String> out) {
        List<Spot> from = all(form == HqKind.Form.STATION ? Use.BERTH : Use.PAD).toList();
        for (Spot s : from) {
            int[] at = start(s);
            if (at == null) {
                out.add("no clear way in with a floor behind the " + s.use() + " at " + where(s));
                continue;
            }
            Set<List<Integer>> seen = reach(at);
            for (Spot to : spots) if (to.use().stands() && !seen.contains(List.of(floor(to.x()), floor(to.y()), floor(to.z()))))
                out.add("no way on foot from the " + s.use() + " at " + where(s) + " to the " + to.use() + " at " + where(to));
        }
    }

    /** Every block that can be stood in on foot from a berth, a pad or anyone's place. */
    public Set<List<Integer>> walked() {
        Set<List<Integer>> all = new HashSet<>();
        for (Spot s : spots) {
            int[] at = s.use() == Use.BERTH || s.use() == Use.PAD ? start(s) : s.use().stands() ? new int[]{floor(s.x()), floor(s.y()), floor(s.z())} : null;
            if (at != null && !all.contains(List.of(at[0], at[1], at[2]))) all.addAll(reach(at));
        }
        return all;
    }

    /** Where someone who has just come in stands: a block and a half in from a doorway, or on the pad. */
    private int[] start(Spot s) {
        double a = Math.toRadians(s.yaw()), in = s.use() == Use.BERTH ? 1.5 : 0;
        if (s.use() == Use.BERTH) for (double across : new double[]{-0.5, 0.5}) for (int up = 0; up < 3; up++)
            if (!open(floor(s.x() + Math.sin(a) * 0.5 + Math.cos(a) * across), floor(s.y()) + up, floor(s.z() - Math.cos(a) * 0.5 + Math.sin(a) * across))) return null;
        int x = floor(s.x() + Math.sin(a) * in), y = floor(s.y()), z = floor(s.z() - Math.cos(a) * in);
        return stand(x, y, z) ? new int[]{x, y, z} : null;
    }

    private Set<List<Integer>> reach(int[] from) {
        Set<List<Integer>> seen = new HashSet<>();
        ArrayDeque<int[]> next = new ArrayDeque<>(List.of(from));
        seen.add(List.of(from[0], from[1], from[2]));
        while (!next.isEmpty()) {
            int[] at = next.poll();
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}})
                for (int up = 1; up >= -1; up--) {
                    int x = at[0] + d[0], y = at[1] + up, z = at[2] + d[1];
                    // A step up needs headroom where it is taken from, one down where it goes to.
                    if (!stand(x, y, z) || up > 0 && !open(at[0], at[1] + 2, at[2]) || up < 0 && !open(x, at[1] + 1, z)) continue;
                    if (seen.add(List.of(x, y, z))) next.add(new int[]{x, y, z});
                }
        }
        return seen;
    }

    private boolean stand(int x, int y, int z) {
        if (Math.max(Math.abs(x), Math.abs(z)) > blocks.half || !open(x, y, z) || !open(x, y + 1, z) || form == HqKind.Form.STATION && !airAt(x + 0.5, y, z + 0.5)) return false;
        return !open(x, y - 1, z);
    }

    /** Blocks one walks through, by the ends of their names. */
    private static final List<String> THIN = List.of("air", "carpet", "banner", "torch", "lantern", "_sign", "_door", "rail", "pressure_plate", "button", "flower", "vine", "light", "station_field");

    /** Whole blocks whose names end as those do. */
    private static final List<String> WHOLE = List.of("sea_lantern", "froglight", "shroomlight");

    /** Which blocks are open, as they are asked for: a plan is made of a few hundred kinds. */
    private static final Map<String, Boolean> OPEN = new java.util.concurrent.ConcurrentHashMap<>();

    /** Whether nothing is in the way at a block: nothing there, or something thin. */
    public boolean open(int x, int y, int z) {
        String b = blocks.get(x, y, z);
        if (b == null) return true;
        return OPEN.computeIfAbsent(b, k -> {
            String id = k.contains("[") ? k.substring(0, k.indexOf('[')) : k;
            return THIN.stream().anyMatch(id::endsWith) && WHOLE.stream().noneMatch(id::endsWith);
        });
    }

    private static int floor(double v) {
        return (int) Math.floor(v);
    }

    private static String where(Spot s) {
        return Arrays.toString(new int[]{floor(s.x()), floor(s.y()), floor(s.z())});
    }
}
