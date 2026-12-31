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
    /** The most spice all of them bring a dawn. It is never more than one for each {@link #MADE_EACH} the colony makes itself, either. */
    public static final int SPICE_MOST = 8, MADE_EACH = 2;

    /** War vehicles of a colony that count when it is attacked, one Turret each, and how far one shoots there. */
    public static final int DEFENDS = 2;
    public static final double REACH = 40;
    /** How near a player has to be for them to be seen driving, and how far round the Outpost block one goes for a foe. */
    public static final double SEEN = 96, LEASH = 64;
    /** Seconds one loads or unloads, and how many it waits where the way is shut before it turns round. */
    public static final int LOADS = 10, WAITS_SHUT = 60;
    /** Blocks ahead that have to be loaded for it to drive on. */
    public static final int LOOKS_AHEAD = 16;
    /** How far out one goes for minerals. */
    public static final int DIGS = 44;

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

    /** The most spice hauled a dawn to a colony that makes so much itself: hauling adds to its own and never takes its place. */
    public static int spiceMost(int made) {
        return Math.min(SPICE_MOST, Math.max(0, made) / MADE_EACH);
    }

    /** One hauler: what it is sent for and the slots of its hold. */
    public record Hauler(Job job, int slots) {}

    /** What a dawn's hauling comes to. */
    public record Haul(int spice, int minerals) {}

    /** What {@link #sent} says of one that stands by, and of one sent for minerals. */
    public static final int STANDS_BY = -1, DIGGING = -2;

    /** Where each of them goes: the place of its vent in the list of free ones, {@link #DIGGING}, or {@link #STANDS_BY}. */
    public static int[] sent(List<Hauler> all, int vents, boolean mineral) {
        int[] out = new int[all.size()];
        int busy = 0, vent = 0;
        for (int i = 0; i < out.length; i++) {
            Hauler h = all.get(i);
            boolean goes = busy < BUSY && brings(h.slots()) > 0 && (h.job() == Job.SPICE ? vent < vents : mineral);
            out[i] = !goes ? STANDS_BY : h.job() == Job.SPICE ? vent++ : DIGGING;
            if (goes) busy++;
        }
        return out;
    }

    /**
     * What they bring, the first {@link #BUSY} of them. Those sent for spice take a free vent each and bring nothing once there is none.
     *
     * @param vents   free vents, 0 where the planet grows no spice
     * @param mineral whether the planet has a mineral of its own
     * @param made    the spice the colony makes itself that dawn
     */
    public static Haul haul(List<Hauler> all, int vents, boolean mineral, int made) {
        int spice = 0, minerals = 0;
        int[] sent = sent(all, vents, mineral);
        for (int i = 0; i < sent.length; i++) {
            if (sent[i] >= 0) spice += brings(all.get(i).slots());
            else if (sent[i] == DIGGING) minerals += brings(all.get(i).slots());
        }
        return new Haul(Math.min(spice, spiceMost(made)), minerals);
    }
}
