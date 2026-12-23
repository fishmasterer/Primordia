package dev.primordia.core.voyage;

import dev.primordia.core.faction.Memory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The tools a ship uses on people rather than on a planet: Spore's Happy Rays and Fireworks, which raise a town's
 * standing by degrees as far as one cap they share, its Crop Circles, and its Mind Erase, which makes a city forget what
 * was stolen from it. Every number of ours is a starting value.
 */
public final class FriendlyTools {
    private FriendlyTools() {}

    /** How far off, in blocks, an empire's Trade Post, a city's wall or a camp's fire may be. */
    public static final int REACH = 64;
    /** Ticks a city watches a cheer, and looks at rings in its fields before it runs. */
    public static final int CHEERS = 30 * 20, WORSHIPS = 30 * 20, RINGS = 60 * 20;
    /** Uses of each ray, and of fireworks, that one people enjoys of one town in a day. */
    public static final int A_DAY = 2;
    /** How wide the rings are drawn, in blocks. */
    public static final int RADIUS = 9;

    /** What one use adds to the standing, before the cap: Spore's rays each do more than the last. */
    public static int cheer(ShipPart p) {
        return switch (p) {
            case SMALL_CHEER_RAY, FIREWORKS -> 3;
            case CHEER_RAY -> 6;
            case GRAND_CHEER_RAY -> 12;
            default -> 0;
        };
    }

    /** What an empire, a city and a camp forget under a Mind wipe: thefts, abductions and the fright a ship gave. Never a war, a kill or a bomb. */
    public static final Set<String> EMPIRE_FORGETS = Set.of(EmpireDeeds.CITIZEN_TAKEN, EmpireDeeds.GOODS_STOLEN, EmpireDeeds.CITY_PANICKED),
            CITY_FORGETS = Set.of("abducted", "spice_stolen", "panicked"), CAMP_FORGETS = Set.of("stole_one", "steal_baby", "spears");

    /** These memories without the kinds a wipe takes. */
    public static Map<String, Memory> wiped(Map<String, Memory> m, Set<String> kinds) {
        Map<String, Memory> out = new LinkedHashMap<>(m);
        out.keySet().removeAll(kinds);
        return out;
    }

    /** The rings a Crop circler draws, as offsets from the middle: three circles, the outer one with four small ones on it. */
    public static List<double[]> rings() {
        List<double[]> out = new ArrayList<>();
        circle(out, 0, 0, RADIUS / 3.0);
        circle(out, 0, 0, RADIUS * 2 / 3.0);
        circle(out, 0, 0, RADIUS);
        for (int i = 0; i < 4; i++) circle(out, Math.cos(i * Math.PI / 2) * RADIUS, Math.sin(i * Math.PI / 2) * RADIUS, 1.5);
        return out;
    }

    private static void circle(List<double[]> out, double x, double z, double r) {
        int n = (int) Math.ceil(2 * Math.PI * r);
        for (int i = 0; i < n; i++) out.add(new double[]{x + Math.cos(2 * Math.PI * i / n) * r, z + Math.sin(2 * Math.PI * i / n) * r});
    }
}
