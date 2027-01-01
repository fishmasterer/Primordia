package dev.primordia.core.people;

import dev.primordia.core.people.ChainTuning.Key;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.social.Taste;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** What goods count for as a gift to a people: its favourite food for more than it is worth, and food it can't eat for nothing (docs/city-dealings.md). Pure. */
public final class GiftFood {
    private GiftFood() {}

    /** Of what the good is worth. What isn't food counts for what it is worth, to anybody. */
    public static double counts(String item, Diet diet, Taste taste) {
        if (item.equals(taste.food())) return ChainTuning.now(Key.GIFT_FAVOURITE);
        boolean meat = meat(item);
        return diet == Diet.NONE || !meat && !plant(item) || diet.accepts(meat) ? 1 : 0;
    }

    public static boolean meat(String item) {
        return BodyNeeds.MEAT.contains(item) || Taste.foods(true).contains(item);
    }

    public static boolean plant(String item) {
        return BodyNeeds.PLANTS.contains(item) || Taste.foods(false).contains(item);
    }

    /** Foods somebody may love that no market deals in: they can still be given. */
    public static List<String> beside(List<String> goods) {
        Set<String> out = new TreeSet<>(Taste.foods(true));
        out.addAll(Taste.foods(false));
        out.removeAll(goods);
        return List.copyOf(out);
    }
}
