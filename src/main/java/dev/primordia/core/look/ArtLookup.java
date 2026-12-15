package dev.primordia.core.look;

import java.util.Map;
import java.util.Optional;

/** Finds a part's hand-built art by part id; parts without art keep the generated slot shape. */
@FunctionalInterface
public interface ArtLookup {
    Optional<PartArt> get(String partId);

    ArtLookup NONE = id -> Optional.empty();

    static ArtLookup of(Map<String, PartArt> map) { return id -> Optional.ofNullable(map.get(id)); }
}
