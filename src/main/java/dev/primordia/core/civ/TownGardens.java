package dev.primordia.core.civ;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Crop fields in your town's empty wards (city-design spec step 5, part 4): until you build in a ward, its citizens
 * plant it, so a grown town looks lived in out to its wall. Open fields, not the rivals' fenced gardens: two water
 * channels and rows of wheat, carrots, potatoes and beetroot inside a grass rim, nothing a building can't clear
 * ({@code primordia:hut_clearable} takes crops and farmland). A ward with any building on it is left as it is.
 *
 * <p>Offsets are from the Hall.
 */
public final class TownGardens {
    private TownGardens() {}

    /** Cells planted per pass (every 5 seconds). */
    public static final int CELLS_PER_PASS = 32;
    /** The local rows (north to south, 0 to 13) of a field's two water channels: every crop is within 4 of one. */
    public static final int[] CHANNELS = {4, 9};

    static final String[] CROPS = {"wheat", "carrots", "potatoes", "beetroots"};

    /** One cell of a field: its offset, and either a crop or water. */
    public record Cell(int x, int z, String crop) {
        public boolean water() {
            return crop == null;
        }
    }

    /** Every ward of a grid (four plots each, the anchor first). */
    public static List<List<CityPlan.Plot>> wards(int rings) {
        Map<CityPlan.Plot, List<CityPlan.Plot>> out = new LinkedHashMap<>();
        for (CityPlan.Plot p : CityPlan.plots(rings))
            p.ward().ifPresent(w -> {
                if (w.stream().allMatch(CityPlan.Plot::real)) out.putIfAbsent(w.get(0), w);
            });
        return new ArrayList<>(out.values());
    }

    /** Whether a ward has no building on any of its plots. */
    public static boolean empty(List<CityPlan.Plot> ward, Collection<CityPlan.Plot> taken) {
        for (CityPlan.Plot p : ward) if (taken.contains(p)) return false;
        return true;
    }

    /** A ward's field: a grass rim left alone, two channels across, and a crop to each quarter of the field. */
    public static List<Cell> field(List<CityPlan.Plot> ward) {
        int[] m = ward.get(0).wardMin();
        int n = CityGrid.WARD;
        int seed = Math.floorMod(m[0] * 31 + m[1], CROPS.length);
        List<Cell> out = new ArrayList<>();
        for (int lz = 1; lz < n - 1; lz++)
            for (int lx = 1; lx < n - 1; lx++) {
                boolean channel = lz == CHANNELS[0] || lz == CHANNELS[1];
                int quarter = (lx < n / 2 ? 0 : 1) + (lz < n / 2 ? 0 : 2);
                out.add(new Cell(m[0] + lx, m[1] + lz, channel ? null : CROPS[(seed + quarter) % CROPS.length]));
            }
        return out;
    }

    /** The cells to plant in a town: every empty ward's field. */
    public static List<Cell> cells(int rings, Collection<CityPlan.Plot> taken) {
        List<Cell> out = new ArrayList<>();
        for (List<CityPlan.Plot> w : wards(rings)) if (empty(w, taken)) out.addAll(field(w));
        return out;
    }

    /** Whether ground can be tilled for a field: grass or plain dirt. */
    public static boolean tills(String block) {
        return switch (block) {
            case "minecraft:grass_block", "minecraft:dirt", "minecraft:coarse_dirt", "minecraft:rooted_dirt" -> true;
            default -> false;
        };
    }
}
