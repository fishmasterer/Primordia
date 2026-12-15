package dev.primordia.core.part;

import java.util.Map;
import java.util.Optional;

/** Read access to the loaded part definitions. The NeoForge layer backs this with a datapack reload listener. */
@FunctionalInterface
public interface PartLookup {
    Optional<PartDefinition> get(String id);

    static PartLookup of(Map<String, PartDefinition> parts) {
        Map<String, PartDefinition> copy = Map.copyOf(parts);
        return id -> Optional.ofNullable(copy.get(id));
    }
}
