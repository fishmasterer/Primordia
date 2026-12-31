package dev.primordia.neoforge.test;

import dev.primordia.core.tribe.CampPlan;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.tribe.RivalSavedData;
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
 * tests left within {@link #REACH} blocks of its arena, if they are older than the test's batch: entities other than
 * players, open work orders, land claims, and other peoples' cities and camps, which wild herds walk out of.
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
    /** The land claims there were when the batch began, by dimension and packed chunk. */
    private static java.util.Map<String, java.util.Map<Long, dev.primordia.core.claim.Claimant>> oldClaims = java.util.Map.of();
    /** The cities and camps there were when the batch began. */
    private static final java.util.Set<java.util.UUID> OLD_PLACES = new java.util.HashSet<>();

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
            oldClaims = dev.primordia.neoforge.claim.Claims.map(level.getServer()).snapshot();
            OLD_PLACES.clear();
            for (var city : RivalCityData.get(level.getServer()).places()) OLD_PLACES.add(city.id());
            for (var camp : RivalSavedData.get(level.getServer()).all()) OLD_PLACES.add(camp.id());
        }
        AABB near = helper.getBounds().inflate(REACH);
        for (Entity e : level.getEntitiesOfClass(Entity.class, near, e -> !(e instanceof Player) && !e.isPassenger() && OLD_ENTITIES.contains(e.getUUID())))
            e.discard();
        String dim = level.dimension().location().toString();
        // A claim an earlier test made refuses this test's building and digging in the chunks it covers.
        var claimed = oldClaims.getOrDefault(dim, java.util.Map.of());
        for (int cx = (int) Math.floor(near.minX) >> 4; cx <= (int) Math.floor(near.maxX) >> 4; cx++)
            for (int cz = (int) Math.floor(near.minZ) >> 4; cz <= (int) Math.floor(near.maxZ) >> 4; cz++) {
                var ref = new dev.primordia.core.claim.ChunkRef(dim, cx, cz);
                var was = claimed.get(ref.packed());
                if (was != null) dev.primordia.neoforge.claim.Claims.unclaim(level.getServer(), ref, was);
            }
        double x = near.getCenter().x, z = near.getCenter().z, half = Math.max(near.getXsize(), near.getZsize()) / 2;
        for (var city : java.util.List.copyOf(RivalCityData.get(level.getServer()).places()))
            if (OLD_PLACES.contains(city.id()) && city.placed() && city.dim().equals(dim) && Math.max(Math.abs(x - city.x()), Math.abs(z - city.z())) <= city.reach() + half)
                RivalCityWorld.forget(level.getServer(), city.id());
        for (var camp : java.util.List.copyOf(RivalSavedData.get(level.getServer()).all()))
            if (OLD_PLACES.contains(camp.id()) && camp.placed() && camp.camp().dim().equals(dim) && Math.max(Math.abs(x - camp.camp().x()), Math.abs(z - camp.camp().z())) <= CampPlan.REACH + half)
                RivalSavedData.get(level.getServer()).remove(camp.id());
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
