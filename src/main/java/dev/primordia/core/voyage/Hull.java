package dev.primordia.core.voyage;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * The three prefab ship hulls (space-stage-plan.md section 6). A ship is made at the Launch Pad from the Star Core and
 * vanilla materials; the Ship Editor comes later as a layer over the same hulls. Names are placeholders.
 *
 * <p>Speeds are blocks a second, against an elytra glide of about 10 to 30. Seats count the pilot. Cargo is item
 * slots, in rows of nine.
 */
public enum Hull {
    DART("dart", "Dart", 2, 9, 16, 60, 3, true,
            "Fast and cheap to jump. The solo ship.",
            cost("minecraft:iron_ingot", 16, "minecraft:copper_ingot", 12, "minecraft:glass", 8)),
    HAULER("hauler", "Hauler", 3, 27, 11, 90, 4, false,
            "Three seats and a big bay. Carries creatures.",
            cost("minecraft:iron_ingot", 24, "minecraft:copper_block", 4, "minecraft:glass", 8, "minecraft:chest", 2)),
    ARK("ark", "Ark", 6, 18, 13, 120, 4, false,
            "Six seats. A whole team and its pack.",
            cost("minecraft:iron_ingot", 32, "minecraft:copper_block", 6, "minecraft:glass", 12));

    public final String id, title, description;
    public final int seats, cargo, speed, hull;
    /** Fuel units a full tank holds: enough for any unlocked planet and home again. */
    public final int tank;
    /** Whether the Launch Pad can make it yet. The Hauler and the Ark come with the second ring (plan step 4). */
    public final boolean buildable;
    /** Vanilla items, by id, carried to the Launch Pad. */
    public final Map<String, Integer> cost;

    Hull(String id, String title, int seats, int cargo, int speed, int hull, int tank, boolean buildable, String description, Map<String, Integer> cost) {
        this.id = id;
        this.title = title;
        this.seats = seats;
        this.cargo = cargo;
        this.speed = speed;
        this.hull = hull;
        this.tank = tank;
        this.buildable = buildable;
        this.description = description;
        this.cost = cost;
    }

    /** The cost to make it again after it was wrecked: half, rounded up (plan rule 10: no ship is lost). */
    public Map<String, Integer> rebuildCost() {
        Map<String, Integer> m = new LinkedHashMap<>();
        cost.forEach((k, v) -> m.put(k, (v + 1) / 2));
        return Collections.unmodifiableMap(m);
    }

    public static Optional<Hull> byId(String id) {
        for (Hull h : values()) if (h.id.equals(id)) return Optional.of(h);
        return Optional.empty();
    }

    static Map<String, Integer> cost(Object... kv) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], (Integer) kv[i + 1]);
        return Collections.unmodifiableMap(m);
    }
}
