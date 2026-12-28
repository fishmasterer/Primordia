package dev.primordia.core;

import dev.primordia.core.job.Activity;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.job.JobFold;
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
        allocation();
        auto();
        tribeWork();
        needs();
        day();
        System.out.println("Job tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** The six jobs of a tribe: what it had under the three folded ones carries over. */
    static void fold() {
        check("fold: fishers gather, haulers build, scouts guard, the rest stay", JobFold.of(JobCatalogue.FISHER).equals(Roles.GATHERER)
                && JobFold.of(JobCatalogue.HAULER).equals(Roles.BUILDER) && JobFold.of(JobCatalogue.SCOUT).equals(Roles.GUARD) && JobFold.of(Roles.TRADER).equals(Roles.TRADER));
        check("fold: a hauler that can't build gathers, but a builder is left alone", JobFold.of(JobCatalogue.HAULER, false).equals(Roles.GATHERER)
                && JobFold.of(JobCatalogue.SCOUT, false).equals(Roles.GUARD) && JobFold.of(Roles.BUILDER, false).equals(Roles.BUILDER));
        var counts = Map.of(Roles.GATHERER, 3, JobCatalogue.FISHER, 2, JobCatalogue.HAULER, 1, Roles.TRADER, 1);
        check("fold: no pair of hands is lost", JobFold.counts(counts).equals(Map.of(Roles.GATHERER, 5, Roles.BUILDER, 1, Roles.TRADER, 1)));
        check("fold: twice is once", JobFold.counts(JobFold.counts(counts)).equals(JobFold.counts(counts)));
        var old = Map.of(Roles.GATHERER, 1, Roles.BUILDER, 1, JobCatalogue.HAULER, 2, JobCatalogue.SCOUT, 2);
        var none = java.util.Set.<String>of();
        check("fold: haulers without arms take their places along to gathering", JobFold.seats(old, none, false,
                Map.of(JobCatalogue.HAULER, List.of(Roles.GATHERER, Roles.GATHERER)), j -> true).equals(Map.of(Roles.GATHERER, 3, Roles.BUILDER, 1, Roles.GUARD, 2)));
        check("fold: with no Watch Post, scouts gather rather than stand idle", JobFold.seats(old, none, false, Map.of(), j -> !j.equals(Roles.GUARD))
                .equals(Map.of(Roles.GATHERER, 3, Roles.BUILDER, 3)));
        check("fold: under Auto a count held by hand stays that number", JobFold.seats(old, java.util.Set.of(Roles.BUILDER), true, Map.of(), j -> true).get(Roles.BUILDER) == 1
                && JobFold.seats(old, java.util.Set.of(Roles.BUILDER, JobCatalogue.HAULER), true, Map.of(), j -> true).get(Roles.BUILDER) == 3);
        var learnt = JobFold.learnt(Map.of(Roles.GATHERER, 100L, JobCatalogue.FISHER, 50L));
        check("fold: what was learnt counts for the new job, and the old entry waits for a town", learnt.equals(Map.of(Roles.GATHERER, 150L, JobCatalogue.FISHER, 50L)));
        var ranks = JobFold.ranks(Map.of(Roles.GUARD, 1, JobCatalogue.SCOUT, 3));
        check("fold: the better rank holds", ranks.equals(Map.of(Roles.GUARD, 3, JobCatalogue.SCOUT, 3)) && JobFold.ranks(ranks).equals(ranks));
        java.util.UUID m = new java.util.UUID(3, 3);
        var work = new dev.primordia.core.tribe.TribeWork(new java.util.UUID(1, 2), counts, null, List.of(), "").withChiefTarget(JobCatalogue.FISHER, 2).withPin(m, JobCatalogue.SCOUT);
        var after = work.folded();
        check("fold: a tribe's work keeps its hands, pins and Auto, and lets go of a hold on a job that is gone",
                after.target(Roles.GATHERER) == 5 && after.targets().keySet().stream().noneMatch(JobFold.INTO::containsKey) && after.locked().isEmpty()
                        && after.pins().equals(work.pins()) && after.auto() == work.auto() && after.folded() == after);
    }

    static void catalogue() {
        check("the five tribe jobs keep their ids, in default order, then the healer, miner, crier, hauler, scout, earthworks and fisher",
                JobCatalogue.tribeIds().equals(List.of(Roles.GATHERER, Roles.HUNTER, Roles.BUILDER, Roles.GUARD, Roles.TRADER,
                        JobCatalogue.HEALER, JobCatalogue.MINER, JobCatalogue.CRIER, JobCatalogue.HAULER, JobCatalogue.SCOUT, Roles.EARTHWORKS, JobCatalogue.FISHER)));
        check("a new job never changes a living member's talent", RoleSkills.TALENTS.size() == 8 && RoleSkills.JOBS.subList(0, 8).equals(RoleSkills.TALENTS));
        check("the five old tribe jobs count as themselves off-screen", List.of(Roles.GATHERER, Roles.HUNTER, Roles.BUILDER, Roles.GUARD, Roles.TRADER)
                .stream().allMatch(r -> JobCatalogue.simRole(JobCatalogue.BUILTIN, r).equals(r)));
        check("off-screen a miner earns as a builder and a crier is idle",
                JobCatalogue.simRole(JobCatalogue.BUILTIN, JobCatalogue.MINER).equals(Roles.BUILDER)
                        && JobCatalogue.simRole(JobCatalogue.BUILTIN, JobCatalogue.CRIER).equals(Roles.IDLE));
        check("town jobs open with a town", !new RoleAssignment.Unlocks(Diet.HERBIVORE, Map.of()).unlocked(JobCatalogue.MINER)
                && new RoleAssignment.Unlocks(Diet.HERBIVORE, Map.of(dev.primordia.core.job.JobDef.TOWN, 1)).unlocked(JobCatalogue.CRIER)
                && new RoleAssignment.Unlocks(Diet.HERBIVORE, Map.of()).hint(JobCatalogue.MINER).equals("Found a town"));
        check("the healer counts as idle off-screen, and a Mender's Hut opens it",
                JobCatalogue.simRole(JobCatalogue.BUILTIN, JobCatalogue.HEALER).equals(Roles.IDLE)
                        && !new RoleAssignment.Unlocks(Diet.HERBIVORE, 0, 0).unlocked(JobCatalogue.HEALER)
                        && new RoleAssignment.Unlocks(Diet.HERBIVORE, Map.of("mender", 1)).unlocked(JobCatalogue.HEALER));
        check("the hauler is a tribe job too and counts as a gatherer off-screen",
                JobCatalogue.BUILTIN.get(JobCatalogue.HAULER).tribe()
                        && JobCatalogue.simRole(JobCatalogue.BUILTIN, JobCatalogue.HAULER).equals(Roles.GATHERER));
        check("unknown jobs count as idle", JobCatalogue.simRole(JobCatalogue.BUILTIN, "dancer").equals(Roles.IDLE));
        check("the skill weights come from the job list", RoleSkills.DEFAULTS.keySet().equals(java.util.Set.copyOf(JobCatalogue.tribeIds()))
                && RoleSkills.DEFAULTS.get(Roles.GUARD).equals(JobCatalogue.BUILTIN.get(Roles.GUARD).weights()));
        check("every job lists tasks", JobCatalogue.BUILTIN.values().stream().allMatch(d -> !d.tasks().isEmpty()));
        check("the builder builds, then fetches wood and stone",
                JobCatalogue.BUILTIN.get(Roles.BUILDER).tasks().equals(List.of(Tasks.BUILD, Tasks.FETCH)));
        check("planks are fetched as their tree's logs, four to a log", dev.primordia.core.job.Fetching.want("minecraft:spruce_planks")
                .equals(java.util.Optional.of(new dev.primordia.core.job.Fetching.Want(dev.primordia.core.job.Fetching.Kind.WOOD, "minecraft:spruce_log", "minecraft:spruce_planks", 4))));
        check("stone is fetched from a rock face; glass is not fetched",
                dev.primordia.core.job.Fetching.want("minecraft:cobblestone").orElseThrow().kind() == dev.primordia.core.job.Fetching.Kind.STONE
                        && dev.primordia.core.job.Fetching.want("minecraft:glass").isEmpty() && dev.primordia.core.job.Fetching.want("minecraft:warped_planks").isEmpty());
        check("with nothing to build: wood, then stone, then nothing",
                dev.primordia.core.job.Fetching.stock(0, 0).orElseThrow().kind() == dev.primordia.core.job.Fetching.Kind.WOOD
                        && dev.primordia.core.job.Fetching.stock(64, 0).orElseThrow().kind() == dev.primordia.core.job.Fetching.Kind.STONE
                        && dev.primordia.core.job.Fetching.stock(64, 64).isEmpty());
        check("a reef's builder digs in the bed until there is a stock of it, and only where something comes of it",
                dev.primordia.core.job.Fetching.reefStock(0).orElseThrow().kind() == dev.primordia.core.job.Fetching.Kind.BED
                        && dev.primordia.core.job.Fetching.reefStock(dev.primordia.core.job.Fetching.STOCK).isEmpty()
                        && dev.primordia.core.job.Fetching.fromBed("minecraft:clay").equals(java.util.Optional.of("minecraft:clay_ball"))
                        && dev.primordia.core.job.Fetching.fromBed("minecraft:prismarine").isEmpty());
        check("combing the bed finds something now and then, never past the list",
                dev.primordia.core.nest.ReefCombing.find(0, 0.999999).isPresent() && dev.primordia.core.nest.ReefCombing.find(0, 1).isPresent()
                        && dev.primordia.core.nest.ReefCombing.find(dev.primordia.core.nest.ReefCombing.CHANCE, 0).isEmpty());
        check("trees are replanted with their own sapling", dev.primordia.core.job.Fetching.sapling("minecraft:birch_log").orElseThrow().equals("minecraft:birch_sapling")
                && dev.primordia.core.job.Fetching.sapling("minecraft:mangrove_log").orElseThrow().equals("minecraft:mangrove_propagule"));
        check("the hunter scouts when there is no prey", JobCatalogue.BUILTIN.get(Roles.HUNTER).tasks().equals(List.of(Tasks.HUNT, Tasks.SCOUT)));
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
        var town = new RoleAssignment.Unlocks(Diet.OMNIVORE, Map.of(dev.primordia.core.job.JobDef.TOWN, 1));
        check("the hauler, scout and fisher are a town's", JobFold.INTO.keySet().stream().allMatch(j -> !all.unlocked(j) && town.unlocked(j) && all.hint(j).equals("Found a town")));
        fold();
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

    static RoleAssignment.Member m(int n, String role, double gather, double hunt, double build) {
        return new RoleAssignment.Member(new UUID(0, n), role, Map.of(Roles.GATHERER, gather, Roles.HUNTER, hunt, Roles.BUILDER, build), true, true);
    }

    static void allocation() {
        var u = new RoleAssignment.Unlocks(Diet.CARNIVORE, 1, 1);
        var hunterBody = m(1, Roles.IDLE, 0.8, 1.4, 0.9);
        var gatherBody = m(2, Roles.IDLE, 1.3, 0.7, 1.0);
        var builderBody = m(3, Roles.IDLE, 0.9, 0.9, 1.4);
        var all = List.of(gatherBody, builderBody, hunterBody);
        Map<String, Integer> one = Map.of(Roles.GATHERER, 1, Roles.HUNTER, 1, Roles.BUILDER, 1);
        var got = dev.primordia.core.job.Allocation.assign(all, one, Map.of(), List.of(), u);
        check("best fit: each body takes the job it is best at", got.get(hunterBody.id()).equals(Roles.HUNTER)
                && got.get(gatherBody.id()).equals(Roles.GATHERER) && got.get(builderBody.id()).equals(Roles.BUILDER));
        var pinned = dev.primordia.core.job.Allocation.assign(all, one, Map.of(hunterBody.id(), Roles.BUILDER), List.of(), u);
        check("a pin wins over skill and takes the seat", pinned.get(hunterBody.id()).equals(Roles.BUILDER)
                && !pinned.get(builderBody.id()).equals(Roles.BUILDER));
        var over = dev.primordia.core.job.Allocation.assign(all, Map.of(Roles.GATHERER, 3), Map.of(hunterBody.id(), Roles.HUNTER), List.of(), u);
        check("a pin holds even with no seat for it", over.get(hunterBody.id()).equals(Roles.HUNTER));
        // Two members, four seats: the order decides which jobs are staffed.
        var two = List.of(m(4, Roles.IDLE, 1.0, 1.0, 1.0), m(5, Roles.IDLE, 1.0, 1.0, 1.0));
        Map<String, Integer> many = Map.of(Roles.GATHERER, 1, Roles.HUNTER, 1, Roles.BUILDER, 2);
        var byOrder = dev.primordia.core.job.Allocation.assign(two, many, Map.of(), List.of(Roles.BUILDER, Roles.GATHERER, Roles.HUNTER), u);
        check("with fewer members than seats, the top of the order fills first",
                byOrder.values().stream().filter(Roles.BUILDER::equals).count() == 2);
        // Stickiness: a gatherer of 1.0 keeps its job against a newcomer of 1.1, but not of 1.3.
        var old = m(6, Roles.GATHERER, 1.0, 0.5, 0.5);
        var close = m(7, Roles.IDLE, 1.1, 0.5, 0.5);
        var far = m(8, Roles.IDLE, 1.3, 0.5, 0.5);
        check("a member keeps its job against a small gain", dev.primordia.core.job.Allocation.assign(List.of(old, close),
                Map.of(Roles.GATHERER, 1), Map.of(), List.of(), u).get(old.id()).equals(Roles.GATHERER));
        check("a big enough gain swaps", dev.primordia.core.job.Allocation.assign(List.of(old, far),
                Map.of(Roles.GATHERER, 1), Map.of(), List.of(), u).get(far.id()).equals(Roles.GATHERER));
        // A seat high in the order that nobody may take goes to the next job instead of leaving a member idle.
        var armless = new RoleAssignment.Member(new UUID(0, 9), Roles.IDLE, Map.of(), false, false);
        var spill = dev.primordia.core.job.Allocation.assign(List.of(armless), Map.of(Roles.BUILDER, 1, Roles.GATHERER, 1), Map.of(),
                List.of(Roles.BUILDER, Roles.GATHERER), u);
        check("a seat nobody may take passes down the order", spill.get(armless.id()).equals(Roles.GATHERER));
        check("an ineligible pin is ignored", dev.primordia.core.job.Allocation.assign(List.of(armless), Map.of(Roles.GATHERER, 1),
                Map.of(armless.id(), Roles.BUILDER), List.of(), u).get(armless.id()).equals(Roles.GATHERER));
        check("order moves one place and stops at the ends",
                dev.primordia.core.job.Allocation.move(List.of("a", "b", "c"), "c", -1).equals(List.of("a", "c", "b"))
                        && dev.primordia.core.job.Allocation.move(List.of("a", "b"), "a", -1).equals(List.of("a", "b")));
    }

    static void auto() {
        var u = new RoleAssignment.Unlocks(Diet.HERBIVORE, 1, 1);
        var calm = dev.primordia.core.job.AutoCounts.targets(new dev.primordia.core.job.AutoCounts.Needs(8, 4, 0, false, Diet.HERBIVORE), u, Map.of(), java.util.Set.of());
        check("auto shares out every grown member", calm.values().stream().mapToInt(Integer::intValue).sum() == 8);
        check("auto: a herbivore tribe has no hunters", calm.get(Roles.HUNTER) == 0 && calm.get(Roles.GATHERER) >= 4);
        var raid = dev.primordia.core.job.AutoCounts.targets(new dev.primordia.core.job.AutoCounts.Needs(8, 4, 0, true, Diet.HERBIVORE), u, Map.of(), java.util.Set.of());
        check("raids pull in guards", raid.get(Roles.GUARD) > calm.get(Roles.GUARD));
        var plans = dev.primordia.core.job.AutoCounts.targets(new dev.primordia.core.job.AutoCounts.Needs(8, 4, 3, false, Diet.HERBIVORE), u, Map.of(), java.util.Set.of());
        check("open plans pull in builders", plans.get(Roles.BUILDER) > calm.get(Roles.BUILDER));
        var hungry = dev.primordia.core.job.AutoCounts.targets(new dev.primordia.core.job.AutoCounts.Needs(8, 1, 0, false, Diet.HERBIVORE), u, Map.of(), java.util.Set.of());
        check("low food sends no traders", hungry.get(Roles.TRADER) == 0 && calm.get(Roles.TRADER) == 1);
        var meat = dev.primordia.core.job.AutoCounts.targets(new dev.primordia.core.job.AutoCounts.Needs(6, 4, 0, false, Diet.CARNIVORE),
                new RoleAssignment.Unlocks(Diet.CARNIVORE, 0, 0), Map.of(), java.util.Set.of());
        check("meat eaters mostly hunt", meat.get(Roles.HUNTER) > meat.get(Roles.GATHERER) && meat.get(Roles.GUARD) == 0);
        var locked = dev.primordia.core.job.AutoCounts.targets(new dev.primordia.core.job.AutoCounts.Needs(8, 4, 0, false, Diet.HERBIVORE), u,
                Map.of(Roles.BUILDER, 5), java.util.Set.of(Roles.BUILDER));
        check("a locked count is kept and Auto shares the rest", locked.get(Roles.BUILDER) == 5
                && locked.values().stream().mapToInt(Integer::intValue).sum() == 8);
        var tiny = dev.primordia.core.job.AutoCounts.targets(new dev.primordia.core.job.AutoCounts.Needs(1, 4, 2, true, Diet.HERBIVORE), u, Map.of(), java.util.Set.of());
        check("a lone member feeds the tribe", tiny.get(Roles.GATHERER) == 1);
        var bigTown = new RoleAssignment.Unlocks(Diet.HERBIVORE, Map.of("watch_post", 1, "larder", 1, dev.primordia.core.job.JobDef.TOWN, 1));
        var big = dev.primordia.core.job.AutoCounts.targets(new dev.primordia.core.job.AutoCounts.Needs(10, 4, 0, false, Diet.HERBIVORE), bigTown, Map.of(), java.util.Set.of());
        check("a big fed town spares a hauler and a scout", big.get(JobCatalogue.HAULER) == 1 && big.get(JobCatalogue.SCOUT) == 1
                && big.values().stream().mapToInt(Integer::intValue).sum() == 10);
        check("a hungry one spares neither", hungry.get(JobCatalogue.HAULER) == 0 && hungry.get(JobCatalogue.SCOUT) == 0);
        var order = new dev.primordia.core.tribe.TribeWork(new java.util.UUID(1, 1), Map.of(), null, List.of(), "");
        check("an untouched job order saves as before", order.savedJobOrder().equals(RoleSkills.TALENTS) && order.withJobOrder(order.savedJobOrder()).equals(order));
        var moved = order.movedJob(JobCatalogue.HAULER, -1);
        check("a moved one saves and loads whole", moved.withJobOrder(moved.savedJobOrder()).equals(moved) && !moved.equals(order));
        var held = new RoleAssignment.Unlocks(Diet.HERBIVORE, Map.of(), java.util.Set.of(Roles.GUARD));
        check("a role brought from the Nest is open without its hut", held.unlocked(Roles.GUARD) && !held.unlocked(JobCatalogue.HEALER));
        check("food days", dev.primordia.core.job.AutoCounts.foodDays(60, 5, 6) == 2.0);
    }

    static void tribeWork() {
        var w = dev.primordia.core.tribe.TribeWork.fresh(new UUID(1, 1), Diet.OMNIVORE);
        check("a new tribe starts on Auto, in the default order", w.auto() && w.jobOrder().equals(JobCatalogue.tribeIds()));
        var set = w.withChiefTarget(Roles.BUILDER, 3);
        check("the chief's count locks the job", set.isLocked(Roles.BUILDER) && set.target(Roles.BUILDER) == 3 && !set.unlocked(Roles.BUILDER).isLocked(Roles.BUILDER));
        UUID a = new UUID(2, 2);
        var pinned = w.withPin(a, Roles.HUNTER);
        check("pins set and clear", pinned.pins().get(a).equals(Roles.HUNTER) && pinned.withPin(a, "").pins().isEmpty());
        check("a member that left loses its pin", pinned.pinsOnly(java.util.Set.of()).pins().isEmpty() && pinned.pinsOnly(java.util.Set.of(a)) == pinned);
        check("an old save's work has Auto off", !new dev.primordia.core.tribe.TribeWork(new UUID(1, 1), Map.of(), null, List.of(), "").auto());
        check("the job order always lists every job", new dev.primordia.core.tribe.TribeWork(new UUID(1, 1), Map.of(), null, List.of(), "", true,
                java.util.Set.of(), Map.of(), List.of(Roles.TRADER)).jobOrder().size() == JobCatalogue.tribeIds().size());
    }

    static void needs() {
        check("food under a day pulls gatherers' helpers in", dev.primordia.core.job.Needs.onFood(Roles.BUILDER, 0.5)
                && dev.primordia.core.job.Needs.onFood(Roles.IDLE, 0.9) && !dev.primordia.core.job.Needs.onFood(Roles.BUILDER, 1.0));
        check("guards keep watch and hunters keep hunting", !dev.primordia.core.job.Needs.onFood(Roles.GUARD, 0)
                && !dev.primordia.core.job.Needs.onFood(Roles.HUNTER, 0));
        var blocked = new Activity("builder", Rung.FREE_TIME, Tasks.BUILD, Reason.with(Reason.NO_MATERIALS, "minecraft:oak_planks"), 0);
        check("ten seconds blocked shows a bubble", !dev.primordia.core.job.Needs.stuck(blocked, 199) && dev.primordia.core.job.Needs.stuck(blocked, 200));
        check("working never does", !dev.primordia.core.job.Needs.stuck(new Activity("builder", Rung.JOB, Tasks.BUILD, "", 0), 9999));
        var ripe = new Activity("gatherer", Rung.FREE_TIME, Tasks.HARVEST, Reason.NOTHING_RIPE, 0);
        var noPlans = new Activity("builder", Rung.FREE_TIME, Tasks.BUILD, Reason.NO_PLANS, 0);
        var groups = dev.primordia.core.job.Needs.group(List.of(blocked, blocked, blocked, ripe, noPlans));
        check("blocked members group by job and reason, biggest first", groups.size() == 2 && groups.get(0).count() == 3
                && groups.get(0).reason().endsWith("oak_planks"));
        check("only fixable reasons make an alert", dev.primordia.core.job.Needs.alert(List.of(noPlans)).isEmpty());
        check("the alert is the biggest group", dev.primordia.core.job.Needs.alert(List.of(ripe, blocked, blocked)).orElseThrow().job().equals("builder"));
    }

    static void day() {
        var worker = dev.primordia.core.job.DayRoutine.Who.worker(Roles.BUILDER);
        check("dawn is the meal, day is work, dusk the fire, night sleep",
                dev.primordia.core.job.DayRoutine.doing(23_500, worker) == dev.primordia.core.job.DayRoutine.Doing.MEAL
                        && dev.primordia.core.job.DayRoutine.doing(1_000, worker) == dev.primordia.core.job.DayRoutine.Doing.WORK
                        && dev.primordia.core.job.DayRoutine.doing(9_000, worker) == dev.primordia.core.job.DayRoutine.Doing.WORK
                        && dev.primordia.core.job.DayRoutine.doing(12_000, worker) == dev.primordia.core.job.DayRoutine.Doing.FIRE
                        && dev.primordia.core.job.DayRoutine.doing(15_000, worker) == dev.primordia.core.job.DayRoutine.Doing.SLEEP);
        var other = new dev.primordia.core.job.DayRoutine.Who(false, Roles.BUILDER, 1, 0, false, false, false);
        check("the midday break is taken in two halves",
                dev.primordia.core.job.DayRoutine.doing(5_700, worker) == dev.primordia.core.job.DayRoutine.Doing.BREAK
                        && dev.primordia.core.job.DayRoutine.doing(5_700, other) == dev.primordia.core.job.DayRoutine.Doing.WORK
                        && dev.primordia.core.job.DayRoutine.doing(6_200, worker) == dev.primordia.core.job.DayRoutine.Doing.WORK
                        && dev.primordia.core.job.DayRoutine.doing(6_200, other) == dev.primordia.core.job.DayRoutine.Doing.BREAK);
        var first = new dev.primordia.core.job.DayRoutine.Who(false, Roles.GUARD, 0, 0, false, false, false);
        var second = new dev.primordia.core.job.DayRoutine.Who(false, Roles.GUARD, 0, 1, false, false, false);
        boolean swap = true;
        for (int t = 13_800; t < 23_200; t += 200)
            swap &= dev.primordia.core.job.DayRoutine.doing(t, first) != dev.primordia.core.job.DayRoutine.doing(t, second);
        check("the two guard watches swap at midnight, one always awake", swap
                && dev.primordia.core.job.DayRoutine.doing(15_000, first) == dev.primordia.core.job.DayRoutine.Doing.WORK
                && dev.primordia.core.job.DayRoutine.doing(20_000, second) == dev.primordia.core.job.DayRoutine.Doing.WORK);
        var hunter = new dev.primordia.core.job.DayRoutine.Who(false, Roles.HUNTER, 0, 0, false, true, false);
        check("hunters stay up on watch when a raid is expected", dev.primordia.core.job.DayRoutine.doing(16_000, hunter) == dev.primordia.core.job.DayRoutine.Doing.WORK);
        var late = new dev.primordia.core.job.DayRoutine.Who(false, Roles.BUILDER, 0, 0, true, false, false);
        check("work late skips the fire, works to midnight, sleeps in to mid-morning",
                dev.primordia.core.job.DayRoutine.doing(12_000, late) == dev.primordia.core.job.DayRoutine.Doing.WORK
                        && dev.primordia.core.job.DayRoutine.doing(17_000, late) == dev.primordia.core.job.DayRoutine.Doing.WORK
                        && dev.primordia.core.job.DayRoutine.doing(19_000, late) == dev.primordia.core.job.DayRoutine.Doing.SLEEP
                        && dev.primordia.core.job.DayRoutine.doing(23_500, late) == dev.primordia.core.job.DayRoutine.Doing.SLEEP
                        && dev.primordia.core.job.DayRoutine.doing(2_000, late) == dev.primordia.core.job.DayRoutine.Doing.SLEEP
                        && dev.primordia.core.job.DayRoutine.doing(4_000, late) == dev.primordia.core.job.DayRoutine.Doing.WORK);
        long day = 5 * 24_000L;
        check("work late given in the morning is for the coming night, not the one sleeping in",
                dev.primordia.core.job.DayRoutine.nightAhead(day + 1_000) == dev.primordia.core.job.DayRoutine.nightOf(day + 12_000)
                        && dev.primordia.core.job.DayRoutine.nightAhead(day + 8_000) == dev.primordia.core.job.DayRoutine.nightOf(day + 20_000)
                        && dev.primordia.core.job.DayRoutine.nightOf(day + 20_000) == dev.primordia.core.job.DayRoutine.nightOf(day + 24_000 + 2_000));
        var urgent = new dev.primordia.core.job.DayRoutine.Who(false, Roles.BUILDER, 0, 0, false, false, true);
        check("urgent work beats the routine", dev.primordia.core.job.DayRoutine.doing(15_000, urgent) == dev.primordia.core.job.DayRoutine.Doing.WORK);
        var baby = new dev.primordia.core.job.DayRoutine.Who(true, Roles.IDLE, 0, 0, true, false, false);
        check("hatchlings play by day, come to the fire and sleep", dev.primordia.core.job.DayRoutine.doing(5_700, baby) == dev.primordia.core.job.DayRoutine.Doing.WORK
                && dev.primordia.core.job.DayRoutine.doing(12_000, baby) == dev.primordia.core.job.DayRoutine.Doing.FIRE
                && dev.primordia.core.job.DayRoutine.doing(15_000, baby) == dev.primordia.core.job.DayRoutine.Doing.SLEEP);
        int hours = dev.primordia.core.job.DayRoutine.workTicks();
        check("a day's output stays the same: hours times speed match the old hours",
                Math.abs(hours * dev.primordia.core.job.DayRoutine.WORK_SPEED - dev.primordia.core.job.DayRoutine.OLD_WORK_TICKS) < 1
                        && dev.primordia.core.job.DayRoutine.WORK_SPEED > 1.5 && dev.primordia.core.job.DayRoutine.faster(40) < 40);
    }

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }
}
