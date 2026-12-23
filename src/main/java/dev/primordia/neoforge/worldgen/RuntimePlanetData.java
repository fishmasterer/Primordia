package dev.primordia.neoforge.worldgen;

import com.mojang.serialization.Codec;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** World data {@code primordia_runtime_planets}: the recipe of every planet made in this world. Its chunks are in its own dimension folder. */
public final class RuntimePlanetData extends WorldStore<List<PlanetRecipe>> {
    public static final String NAME = "primordia_runtime_planets";
    static final Codec<List<PlanetRecipe>> CODEC = WorldCodecs.list(PlanetRecipes.CODEC).fieldOf("planets").codec();
    public static final Kind<List<PlanetRecipe>, RuntimePlanetData> KIND = WorldStore.kind(NAME, SaveFormats.RUNTIME_PLANETS, CODEC, List::of, RuntimePlanetData::new);
    public static final Factory<RuntimePlanetData> FACTORY = KIND.factory();

    /** The list as it was last looked up in, and its planets by id. A change makes another list. */
    private List<PlanetRecipe> indexed = List.of();
    private Map<PlanetId, PlanetRecipe> byId = Map.of();

    private RuntimePlanetData(List<PlanetRecipe> planets) {
        super(KIND, planets);
    }

    Optional<PlanetRecipe> find(PlanetId id) {
        List<PlanetRecipe> now = get();
        if (now != indexed) {
            Map<PlanetId, PlanetRecipe> map = new HashMap<>();
            for (PlanetRecipe r : now) map.putIfAbsent(r.id(), r);
            byId = map;
            indexed = now;
        }
        return Optional.ofNullable(byId.get(id));
    }

    void add(PlanetRecipe recipe) {
        update(list -> WorldCodecs.plus(list, recipe));
    }

    /** Puts a kept planet's recipe in place of the one saved: only ever to add what it lacked, never to change its ground. */
    void replace(PlanetRecipe recipe) {
        update(list -> list.stream().map(r -> r.id().equals(recipe.id()) ? recipe : r).toList());
    }

    void remove(PlanetId id) {
        if (find(id).isPresent()) update(list -> list.stream().filter(r -> !r.id().equals(id)).toList());
    }
}
