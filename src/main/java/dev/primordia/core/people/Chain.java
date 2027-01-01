package dev.primordia.core.people;

import dev.primordia.core.progress.Diet;
import dev.primordia.core.wild.FoodChain;

/**
 * Who sees whom as prey, between two peoples or a people and a stranger: the wild's own test ({@link FoodChain#takesOn}),
 * asked of two grown bodies. Only what eats nothing but meat hunts, and it hunts whoever isn't a hunter too.
 */
public final class Chain {
    private Chain() {}

    /**
     * Whether side A sees side B as prey.
     *
     * @param pack how many of A hunt together, itself counted; the food chain counts {@link FoodChain#MAX_PACK} at most
     */
    public static boolean prey(Diet a, double aHealth, int pack, Diet b, double bHealth) {
        return a == Diet.CARNIVORE && b != Diet.CARNIVORE && FoodChain.takesOn(aHealth, pack, bHealth);
    }

    public static boolean prey(People.Body a, int pack, People.Body b) {
        return prey(a.diet(), a.stats().health(), pack, b.diet(), b.stats().health());
    }
}
