package dev.primordia.core;

import dev.primordia.core.job.Activity;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.job.JobDef;
import dev.primordia.core.job.Ladder;
import dev.primordia.core.job.Ladder.Option;
import dev.primordia.core.job.Ladder.Rung;
import dev.primordia.core.job.Reason;
import dev.primordia.core.job.TaskCheck;
import dev.primordia.core.job.Tasks;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.RoleAssignment;
import dev.primordia.core.tribe.RoleSkills;
import dev.primordia.core.work.Job;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Dependency-free checks for the job system (job system redesign). Run with {@code ./gradlew jobTests}. */
public final class JobTests {
    private static int passed, failed;

    public static void main(String[] args) {
        catalogue();
        unlocks();
        reasons();
        ladder();
        activity();
        creatureJobs();
        System.out.println("Job tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void catalogue() {
        check("the five tribe jobs keep their ids, in default order",
                JobCatalogue.tribeIds().equals(List.of(Roles.GATHERER, Roles.HUNTER, Roles.BUILDER, Roles.GUARD, Roles.TRADER)));
        check("every tribe job counts as itself off-screen", JobCatalogue.tribe(JobCatalogue.BUILTIN.values()).stream()
                .allMatch(d -> d.simRole().equals(d.id())));
        check("the hauler is a creature job and counts as a gatherer off-screen",
                !JobCatalogue.BUILTIN.get(JobCatalogue.HAULER).tribe()
                        && JobCatalogue.simRole(JobCatalogue.BUILTIN, JobCatalogue.HAULER).equals(Roles.GATHERER));
        check("unknown jobs count as idle", JobCatalogue.simRole(JobCatalogue.BUILTIN, "dancer").equals(Roles.IDLE));
        check("the skill weights come from the job list", RoleSkills.DEFAULTS.keySet().equals(java.util.Set.copyOf(JobCatalogue.tribeIds()))
                && RoleSkills.DEFAULTS.get(Roles.GUARD).equals(JobCatalogue.BUILTIN.get(Roles.GUARD).weights()));
        check("every job lists tasks", JobCatalogue.BUILTIN.values().stream().allMatch(d -> !d.tasks().isEmpty()));
        check("the builder builds first, then helps feed the tribe",
                JobCatalogue.BUILTIN.get(Roles.BUILDER).tasks().equals(List.of(Tasks.BUILD, Tasks.HARVEST, Tasks.FORAGE)));
        JobDef miner = new JobDef("miner", null, null, "hut:quarry", Roles.BUILDER, 9, null, null);
        check("blank fields take defaults", miner.tribe() && miner.unlockHut().equals("quarry") && miner.tasks().isEmpty());
        check("a data file's id renames a job and its own sim role", JobCatalogue.BUILTIN.get(Roles.GATHERER).withId("farmer").simRole().equals("farmer")
                && miner.withId("digger").simRole().equals(Roles.BUILDER));
    }

    static void unlocks() {
        var none = new RoleAssignment.Unlocks(Diet.HERBIVORE, 0, 0);
        var all = new RoleAssignment.Unlocks(Diet.CARNIVORE, 1, 1);
        check("gatherers and builders are always open", none.unlocked(Roles.GATHERER) && none.unlocked(Roles.BUILDER));
        check("hunters need meat, guards a Watch Post, traders a Larder",
                !none.unlocked(Roles.HUNTER) && !none.unlocked(Roles.GUARD) && !none.unlocked(Roles.TRADER)
                        && all.unlocked(Roles.HUNTER) && all.unlocked(Roles.GUARD) && all.unlocked(Roles.TRADER));
        check("omnivores hunt", new RoleAssignment.Unlocks(Diet.OMNIVORE, 0, 0).unlocked(Roles.HUNTER));
        check("the hauler is no tribe seat", !all.unlocked(JobCatalogue.HAULER));
        check("locked rows say how to unlock them", none.hint(Roles.GUARD).equals("Build a Watch Post")
                && none.hint(Roles.TRADER).equals("Build a Larder") && none.hint(Roles.HUNTER).equals("Needs a meat-eating tribe")
                && none.hint(Roles.GATHERER).isEmpty());
        check("a hut-unlocked job reads any hut by id", new RoleAssignment.Unlocks(Diet.HERBIVORE, Map.of("quarry", 1))
                .unlocked(new JobDef("miner", null, null, "hut:quarry", null, 0, null, null)));
    }

    static void reasons() {
        String r = Reason.with(Reason.NO_MATERIALS, "minecraft:oak_planks");
        check("a reason carries one detail", r.equals("no_materials:minecraft:oak_planks") && Reason.code(r).equals(Reason.NO_MATERIALS)
                && Reason.detail(r).equals("minecraft:oak_planks"));
        check("a plain reason has no detail", Reason.detail(Reason.NO_PREY).isEmpty() && Reason.with(Reason.NO_PREY, "").equals(Reason.NO_PREY));
        check("reasons name lang keys", Reason.langKey(r).equals("job.reason.no_materials"));
        check("a ready check holds no reason", TaskCheck.of(true, Reason.NO_PREY).reason().isEmpty());
        check("a blocked check always has one", !TaskCheck.blocked("").reason().isEmpty());
    }

    static void ladder() {
        var choice = Ladder.pick(List.of(
                Option.of(Rung.JOB, Tasks.BUILD, false, Reason.NO_PLANS),
                Option.of(Rung.JOB, Tasks.HARVEST, true, ""),
                Option.of(Rung.HELP_OUT, "haul", true, "")));
        check("the first ready task of the job wins", choice.rung() == Rung.JOB && choice.task().equals(Tasks.HARVEST) && choice.reason().isEmpty());
        choice = Ladder.pick(List.of(
                Option.of(Rung.FREE_TIME, "chat", true, ""),
                Option.of(Rung.ORDER, "rally", true, ""),
                Option.of(Rung.JOB, Tasks.HUNT, true, "")));
        check("a higher rung wins whatever the list order", choice.rung() == Rung.ORDER);
        choice = Ladder.pick(List.of(
                Option.of(Rung.HELP_OUT, "haul", false, Reason.NOTHING_TO_CARRY),
                Option.of(Rung.JOB, Tasks.HUNT, false, Reason.NO_PREY),
                Option.of(Rung.JOB, Tasks.HARVEST, false, Reason.NOTHING_RIPE)));
        check("with nothing to do, idle says why: the job's first blocked task",
                choice.rung() == Rung.FREE_TIME && choice.reason().equals(Reason.NO_PREY));
        check("with no job tasks, any blocked reason", Ladder.pick(List.of(Option.of(Rung.HELP_OUT, "haul", false, Reason.NOTHING_TO_CARRY)))
                .reason().equals(Reason.NOTHING_TO_CARRY));
        check("an empty ladder is free time", Ladder.pick(List.of()).equals(Ladder.Choice.FREE));
        check("rungs keep the goal priorities they replace", Rung.ORDER.priority() == 3 && Rung.JOB.priority() == 5
                && Rung.FREE_TIME.priority() > Rung.HELP_OUT.priority());
        UUID a = new UUID(0, 7);
        int due = 0;
        for (long t = 0; t < Ladder.THINK_TICKS * 3; t++) if (Ladder.due(t, a)) due++;
        check("a member thinks once every two seconds", due == 3);
        int sameTick = 0;
        for (int i = 0; i < 40; i++) if (Ladder.due(0, new UUID(i * 31L, i * 977L))) sameTick++;
        check("members don't all think on the same tick", sameTick < 10);
    }

    static void activity() {
        Activity a = new Activity("builder", Rung.JOB, Tasks.BUILD, "", 100);
        check("working", a.working() && !a.blocked());
        Activity later = a.next(new Activity("builder", Rung.JOB, Tasks.BUILD, "", 400));
        check("the same activity keeps its start", later.since() == 100 && later.ticks(500) == 400);
        Activity stuck = a.next(new Activity("builder", Rung.FREE_TIME, Tasks.BUILD, Reason.NO_PLANS, 450));
        check("a change starts now", stuck.since() == 450 && stuck.blocked() && !stuck.working());
        check("no activity is idle", Activity.NONE.job().equals("idle") && !Activity.NONE.working());
    }

    static void creatureJobs() {
        check("the old creature gatherer reads as the hauler", Job.parse("gatherer") == Job.HAULER && Job.parse("hauler") == Job.HAULER);
        check("the hauler saves as hauler", Job.HAULER.id().equals(JobCatalogue.HAULER) && Job.HAULER.hasPost());
        check("tribe roles run their creature jobs", Job.forRole(Roles.BUILDER) == Job.BUILDER && Job.forRole(Roles.GUARD) == Job.GUARD
                && Job.forRole(Roles.GATHERER) == Job.NONE && Job.forRole(null) == Job.NONE);
        check("the whistle still cycles every creature job", Job.NONE.next() == Job.BUILDER && Job.BUILDER.next() == Job.HAULER
                && Job.GUARD.next() == Job.NONE);
    }

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }
}
