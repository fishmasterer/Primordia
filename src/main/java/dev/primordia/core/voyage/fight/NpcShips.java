package dev.primordia.core.voyage.fight;

import com.google.gson.JsonParser;
import dev.primordia.core.content.ContentRegistry;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Every kind of ship that isn't a player's, from {@code data/<ns>/ships/npc}, the mod's own built in. */
public final class NpcShips {
    private NpcShips() {}

    /** The raid kinds of brief W1. The others (interceptor, merchant, gunship, flagship) come with their briefs. */
    public static final List<ShipKind> BUNDLED = List.of(ShipKind.FIGHTER, ShipKind.BOMBER, ShipKind.RAIDER);
    private static final String NAMESPACE = "primordia:";
    public static final ContentRegistry<NpcShip> REGISTRY = new ContentRegistry<>("ships/npc");

    static {
        for (ShipKind k : BUNDLED) REGISTRY.builtin(NAMESPACE + k.id, bundled(k.id));
    }

    static NpcShip bundled(String id) {
        try (InputStream in = NpcShips.class.getResourceAsStream("/data/primordia/ships/npc/" + id + ".json")) {
            if (in == null) throw new IllegalStateException("No ship kind file for " + id);
            return NpcShip.read(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A kind's numbers: its data file's, or the bundled ones if a data pack took it away. */
    public static NpcShip of(ShipKind kind) {
        return REGISTRY.get(NAMESPACE + kind.id).filter(s -> s.kind() == kind)
                .orElseGet(() -> BUNDLED.contains(kind) ? bundled(kind.id) : bundled(ShipKind.FIGHTER.id));
    }
}
