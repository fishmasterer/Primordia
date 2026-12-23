package dev.primordia.core.voyage.ship;

import com.google.gson.JsonParser;
import dev.primordia.core.content.ContentRegistry;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Every ship module there is. The mod's own files are the built-in entries, so a ship has its numbers before any world
 * is open; datapacks add to them or replace them through the content pipeline.
 *
 * <p>In layouts and share codes a module of this mod goes by its short id ({@code cockpit}), any other by its whole one.
 */
public final class Modules {
    private Modules() {}

    private static final String NAMESPACE = "primordia:";

    /** The mod's own modules that aren't marks of a line. */
    private static final List<String> OWN = List.of("cockpit", "cab", "bridge", "cabin", "bay_door", "hold", "deep_hold", "pen",
            "reactor", "twin_reactor", "star_drive", "sprint_drive", "far_drive", "deep_drive", "wormhole_key", "rift_drive", "heart_drive", "ember_engine", "twin_ember",
            "gale_engine", "tank", "long_tank", "light_tank", "ward_shield", "hardpoint", "tool_mount", "landing_gear", "wing", "fin", "nose",
            "plate", "truss", "plating", "afterburner", "fuel_scoop", "cargo_magnet", "floodlight", "turret",
            "great_reactor", "nova_engine", "heavy_gear", "great_hold", "engine_station", "docking_collar",
            // rooms to live aboard (RoomKind)
            "quarters", "bunk_room", "galley", "workshop", "gunnery", "sick_bay", "engine_room", "lab", "chart_room",
            // the makers' lines (Makers)
            "exchange_hold", "exchange_deep_hold", "exchange_great_hold", "exchange_ember_engine", "exchange_gale_engine",
            "ascendancy_hardpoint", "ascendancy_plating", "ascendancy_plate", "ascendancy_cockpit", "ascendancy_heavy_gear",
            "choir_ward_shield", "choir_tank", "choir_light_tank", "choir_long_tank", "choir_cabin",
            "tessellate_reactor", "tessellate_twin_reactor", "tessellate_great_reactor", "tessellate_truss", "tessellate_landing_gear",
            "gloam_hold", "gloam_ember_engine", "gloam_reactor", "gloam_ward_shield", "gloam_plating", "gloam_tank");

    /** The marks of every line ({@link Lines}), a line's from its first to its last. {@code tools/ship-parts/make.py} writes them and this list of them. */
    private static final String LINES = "/primordia/ship_lines.txt";

    /** The mod's own module files, in the order the Shipyard lists them. */
    public static final List<String> BUNDLED = java.util.stream.Stream.concat(OWN.stream(), marks().stream()).toList();

    public static final ContentRegistry<ModuleVariant> REGISTRY = new ContentRegistry<>("ship_modules");
    private static final AtomicInteger VERSION = new AtomicInteger();

    static {
        for (String id : BUNDLED) REGISTRY.builtin(NAMESPACE + id, bundled(id));
        REGISTRY.onChange(r -> VERSION.incrementAndGet());
    }

    private static List<String> marks() {
        try (InputStream in = Modules.class.getResourceAsStream(LINES)) {
            if (in == null) throw new IllegalStateException("No list of the ship modules' lines");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().map(String::strip).filter(s -> !s.isEmpty() && !s.startsWith("#")).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static ModuleVariant bundled(String id) {
        return ModuleVariant.read(file(id));
    }

    /**
     * Whether a file's text is the very one the mod comes with. A client has that one already, so it isn't sent: hundreds of
     * modules would make the message every joining player gets too big.
     */
    public static boolean isBundled(String id, String text) {
        return BUNDLED.contains(shortId(id)) && file(shortId(id)).toString().equals(text);
    }

    private static com.google.gson.JsonElement file(String id) {
        try (InputStream in = Modules.class.getResourceAsStream("/data/primordia/ship_modules/" + id + ".json")) {
            if (in == null) throw new IllegalStateException("No ship module file for " + id);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Goes up each time the modules are loaded again: whatever was worked out from them is then stale. */
    public static int version() {
        return VERSION.get();
    }

    /** The module with this short or whole id, or empty for one that isn't there (its datapack is gone). */
    public static Optional<ModuleVariant> get(String id) {
        Known k = known;
        java.util.Map<String, ModuleVariant> live = REGISTRY.all();
        if (k.live != live) known = k = Known.of(live);
        Optional<ModuleVariant> v = k.byId.get(id);
        return v == null ? Optional.empty() : v;
    }

    /** The modules as they were last loaded, by whole id and, for the mod's own, by short id too: they are asked for many times a frame. */
    private record Known(java.util.Map<String, ModuleVariant> live, java.util.Map<String, Optional<ModuleVariant>> byId) {
        static Known of(java.util.Map<String, ModuleVariant> live) {
            java.util.Map<String, Optional<ModuleVariant>> by = new java.util.HashMap<>();
            live.forEach((id, v) -> {
                Optional<ModuleVariant> as = Optional.of(v);
                by.put(id, as);
                if (id.startsWith(NAMESPACE)) by.put(id.substring(NAMESPACE.length()), as);
            });
            return new Known(live, by);
        }
    }

    private static volatile Known known = new Known(java.util.Map.of(), java.util.Map.of());

    /** The module this is a maker's version of, or itself. What a rule says of a module it says of all of its versions. */
    public static String base(String id) {
        return get(id).map(ModuleVariant::base).filter(b -> !b.isEmpty()).orElse(shortId(id));
    }

    /** How a module looks beside others. A maker's version goes by its base's, unless its own file says. */
    public static List<ModuleVariant.Joint> joints(String id) {
        ModuleVariant v = get(id).orElse(null);
        if (v == null) return List.of();
        return !v.joints().isEmpty() || v.base().isEmpty() ? v.joints() : get(v.base()).filter(b -> b.boxes().size() == v.boxes().size()).map(ModuleVariant::joints).orElse(List.of());
    }

    /** The id as layouts keep it. */
    public static String shortId(String id) {
        return id.startsWith(NAMESPACE) ? id.substring(NAMESPACE.length()) : id;
    }

    /** Every module's short id, the mod's own first. */
    public static List<String> ids() {
        return REGISTRY.all().keySet().stream().map(Modules::shortId).toList();
    }

    public static Map<String, ModuleVariant> all() {
        return REGISTRY.all();
    }
}
