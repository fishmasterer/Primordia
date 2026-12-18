package dev.primordia.core.ownership;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Every owned creature in the world, loaded or not. The entity is the truth while its chunk is loaded; when the
 * chunk unloads, the roster keeps a snapshot (owner, where it is, its saved data), so counts, settlement
 * populations and "where is my pack" work without loading chunks, and a lost member can be brought back.
 *
 * @param <D> the game layer's saved-entity data (an NBT tag in the mod)
 */
public final class Roster<D> {
    public enum State { LOADED, UNLOADED }

    /** One member. {@code data} is the entity's last saved form, kept so it can be re-created. */
    public record Entry<D>(UUID entity, Owner owner, String name, String dimension, double x, double y, double z,
                           State state, long lastSeen, D data) {
        public Entry<D> with(State s, long tick) {
            return new Entry<>(entity, owner, name, dimension, x, y, z, s, tick, data);
        }
    }

    private final Map<UUID, Entry<D>> entries = new LinkedHashMap<>();

    /** Records (or updates) a member. */
    public void put(Entry<D> e) { entries.put(e.entity(), e); }

    /** A member died, was released or left this owner's care. */
    public Optional<Entry<D>> remove(UUID entity) { return Optional.ofNullable(entries.remove(entity)); }

    public Optional<Entry<D>> get(UUID entity) { return Optional.ofNullable(entries.get(entity)); }

    public void markLoaded(UUID entity, long tick) {
        Entry<D> e = entries.get(entity);
        if (e != null) entries.put(entity, e.with(State.LOADED, tick));
    }

    public List<Entry<D>> byOwner(Owner o) {
        List<Entry<D>> out = new ArrayList<>();
        for (Entry<D> e : entries.values()) if (e.owner().equals(o)) out.add(e);
        out.sort(Comparator.comparing(Entry::name));
        return out;
    }

    public int count(Owner o) {
        int n = 0;
        for (Entry<D> e : entries.values()) if (e.owner().equals(o)) n++;
        return n;
    }

    /** Members owned by a species directly or through one of its settlements. */
    public List<Entry<D>> ofSpecies(UUID species, OwnershipRules.World w) {
        List<Entry<D>> out = new ArrayList<>();
        for (Entry<D> e : entries.values())
            if (OwnershipRules.species(e.owner(), w).map(species::equals).orElse(false)) out.add(e);
        return out;
    }

    public Collection<Entry<D>> all() { return entries.values(); }

    /** A copy with the same entries, in the same order (entries are immutable; their data is shared). */
    public Roster<D> copy() {
        Roster<D> out = new Roster<>();
        out.entries.putAll(entries);
        return out;
    }

    public int size() { return entries.size(); }

    public void clear() { entries.clear(); }
}
