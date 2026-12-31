package dev.primordia.core.voyage;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Vehicles built at a colony, and what those with a hold bring it each dawn. Ours, and every number of it is here. One hauler works one
 * vent, and only a vent no Works draws on: a Works by a vent stays the better use of it. Pure.
 */
public final class HaulRules {
    private HaulRules() {}

    /** What a hauler is sent for. */
    public enum Job {
        SPICE, MINERALS;

        public static Job byId(String s) {
            return MINERALS.name().equals(s) ? MINERALS : SPICE;
        }
    }

    /** The most haulers a colony keeps busy; any more stand by. */
    public static final int BUSY = 4;
    /** Slots of hold that bring one spice or one piece of mineral a dawn, and the most one vehicle brings. */
    public static final int SLOTS_EACH = 9, MOST = 3;

    /** What a vehicle with so many slots brings a dawn: 0 with no hold, and 1 at least with any. */
    public static int brings(int slots) {
        return slots <= 0 ? 0 : Math.max(1, Math.min(MOST, slots / SLOTS_EACH));
    }

    /** The vents no Works draws on, the nearest to the colony first. */
    public static List<int[]> free(List<int[]> vents, List<int[]> works, double x, double z) {
        List<int[]> out = new ArrayList<>();
        for (int[] v : vents) if (works.stream().noneMatch(w -> Vents.reaches(List.of(v), w[0], w[1]))) out.add(v);
        out.sort(Comparator.comparingDouble(v -> (v[0] - x) * (v[0] - x) + (v[1] - z) * (v[1] - z)));
        return out;
    }

    /** One hauler: what it is sent for and the slots of its hold. */
    public record Hauler(Job job, int slots) {}

    /** What a dawn's hauling comes to. */
    public record Haul(int spice, int minerals) {}

    /**
     * What they bring, the first {@link #BUSY} of them. Those sent for spice take a free vent each and bring nothing once there is none.
     *
     * @param vents   free vents, 0 where the planet grows no spice
     * @param mineral whether the planet has a mineral of its own
     */
    public static Haul haul(List<Hauler> all, int vents, boolean mineral) {
        int spice = 0, minerals = 0, busy = 0;
        for (Hauler h : all) {
            if (busy == BUSY) break;
            int n = brings(h.slots());
            if (n == 0 || (h.job() == Job.SPICE ? vents <= 0 : !mineral)) continue;
            busy++;
            if (h.job() == Job.SPICE) {
                spice += n;
                vents--;
            } else minerals += n;
        }
        return new Haul(spice, minerals);
    }
}
