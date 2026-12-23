package dev.primordia.core.voyage;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The life that holds a planet's level. Each level needs a row: a small plant, a bush and a tree growing in a colony's
 * land, and herds of two grazers and a hunter living there. Every row needs species the others don't use. Pure.
 */
public final class FoodWeb {
    private FoodWeb() {}

    public static final int ROWS = 3;
    /** Of one plant, growing in one colony's land. */
    public static final int GROWING = 8;
    /** Of one animal, living in one colony's land. */
    public static final int HERD = 4;

    public enum Size { SMALL, BUSH, TREE }

    /** What counts as a plant: a species and its size. A tree counts as a sapling and once grown. */
    public record Plant(String species, Size size) {}

    private static final Map<String, Plant> PLANTS = new HashMap<>();
    private static final Map<String, Boolean> ANIMALS = new HashMap<>();

    static {
        for (String id : List.of("dandelion", "poppy", "blue_orchid", "allium", "azure_bluet", "red_tulip", "orange_tulip", "white_tulip",
                "pink_tulip", "oxeye_daisy", "cornflower", "lily_of_the_valley", "wither_rose", "torchflower", "pink_petals", "brown_mushroom",
                "red_mushroom", "crimson_fungus", "warped_fungus", "nether_wart", "wheat", "carrots", "potatoes", "beetroots"))
            PLANTS.put("minecraft:" + id, new Plant("minecraft:" + id, Size.SMALL));
        for (String id : List.of("sweet_berry_bush", "azalea", "flowering_azalea", "sunflower", "lilac", "rose_bush", "peony", "pitcher_plant",
                "sugar_cane", "cactus", "bamboo"))
            PLANTS.put("minecraft:" + id, new Plant("minecraft:" + id, Size.BUSH));
        for (String wood : List.of("oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "cherry")) {
            tree(wood, wood + "_sapling");
            tree(wood, wood + "_log");
        }
        tree("mangrove", "mangrove_propagule");
        tree("mangrove", "mangrove_log");
        for (String id : List.of("cow", "mooshroom", "sheep", "goat", "pig", "chicken", "rabbit", "horse", "donkey", "mule", "llama", "camel",
                "turtle", "sniffer", "parrot", "bee", "panda", "strider", "armadillo", "tadpole"))
            ANIMALS.put("minecraft:" + id, false);
        for (String id : List.of("wolf", "fox", "cat", "ocelot", "polar_bear", "axolotl", "frog", "dolphin", "hoglin"))
            ANIMALS.put("minecraft:" + id, true);
    }

    private static void tree(String wood, String block) {
        PLANTS.put("minecraft:" + block, new Plant("minecraft:" + wood, Size.TREE));
    }

    /** The plant a block is, if it counts. Grass and ferns don't: the ground grows those itself. */
    public static Optional<Plant> plant(String block) {
        return Optional.ofNullable(PLANTS.get(block));
    }

    /** Whether one of the game's own animals hunts (true) or grazes (false), or empty if it doesn't count. */
    public static Optional<Boolean> hunts(String entity) {
        return Optional.ofNullable(ANIMALS.get(entity));
    }

    /** One kind of plant or animal as counted in a colony's land. */
    public record Count(String species, String name, int n) {}

    /**
     * What was last counted in one colony's land. It is kept while nobody is near.
     *
     * @param plants    by size
     * @param grazers   herds that eat plants
     * @param hunters   herds that eat meat
     * @param gatherers residents with the Gatherer role
     * @param stalkers  residents with the Hunter role
     */
    public record Census(Map<Size, List<Count>> plants, List<Count> grazers, List<Count> hunters, int gatherers, int stalkers) {
        public static final Census NONE = new Census(Map.of(), List.of(), List.of(), 0, 0);

        public Census {
            Map<Size, List<Count>> m = new TreeMap<>();
            for (Size s : Size.values()) m.put(s, List.copyOf(plants.getOrDefault(s, List.of())));
            plants = java.util.Collections.unmodifiableMap(m);
            grazers = List.copyOf(grazers);
            hunters = List.copyOf(hunters);
        }

        /**
         * The same land with one creature less.
         *
         * @param species the herd it was one of, or "" for a resident
         * @param role    a resident's role, "gatherer" or "hunter", or ""
         */
        public Census without(String species, String role) {
            return new Census(plants, less(grazers, species), less(hunters, species), Math.max(0, gatherers - (role.equals("gatherer") ? 1 : 0)),
                    Math.max(0, stalkers - (role.equals("hunter") ? 1 : 0)));
        }

        private static List<Count> less(List<Count> herds, String species) {
            return herds.stream().map(c -> c.species().equals(species) ? new Count(c.species(), c.name(), c.n() - 1) : c).filter(c -> c.n() > 0).toList();
        }
    }

    /**
     * One row as it stands: the names in its six places, "" for an empty one.
     *
     * @param helper the place a resident fills, or -1
     */
    public record Row(List<String> places, int helper) {
        /** The places in order: small plant, bush, tree, grazer, grazer, hunter. */
        public static final int PLACES = 6;

        public Row {
            places = List.copyOf(places);
        }

        public boolean filled() {
            for (int i = 0; i < places.size(); i++) if (places.get(i).isEmpty() && i != helper) return false;
            return true;
        }
    }

    /**
     * The three rows of a planet, from what lives in all its colonies' land. Each species takes one place; a species
     * that both grazes and hunts goes where it is wanted. A resident Gatherer stands in for one missing grazer and a
     * resident Hunter for one missing hunter, at most one place in a row and never the same resident twice.
     */
    public static List<Row> rows(Collection<Census> lands) {
        Map<Size, TreeMap<String, String>> plants = new TreeMap<>();
        TreeMap<String, String> grazers = new TreeMap<>(), hunters = new TreeMap<>();
        int gatherers = 0, stalkers = 0;
        for (Census c : lands) {
            c.plants().forEach((size, list) -> take(list, GROWING, plants.computeIfAbsent(size, k -> new TreeMap<>())));
            take(c.grazers(), HERD, grazers);
            take(c.hunters(), HERD, hunters);
            gatherers += c.gatherers();
            stalkers += c.stalkers();
        }
        // Omnivores are listed as both: as few of them hunt as fill the most rows.
        TreeSet<String> both = new TreeSet<>(grazers.keySet());
        both.retainAll(hunters.keySet());
        int only = hunters.size() - both.size(), hunting = 0, best = -1;
        for (int k = 0; k <= both.size(); k++) {
            int fills = Math.min((grazers.size() - k) / 2, only + k);
            if (fills > best) { best = fills; hunting = k; }
        }
        for (String s : both) if (hunting-- > 0) grazers.remove(s); else hunters.remove(s);
        List<Row> out = new ArrayList<>();
        var g = grazers.values().iterator();
        var h = hunters.values().iterator();
        List<java.util.Iterator<String>> p = new ArrayList<>();
        for (Size s : Size.values()) p.add(plants.getOrDefault(s, new TreeMap<>()).values().iterator());
        for (int i = 0; i < ROWS; i++) {
            List<String> places = new ArrayList<>();
            for (var it : p) places.add(it.hasNext() ? it.next() : "");
            places.add(g.hasNext() ? g.next() : "");
            places.add(g.hasNext() ? g.next() : "");
            places.add(h.hasNext() ? h.next() : "");
            int helper = -1;
            boolean noGrazer = places.get(4).isEmpty(), noHunter = places.get(5).isEmpty();
            if (noHunter && stalkers > 0) { helper = 5; stalkers--; }
            else if (noGrazer && !places.get(3).isEmpty() && gatherers > 0) { helper = 4; gatherers--; }
            out.add(new Row(places, helper));
        }
        return out;
    }

    private static void take(List<Count> list, int least, Map<String, String> into) {
        for (Count c : list) if (c.n() >= least) into.put(c.species(), c.name().isEmpty() ? c.species() : c.name());
    }

    /** Rows filled, counting from the first. */
    public static int filled(List<Row> rows) {
        int n = 0;
        while (n < rows.size() && rows.get(n).filled()) n++;
        return n;
    }
}
