package dev.primordia.core.civ.vehicle;

import com.google.gson.JsonElement;
import dev.primordia.core.content.Bundled;
import dev.primordia.core.content.ContentRegistry;
import dev.primordia.core.voyage.ship.ModuleVariant;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;

import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Every part of the vehicle editor. A vehicle is a {@link ShipLayout} of these: the same grid, joins and share code as a
 * ship, with cells of one block. The mod's own files are the built-in entries, as the ship modules' are, and datapacks add
 * to them. The name of every one starts with {@code v_}, which is how a layout tells a vehicle from a ship.
 */
public final class VehicleParts {
    private VehicleParts() {}

    /** A part: its look, weight, cost and joins, and what it does. */
    public record Part(ModuleVariant look, VehiclePartSpec does) {}

    private static final String NAMESPACE = "primordia:", MARK = "v_";

    /** The mod's own parts, in the order the editor lists them. {@code tools/vehicle-parts/make.py} writes them and this list of them. */
    public static final List<String> BUNDLED = Bundled.lines("/primordia/vehicle_parts.txt");

    public static final ContentRegistry<Part> REGISTRY = new ContentRegistry<Part>("vehicle_parts").validator((id, part, all, problem) -> {
        if (!named(id)) problem.accept("a vehicle part's name starts with " + MARK);
    });
    private static final AtomicInteger VERSION = new AtomicInteger();

    static {
        for (String id : BUNDLED) REGISTRY.builtin(NAMESPACE + id, read(file(id)));
        REGISTRY.onChange(r -> VERSION.incrementAndGet());
    }

    private static JsonElement file(String id) {
        return Bundled.json("/data/primordia/vehicle_parts/" + id + ".json");
    }

    /** Reads a part's file. Anything wrong throws {@link IllegalArgumentException} with what and where. */
    public static Part read(JsonElement json) {
        ModuleVariant look = ModuleVariant.read(json);
        try {
            return new Part(look, VehiclePartSpec.read(json.getAsJsonObject().getAsJsonObject("vehicle")));
        } catch (IllegalStateException | ClassCastException | NullPointerException | UnsupportedOperationException | NumberFormatException e) {
            throw new IllegalArgumentException("a field of \"vehicle\" is missing or of the wrong sort: " + e.getMessage());
        }
    }

    /** Whether a file's text is the very one the mod comes with, which every client has too. */
    public static boolean isBundled(String id, String text) {
        String own = id.startsWith(NAMESPACE) ? id.substring(NAMESPACE.length()) : "";
        return BUNDLED.contains(own) && file(own).toString().equals(text);
    }

    /** Goes up each time the parts are loaded again. */
    public static int version() {
        return VERSION.get();
    }

    /** Whether this is the name of a vehicle's part and not a ship module's, known or not. */
    public static boolean named(String id) {
        return id.startsWith(MARK, id.indexOf(':') + 1);
    }

    /** The part with this short or whole id, or empty for one that isn't there. */
    public static Optional<Part> get(String id) {
        Known k = known;
        Map<String, Part> live = REGISTRY.all();
        if (k.live != live) known = k = Known.of(live);
        Optional<Part> p = k.byId.get(id);
        return p == null ? Optional.empty() : p;
    }

    /** What a limit counts a part as: its sort, or else itself. */
    public static String kin(String id) {
        return get(id).map(p -> p.does().kin()).filter(k -> !k.isEmpty()).orElse(id);
    }

    /** How many parts of one sort there are. */
    public static int count(ShipLayout l, String kin) {
        return (int) l.modules().stream().filter(p -> kin(p.id()).equals(kin)).count();
    }

    /** What a placed part does, or empty for one that isn't there. */
    public static Optional<VehiclePartSpec> spec(Placed p) {
        return get(p.id()).map(Part::does);
    }

    /** Every part by the id a layout has it under, short for the mod's own, in the order the editor lists them. */
    public static java.util.List<String> ids() {
        return REGISTRY.all().keySet().stream().map(id -> id.startsWith(NAMESPACE) ? id.substring(NAMESPACE.length()) : id).toList();
    }

    /** Every part's look by its whole id, the mod's own first. */
    public static Map<String, ModuleVariant> looks() {
        get("");
        return known.looks;
    }

    /** The parts as they were last loaded, by whole id and, for the mod's own, by short id too. */
    private record Known(Map<String, Part> live, Map<String, Optional<Part>> byId, Map<String, ModuleVariant> looks) {
        static Known of(Map<String, Part> live) {
            Map<String, Optional<Part>> by = new java.util.HashMap<>();
            Map<String, ModuleVariant> looks = new LinkedHashMap<>();
            live.forEach((id, p) -> {
                Optional<Part> as = Optional.of(p);
                by.put(id, as);
                if (id.startsWith(NAMESPACE)) by.put(id.substring(NAMESPACE.length()), as);
                looks.put(id, p.look());
            });
            return new Known(live, by, Collections.unmodifiableMap(looks));
        }
    }

    private static volatile Known known = new Known(Map.of(), Map.of(), Map.of());

    /** Whether a part has the cart bed under it that it needs, if it needs one. */
    public static boolean stands(ShipLayout l, Placed p) {
        return !spec(p).map(VehiclePartSpec::onBed).orElse(false) || l.at(p.x(), p.y() - 1, p.z()).flatMap(VehicleParts::spec).map(VehiclePartSpec::bed).orElse(false);
    }

    /** Whether a part may be turned the way it is. Any ship module may. */
    public static boolean faces(Placed p) {
        return !named(p.id()) || spec(p).map(s -> s.ways().allows(p.turn())).orElse(true);
    }

    /** The seat a vehicle is driven from: the front bench, or the higher of two there. Only one with nothing but harnesses is driven from one. */
    public static Optional<Placed> helm(ShipLayout l) {
        return l.modules().stream().filter(p -> named(p.id()) && spec(p).map(s -> s.seats() > 0).orElse(false))
                .max(Comparator.comparing((Placed p) -> !spec(p).orElseThrow().harness()).thenComparingInt(Placed::z).thenComparingInt(Placed::y).thenComparingInt(p -> -Math.abs(p.x() - ShipLayout.MIDDLE)));
    }
}
