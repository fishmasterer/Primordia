package dev.primordia.core.civ;

import dev.primordia.core.civ.rival.DoorRules;
import dev.primordia.core.dwell.Dwelling;

import java.util.ArrayList;
import java.util.List;

/**
 * What stands at a door (docs/doors.md), over the way of a low city that {@link LowGround} draws: x and z from the way's middle, y from the floor of
 * the landing stage or the gatehouse. Each stage holds all of the one before. Pure.
 */
public final class DoorShape {
    private DoorShape() {}

    /** One block. In a yard on the land, floor blocks stand on ground filled in under them. */
    public record Block(int x, int y, int z, String state) {}

    /** Where the yard before a gatehouse begins and ends, half its width, and how high it is cleared. */
    public static final int YARD_FROM = LowGround.MOUTH + 1, YARD_TO = LowGround.MOUTH + 8, YARD = LowGround.MOUTH, CLEAR = 8;
    /** How far the quay of a door town goes round the landing stage. */
    public static final int QUAY = LowGround.STAGE + 3;

    /** Where the door's keeper stands: in a pool in the landing stage, or in the yard behind the barrels. */
    public static int[] keeper(Dwelling home) {
        return home == Dwelling.WATER ? new int[] {0, 0, -5} : new int[] {0, 1, YARD_FROM + 4};
    }

    /** Where the two guards of a door town stand. */
    public static List<int[]> guards(Dwelling home) {
        int[] k = keeper(home);
        return List.of(new int[] {-3, k[1], k[2]}, new int[] {3, k[1], k[2]});
    }

    /** Where one who comes to trade stands: before the keeper. */
    public static int[] customer(Dwelling home) {
        int[] k = keeper(home);
        return new int[] {0, 1, home == Dwelling.WATER ? k[2] + 2 : k[2] - 3};
    }

    /** A block of the stall that shows whether it stands. */
    public static Block mark(Dwelling home) {
        return new Block(2, 1, home == Dwelling.WATER ? -4 : YARD_FROM + 3, "barrel[facing=up]");
    }

    public static List<Block> of(Dwelling home, DoorRules.Stage stage) {
        List<Block> out = new ArrayList<>();
        if (home == Dwelling.WATER) sea(out, stage);
        else land(out, stage);
        return out;
    }

    private static void sea(List<Block> out, DoorRules.Stage stage) {
        for (int x = -3; x <= 3; x++) out.add(new Block(x, -1, -5, "prismarine_bricks"));
        for (int x = -3; x <= 3; x++) out.add(new Block(x, 0, -5, "water"));
        stall(out, mark(Dwelling.WATER), "sea_lantern");
        if (stage.ordinal() >= DoorRules.Stage.REST_STOP.ordinal()) {
            awning(out, -6, -3, "prismarine_wall", "cyan_wool");
            rest(out, "cyan", 3, 4, -4, 4, "prismarine_brick_stairs");
        }
        if (stage != DoorRules.Stage.DOOR_TOWN) return;
        for (int x = -QUAY; x <= QUAY; x++) for (int z = -QUAY; z <= QUAY; z++) {
            int far = Math.max(Math.abs(x), Math.abs(z));
            if (far <= LowGround.STAGE) continue;
            boolean pile = far == QUAY && x % 3 == 0 && z % 3 == 0 && (x % 9 == 0 || z % 9 == 0) && (x == 0 || Math.abs(x) == QUAY) && (z == 0 || Math.abs(z) == QUAY);
            out.add(new Block(x, 0, z, far == QUAY ? "dark_prismarine" : "prismarine_bricks"));
            for (int y = -1; pile && y >= -6; y--) out.add(new Block(x, y, z, "dark_prismarine"));
            if (pile && x != 0 && z != 0) {
                out.add(new Block(x, 1, z, "prismarine_wall"));
                out.add(new Block(x, 2, z, "sea_lantern"));
            }
        }
        crane(out, QUAY - 1, 4, 1, 4, "stripped_warped_stem");
    }

    private static void land(List<Block> out, DoorRules.Stage stage) {
        for (int x = -YARD; x <= YARD; x++) for (int z = YARD_FROM; z <= YARD_TO; z++)
            out.add(new Block(x, 0, z, Math.abs(x) == YARD || z == YARD_TO ? "polished_deepslate" : "polished_tuff"));
        stall(out, mark(Dwelling.UNDERGROUND), "shroomlight");
        if (stage.ordinal() >= DoorRules.Stage.REST_STOP.ordinal()) {
            awning(out, YARD_FROM + 3, YARD_TO, "deepslate_brick_wall", "orange_wool");
            rest(out, "orange", 5, YARD_FROM + 1, -6, YARD_FROM + 1, "deepslate_brick_stairs");
        }
        if (stage != DoorRules.Stage.DOOR_TOWN) return;
        for (int x = -YARD; x <= YARD; x++) for (int z = YARD_FROM + 3; z <= YARD_TO; z++) {
            if (Math.abs(x) != YARD && (z != YARD_TO || Math.abs(x) <= 4)) continue;
            boolean corner = Math.abs(x) == YARD && (z == YARD_TO || z == YARD_FROM + 3);
            out.add(new Block(x, 1, z, corner ? "chiseled_tuff_bricks" : "deepslate_brick_wall"));
            if (corner) out.add(new Block(x, 2, z, "shroomlight"));
        }
        crane(out, -YARD + 1, YARD_FROM + 4, -1, 3, "stripped_dark_oak_log");
    }

    /** Two barrels with a light on each, and room between them to talk over. */
    private static void stall(List<Block> out, Block mark, String light) {
        for (int side : new int[] {-1, 1}) {
            out.add(new Block(side * mark.x(), mark.y(), mark.z(), mark.state()));
            out.add(new Block(side * mark.x(), mark.y() + 1, mark.z(), light));
        }
    }

    /** A roof of striped cloth on four posts over the stall. */
    private static void awning(List<Block> out, int z0, int z1, String post, String cloth) {
        for (int x : new int[] {-4, 4}) for (int z : new int[] {z0, z1}) for (int y = 1; y <= 3; y++) out.add(new Block(x, y, z, post));
        for (int x = -4; x <= 4; x++) for (int z = z0; z <= z1; z++) out.add(new Block(x, 4, z, (x & 1) == 0 ? cloth : "white_wool"));
    }

    /** A bed to sleep in, and a fire with a bench beside it. */
    private static void rest(List<Block> out, String colour, int bx, int bz, int fx, int fz, String bench) {
        out.add(new Block(bx, 1, bz, colour + "_bed[part=foot,facing=east]"));
        out.add(new Block(bx + 1, 1, bz, colour + "_bed[part=head,facing=east]"));
        out.add(new Block(fx, 1, fz, "campfire[lit=true]"));
        out.add(new Block(fx + 2, 1, fz, bench + "[facing=east]"));
    }

    /** A post with an arm out over the edge and a barrel on its chain. */
    private static void crane(List<Block> out, int x, int z, int side, int arm, String wood) {
        for (int y = 1; y <= 7; y++) out.add(new Block(x, y, z, wood + "[axis=y]"));
        for (int i = 1; i <= arm; i++) out.add(new Block(x + side * i, 7, z, wood + "[axis=x]"));
        for (int y = 6; y >= 4; y--) out.add(new Block(x + side * arm, y, z, "chain[axis=y]"));
        out.add(new Block(x + side * arm, 3, z, "barrel[facing=up]"));
    }
}
