package dev.primordia.core.voyage.ship;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.primordia.core.faction.Stance;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A maker of ship modules: a line of versions of the plain ones, better at what the maker cares for and paid for in mass,
 * power or something else. An empire sells the line of its temperament at its Shipyard.
 *
 * @param sold         whether anyone sells it. One that isn't is only learned from wrecks
 * @param standing     the least standing at which an empire sells it. Never to an enemy
 * @param allies       whether it is sold to allies alone
 * @param temperaments the kinds of empire that sell it
 * @param rest         whether it is also sold by kinds that no line names
 * @param ships        names for the ships its yards build
 */
public record Maker(String name, String blurb, boolean sold, int standing, boolean allies, List<String> temperaments, boolean rest, Skin skin, List<String> ships) {
    /** The tint of each material, as RRGGBB. */
    public record Skin(int hull, int trim, int engine, int glow) {}

    public Maker {
        temperaments = List.copyOf(temperaments);
        ships = List.copyOf(ships);
    }

    /** Why a yard of this maker sells nothing to a town, or empty. */
    public Optional<String> refusal(Stance stance, int meter) {
        if (!sold || stance == Stance.WAR) return Optional.of("not_now");
        if (allies) return stance == Stance.ALLIED ? Optional.empty() : Optional.of("yard_allies");
        return meter < standing ? Optional.of("yard_standing") : Optional.empty();
    }

    /** Reads a maker's file. Anything wrong throws {@link IllegalArgumentException}. */
    public static Maker read(JsonElement json) {
        try {
            JsonObject o = json.getAsJsonObject(), s = o.getAsJsonObject("skin");
            return new Maker(o.get("name").getAsString(), o.get("blurb").getAsString(), !o.has("sold") || o.get("sold").getAsBoolean(), o.get("standing").getAsInt(),
                    o.has("allies") && o.get("allies").getAsBoolean(), strings(o.getAsJsonArray("temperaments")), o.has("rest") && o.get("rest").getAsBoolean(),
                    skin(s), strings(o.getAsJsonArray("ships")));
        } catch (IllegalStateException | ClassCastException | NullPointerException | UnsupportedOperationException | NumberFormatException e) {
            throw new IllegalArgumentException("a field is missing or of the wrong sort: " + e.getMessage());
        }
    }

    /** Four tints from a file. */
    static Skin skin(JsonObject s) {
        return new Skin(rgb(s, "hull"), rgb(s, "trim"), rgb(s, "engine"), rgb(s, "glow"));
    }

    private static int rgb(JsonObject o, String key) {
        return Integer.parseInt(o.get(key).getAsString(), 16);
    }

    private static List<String> strings(JsonArray a) {
        List<String> out = new ArrayList<>();
        for (JsonElement e : a) out.add(e.getAsString());
        return out;
    }
}
