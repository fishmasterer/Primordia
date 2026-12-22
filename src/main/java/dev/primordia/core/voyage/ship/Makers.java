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

/** Every maker of ship modules, from {@code data/<ns>/ship_makers}, the mod's own built in as {@link Modules} are. */
public final class Makers {
    private Makers() {}

    public static final List<String> BUNDLED = List.of("exchange", "ascendancy", "choir", "tessellate", "gloam");
    /** The one nobody sells. */
    public static final String GLOAM = "gloam";
    /** Licences are finds that begin with this. */
    public static final String LICENCE = "maker:";

    private static final String NAMESPACE = "primordia:";
    public static final ContentRegistry<Maker> REGISTRY = new ContentRegistry<>("ship_makers");

    static {
        for (String id : BUNDLED) REGISTRY.builtin(NAMESPACE + id, bundled(id));
    }

    private static Maker bundled(String id) {
        try (InputStream in = Makers.class.getResourceAsStream("/data/primordia/ship_makers/" + id + ".json")) {
            if (in == null) throw new IllegalStateException("No ship maker file for " + id);
            return Maker.read(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The maker with this id, short for the mod's own. */
    public static Optional<Maker> get(String id) {
        return REGISTRY.get(id.indexOf(':') < 0 ? NAMESPACE + id : id);
    }

    /** Every maker's id, as modules name it. */
    public static List<String> ids() {
        return REGISTRY.all().keySet().stream().sorted().map(Modules::shortId).toList();
    }

    /** Whose line an empire of this temperament sells, or the Gloam's own. */
    public static String of(String temperament) {
        for (String id : ids()) if (get(id).orElseThrow().temperaments().contains(temperament)) return id;
        for (String id : ids()) if (get(id).orElseThrow().rest()) return id;
        return "tessellate";
    }

    /** The modules of a maker's line, by short id, in the order the Shipyard lists modules. */
    public static List<String> line(String maker) {
        return Modules.all().entrySet().stream().filter(e -> e.getValue().maker().equals(maker)).map(Map.Entry::getKey).map(Modules::shortId).toList();
    }
}
