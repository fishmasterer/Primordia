package dev.primordia.core.civ.war;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.primordia.core.look.TroopBody;
import dev.primordia.core.part.PartTiers;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * One troop of the list in {@code data/primordia/troops.json} (docs/squads.md). A first troop says which bodies it takes, and
 * each troop says which ones it can be upgraded to, so that trees of any shape are only a matter of the file. Its name is
 * {@code primordia.troop.<id>}. The file is part of the mod and no data pack changes it: both sides know every troop by its place in it.
 *
 * @param role   what it does in a fight, which it shares with the rest of its line
 * @param tier   1 for a foot soldier, and up from there
 * @param health what its species' health is multiplied by, and {@code damage} its damage
 * @param gains  parts it wears besides its own, by the name of their first tier, the best first
 * @param into   the troops it can be upgraded to
 * @param body   the bodies it takes: any one of these, or anybody if there are none
 * @param lands  the biomes whose species it is for; every one if it names none
 * @param elite  whether it belongs to one of the rare lines
 * @param parts  the parts its line grows, by their names in {@link dev.primordia.core.look.TroopParts}, and what each is sized to: it wears these and no other extras. Empty for a line that wears its species' own
 * @param like   the parts of creatures that are of the same sort, by the name of their first tier, besides those its role fights with
 * @param build  how its body differs from others of its tier, by the names {@link dev.primordia.core.look.TroopLook} has
 */
public record Troop(int index, String id, Role role, int tier, double health, double damage, List<String> gains, List<String> into, List<Body> body, Set<String> lands, boolean elite,
                    Map<String, TroopBody.Fit> parts, Set<String> like, Map<String, Double> build) {
    /** Who is ordered about together, as formations are in Bannerlord. */
    public enum Group { LINE, SHOCK, SKIRMISHERS, SHOTS, RIDERS, HEAVY_RIDERS, RUNNING_SHOTS }

    /** What makes a troop good against some and weak to others ({@link SquadRules#edge}). */
    public enum Trait {
        /** Shots from the front do half. */
        SHIELDED,
        /** Standing still, it stops a charge from the front. */
        BRACED,
        /** Good against the shielded and the braced. */
        SHOCK,
        /** Shoots, and is good against whoever isn't shielded. */
        SHOOTER,
        /** The same nearer by. */
        THROWER,
        /** Good against those who shoot, and its first blow after a run knocks its foe down. */
        FAST,
        /** Only the braced stop its charge. */
        HEAVY,
        /** On a battlefield it crosses over a line and comes down behind it ({@code core/battle/Passage}). */
        FLIES,
        /** The same under it, where there is earth. */
        DIGS,
        /** Water doesn't slow it: it lies in it, and strikes harder from it. */
        SWIMS
    }

    /**
     * What a line of troops does in a fight.
     *
     * @param speed  what its species' speed is multiplied by
     * @param range  blocks it shoots or throws; 0 for one that fights up close
     * @param good   what makes a body good at it, and how much of that is good
     * @param wears  the parts it fights with
     */
    public record Role(String id, Group group, Set<Trait> traits, double speed, int range, Map<String, Double> good, Wears wears) {
        public boolean has(Trait t) {
            return traits.contains(t);
        }

        /** The guard post token it stands best at, in the terms the posts have. */
        public GuardRules.Kit kit() {
            return has(Trait.SHIELDED) || has(Trait.BRACED) ? GuardRules.Kit.WARDEN : range > 0 ? GuardRules.Kit.WATCHER : GuardRules.Kit.BRAWLER;
        }
    }

    /** The parts a role fights with: those of these names, and any that shoots or gives at least this much. */
    public record Wears(Set<String> parts, boolean shoots, Map<String, Double> stats) {}

    /** What a body must be like, all of it: one of these parts, this that it can do, these numbers at least or below, and whether it shoots or is quick. */
    public record Body(Set<String> parts, String can, boolean shoots, boolean quick, Map<String, Double> least, Map<String, Double> below) {}

    private static final String FILE = "/data/primordia/troops.json";
    private static volatile Listed list;

    private record Listed(List<Troop> all, Map<String, Troop> byId, Map<String, List<Troop>> from, Map<String, Role> roles) {}

    private static Listed list() {
        Listed l = list;
        if (l == null) {
            try (InputStream in = Troop.class.getResourceAsStream(FILE)) {
                if (in == null) throw new IllegalStateException(FILE + " is missing");
                list = l = read(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject());
            } catch (IOException e) {
                throw new IllegalStateException(FILE, e);
            }
        }
        return l;
    }

    /** Every troop, in the file's order: of two first troops that would take a body, the one before gets it. */
    public static List<Troop> all() {
        return list().all;
    }

    public static Optional<Troop> byId(String id) {
        return Optional.ofNullable(list().byId.get(id));
    }

    /** The troop at a place in the list, or nothing past its end. */
    public static Optional<Troop> at(int index) {
        return index < 0 || index >= all().size() ? Optional.empty() : Optional.of(all().get(index));
    }

    /** Every role, in the file's order. */
    public static List<Role> roles() {
        return List.copyOf(list().roles.values());
    }

    public static Optional<Role> role(String id) {
        return Optional.ofNullable(list().roles.get(id));
    }

    /** Whether nobody becomes this one by an upgrade: its line begins with it. */
    public boolean first() {
        return from().isEmpty();
    }

    /** The tier of the parts it wears. A line with parts of its own begins without them, so that its second troop has their first tier. */
    public int partTier() {
        return Math.max(1, Math.min(PartTiers.MAX, lands.isEmpty() ? tier : tier - 1));
    }

    /** The troops that can be upgraded to this one. */
    public List<Troop> from() {
        return list().from.getOrDefault(id, List.of());
    }

    /** The troops this one can be upgraded to. */
    public List<Troop> next() {
        return into.stream().map(list().byId::get).toList();
    }

    /** The troop a line begins with. */
    public Troop root() {
        Troop t = this;
        // Those of every land are a line of their own, though each land's first troop can become one.
        while (!t.first()) {
            Troop now = t;
            t = t.from().stream().filter(x -> x.role == now.role).findFirst().orElse(t.from().get(0));
        }
        return t;
    }

    // ---- reading ----------------------------------------------------------------------------------------------------

    private static Listed read(JsonObject root) {
        Map<String, Role> roles = new LinkedHashMap<>();
        root.getAsJsonObject("roles").entrySet().forEach(e -> {
            JsonObject r = e.getValue().getAsJsonObject(), w = r.getAsJsonObject("wears");
            Set<Trait> traits = EnumSet.noneOf(Trait.class);
            for (String t : strings(r, "traits")) traits.add(Trait.valueOf(t.toUpperCase(Locale.ROOT)));
            roles.put(e.getKey(), new Role(e.getKey(), Group.valueOf(r.get("group").getAsString().toUpperCase(Locale.ROOT)), Set.copyOf(traits), r.get("speed").getAsDouble() / 100,
                    r.get("range").getAsInt(), numbers(r.getAsJsonObject("good"), ""), new Wears(Set.copyOf(strings(w, "parts")), is(w, "shoots"), numbers(w, ""))));
        });
        List<Troop> all = new ArrayList<>();
        Map<String, Troop> byId = new HashMap<>();
        for (JsonElement x : root.getAsJsonArray("troops")) {
            JsonObject t = x.getAsJsonObject();
            String id = t.get("id").getAsString();
            Role role = roles.get(t.get("role").getAsString());
            if (role == null) throw new IllegalStateException(id + " has a role nobody knows: " + t.get("role"));
            List<Body> body = new ArrayList<>();
            if (t.has("body")) for (JsonElement b : t.getAsJsonArray("body")) body.add(body(b.getAsJsonObject()));
            Troop troop = new Troop(all.size(), id, role, t.get("tier").getAsInt(), t.get("health").getAsDouble() / 100, t.get("damage").getAsDouble() / 100,
                    strings(t, "gains"), strings(t, "into"), List.copyOf(body), Set.copyOf(strings(t, "lands")), is(t, "elite"),
                    fits(t), Set.copyOf(strings(t, "like")), t.has("build") ? numbers(t.getAsJsonObject("build"), "") : Map.of());
            all.add(troop);
            if (byId.put(id, troop) != null) throw new IllegalStateException(id + " is listed twice");
        }
        Map<String, List<Troop>> from = new HashMap<>();
        for (Troop t : all) for (String to : t.into) {
            if (!byId.containsKey(to) || byId.get(to).tier <= t.tier) throw new IllegalStateException(t.id + " can't become " + to);
            from.computeIfAbsent(to, k -> new ArrayList<>()).add(t);
        }
        return new Listed(List.copyOf(all), byId, from, roles);
    }

    /** The parts of its line, in the file's order. */
    private static Map<String, TroopBody.Fit> fits(JsonObject t) {
        Map<String, TroopBody.Fit> out = new LinkedHashMap<>();
        if (t.has("parts")) t.getAsJsonObject("parts").entrySet().forEach(e -> out.put(e.getKey(), TroopBody.Fit.valueOf(e.getValue().getAsString().toUpperCase(Locale.ROOT))));
        return java.util.Collections.unmodifiableMap(out);
    }

    private static Body body(JsonObject b) {
        return new Body(Set.copyOf(strings(b, "parts")), b.has("can") ? "primordia:" + b.get("can").getAsString() : "", is(b, "shoots"), is(b, "quick"), numbers(b, "_from"), numbers(b, "_below"));
    }

    private static boolean is(JsonObject o, String key) {
        return o.has(key) && o.get(key).getAsBoolean();
    }

    private static List<String> strings(JsonObject o, String key) {
        JsonArray a = o.has(key) ? o.getAsJsonArray(key) : new JsonArray();
        List<String> out = new ArrayList<>();
        for (JsonElement x : a) out.add(x.getAsString());
        return List.copyOf(out);
    }

    /** The numbers whose names end so, by the rest of their name. */
    private static Map<String, Double> numbers(JsonObject o, String end) {
        Map<String, Double> out = new LinkedHashMap<>();
        o.entrySet().forEach(e -> {
            if (e.getKey().endsWith(end) && e.getValue().isJsonPrimitive() && e.getValue().getAsJsonPrimitive().isNumber())
                out.put(e.getKey().substring(0, e.getKey().length() - end.length()), e.getValue().getAsDouble());
        });
        return Map.copyOf(out);
    }
}
