package dev.primordia.core.civ.road;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntFunction;

/**
 * What a road's bridge is built of, column by column (docs/roads.md, "Bridges"): a deck wide enough for the widest vehicle
 * on any slant, kerbs and railings with lanterns, girders or arches under it, and braced piers.
 */
public final class BridgeShape {
    private BridgeShape() {}

    /**
     * How far a deck reaches to each side of its middle: 7 wide between its railings. The widest vehicle is 2.8 blocks
     * where it touches things and looks up to about 5 with its legs out.
     */
    public static final int DECK = 3;
    /** The same for a cutting or a tunnel: 5 wide between its walls. */
    public static final int WALLED = 2;
    /** A road widens to its bridge over this many columns before it, the nearer of them as wide as the deck. */
    public static final int APPROACH = 6, FULL_APPROACH = 4;
    /** A lantern stands on both railings at every pier, and a plain post halfway between. */
    private static final int PIER = RoadRules.PIER_EVERY;
    /** Round every column of a bridge the deck reaches this far in each direction, however the road bends. */
    private static final int TURN = 2;
    /** Columns ahead and behind that can touch one, however the road bends. */
    private static final int NEAR = 12;

    /** The eight spots round one: on a slant the railing needs the corners too, to hold together. */
    private static final int[][] ROUND = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

    /** How a piece is put in: the deck, what stands on its edge, what hangs under it, a leg down to the ground. */
    public enum Role { DECK, EDGE, HANG, LEG }

    /** One block, in the game's own words ({@code minecraft:oak_log[axis=x]}). A leg goes from here down to the ground. */
    public record Piece(int x, int y, int z, String block, Role role) {}

    /** The woods or stone a bridge is made of: its planks, its dark edge, and their fence, stair and slab. */
    private record Kit(String deck, String edge, String fence, String stairs, String slab, String post, boolean stone) {}

    private static Kit kit(int tier) {
        return switch (tier) {
            case 0 -> new Kit("oak_planks", "stripped_spruce_log", "oak_fence", "spruce_stairs", "spruce_slab", "spruce_log", false);
            case 1 -> new Kit("spruce_planks", "stripped_dark_oak_log", "spruce_fence", "dark_oak_stairs", "dark_oak_slab", "dark_oak_log", false);
            default -> new Kit("stone_bricks", "polished_andesite", "stone_brick_wall", "stone_brick_stairs", "stone_brick_slab", "chiseled_stone_bricks", true);
        };
    }

    /** The slab on the low side of a step in a deck. */
    public static String step(int tier) {
        return tier == 0 ? "minecraft:oak_slab" : tier == 1 ? "minecraft:spruce_slab" : "minecraft:stone_brick_slab";
    }

    /** How far the road reaches to each side of its middle at column {@code i}. */
    public static int half(List<RouteLine.Point> cols, List<RoadRules.Cell> cells, int i) {
        RoadRules.Kind k = cells.get(i).kind();
        if (cells.get(i).deck()) return deck(cols, i);
        if (k != RoadRules.Kind.GROUND) return WALLED;
        int wide = RoadRules.HALF_WIDTH;
        for (int d = 1; d <= APPROACH; d++)
            for (int j : new int[]{i - d, i + d}) {
                if (j < 0 || j >= cells.size() || cells.get(j).kind() == RoadRules.Kind.GROUND) continue;
                wide = Math.max(wide, cells.get(j).deck() && d <= FULL_APPROACH ? deck(cols, i) : WALLED);
            }
        return wide;
    }

    /** A deck's reach here: one more on a slant, where a row across the road is cut at an angle, so it is as wide there. */
    private static int deck(List<RouteLine.Point> cols, int i) {
        RouteLine.Point a = cols.get(Math.max(0, i - 4)), b = cols.get(Math.min(cols.size() - 1, i + 4));
        int dx = Math.abs(b.x() - a.x()), dz = Math.abs(b.z() - a.z());
        return 2 * Math.min(dx, dz) >= Math.max(dx, dz) ? DECK + 1 : DECK;
    }

    /** The block of the deck itself, {@code side} blocks from its middle. */
    public static String deck(List<RouteLine.Point> cols, int i, int side, int tier) {
        Kit k = kit(tier);
        if (Math.abs(side) < deck(cols, i)) return "minecraft:" + k.deck;
        return "minecraft:" + k.edge + (k.stone ? "" : "[axis=" + along(cols, i) + "]");
    }

    private static String along(List<RouteLine.Point> cols, int i) {
        return RouteLine.alongX(cols, i) ? "x" : "z";
    }

    /**
     * How far down the ravine's walls a bridge is braced from. Deeper than that under a level deck, no leg goes to the bottom
     * (0.39.0 playtest: "instead of building supports from the walls of the ravine, it build supports vertically all the way down").
     */
    static final int BRACE = 7;
    /** The widest drop crossed that way. Over a wider valley the bridge walks across on its legs. */
    static final int RAVINE = 40;

    /** The columns of a drop between two walls that column {@code i} is over, first and last, or null: then its legs reach the ground. */
    static int[] ravine(List<RoadRules.Cell> cells, int i, IntFunction<RoadRules.Ground> floor) {
        int y = cells.get(i).y(), a = i, b = i;
        if (!deep(cells, i, y, floor)) return null;
        while (deep(cells, a - 1, y, floor) && b - a < RAVINE) a--;
        while (deep(cells, b + 1, y, floor) && b - a < RAVINE) b++;
        // A wall at both ends, up to the same height: not a bridge on its way down to low ground.
        return b - a < RAVINE && wall(cells, a - 1, y, floor) && wall(cells, b + 1, y, floor) ? new int[]{a, b} : null;
    }

    private static boolean deep(List<RoadRules.Cell> cells, int i, int y, IntFunction<RoadRules.Ground> floor) {
        return i >= 0 && i < cells.size() && cells.get(i).deck() && cells.get(i).y() == y && floor.apply(i) != null && floor.apply(i).y() < y - BRACE - 1;
    }

    private static boolean wall(List<RoadRules.Cell> cells, int i, int y, IntFunction<RoadRules.Ground> floor) {
        return i >= 0 && i < cells.size() && Math.abs(cells.get(i).y() - y) <= 1 && floor.apply(i) != null && floor.apply(i).y() >= y - BRACE - 1;
    }

    /** Every piece of a bridge's column {@code i}, over the ground {@code floor}. */
    public static List<Piece> column(List<RouteLine.Point> cols, List<RoadRules.Cell> cells, int i, int tier, IntFunction<RoadRules.Ground> floorAt) {
        Kit k = kit(tier);
        int y = cells.get(i).y();
        String along = along(cols, i), across = along.equals("x") ? "z" : "x";
        Map<String, Piece> out = new LinkedHashMap<>();
        int wide = deck(cols, i);
        for (int s = -wide; s <= wide; s++) put(out, RouteLine.side(cols, i, s), y, deck(cols, i, s, tier), Role.DECK);

        // The railing goes round whatever the road covers here, so that a bend never puts a post in the way.
        Set<Long> road = new HashSet<>();
        for (int j = Math.max(0, i - NEAR); j <= Math.min(cells.size() - 1, i + NEAR); j++) {
            if (Math.abs(cells.get(j).y() - y) > 6) continue;
            int half = half(cols, cells, j);
            for (int s = -half; s <= half; s++) road.add(RouteLine.side(cols, j, s).key());
        }
        // The outside of a bend, which no row across the road reaches: enough of a square round the middle to turn on.
        List<RouteLine.Point> floor = new ArrayList<>();
        for (int s = -wide; s <= wide; s++) floor.add(RouteLine.side(cols, i, s));
        Set<Long> rows = Set.copyOf(road);
        for (int j = Math.max(0, i - NEAR); j <= Math.min(cells.size() - 1, i + NEAR); j++) {
            if (!cells.get(j).deck()) continue;
            for (int dx = -TURN; dx <= TURN; dx++) for (int dz = -TURN; dz <= TURN; dz++) {
                RouteLine.Point p = new RouteLine.Point(cols.get(j).x() + dx, cols.get(j).z() + dz);
                if (rows.contains(p.key())) continue;
                road.add(p.key());
                if (j != i) continue;
                put(out, p, y, "minecraft:" + k.deck, Role.EDGE);
                floor.add(p);
            }
        }
        boolean lamp = i % PIER == 0, post = i % PIER == PIER / 2;
        // Before a road's end and past its beginning there is nothing to fall from.
        boolean first = i == 0, last = i == cols.size() - 1;
        for (RouteLine.Point p : floor) {
            for (int[] d : ROUND) {
                RouteLine.Point n = new RouteLine.Point(p.x() + d[0], p.z() + d[1]);
                if (road.contains(n.key()) || (first || last) && (along.equals("x") ? d[0] : d[1]) != 0) continue;
                // A corner is only filled where nothing else would be, and with plain railing.
                boolean corner = d[0] != 0 && d[1] != 0;
                if (corner && beside(road, n)) continue;
                put(out, n, y, k.stone ? "minecraft:stone_bricks" : "minecraft:" + k.post + "[axis=" + along + "]", Role.EDGE);
                if (!corner && (lamp || post)) put(out, n, y + 1, "minecraft:" + k.post, Role.EDGE);
                else put(out, n, y + 1, "minecraft:" + k.fence, Role.EDGE);
                if (corner) continue;
                if (lamp) put(out, n, y + 2, "minecraft:lantern", Role.EDGE);
                else if (post) put(out, n, y + 2, "minecraft:" + k.slab, Role.EDGE);
            }
        }
        int[] ravine = ravine(cells, i, floorAt);
        if (ravine == null) under(out, cols, i, y, k, along, across);
        else braced(out, cols, i, y, k, along, across, ravine);
        return List.copyOf(out.values());
    }

    private static boolean beside(Set<Long> road, RouteLine.Point n) {
        return road.contains(new RouteLine.Point(n.x() + 1, n.z()).key()) || road.contains(new RouteLine.Point(n.x() - 1, n.z()).key())
                || road.contains(new RouteLine.Point(n.x(), n.z() + 1).key()) || road.contains(new RouteLine.Point(n.x(), n.z() - 1).key());
    }

    /**
     * Over a ravine: struts from its walls up to the deck, or half an arch springing from each. Between them, where the
     * walls are too far apart to meet, the deck is carried by a truss (timber) or a thick flat span (stone).
     */
    private static void braced(Map<String, Piece> out, List<RouteLine.Point> cols, int i, int y, Kit k, String along, String across, int[] ravine) {
        int from = i - ravine[0] + 1, to = ravine[1] - i + 1, near = Math.min(from, to), reach = Math.min(BRACE, (ravine[1] - ravine[0] + 2) / 2);
        int wide = deck(cols, i);
        boolean frame = near % 4 == 0;
        for (int s = -wide; s <= wide; s++) {
            RouteLine.Point p = RouteLine.side(cols, i, s);
            boolean edge = Math.abs(s) == wide;
            if (k.stone) {
                double x = near >= reach ? 0 : 1 - (near - 0.5) / reach;
                int thick = 1 + (int) Math.round(BRACE * (1 - Math.sqrt(1 - x * x)));
                for (int d = 1; d <= Math.max(thick, near > reach ? 2 : 1); d++) put(out, p, y - d, "minecraft:stone_bricks", Role.HANG);
                continue;
            }
            if (!edge) {
                if (frame || near == reach) put(out, p, y - 1, "minecraft:" + k.post + "[axis=" + across + "]", Role.HANG);
                if (frame && near > reach) put(out, p, y - 3, "minecraft:" + k.post + "[axis=" + across + "]", Role.HANG);
                continue;
            }
            put(out, p, y - 1, "minecraft:" + k.post + "[axis=" + along + "]", Role.HANG);
            if (near <= reach) { // the strut, two blocks deep so that it holds together
                int d = 1 + reach - near;
                put(out, p, y - 1 - d, "minecraft:" + k.post, Role.HANG);
                put(out, p, y - d, "minecraft:" + k.post, Role.HANG);
                if (d > 2 && near % 3 == 0) for (int up = 2; up < d; up++) put(out, p, y - up, "minecraft:" + k.fence, Role.HANG);
            } else {
                put(out, p, y - 2, "minecraft:" + (frame ? k.post : k.fence), Role.HANG);
                put(out, p, y - 3, "minecraft:" + k.post + "[axis=" + along + "]", Role.HANG);
            }
        }
    }

    /** Girders with haunches on timber legs, or a row of stone arches. */
    private static void under(Map<String, Piece> out, List<RouteLine.Point> cols, int i, int y, Kit k, String along, String across) {
        int from = Math.floorMod(i, PIER), far = Math.min(from, PIER - from);
        // Toward the nearer pier: the tall side of the stairs that make the curve.
        RouteLine.Point here = cols.get(i), to = cols.get(from <= PIER / 2 ? Math.max(0, i - 1) : Math.min(cols.size() - 1, i + 1));
        String facing = along.equals("x") ? to.x() < here.x() ? "west" : "east" : to.z() < here.z() ? "north" : "south";
        String curve = "minecraft:" + k.stairs + "[half=top,facing=" + facing + "]";
        int wide = deck(cols, i);
        for (int s = -wide; s <= wide; s++) {
            RouteLine.Point p = RouteLine.side(cols, i, s);
            boolean edge = Math.abs(s) == wide;
            if (k.stone) {
                put(out, p, y - 1, "minecraft:stone_bricks", far == 0 ? Role.LEG : Role.HANG);
                if (far == 1 || far == 2) put(out, p, y - 2, far == 1 ? "minecraft:stone_bricks" : curve, Role.HANG);
                if (far == 1) put(out, p, y - 3, curve, Role.HANG);
                continue;
            }
            if (far == 0) {
                if (edge) put(out, p, y - 1, "minecraft:" + k.post, Role.LEG);
                else for (int down = 1; down <= 37; down += 6) put(out, p, y - down, "minecraft:" + k.post + "[axis=" + across + "]", Role.HANG);
            } else if (edge) {
                put(out, p, y - 1, "minecraft:" + k.post + "[axis=" + along + "]", Role.HANG);
                if (far == 1) put(out, p, y - 2, curve, Role.HANG);
            }
        }
    }

    private static void put(Map<String, Piece> out, RouteLine.Point p, int y, String block, Role role) {
        out.putIfAbsent(p.x() + " " + y + " " + p.z(), new Piece(p.x(), y, p.z(), block, role));
    }
}
