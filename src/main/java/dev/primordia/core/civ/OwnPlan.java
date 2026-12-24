package dev.primordia.core.civ;

import dev.primordia.core.work.Blueprint;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * A building somebody built by hand on a plot or a free ward, copied as the town's own plan for a kind of building. As
 * in Spore, where a player designs a city's House, Factory and the rest: every building of the kind placed from then on
 * is raised to it, and it costs what the kind costs whatever it is made of [Spore].
 *
 * <p>A plan never changes: its id is worked out from its blocks, so a standing building and a work order can name it
 * for good, and copying a changed building gives another plan.
 *
 * @param palette the blocks it is made of, as {@link Blueprint} writes them
 * @param layers  bottom to top, each {@code size} rows of {@code size} characters, front (north) first: {@code ' '}
 *                leaves the world as it is, any other is {@link #FIRST} plus the block's place in the palette
 */
public record OwnPlan(String name, int size, List<String> palette, List<List<String>> layers) {
    /** Blueprint ids start with this. It starts as every town building's does, so levels work on it ({@link BuildingLevels}). */
    public static final String PREFIX = "primordia:town_plan/";
    /** The tallest building that is copied [ours]: a raised House is well under it. */
    public static final int HEIGHT = 24;
    /** The fewest blocks that count as a building [ours], and as a decoration, which may be a pillar or a bush. */
    public static final int LEAST = 24, LEAST_CIVIC = 3;
    static final char FIRST = '\u0100';

    /** What of a block's state is copied. The rest follows from the blocks round it, or is in use (an open door). */
    private static final Set<String> KEPT = Set.of("facing", "axis", "half", "type", "hinge", "part", "face", "rotation", "hanging", "attachment",
            "layers", "candles", "pickles", "flower_amount", "persistent", "lit", "open");

    public OwnPlan {
        palette = List.copyOf(palette);
        layers = layers.stream().map(List::copyOf).toList();
    }

    /** Whether a kind of building may have a plan of the town's own: all but the Unity Spire, whose banners hang on its own shape. */
    public static boolean may(TownBuilding kind) {
        return kind != TownBuilding.SPIRE;
    }

    /** Where a town keeps a kind's plan: one for a plot, and one for a ward where the kind can fill it. */
    public static String slot(TownBuilding kind, boolean ward) {
        return ward ? kind.id + "_ward" : kind.id;
    }

    /** The fewest blocks a kind's plan needs. */
    public static int least(TownBuilding kind) {
        return kind.civic() ? LEAST_CIVIC : LEAST;
    }

    /** What stands at a spot, from the lowest corner of the plot: a block, {@link Blueprint#AIR}, or null for the ground and what isn't copied. */
    @FunctionalInterface
    public interface Look {
        String at(int x, int y, int z);
    }

    /**
     * Copies what stands on a plot. {@code turns} is how the plot faces, so the plan's front is the plot's. Air is
     * kept only under something, which clears a room and leaves the garden alone. Empty for fewer than {@code least} blocks.
     */
    public static Optional<OwnPlan> copy(String name, int size, int turns, int least, Look look) {
        Map<String, Integer> palette = new LinkedHashMap<>();
        String[][][] cells = new String[HEIGHT][size][size];
        int top = -1, blocks = 0;
        for (int z = 0; z < size; z++) for (int x = 0; x < size; x++) {
            int wx = x, wz = z;
            for (int t = 0; t < Math.floorMod(turns, 4); t++) {
                int nx = size - 1 - wz;
                wz = wx;
                wx = nx;
            }
            boolean under = false;
            for (int y = HEIGHT - 1; y >= 0; y--) {
                String b = look.at(wx, y, wz);
                if (b == null || Blueprint.blockId(b).equals(Blueprint.AIR)) {
                    if (b != null && under) cells[y][z][x] = Blueprint.AIR;
                    continue;
                }
                cells[y][z][x] = Blueprint.turnStates(plain(b), 4 - Math.floorMod(turns, 4));
                under = true;
                top = Math.max(top, y);
                blocks++;
            }
        }
        if (blocks < least) return Optional.empty();
        List<List<String>> layers = new ArrayList<>();
        for (int y = 0; y <= top; y++) {
            List<String> rows = new ArrayList<>();
            for (int z = 0; z < size; z++) {
                StringBuilder row = new StringBuilder();
                for (int x = 0; x < size; x++) {
                    String b = cells[y][z][x];
                    row.append(b == null ? ' ' : (char) (FIRST + palette.computeIfAbsent(b, k -> palette.size())));
                }
                rows.add(row.toString());
            }
            layers.add(rows);
        }
        return Optional.of(new OwnPlan(name, size, List.copyOf(palette.keySet()), layers));
    }

    /** A block with only the states a builder has to set ({@link #KEPT}). An open door is copied shut; a trapdoor stays as it was left. */
    static String plain(String block) {
        String id = Blueprint.blockId(block);
        Map<String, String> out = new LinkedHashMap<>();
        Blueprint.states(block).forEach((k, v) -> {
            if (!KEPT.contains(k)) return;
            if (k.equals("open") && !id.endsWith("trapdoor")) return;
            if (k.equals("lit") && !id.endsWith("candle") && !id.endsWith("campfire")) return;
            out.put(k, v);
        });
        return Blueprint.withStates(id, out);
    }

    /** Its blueprint's id: the same blocks and name always give the same one. */
    public String id() {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest((name + "\n" + size + "\n" + palette + "\n" + layers).getBytes(StandardCharsets.UTF_8));
            return PREFIX + HexFormat.of().formatHex(h, 0, 12);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The blueprint, anchored on its middle at ground height. Throws {@link IllegalArgumentException} for one that isn't whole. */
    public Blueprint blueprint() {
        Map<String, String> p = new LinkedHashMap<>();
        for (int i = 0; i < palette.size(); i++) p.put(String.valueOf((char) (FIRST + i)), palette.get(i));
        return Blueprint.of(name, p, layers, new int[]{size / 2, 0, size / 2});
    }

    /**
     * Where the middle of a plan sits from the lowest corner of its plot, {x, z}. A ward is an even number of blocks
     * wide, so its middle moves with the turn.
     */
    public static int[] middle(int size, int turns) {
        int t = Math.floorMod(turns, 4), half = size / 2, other = size - 1 - half;
        return new int[]{t == 1 || t == 2 ? other : half, t == 2 || t == 3 ? other : half};
    }
}
