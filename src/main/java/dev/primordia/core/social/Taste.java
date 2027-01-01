package dev.primordia.core.social;

import dev.primordia.core.progress.Diet;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.random.RandomGenerator;

/**
 * What a wild species likes to see: two liked displays (usually ones it can do itself), one it dislikes, its own
 * social power, and a favourite food. Generated once from the design seed, so a whole species shares it.
 *
 * @param food   a vanilla food item id
 * @param strict it asks only for displays it likes (a planet's apex)
 */
public record Taste(List<Display> likes, Display dislike, int power, String food, boolean strict) {
    public Taste {
        likes = List.copyOf(likes);
    }

    /** An ordinary taste: it mostly asks for what it likes, and now and then for something else. */
    public Taste(List<Display> likes, Display dislike, int power, String food) {
        this(likes, dislike, power, food, false);
    }

    static final String[] PLANT_FOODS = {"minecraft:apple", "minecraft:carrot", "minecraft:sweet_berries", "minecraft:melon_slice", "minecraft:bread"};
    static final String[] MEAT_FOODS = {"minecraft:beef", "minecraft:porkchop", "minecraft:mutton", "minecraft:chicken", "minecraft:cod"};

    /** Every food that is some species' favourite, of one kind. */
    public static List<String> foods(boolean meat) {
        return List.of(meat ? MEAT_FOODS : PLANT_FOODS);
    }

    /**
     * @param ownPowers the species' own display powers; displays it can do are three times as likely to be liked
     */
    public static Taste generate(long seed, Map<Display, Integer> ownPowers, Diet diet) {
        RandomGenerator rng = new java.util.SplittableRandom(seed ^ 0x5EED5EEDL);
        List<Display> pool = new ArrayList<>(List.of(Display.values()));
        List<Display> likes = new ArrayList<>();
        while (likes.size() < 2) {
            double total = 0;
            for (Display d : pool) total += weight(d, ownPowers);
            double r = rng.nextDouble() * total;
            for (Display d : pool) {
                r -= weight(d, ownPowers);
                if (r <= 0) { likes.add(d); pool.remove(d); break; }
            }
        }
        Display dislike = pool.get(rng.nextInt(pool.size()));
        boolean meat = diet == Diet.CARNIVORE || (diet == Diet.OMNIVORE && rng.nextBoolean());
        String[] foods = meat ? MEAT_FOODS : PLANT_FOODS;
        return new Taste(likes, dislike, SocialRules.totalPower(ownPowers), foods[rng.nextInt(foods.length)]);
    }

    private static double weight(Display d, Map<Display, Integer> own) {
        return own.getOrDefault(d, 0) > 0 ? 3.0 : 1.0;
    }

    public boolean likes(Display d) { return likes.contains(d); }

    /** This taste on a world where sound doesn't carry: only light is seen, so it likes and asks for Glow alone. */
    public Taste lightOnly() {
        return only(Display.GLOW);
    }

    /**
     * This taste widened to every display, in the order the planets teach them: the Keeper of the Kiln asks for each
     * world's voice, so only a body that carries all four can calm it. It likes them all.
     */
    public Taste every() {
        return new Taste(List.of(Display.GLOW, Display.DANCE, Display.FLARE, Display.CALL), Display.GLOW, power, food, true);
    }

    /** This taste narrowed to one display: a planet's apex answers its own world's voice and nothing else. */
    public Taste only(Display voice) {
        return only(List.of(voice));
    }

    /**
     * This taste narrowed to a planet's voices: it likes them and asks for nothing else (strict). The outer planets'
     * apexes have two, so calming one takes both displays.
     */
    public Taste only(List<Display> voices) {
        Display other = Display.CALL;
        for (Display d : Display.values()) if (!voices.contains(d)) { other = d; break; }
        return new Taste(voices, other, power, food, true);
    }

    /** A wish is a display, or (when display is empty) the species' favourite food. */
    public record Wish(Optional<Display> display) {
        public boolean isFood() { return display.isEmpty(); }
    }

    /** The next thing this creature wants to see: usually something it likes, sometimes its favourite food. */
    public Wish nextWish(RandomGenerator rng, boolean foodAlreadyGiven) {
        double r = rng.nextDouble();
        if (!foodAlreadyGiven && r < SocialRules.FOOD_WISH_CHANCE) return new Wish(Optional.empty());
        if (strict) return new Wish(Optional.of(likes.get(rng.nextInt(likes.size())))); // a planet's apex asks for its voices alone
        if (rng.nextDouble() < SocialRules.LIKED_WISH_CHANCE) return new Wish(Optional.of(likes.get(rng.nextInt(likes.size()))));
        List<Display> others = new ArrayList<>(List.of(Display.values()));
        others.removeAll(likes);
        others.remove(dislike);
        if (others.isEmpty()) return new Wish(Optional.of(likes.get(0)));
        return new Wish(Optional.of(others.get(rng.nextInt(others.size()))));
    }
}
