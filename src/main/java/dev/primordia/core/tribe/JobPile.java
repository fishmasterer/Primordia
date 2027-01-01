package dev.primordia.core.tribe;

import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.people.BodyGood;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.JobBodies.Plan;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.function.ToIntFunction;

/**
 * How good a body made for a job is at it, told in the things that job brings in (docs/job-bodies.md): up to {@link #FULL} of them
 * beside each job in the editor, and a pile of them by the creature.
 */
public final class JobPile {
    private JobPile() {}

    public static final int FULL = 5;
    /** The most that lie in the pile. */
    public static final int PILE = 14;

    /** A job, what stands beside it, and what it adds to the pile. */
    public record Row(String job, String item, List<String> brings) {}

    private static final List<Row> FIGHTER = List.of(
            new Row(Roles.HUNTER, "minecraft:beef", List.of("minecraft:beef", "minecraft:porkchop", "minecraft:mutton")),
            new Row(Roles.GUARD, "minecraft:iron_chestplate", List.of("minecraft:iron_chestplate", "minecraft:iron_helmet", "minecraft:iron_sword")));
    private static final List<Row> WORKER = List.of(
            new Row(Roles.GATHERER, "minecraft:wheat", List.of("minecraft:wheat", "minecraft:sweet_berries", "minecraft:apple")),
            new Row(Roles.BUILDER, "minecraft:oak_planks", List.of("minecraft:oak_planks", "minecraft:cobblestone")),
            new Row(JobCatalogue.HEALER, "minecraft:glistering_melon_slice", List.of("minecraft:glistering_melon_slice")),
            new Row(Roles.TRADER, "minecraft:emerald", List.of("minecraft:emerald")));

    /** The jobs a body is shown for. */
    public static List<Row> rows(Plan p) { return p == Plan.FIGHTER ? FIGHTER : WORKER; }

    /** How many of the five a skill earns; none for a body that can't do the job at all. */
    public static int count(boolean can, double skill) {
        return can ? (int) Math.max(1, Math.min(FULL, Math.round((skill - RoleSkills.MIN) * 4) + 1)) : 0;
    }

    /** The pile: every job's things past its first, a round of the jobs at a time, so that all of them show. */
    public static List<String> pile(Plan p, ToIntFunction<String> count) {
        List<String> out = new ArrayList<>();
        for (int n = 1; n < FULL; n++) for (Row r : rows(p))
            if (n < count.applyAsInt(r.job()) && out.size() < PILE) out.add(r.brings().get((n - 1) % r.brings().size()));
        return out;
    }

    /** The same with what the body itself grows ({@link BodyGood}) first, so that it always shows. */
    public static List<String> pile(Plan p, Optional<BodyGood> grows, ToIntFunction<String> count) {
        List<String> out = new ArrayList<>();
        if (p == Plan.WORKER) grows.ifPresent(b -> out.addAll(Collections.nCopies(Math.min(FULL, b.each()), b.item())));
        for (String s : pile(p, count)) if (out.size() < PILE) out.add(s);
        return out;
    }
}
