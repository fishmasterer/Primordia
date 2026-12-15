package dev.primordia.core.part;

import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.UnlockRule;

import java.util.Set;

/**
 * A part type, loaded from data/&lt;namespace&gt;/parts/*.json so datapacks and add-ons can add parts.
 *
 * @param id         namespaced id, e.g. "primordia:leg_stout"
 * @param slot       what kind of part this is
 * @param complexity complexity points it uses (body cap is 100 in v1)
 * @param cost       DNA cost per instance
 * @param stats      stat modifiers per instance at scale 1.0
 * @param abilities  ability ids this part grants, e.g. "primordia:bite"
 * @param reach      for legs: hip-to-foot length in blocks at scale 1.0; for other parts: how far it sticks out
 * @param diet       for mouths: what the creature can eat; {@link Diet#NONE} for every other part
 * @param unlock     how a player unlocks this part in survival
 * @param display    the social display this part adds, if any
 */
public record PartDefinition(String id, PartSlot slot, int complexity, int cost, Stats stats,
                             Set<String> abilities, double reach, Diet diet, UnlockRule unlock, PartDisplay display) {
    public PartDefinition {
        abilities = Set.copyOf(abilities);
        if (diet == null) diet = Diet.NONE;
        if (unlock == null) unlock = UnlockRule.NONE;
        if (display == null) display = PartDisplay.NONE;
    }

    public PartDefinition(String id, PartSlot slot, int complexity, int cost, Stats stats,
                          Set<String> abilities, double reach, Diet diet, UnlockRule unlock) {
        this(id, slot, complexity, cost, stats, abilities, reach, diet, unlock, PartDisplay.NONE);
    }

    /** A part with no diet that can only be unlocked by command. */
    public PartDefinition(String id, PartSlot slot, int complexity, int cost, Stats stats,
                          Set<String> abilities, double reach) {
        this(id, slot, complexity, cost, stats, abilities, reach, Diet.NONE, UnlockRule.NONE);
    }
}
