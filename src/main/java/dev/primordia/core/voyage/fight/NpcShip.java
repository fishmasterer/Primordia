package dev.primordia.core.voyage.fight;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.primordia.core.voyage.SpaceTuning;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * One kind of ship that isn't a player's, as its data file sets it ({@code data/<ns>/ships/npc/<kind>.json}, brief W).
 * Hull and shield pool are the boarding design's (section 4.7) at strength step 0, tuned by {@link FightModel} so fights
 * last as long as section 4.6 asks; they grow with the owners' strength ({@link #hullAt}), never with the players.
 *
 * @param kind     which kind, for the money drop and the rules that read it
 * @param hull     its hull at strength step 0
 * @param shield   its Ward shield's pool at strength step 0, raised from the start
 * @param speed    how fast it flies, as a share of a Corsair's
 * @param damage   what its pulse does (a ballistic hit, as a Corsair's)
 * @param fireTicks how often it fires, in ticks
 * @param accuracy the share of its shots that hit
 * @param targets  what it goes for, first to last
 * @param chargeSeconds a bomber drops a charge this often, in seconds, or 0 for none
 * @param chargeHits what one charge does to a colony building, in hits (it never touches terrain)
 * @param holdSeconds a raider holds over the spice store this long before it takes its share, or 0
 * @param runAt    it runs when its hull is at or under this share; 0 never runs
 * @param strikes  it may strike its colours, beaten and alone (merchants and lone Corsairs; never a warship)
 * @param windupTicks a heavy gun's visible charge before each shot, in ticks, so a pilot can break away; 0 for none
 */
public record NpcShip(ShipKind kind, double hull, double shield, double speed, float damage, int fireTicks, double accuracy, List<Target> targets,
                      int chargeSeconds, int chargeHits, int holdSeconds, double runAt, boolean strikes, int windupTicks) {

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
        if (windupTicks < 0 || windupTicks >= fireTicks) throw new IllegalArgumentException("A wind-up is shorter than the time between shots");
        if (shield < 0 || accuracy < 0 || accuracy > 1 || runAt < 0 || runAt >= 1) throw new IllegalArgumentException("Shield, accuracy or runAt out of range");
        if (chargeSeconds < 0 || chargeHits < 0 || holdSeconds < 0) throw new IllegalArgumentException("No negative times");
        if (targets.isEmpty()) throw new IllegalArgumentException("A ship needs something to go for");
        targets = List.copyOf(targets);
    }

    /** What its hull and pool are times at a strength step: 1 at step 0, eight times at the top, as in Spore ({@link SpaceTuning#curve}). */
    public static double strength(int step) {
        return SpaceTuning.curve(step);
    }

    /** Its hull at a strength step. */
    public float hullAt(int step) {
        return (float) (hull * strength(step));
    }

    /** Its shield pool at a strength step. */
    public float shieldAt(int step) {
        return (float) (shield * strength(step));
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
            return new NpcShip(kind, o.get("hull").getAsDouble(), o.has("shield") ? o.get("shield").getAsDouble() : 0, o.get("speed").getAsDouble(),
                    w.get("damage").getAsFloat(), w.get("every").getAsInt(), w.has("accuracy") ? w.get("accuracy").getAsDouble() : 0.7, targets,
                    c == null ? 0 : c.get("every").getAsInt(), c == null ? 0 : c.get("hits").getAsInt(), o.has("hold") ? o.get("hold").getAsInt() : 0,
                    o.has("runAt") ? o.get("runAt").getAsDouble() : 0, o.has("strikes") && o.get("strikes").getAsBoolean(),
                    w.has("windup") ? w.get("windup").getAsInt() : 0);
        } catch (RuntimeException e) {
            throw e instanceof IllegalArgumentException iae ? iae : new IllegalArgumentException("Not a ship kind: " + e.getMessage(), e);
        }
    }
}
