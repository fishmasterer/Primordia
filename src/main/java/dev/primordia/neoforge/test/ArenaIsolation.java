package dev.primordia.neoforge.test;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

import java.util.function.Consumer;

/**
 * Every in-game test starts in a clean neighbourhood. The test server lays its arenas a few blocks apart and never
 * clears one after its test, so a creature, an item or a work order one test leaves behind sits beside whichever test
 * lands next to it. Which test that is depends on the order of the batches, which shifts whenever a test is added, so a
 * test could pass for weeks and then fail on every pull request. Before each test runs, this takes away what earlier
 * tests left within {@link #REACH} blocks of its arena: entities other than players, and open work orders, if they
 * are older than the test's batch.
 */
final class ArenaIsolation {
    private ArenaIsolation() {}

    /** As far as a Nest's ground, a tribe's hunt or a Builder's search reaches. */
    static final int REACH = 64;

    /**
     * The batch running now: when it began, and the entities and work orders there were then. Batches run one after
     * another, so whatever
     * is older than the batch was left by an earlier test; the tests of one batch run side by side, and what one of
     * them sets down, even outside its arena, is never touched.
     */
    private static String batch = "";
    private static long batchStart;
    private static final java.util.Set<java.util.UUID> OLD_ORDERS = new java.util.HashSet<>();
    /** The entities there were when the batch began: only these can be an earlier test's leftovers. */
    private static final java.util.Set<java.util.UUID> OLD_ENTITIES = new java.util.HashSet<>();

    /** The test, cleaned up after earlier tests first. */
    static Consumer<GameTestHelper> wrap(Consumer<GameTestHelper> test, String batchName) {
        return helper -> {
            isolate(helper, batchName);
            test.accept(helper);
        };
    }

    private static synchronized void isolate(GameTestHelper helper, String batchName) {
        ServerLevel level = helper.getLevel();
        long now = level.getGameTime();
        var board = dev.primordia.neoforge.work.WorkData.get(level.getServer()).board();
        if (!batchName.equals(batch) || now - batchStart > 20 * 60 * 30) {
            batch = batchName;
            batchStart = now;
            OLD_ORDERS.clear();
            for (var order : board.all()) if (order.status().open()) OLD_ORDERS.add(order.id());
            OLD_ENTITIES.clear();
            for (Entity e : level.getAllEntities()) OLD_ENTITIES.add(e.getUUID());
        }
        AABB near = helper.getBounds().inflate(REACH);
        for (Entity e : level.getEntitiesOfClass(Entity.class, near, e -> !(e instanceof Player) && !e.isPassenger() && OLD_ENTITIES.contains(e.getUUID())))
            e.discard();
        String dim = level.dimension().location().toString();
        boolean changed = false;
        for (var order : board.all()) {
            if (!OLD_ORDERS.contains(order.id()) || !order.status().open() || !order.dimension().equals(dim)) continue;
            if (!near.contains(new net.minecraft.world.phys.Vec3(order.x() + 0.5, order.y(), order.z() + 0.5))) continue;
            order.cancel();
            changed = true;
        }
        if (changed) dev.primordia.neoforge.work.WorkData.get(level.getServer()).setDirty();
    }
}
