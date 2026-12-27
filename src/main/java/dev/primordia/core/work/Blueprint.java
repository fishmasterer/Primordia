package dev.primordia.core.work;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * A structure to build: huts, town buildings, wild tribe camps. Loaded from {@code data/<ns>/blueprints/*.json}:
 *
 * <pre>{@code
 * {"name": "Small hut", "anchor": [2, 0, 2],
 *  "palette": {"P": "minecraft:oak_planks", "L": "minecraft:oak_log[axis=y]", ".": "minecraft:air"},
 *  "layers": [["PPPPP", "P...P", ...], ...]}
 * }</pre>
 *
 * Layers go bottom to top, each a list of rows (z, front to back) of characters (x, left to right). A space leaves
 * the world as it is; {@code .} conventionally maps to air, which clears the spot. A block may carry states in
 * brackets; {@code facing} and {@code axis} turn with the blueprint. The upper half of a door or bed is placed with
 * its lower half, so cells holding {@code half=upper} or {@code part=head} are skipped.
 * {@code anchor} is the cell that sits on the spot the player picks (default: bottom-centre).
 *
 * <p>The front of a blueprint is its first row (z = 0, north when unturned).
 */
public final class Blueprint {
    public static final String AIR = "minecraft:air";

    /** One block to put at an offset from the origin. {@code block} may carry states: {@code id[k=v,k=v]}. */
    public record Placement(int x, int y, int z, String block) {
        public boolean isAir() { return blockId(block).equals(AIR); }
        public String id() { return blockId(block); }
    }

    private final String name;
    private final int sizeX, sizeY, sizeZ;
    private final int anchorX, anchorY, anchorZ;
    /** Relative to the anchor, unturned. */
    private final List<Placement> cells;

    private Blueprint(String name, int sx, int sy, int sz, int ax, int ay, int az, List<Placement> cells) {
        this.name = name;
        this.sizeX = sx; this.sizeY = sy; this.sizeZ = sz;
        this.anchorX = ax; this.anchorY = ay; this.anchorZ = az;
        this.cells = List.copyOf(cells);
    }

    /**
     * Builds a blueprint from its JSON parts. Throws {@link IllegalArgumentException} with a readable reason when the
     * layers are ragged, a character isn't in the palette, or the anchor is outside the structure.
     */
    public static Blueprint of(String name, Map<String, String> palette, List<List<String>> layers, int[] anchor) {
        if (layers.isEmpty()) throw new IllegalArgumentException("no layers");
        Map<Character, String> pal = new LinkedHashMap<>();
        for (var e : palette.entrySet()) {
            if (e.getKey().length() != 1) throw new IllegalArgumentException("palette key '" + e.getKey() + "' must be one character");
            if (e.getKey().equals(" ")) throw new IllegalArgumentException("space means 'leave as is' and can't be in the palette");
            String b = e.getValue().trim();
            if (!b.contains(":")) b = "minecraft:" + b;
            pal.put(e.getKey().charAt(0), b);
        }
        int sy = layers.size(), sz = layers.get(0).size(), sx = sz == 0 ? 0 : layers.get(0).get(0).length();
        if (sz == 0 || sx == 0) throw new IllegalArgumentException("empty layer");
        List<Placement> raw = new ArrayList<>();
        for (int y = 0; y < sy; y++) {
            List<String> rows = layers.get(y);
            if (rows.size() != sz) throw new IllegalArgumentException("layer " + y + " has " + rows.size() + " rows, expected " + sz);
            for (int z = 0; z < sz; z++) {
                String row = rows.get(z);
                if (row.length() != sx) throw new IllegalArgumentException("layer " + y + " row " + z + " is " + row.length() + " wide, expected " + sx);
                for (int x = 0; x < sx; x++) {
                    char c = row.charAt(x);
                    if (c == ' ') continue;
                    String b = pal.get(c);
                    if (b == null) throw new IllegalArgumentException("'" + c + "' (layer " + y + " row " + z + ") is not in the palette");
                    if (isSecondHalf(b)) continue;
                    raw.add(new Placement(x, y, z, b));
                }
            }
        }
        int ax = anchor == null ? sx / 2 : anchor[0], ay = anchor == null ? 0 : anchor[1], az = anchor == null ? sz / 2 : anchor[2];
        if (ax < 0 || ax >= sx || ay < 0 || ay >= sy || az < 0 || az >= sz)
            throw new IllegalArgumentException("anchor " + ax + "," + ay + "," + az + " is outside the " + sx + "x" + sy + "x" + sz + " structure");
        List<Placement> cells = new ArrayList<>(raw.size());
        for (Placement p : raw) cells.add(new Placement(p.x - ax, p.y - ay, p.z - az, p.block));
        return new Blueprint(name, sx, sy, sz, ax, ay, az, cells);
    }

    /** The same structure with other blocks in its cells: {@code block} gives each cell's, from its offset and what it holds now. */
    public Blueprint withBlocks(String name, java.util.function.Function<Placement, String> block) {
        List<Placement> out = new ArrayList<>(cells.size());
        for (Placement p : cells) out.add(new Placement(p.x, p.y, p.z, block.apply(p)));
        return new Blueprint(name, sizeX, sizeY, sizeZ, anchorX, anchorY, anchorZ, out);
    }

    public String name() { return name; }
    public int sizeX() { return sizeX; }
    public int sizeY() { return sizeY; }
    public int sizeZ() { return sizeZ; }
    public int[] anchor() { return new int[]{anchorX, anchorY, anchorZ}; }
    /** Every cell that isn't left as is, relative to the anchor, unturned. */
    public List<Placement> cells() { return cells; }

    /** Blocks needed, by block id (states dropped), air left out. Sorted by id. */
    public Map<String, Integer> cost() {
        Map<String, Integer> m = new TreeMap<>();
        for (Placement p : cells) if (!p.isAir()) m.merge(p.id(), 1, Integer::sum);
        return m;
    }

    /**
     * The order a builder works in, set in {@code orientation} ({@link #orient}): first clear
     * everything that should be air, top down; then solid blocks bottom up; then blocks that hang on others
     * (torches, doors, ladders, lanterns, carpets...), bottom up. Within a layer, row by row, so a builder sweeps.
     */
    public List<Placement> buildOrder(int orientation) {
        List<Placement> turned = new ArrayList<>(cells.size());
        for (Placement p : cells) turned.add(orient(p, orientation));
        Comparator<Placement> sweep = Comparator.<Placement>comparingInt(p -> p.z).thenComparingInt(p -> p.x);
        List<Placement> air = new ArrayList<>(), solid = new ArrayList<>(), attached = new ArrayList<>();
        for (Placement p : turned) (p.isAir() ? air : isAttached(p.id()) ? attached : solid).add(p);
        air.sort(Comparator.<Placement>comparingInt(p -> -p.y).thenComparing(sweep));
        solid.sort(Comparator.<Placement>comparingInt(p -> p.y).thenComparing(sweep));
        attached.sort(Comparator.<Placement>comparingInt(p -> p.y).thenComparing(sweep));
        List<Placement> out = new ArrayList<>(turned.size());
        out.addAll(air);
        out.addAll(solid);
        out.addAll(attached);
        return out;
    }

    // ---- block strings ---------------------------------------------------------------------------------

    /** "minecraft:oak_log[axis=y]" → "minecraft:oak_log". */
    public static String blockId(String block) {
        int i = block.indexOf('[');
        return i < 0 ? block : block.substring(0, i);
    }

    /** "minecraft:oak_log[axis=y,waterlogged=false]" → {axis=y, waterlogged=false}, in order. */
    public static Map<String, String> states(String block) {
        Map<String, String> m = new LinkedHashMap<>();
        int i = block.indexOf('['), j = block.lastIndexOf(']');
        if (i < 0 || j < i) return m;
        for (String kv : block.substring(i + 1, j).split(",")) {
            int eq = kv.indexOf('=');
            if (eq > 0) m.put(kv.substring(0, eq).trim(), kv.substring(eq + 1).trim());
        }
        return m;
    }

    public static String withStates(String id, Map<String, String> states) {
        if (states.isEmpty()) return id;
        StringBuilder sb = new StringBuilder(id).append('[');
        boolean first = true;
        for (var e : states.entrySet()) {
            if (!first) sb.append(',');
            sb.append(e.getKey()).append('=').append(e.getValue());
            first = false;
        }
        return sb.append(']').toString();
    }

    private static final String[] HORIZONTAL = {"north", "east", "south", "west"};

    /** An orientation: quarter turns clockwise in the low two bits, plus {@link #MIRROR} for a left-right flip. */
    public static final int MIRROR = 4;

    /** Quarter turns of an orientation, 0..3. */
    public static int quarterTurns(int orientation) { return orientation & 3; }

    /** Is the blueprint flipped left to right in this orientation? */
    public static boolean mirrored(int orientation) { return (orientation & MIRROR) != 0; }

    /** An orientation kept in range 0..7. */
    public static int orientation(int o) { return Math.floorMod(o, 8); }

    /**
     * Places a cell in an orientation: first flipped left to right (x → -x) if {@link #mirrored}, then turned. A
     * flip swaps east and west in {@code facing} and fence sides, door hinges, stair corners and sign rotation.
     */
    public static Placement orient(Placement p, int orientation) {
        Placement q = mirrored(orientation) ? new Placement(-p.x, p.y, p.z, mirrorStates(p.block)) : p;
        return turn(q, quarterTurns(orientation));
    }

    static String mirrorStates(String block) {
        if (block.indexOf('[') < 0) return block;
        Map<String, String> out = new LinkedHashMap<>();
        for (var e : states(block).entrySet()) {
            String k = e.getKey(), v = e.getValue();
            switch (k) {
                // A corner that looks between two ways: its other side is a quarter turn off, not the same way.
                case "facing" -> v = blockId(block).endsWith("_corner") ? switch (v) { case "north" -> "west"; case "west" -> "north"; case "east" -> "south"; default -> "east"; }
                        : v.equals("east") ? "west" : v.equals("west") ? "east" : v;
                case "east" -> k = "west";
                case "west" -> k = "east";
                case "hinge", "type" -> v = v.equals("left") ? "right" : v.equals("right") ? "left" : v;
                case "shape" -> v = v.endsWith("_left") ? v.replace("_left", "_right") : v.endsWith("_right") ? v.replace("_right", "_left") : v;
                case "rotation" -> {
                    try { v = Integer.toString(Math.floorMod(16 - Integer.parseInt(v), 16)); } catch (NumberFormatException ignored) {}
                }
                default -> {}
            }
            out.put(k, v);
        }
        return withStates(blockId(block), out);
    }

    /** Turns a cell's offset and its facing/axis states. Clockwise seen from above: north → east, (x, z) → (-z, x). */
    public static Placement turn(Placement p, int quarterTurns) {
        int t = Math.floorMod(quarterTurns, 4);
        int x = p.x, z = p.z;
        for (int i = 0; i < t; i++) { int nx = -z; z = x; x = nx; }
        return new Placement(x, p.y, z, turnStates(p.block, t));
    }

    public static String turnStates(String block, int quarterTurns) {
        int t = Math.floorMod(quarterTurns, 4);
        if (t == 0 || block.indexOf('[') < 0) return block;
        Map<String, String> s = states(block);
        Map<String, String> out = new LinkedHashMap<>();
        for (var e : s.entrySet()) {
            String k = e.getKey(), v = e.getValue();
            if (k.equals("facing")) v = turnDirection(v, t);
            else if (k.equals("axis") && t % 2 == 1) v = v.equals("x") ? "z" : v.equals("z") ? "x" : v;
            else if (k.equals("rotation") && v.matches("\\d{1,2}")) v = Integer.toString((Integer.parseInt(v) + 4 * t) % 16); // standing signs, banners and heads
            else if (indexOf(k) >= 0) k = turnDirection(k, t); // fence and wall sides: north=true ...
            out.put(k, v);
        }
        return withStates(blockId(block), out);
    }

    static String turnDirection(String d, int t) {
        int i = indexOf(d);
        return i < 0 ? d : HORIZONTAL[(i + t) % 4];
    }

    private static int indexOf(String d) {
        for (int i = 0; i < 4; i++) if (HORIZONTAL[i].equals(d)) return i;
        return -1;
    }

    private static boolean isSecondHalf(String block) {
        Map<String, String> s = states(block);
        return "upper".equals(s.get("half")) && blockId(block).endsWith("_door")
                || "head".equals(s.get("part")) && blockId(block).endsWith("_bed")
                || "upper".equals(s.get("half")) && TALL_PLANTS.contains(blockId(block));
    }

    private static final Set<String> TALL_PLANTS = Set.of("minecraft:tall_grass", "minecraft:large_fern", "minecraft:sunflower",
            "minecraft:lilac", "minecraft:rose_bush", "minecraft:peony");

    private static final String[] ATTACHED_SUFFIXES = {"torch", "_door", "_bed", "ladder", "lantern", "_carpet", "carpet",
            "_button", "lever", "_sign", "_banner", "_trapdoor", "rail", "_pressure_plate", "flower_pot", "_candle", "candle",
            "item_frame", "painting", "vine", "_head", "_skull", "redstone_wire", "tripwire_hook", "_wall_fan", "lily_pad"};

    /** Blocks that need a block under or behind them, and water, which needs its rim round it: they go in last. */
    public static boolean isAttached(String id) {
        String path = id.substring(id.indexOf(':') + 1);
        for (String s : ATTACHED_SUFFIXES) if (path.endsWith(s)) return true;
        return path.startsWith("potted_") || path.equals("water");
    }
}
