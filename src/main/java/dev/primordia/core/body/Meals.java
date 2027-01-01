package dev.primordia.core.body;

import dev.primordia.core.body.BodyBar.Food;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.DietRules;

import java.util.ArrayList;
import java.util.List;

/**
 * What is in a belly: one morsel for two points of hunger, the last one eaten nearest the head. It is only remembered by the game that
 * shows it, and empties from the far end, so what was eaten last goes last.
 */
public final class Meals {
    private final List<Food> in = new ArrayList<>();
    private int level = -1;

    /** The hunger is now {@code food}; if it has risen, it was from {@code eaten}. True when something was eaten. */
    public boolean level(int food, Food eaten) {
        boolean ate = level >= 0 && food > level;
        int want = (food + 1) / 2;
        if (ate) for (int i = Math.max(1, want - (level + 1) / 2); i > 0; i--) in.addFirst(eaten);
        level = food;
        while (in.size() > want) in.removeLast();
        return ate;
    }

    /** The morsels from the head on; what was there before anybody looked is {@code own}, what the body lives on. */
    public List<Food> held(int food, Food own) {
        List<Food> out = new ArrayList<>(in);
        while (out.size() < (food + 1) / 2) out.add(own);
        return List.copyOf(out);
    }

    public void clear() {
        in.clear();
        level = -1;
    }

    /** How many points a food really gives a body: all of it, less for one that eats everything, and a quarter of what isn't for it. */
    public static int worth(Diet diet, boolean right, int nutrition) {
        return Math.max(0, nutrition - DietRules.hungerPenalty(diet, right, nutrition));
    }
}
