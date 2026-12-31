package dev.primordia.core.voyage.headquarters;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Dresses a finished capital in its own blocks (docs/headquarters.md, "A capital's own blocks"). The plans are drawn in common
 * blocks; here each becomes the city's own piece for it, and what a drawing can't say is worked out from what stands round a
 * block: which way a roof slopes, and where a post ends in a finial. Pure.
 */
public final class Livery {
    /** The kinds that have a city, and what their blocks' names begin with. */
    public static final Map<HqKind, String> SETS = new EnumMap<>(Map.of(HqKind.WARLIKE, "keep", HqKind.DEVOUT, "sanctuary", HqKind.WARDEN, "grove", HqKind.MINSTREL, "festival"));
    /** Every set's pieces, in the order they are shown. */
    public static final List<String> PIECES = List.of("smooth", "wall", "band", "column", "trim", "slope", "roof", "roof_slope", "steps", "floor", "paving", "window", "lamp", "finial");

    private static final int[][] SIDES = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
    private static final String[] NAMES = {"north", "east", "south", "west"};

    private final Mason m;
    private final String set;

    private Livery(Mason m, String set) {
        this.m = m;
        this.set = "primordia:" + set + "_";
    }

    /**
     * @param set   the city's blocks: "sanctuary", "keep", "grove" or "festival"
     * @param painted whether what is of coloured clay or concrete is painted boards here
     * @param wears   what each common block becomes, by its id with its state or without: a piece's name such as "wall" or
     *                "floor[inlay=true]", or two of them, "wall|paving", where it is another on the ground
     */
    static void dress(Mason m, String set, boolean painted, Map<String, String> wears) {
        new Livery(m, set).dress(painted, wears);
    }

    private record Change(int x, int y, int z, String b) {}

    private void dress(boolean painted, Map<String, String> wears) {
        List<Change> all = new ArrayList<>();
        m.p.forEach((x, y, z, b) -> {
            int at = b.indexOf('[');
            String id = at < 0 ? b : b.substring(0, at), state = at < 0 ? "" : b.substring(at), to = wears.getOrDefault(b, wears.get(id));
            if (id.endsWith("_wool")) all.add(new Change(x, y, z, cloth(x, y, z, id.substring(0, id.length() - 5))));
            else if (painted && to == null && id.endsWith("_concrete")) all.add(new Change(x, y, z, "primordia:capital_panel[dye=" + id.substring(0, id.length() - 9) + "]"));
            else if (painted && to == null && id.endsWith("_terracotta") && !id.contains("glazed")) all.add(new Change(x, y, z, "primordia:capital_panel[dye=" + id.substring(0, id.length() - 11) + "]"));
            if (to == null) return;
            int or = to.indexOf('|');
            if (or > 0) to = y == 0 ? to.substring(or + 1) : to.substring(0, or);
            all.add(new Change(x, y, z, switch (to) {
                case "trim" -> finial(x, y, z) ? set + "finial" : set + "trim";
                case "roof" -> slope(x, y, z, "roof_slope", "roof");
                case "smooth" -> y > 1 ? slope(x, y, z, "slope", "smooth") : set + "smooth";
                case "column" -> set + "column" + (state.isEmpty() ? "[axis=y]" : state);
                case "steps" -> set + "steps" + state;
                // Open ground is laid in flags of eight blocks, so that it is calm from far off.
                case "paving" -> set + "paving[along_x=" + (Math.floorMod(z, 8) == 4) + ",along_z=" + (Math.floorMod(x, 8) == 4) + "]";
                default -> set + to;
            }));
        });
        for (Change c : all) m.set(c.x, c.y, c.z, c.b);
    }

    private boolean wool(int x, int y, int z) {
        String b = m.get(x, y, z);
        return b != null && b.endsWith("_wool");
    }

    /** Cloth that hangs as a sheet one thick is a banner; any other is a block of it. The Festival's tents are drawn as they are meant. */
    private String cloth(int x, int y, int z, String dye) {
        boolean over = wool(x, y + 1, z), under = wool(x, y - 1, z), alongX = !wool(x, y, z - 1) && !wool(x, y, z + 1), alongZ = !wool(x - 1, y, z) && !wool(x + 1, y, z);
        if (set.contains("festival") || !over && !under || !alongX && !alongZ) return "primordia:capital_cloth[dye=" + dye + "]";
        if (alongX && alongZ && empty(x, y, z - 1) && empty(x, y, z + 1) && !empty(x + 1, y, z) && empty(x - 1, y, z) != empty(x + 1, y, z) && set.contains("keep")) alongX = false;
        return Capital.banner(dye, alongX ? "x" : "z", !over ? "rod" : !under ? "end" : "middle");
    }

    private boolean empty(int x, int y, int z) {
        String b = m.get(x, y, z);
        return b == null || b.equals("air") || b.startsWith("light[");
    }

    /** The top of a post: nothing over it or beside it, and something that isn't one of its own under it. */
    private boolean finial(int x, int y, int z) {
        if (!empty(x, y + 1, z) || empty(x, y - 1, z)) return false;
        for (int[] s : SIDES) if (!empty(x + s[0], y, z + s[1])) return false;
        return !m.get(x, y - 1, z).contains("lantern"); // a lamp's hook is not the top of anything
    }

    /** The sloped piece for a block that is one step of a slope, or the whole one for any other. */
    private String slope(int x, int y, int z, String sloped, String whole) {
        if (!empty(x, y + 1, z) || empty(x, y - 1, z) && sloped.equals("slope")) return set + whole;
        boolean[] open = new boolean[4], up = new boolean[4];
        int opens = 0, ups = 0;
        for (int i = 0; i < 4; i++) {
            // A steep roof is a shell: what it rises to may stand over the corner, with nothing beside it.
            up[i] = !empty(x + SIDES[i][0], y + 1, z + SIDES[i][1]);
            open[i] = !up[i] && empty(x + SIDES[i][0], y, z + SIDES[i][1]);
            if (open[i]) opens++;
            if (up[i]) ups++;
        }
        boolean roof = sloped.equals("roof_slope");
        // It rises to one side and falls away from it, whatever is beside it: so the stones along a gable's edge slope as its roof does.
        if (ups == 1) for (int i = 0; i < 4; i++) if (up[i] && open[(i + 2) % 4]) return piece(sloped, i, "straight");
        for (int i = 0; i < 4; i++) {
            int right = (i + 1) % 4, back = (i + 2) % 4, left = (i + 3) % 4;
            // It rises to one side and falls away on the other.
            if (opens == 1 && open[back] && (up[i] || roof && ups == 0 && !open[i])) return piece(sloped, i, "straight");
            // Hips: it falls away on two sides that meet.
            if (opens == 2 && open[back] && open[left] && (up[i] || up[right] || roof)) return piece(sloped, i, "outer");
            // Valleys: it rises on two sides that meet, and falls only at the corner over against them.
            if (opens == 0 && up[i] && up[right] && !up[back] && !up[left] && empty(x + SIDES[back][0] + SIDES[left][0], y, z + SIDES[back][1] + SIDES[left][1])) return piece(sloped, i, "inner");
        }
        // The end of a run, open on three sides, still goes up to the one it leans on.
        if (opens == 3) for (int i = 0; i < 4; i++) if (up[i]) return piece(sloped, i, "straight");
        if (roof && opens >= 2 && ups == 0) {
            if (open[0] && open[2] && !(open[1] && open[3])) return piece(sloped, 0, "ridge");
            if (open[1] && open[3] && !(open[0] && open[2])) return piece(sloped, 1, "ridge");
            if (opens == 4) return piece(sloped, 0, "peak");
        }
        return set + whole;
    }

    private String piece(String id, int facing, String shape) {
        return set + id + "[facing=" + NAMES[facing] + ",shape=" + shape + "]";
    }
}
