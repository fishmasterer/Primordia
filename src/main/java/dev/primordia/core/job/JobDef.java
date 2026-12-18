package dev.primordia.core.job;

import dev.primordia.core.tribe.RoleSkills;

import java.util.List;

/**
 * One job (job system redesign, "Jobs and tasks"): a data file {@code data/<ns>/jobs/<id>.json} through the content
 * pipeline. It replaces both the creature {@code Job} list's data and the tribe {@code tribe/roles} weight files.
 *
 * @param id      the job id; the five tribe ids are also the off-screen simulation's role strings
 * @param scope   who takes it: {@code tribe} (tribe members and town citizens) or {@code creature} (a pack creature)
 * @param icon    item id shown on screens
 * @param unlock  what unlocks it: {@code always}, {@code diet:meat}, or {@code hut:<hut kind id>}
 * @param simRole the off-screen simulation role it counts as (so a new job earns like an old one until it has a rule)
 * @param order   default place in the job order: lower fills first when there are fewer members than seats
 * @param weights skill weights ({@link RoleSkills})
 * @param tasks   task ids, in the order the member tries them
 */
public record JobDef(String id, String scope, String icon, String unlock, String simRole, int order,
                     RoleSkills.Weights weights, List<String> tasks) {
    public static final String TRIBE = "tribe", CREATURE = "creature";
    public static final String ALWAYS = "always", MEAT = "diet:meat", HUT = "hut:";
    /** Unlocked once the tribe has founded a town: the town's own jobs (job boards). */
    public static final String TOWN = "town";

    public JobDef {
        if (scope == null || scope.isEmpty()) scope = TRIBE;
        if (icon == null) icon = "";
        if (unlock == null || unlock.isEmpty()) unlock = ALWAYS;
        if (simRole == null || simRole.isEmpty()) simRole = id;
        if (weights == null) weights = new RoleSkills.Weights(0, java.util.Map.of());
        tasks = List.copyOf(tasks == null ? List.of() : tasks);
    }

    public boolean tribe() {
        return scope.equals(TRIBE);
    }

    /** The hut kind id that unlocks it, or "" if a hut doesn't. */
    public String unlockHut() {
        return unlock.startsWith(HUT) ? unlock.substring(HUT.length()) : "";
    }

    /** This job under another id (a data file's id comes from its path). */
    public JobDef withId(String newId) {
        return new JobDef(newId, scope, icon, unlock, simRole.equals(id) ? newId : simRole, order, weights, tasks);
    }

    /** This job with weights from a data file (the rest kept). */
    public JobDef withWeights(RoleSkills.Weights w) {
        return new JobDef(id, scope, icon, unlock, simRole, order, w, tasks);
    }
}
