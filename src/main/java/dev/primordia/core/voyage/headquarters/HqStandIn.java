package dev.primordia.core.voyage.headquarters;

import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.voyage.headquarters.HqPlan.Box;
import dev.primordia.core.voyage.headquarters.HqPlan.Room;
import dev.primordia.core.voyage.headquarters.HqPlan.Spot;
import dev.primordia.core.voyage.headquarters.HqPlan.Use;

import java.util.ArrayList;
import java.util.List;

/**
 * A plain headquarters of each form, with everything the rules need and no looks: it stands wherever a kind has no model
 * of its own yet, and shows a model's maker what goes where. One hall runs north from the dock to the seat, with the four
 * other places opening off it.
 */
public final class HqStandIn {
    private HqStandIn() {}

    /** Half the hall's width, how high the rooms are, and how far north and south the hall runs. */
    private static final int WAY = 4, HIGH = 8, NORTH = -48, SOUTH = 40;
    private static final Box SEAT = new Box(-12, 1, NORTH, 12, 14, -25), DOCK = new Box(-14, 1, 21, 14, HIGH, SOUTH),
            HALL = new Box(-WAY, 1, -23, WAY, HIGH, 19),
            EXCHANGE = new Box(-20, 1, 4, -WAY - 2, HIGH, 18), YARD = new Box(WAY + 2, 1, 4, 20, HIGH, 18),
            ROW = new Box(-20, 1, -18, -WAY - 2, HIGH, 0), OWN = new Box(WAY + 2, 1, -18, 20, HIGH, 0);

    private static final class Draft {
        final CityBuilder.Plan blocks = new CityBuilder.Plan(56);
        final List<Spot> spots = new ArrayList<>();

        void fill(Box b, String id) {
            for (int x = b.x0(); x <= b.x1(); x++) for (int y = b.y0(); y <= b.y1(); y++) for (int z = b.z0(); z <= b.z1(); z++) blocks.set(x, y, z, id);
        }

        /** A room: its floor, walls and roof one block outside the box. */
        void room(Box b, String floor, String wall) {
            Box s = b.wider(1);
            for (int x = s.x0(); x <= s.x1(); x++) for (int y = s.y0(); y <= s.y1(); y++) for (int z = s.z0(); z <= s.z1(); z++) {
                boolean shell = x == s.x0() || x == s.x1() || y == s.y0() || y == s.y1() || z == s.z0() || z == s.z1();
                if (!shell) continue;
                boolean lit = y == s.y1() && Math.floorMod(x, 5) == 0 && Math.floorMod(z, 5) == 0;
                blocks.set(x, y, z, y == s.y0() ? floor : lit ? "minecraft:sea_lantern" : wall);
            }
        }

        void spot(Use use, double x, double y, double z, float yaw) {
            spots.add(new Spot(use, x, y, z, yaw));
        }
    }

    public static HqPlan station(HqModels.Dress dress) {
        Draft d = halls(dress);
        // Two berths on each side of the dock.
        for (int z : new int[]{26, 35}) for (int side : new int[]{-1, 1}) {
            int wall = side * (DOCK.x1() + 1);
            d.fill(new Box(wall, 1, z - 1, wall, 3, z), "minecraft:air");
            d.spot(Use.BERTH, wall + (side > 0 ? 1 : 0), 1, z, side > 0 ? 270 : 90);
        }
        for (int x : new int[]{-13, 13}) d.spot(Use.WAITING, x, 10, SOUTH + 30, 0);
        return new HqPlan(HqKind.Form.STATION, d.blocks, d.spots, rooms(), List.of(SEAT, DOCK, HALL, EXCHANGE, YARD, ROW, OWN,
                // The doorways between the hall and each room, a wall thick.
                new Box(-2, 1, -24, 2, 4, -24), new Box(-2, 1, 20, 2, 4, 20),
                new Box(-WAY - 1, 1, 10, -WAY - 1, 4, 12), new Box(WAY + 1, 1, 10, WAY + 1, 4, 12),
                new Box(-WAY - 1, 1, -10, -WAY - 1, 4, -8), new Box(WAY + 1, 1, -10, WAY + 1, 4, -8)));
    }

    public static HqPlan city(HqModels.Dress dress) {
        Draft d = halls(dress);
        // The dock is a hall with its front open, and the pads are the ground before it.
        d.fill(new Box(-6, 1, SOUTH + 1, 6, 5, SOUTH + 1), "minecraft:air");
        d.fill(new Box(-50, 0, SOUTH + 2, 50, 0, 56), "minecraft:smooth_stone");
        for (int x : new int[]{-37, -13, 13, 37}) d.spot(Use.PAD, x, 1, 49.5, 180);
        return new HqPlan(HqKind.Form.CITY, d.blocks, d.spots, rooms(), List.of());
    }

    private static List<Room> rooms() {
        return List.of(new Room(HqPlace.DOCK, DOCK), new Room(HqPlace.SEAT, SEAT), new Room(HqPlace.EXCHANGE, EXCHANGE),
                new Room(HqPlace.YARD, YARD), new Room(HqPlace.ROW, ROW), new Room(HqPlace.OWN, OWN));
    }

    /** What both forms share: the hall, the six places, and who stands in them. */
    private static Draft halls(HqModels.Dress dress) {
        Draft d = new Draft();
        String floor = "minecraft:polished_andesite", wall = "minecraft:light_gray_concrete", cloth = "minecraft:" + dress.colour() + "_wool";
        for (Box b : List.of(EXCHANGE, YARD, ROW, OWN, DOCK, HALL, SEAT)) d.room(b, floor, wall);
        // The hall's ends and its four side doors.
        d.fill(new Box(-2, 1, -24, 2, 4, -24), "minecraft:air");
        d.fill(new Box(-2, 1, 20, 2, 4, 20), "minecraft:air");
        for (int z : new int[]{10, -10}) for (int side : new int[]{-1, 1}) d.fill(new Box(side * (WAY + 1), 1, z, side * (WAY + 1), 4, z + 2), "minecraft:air");
        d.fill(new Box(0, 0, -44, 0, 0, SOUTH), cloth); // one line of their colour from the dock to the seat
        // The dais.
        d.fill(new Box(-4, 1, NORTH, 4, 1, NORTH + 5), "minecraft:polished_deepslate");
        d.spot(Use.LEADER, 0.5, 2, NORTH + 3.5, 0);
        d.spot(Use.GUARD, -2.5, 2, NORTH + 4.5, 0);
        d.spot(Use.GUARD, 3.5, 2, NORTH + 4.5, 0);
        d.spot(Use.BOARD, 9.5, 1, -36.5, 270);
        d.spot(Use.KEEPER, 0.5, 1, 24.5, 0);
        d.spot(Use.KEEPER, -15.5, 1, 11.5, 270);
        d.spot(Use.KEEPER, 16.5, 1, 11.5, 90);
        d.spot(Use.KEEPER, -15.5, 1, -8.5, 270);
        d.spot(Use.KEEPER, 16.5, 1, -8.5, 90);
        for (int z : new int[]{-16, -13, -3}) d.spot(Use.ENVOY, -18.5, 1, z + 0.5, 270);
        d.spot(Use.EMBASSY, -9.5, 1, -15.5, 180);
        int[][] people = {{-2, 30}, {8, 24}, {-10, 6}, {10, 6}, {10, -16}, {-3, -30}};
        for (int[] p : people) d.spot(Use.PERSON, p[0] + 0.5, 1, p[1] + 0.5, 0);
        for (int x : new int[]{-11, 11}) for (int z : new int[]{-30, 24}) d.spot(Use.GUN, x + 0.5, z < 0 ? 16 : HIGH + 2, z + 0.5, z < 0 ? 180 : 0);
        for (int x : new int[]{-8, 9}) d.spot(Use.BANNER, x, 5, NORTH + 0.5, 0);
        d.spot(Use.FLAG, 0.5, 16, -36.5, 0);
        return d;
    }
}
