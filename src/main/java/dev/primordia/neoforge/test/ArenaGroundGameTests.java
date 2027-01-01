package dev.primordia.neoforge.test;

import dev.primordia.core.arena.ArenaLand;
import dev.primordia.core.arena.ArenaPlan.Spot;
import dev.primordia.core.arena.GroundRules;
import dev.primordia.core.crown.ArenaRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.arena.Arena;
import dev.primordia.neoforge.arena.ArenaLevel;
import dev.primordia.neoforge.arena.Arenas;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** An apex that takes new ground as its fight goes on, and the curtain at the edge of its arena (docs/arenas.md). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class ArenaGroundGameTests {
    private ArenaGroundGameTests() {}

    /** The ground is made on other threads while test ticks race on. */
    private static final int PATIENCE = 60000;

    private static double off(Arena a, CreatureEntity it, Spot g) {
        Vec3 at = a.inPlan(it.position());
        return Math.hypot(at.x - g.x() - 0.5, at.z - g.z() - 0.5);
    }

    private static void put(Arena a, ServerPlayer p, int x, int z) {
        Vec3 at = a.at(x + 0.5, a.plan().ground(x, z), z + 0.5);
        p.moveTo(at.x, at.y, at.z, 0, 0);
        p.setDeltaMovement(Vec3.ZERO);
    }

    /** Worn down to a share of its health by a blow of the player's, who is in the fight with it from then on. */
    private static void wear(CreatureEntity it, ServerPlayer p, double share) {
        it.setHealth((float) (it.getMaxHealth() * share) + 1);
        it.invulnerableTime = 0;
        it.hurt(p.damageSources().playerAttack(p), 1);
    }

    /**
     * The Screeback leaps over the gorge at its second phase and up onto the terraces at its third. Whoever stays behind can't hurt it and
     * isn't gone after; whoever follows has their fight. And the edge of the arena shows before it is crossed.
     */
    @GameTest(template = "floor", batch = "groundOfSlope", timeoutTicks = PATIENCE)
    public static void theScreebackTakesNewGround(GameTestHelper helper) {
        ServerPlayer p = ArenaThingGameTests.goes(helper, ArenaLand.SLOPE);
        Arena[] arena = {null};
        CreatureEntity[] apex = {null};
        float[] health = {0};
        helper.onEachTick(() -> p.setHealth(p.getMaxHealth()));
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(ArenaLevel.is(p.level()) && Arenas.phase(p).orElse(null) == Arena.Phase.FIGHT, "The fight is on"))
                .thenExecuteAfter(ArenaRules.READY + 5, () -> {
                    p.hasChangedDimension();
                    Arena a = arena[0] = Arenas.forTestsArena(p);
                    CreatureEntity it = apex[0] = a.apex();
                    helper.assertTrue(a.plan().grounds().size() == 2 && it.ground().stand() == null, "It fights where it wakes to begin with");
                    helper.assertTrue(Arenas.forTestsEdge(p) == 0, "No curtain where they start");
                    put(a, p, 0, 45);
                    helper.assertTrue(Arenas.forTestsEdge(p) > 40, "A curtain where the arena ends: " + Arenas.forTestsEdge(p));
                    put(a, p, -6, 20);
                    wear(it, p, 0.6);
                })
                .thenWaitUntil(() -> {
                    Arena a = arena[0];
                    CreatureEntity it = apex[0];
                    Spot g = a.plan().grounds().get(0);
                    helper.assertTrue(it.phase().now() == 2 && it.ground().stand() != null && !it.ground().bounding(), "Not over the gorge yet: phase " + it.phase().now() + ", at " + a.inPlan(it.position()));
                    helper.assertTrue(off(a, it, g) < 1.5 && it.onGround(), "It has landed on the far bank: " + a.inPlan(it.position()) + " for " + g);
                })
                .thenWaitUntil(() -> helper.assertTrue(apex[0].ground().shut() && apex[0].getTarget() == null, "Left alone there it shuts its hide and goes after nobody"))
                .thenExecute(() -> {
                    CreatureEntity it = apex[0];
                    float before = it.getHealth();
                    it.invulnerableTime = 0;
                    it.hurt(p.damageSources().playerAttack(p), 20);
                    helper.assertTrue(it.getHealth() == before, "No blow from afar does anything to it");
                    Spot g = arena[0].plan().grounds().get(0);
                    put(arena[0], p, g.x() - 5, g.z() + 4);
                })
                .thenWaitUntil(() -> helper.assertTrue(!apex[0].ground().shut() && apex[0].getTarget() == p, "Whoever follows it has their fight: " + apex[0].getTarget()))
                .thenExecute(() -> {
                    CreatureEntity it = apex[0];
                    float before = it.getHealth();
                    it.invulnerableTime = 0;
                    it.hurt(arena[0].level().damageSources().magic(), 5);
                    helper.assertTrue(it.getHealth() < before, "And it can be hurt again");
                    wear(it, p, 0.3);
                    health[0] = it.getHealth();
                })
                .thenWaitUntil(() -> {
                    Arena a = arena[0];
                    CreatureEntity it = apex[0];
                    Spot g = a.plan().grounds().get(1);
                    helper.assertTrue(it.phase().now() == 3 && !it.ground().bounding() && off(a, it, g) < 1.5, "Not on the terraces yet: phase " + it.phase().now() + ", at " + a.inPlan(it.position()));
                    helper.assertTrue(a.inPlan(it.position()).y > 10, "It is up on the mountain: " + a.inPlan(it.position()));
                })
                .thenWaitUntil(() -> helper.assertTrue(apex[0].ground().mends(), "Nobody comes: it begins to mend"))
                .thenIdle(100)
                .thenExecute(() -> {
                    CreatureEntity it = apex[0];
                    helper.assertTrue(it.getHealth() > health[0] - 1 && it.getHealth() <= it.getMaxHealth() * GroundRules.ceiling(3) + 0.01, "It mends, but no further than where its phase began: " + it.getHealth() + " of " + it.getMaxHealth());
                    helper.assertTrue(it.isAlive() && Arenas.phase(p).orElse(null) == Arena.Phase.FIGHT, "And the fight is still on");
                    it.hurt(p.damageSources().genericKill(), 100000);
                    Arenas.leaves(p);
                })
                .thenSucceed();
    }
}
