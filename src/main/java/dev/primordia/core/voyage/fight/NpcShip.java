package dev.primordia.core.voyage.fight;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * One kind of ship that isn't a player's, as its data file sets it ({@code data/<ns>/ships/npc/<kind>.json}, brief W).
 * Every number is a share of, or beside, a Corsair's ({@code VoidRules.CORSAIR_*}), so the kinds stay in step when a
 * Corsair is tuned.
 *
 * @param kind     which kind, for the money drop and the rules that read it
 * @param hull     its hull, as a share of a Corsair's
 * @param speed    how fast it flies, as a share of a Corsair's
 * @param damage   what its pulse does to a hull
 * @param fireTicks how often it fires, in ticks
 * @param targets  what it goes for, first to last
 * @param chargeSeconds a bomber drops a charge this often, in seconds, or 0 for none
 * @param chargeHits what one charge does to a colony building, in hits (it never touches terrain)
 * @param holdSeconds a raider holds over the spice store this long before it takes its share, or 0
 */
public record NpcShip(ShipKind kind, double hull, double speed, float damage, int fireTicks, List<Target> targets,
                      int chargeSeconds, int chargeHits, int holdSeconds) {

    /** What a ship goes for. */
    public enum Target {
        /** Players' ships, and players on foot when nobody flies. */
        SHIPS,
        /** A colony's watchtowers. */
        TURRETS,
        /** A colony's other buildings (bombers aim for the nearest building, watchtowers among them). */
        BUILDINGS,
        /** A colony's spice store, the Outpost block. */
        STORE;

        public final String id = name().toLowerCase(Locale.ROOT);

        static Target of(String id) {
            for (Target t : values()) if (t.id.equals(id)) return t;
            throw new IllegalArgumentException("No ship target " + id);
        }
    }

    public NpcShip {
        if (hull <= 0 || speed <= 0 || damage < 0 || fireTicks <= 0) throw new IllegalArgumentException("A ship needs a hull, a speed and a rate of fire");
        if (chargeSeconds < 0 || chargeHits < 0 || holdSeconds < 0) throw new IllegalArgumentException("No negative times");
        if (targets.isEmpty()) throw new IllegalArgumentException("A ship needs something to go for");
        targets = List.copyOf(targets);
    }

    public boolean goesFor(Target t) {
        return targets.contains(t);
    }

    /** The first thing on its list. */
    public Target first() {
        return targets.get(0);
    }

    public static NpcShip read(JsonElement json) {
        try {
            JsonObject o = json.getAsJsonObject(), w = o.getAsJsonObject("weapon");
            ShipKind kind = ShipKind.byId(o.get("kind").getAsString()).orElseThrow(() -> new IllegalArgumentException("No ship kind " + o.get("kind")));
            List<Target> targets = new ArrayList<>();
            JsonArray t = o.getAsJsonArray("targets");
            for (JsonElement e : t) targets.add(Target.of(e.getAsString()));
            JsonObject c = o.has("charge") ? o.getAsJsonObject("charge") : null;
            return new NpcShip(kind, o.get("hull").getAsDouble(), o.get("speed").getAsDouble(), w.get("damage").getAsFloat(), w.get("every").getAsInt(), targets,
                    c == null ? 0 : c.get("every").getAsInt(), c == null ? 0 : c.get("hits").getAsInt(), o.has("hold") ? o.get("hold").getAsInt() : 0);
        } catch (RuntimeException e) {
            throw e instanceof IllegalArgumentException iae ? iae : new IllegalArgumentException("Not a ship kind: " + e.getMessage(), e);
        }
    }
}
