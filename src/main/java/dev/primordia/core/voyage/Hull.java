package dev.primordia.core.voyage;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * The three ships every pad knows how to start from. Before modules a ship was one of these hulls; now they are layouts
 * ({@link dev.primordia.core.voyage.ship.ShipLayout#starter}), and the numbers here are what each must come out with. Names
 * are placeholders.
 *
 * <p>Speeds are blocks a second, against an elytra glide of about 10 to 30. Seats count the pilot. Cargo is item
 * slots, in rows of nine. The cost is what the starter's modules cost together.
 */
public enum Hull {
    DART("dart", "Dart", 2, 9, 16, 60, 3,
            "Fast and cheap to jump. The solo ship.",
            cost("minecraft:iron_ingot", 22, "minecraft:copper_ingot", 16, "minecraft:glass", 8)),
    HAULER("hauler", "Hauler", 3, 27, 11, 90, 4,
            "Three seats and a big bay. Carries creatures.",
            cost("minecraft:iron_ingot", 42, "minecraft:copper_ingot", 19, "minecraft:glass", 8)),
    ARK("ark", "Ark", 6, 18, 13, 120, 4,
            "Six seats. A whole team and its pack.",
            cost("minecraft:iron_ingot", 41, "minecraft:copper_ingot", 22, "minecraft:glass", 20, "minecraft:leather", 8));

    public final String id, title, description;
    public final int seats, cargo, speed, hull;
    /** Fuel units a full tank holds: enough for any unlocked planet and home again. */
    public final int tank;
    /** Vanilla items, by id, carried to the Launch Pad. */
    public final Map<String, Integer> cost;

    Hull(String id, String title, int seats, int cargo, int speed, int hull, int tank, String description, Map<String, Integer> cost) {
        this.id = id;
        this.title = title;
        this.seats = seats;
        this.cargo = cargo;
        this.speed = speed;
        this.hull = hull;
        this.tank = tank;
        this.description = description;
        this.cost = cost;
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
