package dev.primordia.core.content;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * One kind of data-driven content (part slots, abilities, parts, and later outfits, huts, buildings, vehicles):
 * built-in entries defined in code, overlaid by entries loaded from datapacks.
 *
 * <p>Every kind goes through the same steps: the game layer reads {@code data/<namespace>/<directory>/*.json},
 * decodes each file, then calls {@link #load}, which validates the whole set, skips bad entries, swaps the live
 * map in one step and tells listeners. The server sends the same JSON to clients, which run the same
 * {@link #load}, so both sides agree. No game classes here, so the rules are testable on a plain JVM.
 *
 * @param <T> the entry type; ids are "namespace:path"
 */
public final class ContentRegistry<T> {
    /** Checks one entry against the full candidate set (for cross-references). Report each problem; none = valid. */
    @FunctionalInterface
    public interface Validator<T> {
        void validate(String id, T value, Map<String, T> candidates, Consumer<String> problem);

        static <T> Validator<T> none() { return (id, v, all, p) -> {}; }
    }

    private final String name;
    private final Map<String, T> builtins = new LinkedHashMap<>();
    private volatile Map<String, T> live;
    private volatile Validator<T> validator = Validator.none();
    private volatile LoadReport lastReport;
    private final List<Consumer<ContentRegistry<T>>> listeners = new CopyOnWriteArrayList<>();

    public ContentRegistry(String name) {
        this.name = name;
        this.live = Map.of();
        this.lastReport = new LoadReport(name, 0, 0, List.of());
    }

    public String name() { return name; }

    /** Adds a built-in entry. Data with the same id replaces it while loaded; it comes back if that data goes. */
    public synchronized ContentRegistry<T> builtin(String id, T value) {
        builtins.put(id, value);
        Map<String, T> m = new LinkedHashMap<>(live);
        m.putIfAbsent(id, value);
        live = java.util.Collections.unmodifiableMap(m);
        return this;
    }

    public ContentRegistry<T> validator(Validator<T> v) {
        this.validator = v;
        return this;
    }

    public void onChange(Consumer<ContentRegistry<T>> listener) { listeners.add(listener); }

    /**
     * Replaces all data entries with {@code loaded} (on top of the built-ins). {@code decodeProblems} are
     * problems found before this step (bad JSON), reported alongside the validation problems.
     */
    public LoadReport load(Map<String, T> loaded, Collection<String> decodeProblems) {
        List<String> problems = new ArrayList<>(decodeProblems);
        Map<String, T> candidates = new LinkedHashMap<>(builtins);
        candidates.putAll(new TreeMap<>(loaded)); // stable order for data entries
        // Validate against the full candidate set, then drop what failed and validate again: an entry that only
        // pointed at a dropped one fails in the second round. Two rounds cover the content kinds we have.
        Set<String> rejected = new java.util.HashSet<>();
        for (int round = 0; round < 2; round++) {
            boolean changed = false;
            for (var e : List.copyOf(candidates.entrySet())) {
                List<String> mine = new ArrayList<>();
                validator.validate(e.getKey(), e.getValue(), candidates, mine::add);
                if (mine.isEmpty()) continue;
                for (String p : mine) problems.add(e.getKey() + ": " + p);
                rejected.add(e.getKey());
                if (builtins.containsKey(e.getKey()) && builtins.get(e.getKey()) != e.getValue()) {
                    candidates.put(e.getKey(), builtins.get(e.getKey())); // fall back to the built-in
                } else {
                    candidates.remove(e.getKey());
                }
                changed = true;
            }
            if (!changed) break;
        }
        int fromData = 0;
        for (String id : loaded.keySet()) if (!rejected.contains(id)) fromData++;
        synchronized (this) {
            live = java.util.Collections.unmodifiableMap(candidates);
        }
        lastReport = new LoadReport(name, candidates.size(), fromData, problems);
        for (var l : listeners) l.accept(this);
        return lastReport;
    }

    public LoadReport load(Map<String, T> loaded) { return load(loaded, List.of()); }

    public Optional<T> get(String id) { return Optional.ofNullable(live.get(id)); }

    public boolean contains(String id) { return live.containsKey(id); }

    /** Live entries in a stable order: built-ins first, then data entries by id. */
    public Map<String, T> all() { return live; }

    public Set<String> ids() { return live.keySet(); }

    public Map<String, T> builtins() { return java.util.Collections.unmodifiableMap(builtins); }

    public LoadReport lastReport() { return lastReport; }
}
