package dev.primordia.neoforge.test;

import dev.primordia.core.anim.Vec3;
import dev.primordia.core.companion.WingRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.LostCompanions;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.Wings;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Optional;
import java.util.UUID;

/** A player's own wings, the server's part ({@link Wings}), and the pack that keeps up with them. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class WingsGameTests {
    private WingsGameTests() {}

    private static Genome winged() {
        Genome g = Presets.ALL.get("starter").apply(UUID.randomUUID());
        var parts = new ArrayList<>(g.parts());
        parts.add(new PartPlacement("primordia:wing_membrane", 0.6, 80, Vec3.ZERO, 1, true));
        return g.withParts(parts);
    }

    private static ServerPlayer flier(GameTestHelper helper) {
        CreatureGameTests.clearArena(helper);
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        Forms.set(p, Optional.of(winged()));
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3, 2.6, 3)));
        p.setOnGround(false);
        return p;
    }

    private static CreatureEntity companion(GameTestHelper helper, ServerPlayer p, Genome g) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1, 1, 1));
        c.setGenome(g);
        c.tame(p);
        return c;
    }

    /** Three wingbeats, no fourth, and all three again after a rest on the ground. */
    @GameTest(template = "floor")
    public static void threeWingbeatsAndNoMore(GameTestHelper helper) {
        ServerPlayer p = flier(helper);
        helper.assertFalse(Wings.isGliding(p), "Not gliding yet");
        for (int i = 0; i < WingRules.FLAPS; i++) Wings.act(p, Wings.FLAP);
        helper.assertTrue(Wings.isGliding(p), "A wingbeat opens the wings");
        Wings.act(p, Wings.FOLD);
        helper.assertFalse(Wings.isGliding(p), "Folded");
        Wings.act(p, Wings.FLAP);
        helper.assertFalse(Wings.isGliding(p), "A fourth wingbeat does nothing");
        p.setOnGround(true);
        for (int i = 0; i < WingRules.REST_TICKS; i++) Wings.tick(p);
        p.setOnGround(false);
        Wings.act(p, Wings.FLAP);
        helper.assertTrue(Wings.isGliding(p), "A rest on the ground brings one back");
        p.setOnGround(true);
        for (int i = 0; i < 3; i++) Wings.tick(p);
        helper.assertFalse(Wings.isGliding(p), "Landing folds them");
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void noWingsNoGlide(GameTestHelper helper) {
        ServerPlayer p = flier(helper);
        Forms.set(p, Optional.of(Presets.ALL.get("starter").apply(p.getUUID())));
        Wings.act(p, Wings.OPEN);
        Wings.act(p, Wings.FLAP);
        helper.assertFalse(Wings.isGliding(p), "A body without wings can't open any");
        helper.succeed();
    }

    /** A winged companion takes off with its owner, and stops once they are down. */
    @GameTest(template = "floor", timeoutTicks = 100)
    public static void aWingedCompanionFliesAlong(GameTestHelper helper) {
        ServerPlayer p = flier(helper);
        CreatureEntity c = companion(helper, p, winged());
        Wings.act(p, Wings.OPEN);
        boolean[] flew = new boolean[1];
        helper.onEachTick(() -> {
            if (!flew[0]) Wings.tick(p);
            if (c.isGliding() && !c.onGround() && !flew[0]) {
                flew[0] = true;
                Wings.act(p, Wings.FOLD);
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(flew[0], "It never took off");
            helper.assertTrue(!c.isGliding() && c.onGround(), "It is still up, at " + c.position());
        });
    }

    /** One on foot, left behind by a glide, is put on the ground near its owner and never sent home for it. */
    @GameTest(template = "floor", batch = "recall")
    public static void aGlideLeavesNobodyBehind(GameTestHelper helper) {
        ServerPlayer p = flier(helper);
        CreatureEntity c = companion(helper, p, Presets.ALL.get("hexapod").apply(UUID.randomUUID()));
        c.setNoAi(false);
        // Where it stands must be loaded, or the pass can't see it: how far the arena's own chunks reach depends on where it lies.
        var far = new net.minecraft.world.level.ChunkPos(net.minecraft.core.BlockPos.containing(p.getX() + 90, p.getY(), p.getZ()));
        helper.getLevel().setChunkForced(far.x, far.z, true);
        helper.runAfterDelay(20, () -> {
            c.setPos(p.getX() + 90, p.getY(), p.getZ());
            Wings.act(p, Wings.OPEN);
            LostCompanions.pass(p.server);
            helper.getLevel().setChunkForced(far.x, far.z, false);
            helper.assertFalse(c.isRemoved(), "It was sent home");
            helper.assertTrue(c.distanceTo(p) < 12, "It should be under its owner, not " + c.distanceTo(p) + " blocks off");
            c.discard();
            helper.succeed();
        });
    }
}
