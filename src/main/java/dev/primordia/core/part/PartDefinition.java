package dev.primordia.core.part;

import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.UnlockRule;
import dev.primordia.core.sense.Sense;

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
 * @param moves      fight moves this part gives a body, by id (e.g. "primordia:gore_sweep"; see
 *                   {@link dev.primordia.core.companion.MoveRules.Kind#id}), in the JSON {@code "moves"} list
 * @param guard      the side of the body this part armours, from the JSON {@code "guard"} field
 * @param family     the loot family a take of this part gives, from the JSON {@code "family"} field; empty to
 *                   use the slot's (see {@link dev.primordia.core.remains.RemainsRules#familyOf})
 * @param blunt      a player's blows with it knock out in a battle instead of killing, from the JSON {@code "blunt"} field (see
 *                   {@link dev.primordia.core.companion.KnockoutRules})
 * @param work       what a player can do to blocks with it and no tool, from the JSON {@code "work"} list (see
 *                   {@link dev.primordia.core.work.BodyWork})
 * @param senses     what this part lets a scout go by, from the JSON {@code "senses"} list; what its slot and abilities give beside
 *                   that is in {@link Sense#of}
 */
public record PartDefinition(String id, PartSlot slot, int complexity, int cost, Stats stats,
                             Set<String> abilities, double reach, Diet diet, UnlockRule unlock, PartDisplay display,
                             java.util.List<String> moves, dev.primordia.core.companion.MoveRules.Guard guard, String family, boolean blunt,
                             Set<dev.primordia.core.work.BodyWork.Kind> work, Set<Sense> senses) {
    public PartDefinition {
        if (family == null) family = "";
        abilities = Set.copyOf(abilities);
        if (diet == null) diet = Diet.NONE;
        if (unlock == null) unlock = UnlockRule.NONE;
        if (display == null) display = PartDisplay.NONE;
        moves = moves == null ? java.util.List.of() : java.util.List.copyOf(moves);
        if (guard == null) guard = dev.primordia.core.companion.MoveRules.Guard.NONE;
        work = work == null ? Set.of() : Set.copyOf(work);
        senses = senses == null ? Set.of() : Set.copyOf(senses);
    }

    public PartDefinition(String id, PartSlot slot, int complexity, int cost, Stats stats,
                          Set<String> abilities, double reach, Diet diet, UnlockRule unlock, PartDisplay display,
                          java.util.List<String> moves, dev.primordia.core.companion.MoveRules.Guard guard, String family, boolean blunt) {
        this(id, slot, complexity, cost, stats, abilities, reach, diet, unlock, display, moves, guard, family, blunt, Set.of(), Set.of());
    }

    public PartDefinition(String id, PartSlot slot, int complexity, int cost, Stats stats,
                          Set<String> abilities, double reach, Diet diet, UnlockRule unlock, PartDisplay display,
                          java.util.List<String> moves, dev.primordia.core.companion.MoveRules.Guard guard, String family) {
        this(id, slot, complexity, cost, stats, abilities, reach, diet, unlock, display, moves, guard, family, false);
    }

    public PartDefinition(String id, PartSlot slot, int complexity, int cost, Stats stats,
                          Set<String> abilities, double reach, Diet diet, UnlockRule unlock, PartDisplay display,
                          java.util.List<String> moves, dev.primordia.core.companion.MoveRules.Guard guard) {
        this(id, slot, complexity, cost, stats, abilities, reach, diet, unlock, display, moves, guard, "");
    }

    public PartDefinition(String id, PartSlot slot, int complexity, int cost, Stats stats,
                          Set<String> abilities, double reach, Diet diet, UnlockRule unlock, PartDisplay display) {
        this(id, slot, complexity, cost, stats, abilities, reach, diet, unlock, display, java.util.List.of(), null);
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
