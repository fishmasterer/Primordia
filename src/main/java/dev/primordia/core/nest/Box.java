package dev.primordia.core.nest;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * The order of the creatures' box (Sky, 30 Dec 2026: "i easily lose which one was the one that i wanted"): those that have come since
 * you last looked stand first, then the ones with a star, then the rest in the order you choose. Plain ones of a kind can lie in one
 * bunch; a new one, one with a star and an alpha never do, so that none of them can be lost in it.
 */
public final class Box {
    private Box() {}

    public enum Sort {
        NEWEST, BOND, MIGHT, NAME;

        public String id() { return name().toLowerCase(Locale.ROOT); }

        public static Sort of(String id) {
            for (Sort s : values()) if (s.id().equals(id)) return s;
            return NEWEST;
        }
    }

    /**
     * What the order needs to know of one.
     *
     * @param came  its place in the order they came in, the newest highest
     * @param plain whether it may lie in a bunch with others of its kind
     */
    public record Card(String kind, String name, int bond, int might, int came, boolean fresh, boolean star, boolean plain) {}

    /** One tile: a creature by itself, or several of a kind with the first of them on top. */
    public record Tile<T>(List<T> of) {
        public T top() { return of.get(0); }

        public boolean bunch() { return of.size() > 1; }
    }

    private static Comparator<Card> by(Sort sort) {
        Comparator<Card> newest = Comparator.comparingInt(Card::came).reversed();
        Comparator<Card> chosen = switch (sort) {
            case NEWEST -> newest;
            case BOND -> Comparator.comparingInt(Card::bond).reversed();
            case MIGHT -> Comparator.comparingInt(Card::might).reversed();
            case NAME -> Comparator.comparing((Card c) -> c.name().toLowerCase(Locale.ROOT));
        };
        return Comparator.comparingInt((Card c) -> c.fresh() ? 0 : c.star() ? 1 : 2).thenComparing(chosen).thenComparing(newest);
    }

    /** All that pass {@code shown}, in order; a bunch lies where the first of it would. */
    public static <T> List<Tile<T>> tiles(List<T> all, Function<T, Card> card, Sort sort, Predicate<T> shown, boolean bunched) {
        Map<T, Card> cards = new java.util.IdentityHashMap<>();
        List<T> order = new ArrayList<>();
        for (T t : all) if (shown.test(t)) {
            cards.put(t, card.apply(t));
            order.add(t);
        }
        order.sort(Comparator.comparing(cards::get, by(sort)));
        List<List<T>> out = new ArrayList<>();
        Map<String, List<T>> kinds = new LinkedHashMap<>();
        for (T t : order) {
            Card c = cards.get(t);
            boolean lies = bunched && c.plain() && !c.fresh() && !c.star() && !c.kind().isEmpty();
            List<T> bunch = lies ? kinds.get(c.kind()) : null;
            if (bunch != null) {
                bunch.add(t);
                continue;
            }
            List<T> one = new ArrayList<>(List.of(t));
            out.add(one);
            if (lies) kinds.put(c.kind(), one);
        }
        return out.stream().map(l -> new Tile<>(List.copyOf(l))).toList();
    }

    /** The kind of land a biome is, for the ground a creature's picture stands on; "" when nobody noted where it came from. */
    public static String land(String biome) {
        if (biome == null || biome.isEmpty()) return "";
        String b = biome.toLowerCase(Locale.ROOT);
        String[][] words = {{"nether", "nether", "crimson", "warped", "basalt", "soul_sand"}, {"end", "the_end", "end_"}, {"caves", "cave", "deep_dark"}, {"sea", "ocean", "river", "beach", "shore"},
                {"swamp", "swamp"}, {"jungle", "jungle"}, {"savanna", "savanna"}, {"badlands", "badlands"}, {"desert", "desert"}, {"snow", "snow", "frozen", "ice", "grove"},
                {"peaks", "peak", "windswept", "slope", "hills"}, {"forest", "forest", "taiga", "birch"}};
        for (String[] w : words) for (int i = 1; i < w.length; i++) if (b.contains(w[i])) return w[0];
        return "plains";
    }
}
