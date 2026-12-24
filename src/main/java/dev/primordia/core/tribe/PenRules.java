package dev.primordia.core.tribe;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Livestock: the animals a tribe keeps in a fenced Pen. No Minecraft imports; the game side reads the world into a
 * {@link Grid} and a list of {@link Animal}s and applies what these rules decide.
 *
 * <p>A Pen is any space closed in by fences, fence gates or walls (or two-high solid blocks) round a Pen Post.
 * Livestock that are led or lured inside join the tribe. Each dawn every animal eats (grazers from the Pen's grass
 * first, everyone else from a Feeding Trough in the Pen), a fed adult gives the tribe's store its food (eggs, milk), and
 * one pair of each kind that has room breeds. An animal that goes hungry for {@link #HUNGRY_DAYS_TO_LEAVE} dawns in a
 * row leaves the tribe.
 */
public final class PenRules {
    private PenRules() {}

    /** How far (blocks, either axis) from its post a Pen may reach, and how many floor blocks it may have. */
    public static final int MAX_REACH = 16, MAX_CELLS = 24 * 24;
    /** Floor blocks each animal needs; a Pen holds at least 2 and at most {@link #MAX_ANIMALS}. */
    public static final int CELLS_PER_ANIMAL = 4, MIN_ANIMALS = 2, MAX_ANIMALS = 24;
    /** Grass blocks in the Pen that feed one grazer for a day. */
    public static final int GRASS_PER_GRAZER = 3;
    /** Dawns in a row without food before an animal leaves the tribe. */
    public static final int HUNGRY_DAYS_TO_LEAVE = 3;
    /** A Pen Post must stand this close to its tribe's Totem (blocks, horizontally). */
    public static final int TOTEM_RANGE = 64;

    /**
     * The animals a Pen keeps, and what each fed adult gives the tribe's store every dawn. Grazers can eat the Pen's
     * grass; the rest need trough food. Wild creatures don't breed in a Pen (they lay their own eggs at a Nest).
     */
    public enum Kind {
        CHICKEN("minecraft:chicken", 2, false, true),
        COW("minecraft:cow", 4, true, true),
        MOOSHROOM("minecraft:mooshroom", 4, true, true),
        GOAT("minecraft:goat", 3, true, true),
        SHEEP("minecraft:sheep", 2, true, true),
        PIG("minecraft:pig", 2, false, true),
        RABBIT("minecraft:rabbit", 1, true, true),
        CREATURE("primordia:creature", 3, true, false),
        /**
         * The player's own creature, led in (Palworld audit, idea 10): it eats from the Feeding Trough, gives no food
         * points and doesn't breed here; a fed one moults one item into the stores at dawn instead. {@link #of} never
         * returns it, since it shares its entity id with {@link #CREATURE}.
         */
        TAME("primordia:creature", 0, false, false);

        public final String entityId;
        public final int food;
        public final boolean grazes, breeds;

        Kind(String entityId, int food, boolean grazes, boolean breeds) {
            this.entityId = entityId;
            this.food = food;
            this.grazes = grazes;
            this.breeds = breeds;
        }

        /** The kind for an entity type id ("minecraft:cow"), if a Pen keeps it. */
        public static Optional<Kind> of(String entityId) {
            for (Kind k : values()) if (k.entityId.equals(entityId)) return Optional.of(k);
            return Optional.empty();
        }
    }

    // ---- the fence ---------------------------------------------------------------------------------------------

    /** The world round a Pen Post, by offset from it: whether an animal can't step into that column. */
    @FunctionalInterface
    public interface Grid {
        boolean blocked(int dx, int dz);
    }

    /**
     * What a walk from the post found. {@code closed} if every way out met a fence; otherwise {@code leak} is a floor
     * block at the edge of the search, nearest the post, where animals could get out.
     *
     * @param cells floor blocks inside, as packed offsets ({@link #pack})
     */
    public record Enclosure(boolean closed, Set<Long> cells, Optional<int[]> leak) {
        public int size() {
            return cells.size();
        }

        public boolean contains(int dx, int dz) {
            return cells.contains(pack(dx, dz));
        }
    }

    public static long pack(int dx, int dz) {
        return ((long) dx << 32) | (dz & 0xFFFFFFFFL);
    }

    public static int unpackX(long p) {
        return (int) (p >> 32);
    }

    public static int unpackZ(long p) {
        return (int) p;
    }

    /**
     * Walks out from the post (offset 0,0) to every open floor block it can reach without crossing a blocked column.
     * The Pen is closed if the walk stays within {@link #MAX_REACH} and {@link #MAX_CELLS}.
     */
    public static Enclosure enclose(Grid grid) {
        Set<Long> seen = new HashSet<>();
        ArrayDeque<long[]> queue = new ArrayDeque<>();
        seen.add(pack(0, 0));
        queue.add(new long[]{0, 0});
        int[][] steps = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!queue.isEmpty()) {
            long[] c = queue.poll();
            int x = (int) c[0], z = (int) c[1];
            if (Math.abs(x) >= MAX_REACH || Math.abs(z) >= MAX_REACH || seen.size() > MAX_CELLS)
                return new Enclosure(false, Set.copyOf(seen), Optional.of(new int[]{x, z}));
            for (int[] s : steps) {
                int nx = x + s[0], nz = z + s[1];
                long key = pack(nx, nz);
                if (seen.contains(key) || grid.blocked(nx, nz)) continue;
                seen.add(key);
                queue.add(new long[]{nx, nz});
            }
        }
        return new Enclosure(true, Set.copyOf(seen), Optional.empty());
    }

    /** How many animals a closed Pen of this many floor blocks holds. The post's own block doesn't count as floor. */
    public static int capacity(int cells) {
        return Math.max(MIN_ANIMALS, Math.min(MAX_ANIMALS, Math.max(0, cells - 1) / CELLS_PER_ANIMAL));
    }

    /** Grazers the Pen's grass can feed today. */
    public static int grazersFed(int grassBlocks) {
        return Math.max(0, grassBlocks) / GRASS_PER_GRAZER;
    }

    // ---- the dawn ----------------------------------------------------------------------------------------------

    /**
     * One animal of the Pen at dawn.
     *
     * @param key        how the caller finds it again (its UUID as text)
     * @param adult      only adults give food and breed
     * @param canBreed   an adult ready to breed (not just bred, not already looking for a mate)
     * @param hungryDays dawns in a row it has gone without food
     */
    public record Animal(String key, Kind kind, boolean adult, boolean canBreed, int hungryDays) {}

    /** Where non-grazers (and grazers the grass can't feed) eat: true if a trough had food this animal eats, and it ate. */
    public interface Trough extends Predicate<Animal> {}

    /**
     * What the dawn did.
     *
     * @param food    food points for the tribe's store (fed adults)
     * @param fed     animals that ate, and how ({@code true} grass, {@code false} trough)
     * @param hungry  animals that didn't eat, with their new count of hungry dawns
     * @param leaving animals that went hungry too long and leave the tribe
     * @param pairs   pairs to breed, at most one per kind
     */
    public record Dawn(int food, Map<String, Boolean> fed, Map<String, Integer> hungry, List<String> leaving,
                       List<String[]> pairs) {}

    /**
     * Feeds the Pen and works out its yield. Grazers eat grass while it lasts, then everyone left tries the
     * trough. Breeding needs two fed adults of a kind that breeds and room for the young (each pair adds one).
     */
    public static Dawn dawn(List<Animal> animals, int grassBlocks, int capacity, Trough trough) {
        int grass = grazersFed(grassBlocks), food = 0, room = capacity - animals.size();
        Map<String, Boolean> fed = new java.util.LinkedHashMap<>();
        Map<String, Integer> hungry = new java.util.LinkedHashMap<>();
        List<String> leaving = new ArrayList<>();
        Map<Kind, List<String>> ready = new EnumMap<>(Kind.class);
        for (Animal a : animals) {
            boolean ate;
            if (a.kind().grazes && grass > 0) {
                grass--;
                fed.put(a.key(), true);
                ate = true;
            } else if (trough.test(a)) {
                fed.put(a.key(), false);
                ate = true;
            } else ate = false;
            if (!ate) {
                int days = a.hungryDays() + 1;
                if (days >= HUNGRY_DAYS_TO_LEAVE) leaving.add(a.key());
                else hungry.put(a.key(), days);
                continue;
            }
            if (!a.adult()) continue;
            food += a.kind().food;
            if (a.kind().breeds && a.canBreed()) ready.computeIfAbsent(a.kind(), k -> new ArrayList<>()).add(a.key());
        }
        List<String[]> pairs = new ArrayList<>();
        for (List<String> keys : ready.values()) {
            if (room <= 0) break;
            if (keys.size() < 2) continue;
            pairs.add(new String[]{keys.get(0), keys.get(1)});
            room--;
        }
        return new Dawn(food, fed, hungry, leaving, pairs);
    }
}
