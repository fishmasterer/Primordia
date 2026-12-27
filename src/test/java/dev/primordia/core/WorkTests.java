package dev.primordia.core;

import dev.primordia.core.ownership.Owner;
import dev.primordia.core.part.Stats;
import dev.primordia.core.work.Blueprint;
import dev.primordia.core.work.Job;
import dev.primordia.core.work.JobRules;
import dev.primordia.core.work.MaterialStore;
import dev.primordia.core.work.WorkBoard;
import dev.primordia.core.work.WorkOrder;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Dependency-free checks for jobs, blueprints and work orders (0.12.0). Run with {@code ./gradlew workTests}. */
public final class WorkTests {
    private static int passed, failed;

    public static void main(String[] args) {
        blueprintsParseAndCount();
        badBlueprintsSayWhy();
        buildOrderClearsThenBuildsUpThenAttaches();
        turningMovesCellsAndStates();
        ordersWalkTheirStepsAndRecheck();
        ordersWaitForMaterials();
        stepsThatNeverSettleAreGivenUp();
        boardLimitsOrdersAndBuilders();
        storesChain();
        jobsCycleAndScale();
        System.out.println("Work tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static Blueprint hut() {
        Map<String, String> pal = new LinkedHashMap<>();
        pal.put("P", "minecraft:oak_planks");
        pal.put("D", "minecraft:oak_door[facing=south,half=lower]");
        pal.put("d", "minecraft:oak_door[facing=south,half=upper]");
        pal.put("T", "minecraft:wall_torch[facing=north]");
        pal.put(".", "minecraft:air");
        return Blueprint.of("Hut", pal, List.of(
                List.of("PPP", "PPP", "PPP"),
                List.of("PDP", "P.P", "PTP"),
                List.of("PdP", "P.P", "P P")), null);
    }

    static void blueprintsParseAndCount() {
        Blueprint b = hut();
        check("size", b.sizeX() == 3 && b.sizeY() == 3 && b.sizeZ() == 3);
        check("anchor defaults to bottom centre", b.anchor()[0] == 1 && b.anchor()[1] == 0 && b.anchor()[2] == 1);
        check("spaces and upper door halves are skipped", b.cells().size() == 27 - 1 - 1);
        Map<String, Integer> cost = b.cost();
        check("planks counted", cost.get("minecraft:oak_planks") == 9 + 7 + 5);
        check("door counted once", cost.get("minecraft:oak_door") == 1);
        check("air is free", !cost.containsKey("minecraft:air"));
        check("states dropped from ids", Blueprint.blockId("minecraft:oak_log[axis=y]").equals("minecraft:oak_log"));
        check("states read", Blueprint.states("minecraft:oak_log[axis=y,waterlogged=false]").equals(Map.of("axis", "y", "waterlogged", "false")));
        check("bare names get minecraft:", Blueprint.of("x", Map.of("S", "stone"), List.of(List.of("S")), null).cost().containsKey("minecraft:stone"));
    }

    static void badBlueprintsSayWhy() {
        check("unknown char", fails(() -> Blueprint.of("x", Map.of("P", "stone"), List.of(List.of("PQ")), null), "'Q'"));
        check("ragged rows", fails(() -> Blueprint.of("x", Map.of("P", "stone"), List.of(List.of("PP", "P")), null), "wide"));
        check("ragged layers", fails(() -> Blueprint.of("x", Map.of("P", "stone"), List.of(List.of("P"), List.of("P", "P")), null), "rows"));
        check("anchor outside", fails(() -> Blueprint.of("x", Map.of("P", "stone"), List.of(List.of("P")), new int[]{2, 0, 0}), "anchor"));
        check("space in palette", fails(() -> Blueprint.of("x", Map.of(" ", "stone"), List.of(List.of("P")), null), "space"));
    }

    static void buildOrderClearsThenBuildsUpThenAttaches() {
        List<Blueprint.Placement> order = hut().buildOrder(0);
        int firstSolid = -1, lastAir = -1, firstAttached = -1, lastSolid = -1;
        for (int i = 0; i < order.size(); i++) {
            Blueprint.Placement p = order.get(i);
            if (p.isAir()) lastAir = i;
            else if (Blueprint.isAttached(p.id())) { if (firstAttached < 0) firstAttached = i; }
            else { if (firstSolid < 0) firstSolid = i; lastSolid = i; }
        }
        check("air first", lastAir < firstSolid);
        check("torch and door last", firstAttached > lastSolid);
        boolean up = true;
        for (int i = firstSolid + 1; i <= lastSolid; i++) if (order.get(i).y() < order.get(i - 1).y()) up = false;
        check("solids bottom up", up);
        check("air top down", order.get(0).y() >= order.get(lastAir).y());
        check("torch is attached, planks aren't", Blueprint.isAttached("minecraft:wall_torch") && !Blueprint.isAttached("minecraft:oak_planks"));
    }

    static void turningMovesCellsAndStates() {
        Blueprint.Placement p = new Blueprint.Placement(1, 0, -2, "minecraft:ladder[facing=north]");
        Blueprint.Placement q = Blueprint.turn(p, 1);
        check("clockwise: (x,z) -> (-z,x)", q.x() == 2 && q.z() == 1);
        check("north turns east", q.block().equals("minecraft:ladder[facing=east]"));
        check("four turns return", Blueprint.turn(p, 4).equals(p) && Blueprint.turn(Blueprint.turn(p, 3), 1).equals(p));
        check("axis swaps on odd turns", Blueprint.turn(new Blueprint.Placement(0, 0, 0, "minecraft:oak_log[axis=x]"), 1).block().equals("minecraft:oak_log[axis=z]"));
        check("axis y stays", Blueprint.turn(new Blueprint.Placement(0, 0, 0, "minecraft:oak_log[axis=y]"), 3).block().equals("minecraft:oak_log[axis=y]"));
        check("fence sides turn", Blueprint.turn(new Blueprint.Placement(0, 0, 0, "minecraft:oak_fence[north=true]"), 2).block().equals("minecraft:oak_fence[south=true]"));
        check("same cells after turning", hut().buildOrder(1).size() == hut().cells().size());
        Set<String> spots = new HashSet<>();
        for (var c : hut().buildOrder(2)) spots.add(c.x() + "," + c.y() + "," + c.z());
        check("no two cells land together", spots.size() == hut().cells().size());
        mirroring();
        sharing();
    }

    static void mirroring() {
        Blueprint.Placement p = new Blueprint.Placement(2, 0, -1, "minecraft:spruce_stairs[facing=east,shape=inner_left]");
        Blueprint.Placement m = Blueprint.orient(p, Blueprint.MIRROR);
        check("a flip moves x to -x", m.x() == -2 && m.z() == -1);
        check("a flip swaps east and west, left and right", m.block().equals("minecraft:spruce_stairs[facing=west,shape=inner_right]"));
        check("a flip keeps north", Blueprint.orient(new Blueprint.Placement(0, 0, 0, "minecraft:ladder[facing=north]"), Blueprint.MIRROR).block().equals("minecraft:ladder[facing=north]"));
        check("door hinges flip", Blueprint.orient(new Blueprint.Placement(0, 0, 0, "minecraft:oak_door[hinge=left]"), Blueprint.MIRROR).block().equals("minecraft:oak_door[hinge=right]"));
        check("fence sides flip", Blueprint.orient(new Blueprint.Placement(0, 0, 0, "minecraft:oak_fence[east=true]"), Blueprint.MIRROR).block().equals("minecraft:oak_fence[west=true]"));
        for (String[] c : new String[][]{{"north", "west"}, {"west", "north"}, {"east", "south"}, {"south", "east"}})
            check("a roof's " + c[0] + " corner flips to " + c[1], Blueprint.orient(new Blueprint.Placement(0, 0, 0, "primordia:hut_roof_corner[facing=" + c[0] + "]"), Blueprint.MIRROR)
                    .block().equals("primordia:hut_roof_corner[facing=" + c[1] + "]"));
        check("two flips return", Blueprint.orient(Blueprint.orient(p, Blueprint.MIRROR), Blueprint.MIRROR).equals(p));
        check("orientation 1 is one turn", Blueprint.orient(p, 1).equals(Blueprint.turn(p, 1)));
        check("flipped and turned: flip first", Blueprint.orient(p, 1 | Blueprint.MIRROR).equals(Blueprint.turn(Blueprint.orient(p, Blueprint.MIRROR), 1)));
        check("eight orientations", Blueprint.orientation(9) == 1 && Blueprint.mirrored(5) && !Blueprint.mirrored(3) && Blueprint.quarterTurns(7) == 3);
        Set<String> spots = new HashSet<>();
        for (var c : hut().buildOrder(Blueprint.MIRROR | 3)) spots.add(c.x() + "," + c.y() + "," + c.z());
        check("a flipped hut keeps every cell", spots.size() == hut().cells().size());
        WorkOrder o = new WorkOrder(UUID.randomUUID(), Owner.player(UUID.randomUUID()), "primordia:hut", "minecraft:overworld", 0, 64, 0, 6, false);
        check("orders keep the flip", o.turns() == 6);
    }

    static void sharing() {
        List<Blueprint.Placement> steps = hut().buildOrder(0);
        WorkOrder o = order(Owner.player(UUID.randomUUID()), 0);
        int first = o.next(steps, p -> false).orElseThrow();
        int second = o.next(steps, p -> false, i -> i == first).orElseThrow();
        check("a second builder takes another step", second != first && second > first);
        check("with nothing taken it is the first step", o.next(steps, p -> false, i -> false).orElseThrow() == first);
        check("when everything near is taken it doubles up", o.next(steps, p -> false, i -> true).orElseThrow() == first);
    }

    static WorkOrder order(Owner owner, int x) {
        return new WorkOrder(UUID.randomUUID(), owner, "primordia:hut", "minecraft:overworld", x, 64, 0, 0, false);
    }

    static void ordersWalkTheirStepsAndRecheck() {
        List<Blueprint.Placement> steps = hut().buildOrder(0);
        Set<Blueprint.Placement> world = new HashSet<>();
        WorkOrder o = order(Owner.player(UUID.randomUUID()), 0);
        int guard = 0;
        Optional<Integer> next;
        while ((next = o.next(steps, world::contains)).isPresent() && guard++ < 1000) {
            world.add(steps.get(next.get()));
            o.stepDone(next.get());
        }
        check("every step done once", o.placed() == steps.size());
        check("then done", o.status() == WorkOrder.Status.DONE && o.progress(steps.size()) == 1);

        WorkOrder o2 = order(Owner.player(UUID.randomUUID()), 0);
        Set<Blueprint.Placement> w2 = new HashSet<>(steps);
        w2.remove(steps.get(2));
        // Already-right cells are skipped; a cell broken behind the cursor is found on the final check.
        Optional<Integer> n = o2.next(steps, w2::contains);
        check("skips to the missing cell", n.isPresent() && n.get() == 2);
        w2.add(steps.get(2));
        o2.stepDone(2);
        w2.remove(steps.get(0));
        n = o2.next(steps, w2::contains);
        check("final check finds a broken cell", n.isPresent() && n.get() == 0);
        w2.add(steps.get(0));
        o2.stepDone(0);
        check("then finishes", o2.next(steps, w2::contains).isEmpty() && o2.status() == WorkOrder.Status.DONE);
    }

    /** A step that keeps undoing itself (water flowing back...) is given up after a few tries: the order finishes. */
    static void stepsThatNeverSettleAreGivenUp() {
        List<Blueprint.Placement> steps = hut().buildOrder(0);
        Set<Blueprint.Placement> world = new HashSet<>(steps);
        world.remove(steps.get(1)); // never settles, whatever the builders do
        WorkOrder o = order(Owner.player(UUID.randomUUID()), 0);
        int guard = 0;
        Optional<Integer> next;
        while ((next = o.next(steps, world::contains)).isPresent() && guard++ < 100) o.stepDone(next.get());
        check("gives up after " + WorkOrder.MAX_TRIES + " tries: " + guard, guard == WorkOrder.MAX_TRIES && o.status() == WorkOrder.Status.DONE);
        WorkOrder s = order(Owner.player(UUID.randomUUID()), 0);
        s.stepSkipped(0);
        check("a skip isn't a block placed", s.placed() == 0);
        o.reopen();
        check("a reopened order tries again", o.next(steps, world::contains).orElse(-1) == 1);
    }

    static void ordersWaitForMaterials() {
        WorkOrder o = order(Owner.player(UUID.randomUUID()), 0);
        o.waitFor("minecraft:oak_planks");
        check("waiting", o.status() == WorkOrder.Status.WAITING && o.waitingFor().equals("minecraft:oak_planks"));
        o.resume();
        check("resumes", o.status() == WorkOrder.Status.ACTIVE && o.waitingFor().isEmpty());
        o.cancel();
        check("cancelled orders give no steps", o.next(hut().buildOrder(0), p -> false).isEmpty());
        o.waitFor("x");
        check("cancelled stays cancelled", o.status() == WorkOrder.Status.CANCELLED);
    }

    static void boardLimitsOrdersAndBuilders() {
        WorkBoard board = new WorkBoard();
        Owner me = Owner.player(UUID.randomUUID()), you = Owner.player(UUID.randomUUID());
        for (int i = 0; i < JobRules.ORDERS_PER_OWNER; i++) check("order " + i, board.add(order(me, i * 20), 3).isEmpty());
        check("too many", board.add(order(me, 500), 3).equals(Optional.of(WorkBoard.Refusal.TOO_MANY)));
        check("overlap refused", board.add(order(you, 1), 3).equals(Optional.of(WorkBoard.Refusal.OVERLAPS)));
        check("others may build elsewhere", board.add(order(you, 1000), 3).isEmpty());

        Map<UUID, WorkOrder> got = new HashMap<>();
        for (int i = 0; i < JobRules.BUILDERS_PER_ORDER + 1; i++) {
            UUID w = UUID.randomUUID();
            board.assign(w, o -> o.owner().equals(me), o -> o.distanceSq(0, 64, 0), 64).ifPresent(o -> got.put(w, o));
        }
        long onNearest = got.values().stream().filter(o -> o.x() == 0).count();
        check("nearest order gets a full crew", onNearest == JobRules.BUILDERS_PER_ORDER);
        check("the next builder takes the next order", got.values().stream().anyMatch(o -> o.x() == 20));
        UUID w = got.keySet().iterator().next();
        WorkOrder mine = got.get(w);
        check("a worker keeps its order", board.assign(w, o -> o.owner().equals(me), o -> o.distanceSq(0, 64, 0), 64).get() == mine);
        check("strangers don't build for me", board.assign(UUID.randomUUID(), o -> o.owner().equals(Owner.player(UUID.randomUUID())),
                o -> 0, 64).isEmpty());
        check("too far is ignored", board.assign(UUID.randomUUID(), o -> o.owner().equals(you), o -> o.distanceSq(0, 64, 0), 64).isEmpty());
        mine.cancel();
        board.prune(0);
        check("pruned", board.get(mine.id()).isEmpty() && board.assignment(w).isEmpty());
    }

    static void storesChain() {
        Map<String, Integer> a = new HashMap<>(Map.of("p", 2)), b = new HashMap<>(Map.of("p", 5));
        MaterialStore chain = MaterialStore.chain(List.of(mapStore(a), mapStore(b)));
        check("counts both", chain.count("p") == 7);
        check("takes first store first", chain.take("p", 3) == 3 && a.get("p") == 0 && b.get("p") == 4);
        check("takes what there is", chain.take("p", 10) == 4 && chain.count("p") == 0);
        check("free is free", MaterialStore.FREE.take("x", 64) == 64);
    }

    static MaterialStore mapStore(Map<String, Integer> m) {
        return new MaterialStore() {
            @Override public int count(String id) { return m.getOrDefault(id, 0); }
            @Override public int take(String id, int n) {
                int got = Math.min(n, m.getOrDefault(id, 0));
                m.put(id, m.getOrDefault(id, 0) - got);
                return got;
            }
        };
    }

    static void jobsCycleAndScale() {
        check("cycle", Job.NONE.next() == Job.BUILDER && Job.GUARD.next() == Job.NONE);
        check("ids match the simulation's roles", Job.parse("builder") == Job.BUILDER && Job.parse("idle") == Job.NONE && Job.parse("guard") == Job.GUARD);
        check("unknown is none", Job.parse("dancer") == Job.NONE);
        Stats weak = Stats.BASE, strong = new Stats(40, 0.35, 12, 4, 20, 0.5);
        check("base body builds about a block a second", JobRules.ticksPerBlock(weak) >= 18 && JobRules.ticksPerBlock(weak) <= 26);
        check("strong bodies build faster", JobRules.ticksPerBlock(strong) < JobRules.ticksPerBlock(weak));
        check("never faster than 6 ticks", JobRules.ticksPerBlock(new Stats(200, 0.6, 40, 20, 32, 1.5)) == 6);
        check("a block high above is in reach from the ground beside it", JobRules.reach(2, 20, 1) <= JobRules.REACH);
        check("height past the lift counts again", JobRules.reach(0, JobRules.LIFT + 6, 0) > JobRules.REACH);
        check("far to the side or below is out of reach at any height", JobRules.reach(6, 10, 0) > JobRules.REACH && JobRules.reach(0, -6, 0) > JobRules.REACH);
        check("sharp senses gather further", JobRules.gatherRadius(strong) > JobRules.gatherRadius(weak));
        check("big bodies carry more", JobRules.carryItems(strong) > JobRules.carryItems(weak));
    }

    static boolean fails(Runnable r, String reasonContains) {
        try {
            r.run();
            return false;
        } catch (IllegalArgumentException e) {
            return e.getMessage().contains(reasonContains);
        }
    }

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }
}
