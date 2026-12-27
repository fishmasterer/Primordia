package dev.primordia.core.civ.war;

import dev.primordia.core.weapon.CarvingRules.Prize;
import dev.primordia.core.weapon.Weapon;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * What lies on a won field for whoever led there to choose from (docs/loot.md). Their healthy troops carry it, so it is counted in loads: a
 * weapon is one, so is one of a good, and so is a day's food for {@link #FOOD_LOAD}. Immutable and pure.
 *
 * @param good the item the beaten city is known for, "" for none, and {@code goods} how many there are
 * @param food what the fallen had left to eat
 */
public record FieldSpoils(List<Prize> weapons, String good, int goods, int food) {
    public static final FieldSpoils NONE = new FieldSpoils(List.of(), "", 0, 0);
    /** Food in one load. */
    public static final int FOOD_LOAD = 8;

    /** What of it is taken: some of the weapons, by their place in the list, and so many loads of the goods and of the food. */
    public record Take(Set<Integer> weapons, int goods, int food) {
        public static final Take NOTHING = new Take(Set.of(), 0, 0);

        public Take {
            weapons = Set.copyOf(weapons);
        }

        public int load() {
            return weapons.size() + goods + food;
        }
    }

    public FieldSpoils {
        weapons = List.copyOf(weapons);
        goods = good.isEmpty() ? 0 : Math.max(0, goods);
        food = Math.max(0, food);
    }

    /** The loads that so many healthy troops carry. */
    public static int carried(int healthy) {
        return Math.max(0, healthy);
    }

    public boolean isEmpty() {
        return weapons.isEmpty() && goods == 0 && food == 0;
    }

    public int foodLoads() {
        return (food + FOOD_LOAD - 1) / FOOD_LOAD;
    }

    /** The food in so many loads of it; the last one may not be full. */
    public int food(int loads) {
        return Math.min(food, Math.max(0, loads) * FOOD_LOAD);
    }

    /** Whether it can be taken: it lies there, and it isn't more than can be carried. */
    public boolean allows(Take t, int most) {
        return t.weapons().stream().allMatch(i -> i >= 0 && i < weapons.size()) && t.goods() >= 0 && t.goods() <= goods
                && t.food() >= 0 && t.food() <= foodLoads() && t.load() <= most;
    }

    /** The best that can be carried: weapons, the dearest first, then food, then goods. */
    public Take best(int most) {
        int left = Math.max(0, most);
        Set<Integer> arms = new HashSet<>();
        for (int i : java.util.stream.IntStream.range(0, weapons.size()).boxed().sorted(Comparator.comparingInt(i -> -worth(weapons.get(i)))).limit(left).toList()) arms.add(i);
        left -= arms.size();
        int eat = Math.min(left, foodLoads());
        return new Take(arms, Math.min(left - eat, goods), eat);
    }

    public static int worth(Prize p) {
        return Weapon.worth(p.design(), p.quality());
    }
}
