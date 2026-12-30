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
import net.minecraft.world.level.block.Blocks;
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

    /** Whatever part of a tree a glider flies into, looking anywhere and beating its wings, it comes down past it. */
    @GameTest(template = "floor")
    public static void nothingOfATreeHoldsAGlider(GameTestHelper helper) {
        ServerPlayer p = flier(helper);
        var leaves = Blocks.BIRCH_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true);
        var trunk = Blocks.BIRCH_LOG.defaultBlockState();
        double[] widths = new double[2];
        for (int body = 0; body < 2; body++) {
            Genome g = winged();
            if (body == 1) g = new Genome(g.format(), g.id(), g.name(), g.author(), java.util.List.of(new dev.primordia.core.genome.SpineSegment(0, 0.08, 120),
                    new dev.primordia.core.genome.SpineSegment(1, 0.08, 120)), g.spineLength(), g.parts(), g.paint(), g.generation(), g.dnaSpent());
            Forms.set(p, Optional.of(g));
            widths[body] = p.getBbWidth();
            for (String tree : new String[]{"trunk", "leaves", "overhang", "corner"}) {
                for (int x = 0; x < 7; x++) for (int y = 1; y < 8; y++) for (int z = 0; z < 7; z++) {
                    boolean on = switch (tree) {
                        case "trunk" -> x == 3 && z == 4;
                        case "leaves" -> y >= 4 && z >= 4; // the trunk behind them, open air below
                        case "overhang" -> y >= 6 || y >= 4 && z >= 4;
                        default -> y >= 6 || y >= 3 && (z >= 4 || x >= 4);
                    };
                    helper.setBlock(new BlockPos(x, y, z), on ? tree.equals("trunk") ? trunk : leaves : Blocks.AIR.defaultBlockState());
                }
                for (int pitch = -80; pitch <= 80; pitch += 40) for (float yaw : new float[]{0, -45, -20}) for (boolean brake : new boolean[]{false, true}) {
                    p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 3.4, 2.5)));
                    p.setOnGround(false);
                    var w = new WingRules.Wings(1, 0);
                    var f = new WingRules.Flight(yaw, 0.5, 0, 0);
                    double low = p.getY() - 1.4; // one that got past the tree is off the floor by then, still flying
                    int t = 0;
                    for (; t < 90 && !p.onGround() && p.getY() > low; t++) {
                        if (t % 8 == 0 && t < 24) f = f.flap(w);
                        f = WingRules.step(f, yaw, pitch, brake, w);
                        p.xo = p.getX();
                        p.zo = p.getZ();
                        p.move(net.minecraft.world.entity.MoverType.SELF, new net.minecraft.world.phys.Vec3(f.dx(), f.up(), f.dz()));
                        f = Wings.met(p, f);
                    }
                    helper.assertTrue(p.onGround() || p.getY() <= low, "Hangs by the " + tree + " at " + helper.relativeVec(p.position()) + ", looking " + pitch + " up and " + yaw
                            + (brake ? ", braking" : "") + ", " + p.getBbWidth() + " wide: " + f);
                }
            }
        }
        helper.assertTrue(widths[1] < widths[0], "One body is slimmer: " + java.util.Arrays.toString(widths));
        for (int x = 0; x < 7; x++) for (int y = 1; y < 8; y++) for (int z = 0; z < 7; z++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        helper.succeed();
    }

    /** A creature that glides at something behind a tree comes down in front of it and folds its wings. */
    @GameTest(template = "floor", timeoutTicks = 160)
    public static void aTreeStopsNoWildGlider(GameTestHelper helper) {
        CreatureGameTests.clearArena(helper);
        for (int x = 0; x < 7; x++) for (int y = 2; y < 8; y++) helper.setBlock(new BlockPos(x, y, 5), Blocks.BIRCH_LEAVES.defaultBlockState()
                .setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true));
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 3, 2));
        c.setGenome(winged());
        c.glideTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 20)));
        boolean[] met = new boolean[1];
        helper.onEachTick(() -> met[0] |= c.horizontalCollision);
        helper.succeedWhen(() -> {
            helper.assertTrue(met[0], "It never met the tree, at " + helper.relativeVec(c.position()));
            helper.assertTrue(c.onGround() && !c.isGliding(), "It hangs at " + helper.relativeVec(c.position()));
        });
    }

    /** Flying as in creative folds the wings and brings the wingbeats back. */
    @GameTest(template = "floor")
    public static void creativeFlyingRestsTheWings(GameTestHelper helper) {
        ServerPlayer p = flier(helper);
        for (int i = 0; i < WingRules.FLAPS; i++) Wings.act(p, Wings.FLAP);
        p.getAbilities().flying = true;
        for (int i = 0; i < WingRules.REST_TICKS; i++) Wings.tick(p);
        helper.assertFalse(Wings.isGliding(p), "Folded");
        p.getAbilities().flying = false;
        Wings.act(p, Wings.FLAP);
        helper.assertTrue(Wings.isGliding(p), "And rested");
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

    /** Holds the ground {@code far} blocks along x loaded and gives where that is. */
    private static net.minecraft.world.phys.Vec3 away(GameTestHelper helper, ServerPlayer p, double far, boolean on) {
        var at = new net.minecraft.world.phys.Vec3(p.getX() + far, p.getY(), p.getZ());
        var chunk = new net.minecraft.world.level.ChunkPos(BlockPos.containing(at));
        helper.getLevel().setChunkForced(chunk.x, chunk.z, on);
        return at;
    }

    private static CreatureEntity walker(GameTestHelper helper, ServerPlayer p) {
        CreatureEntity c = companion(helper, p, Presets.ALL.get("hexapod").apply(UUID.randomUUID()));
        c.setNoGravity(true); // the far ground of the test world is whatever it is
        return c;
    }

    /** One on foot stays where it is while its owner glides, isn't sent home for it, and joins them once they have been down for a moment. */
    @GameTest(template = "floor", batch = "recall")
    public static void aGlideLeavesNobodyBehind(GameTestHelper helper) {
        ServerPlayer p = flier(helper);
        CreatureEntity c = walker(helper, p);
        var far = away(helper, p, 90, true);
        p.setData(Primordia.HOME, java.util.List.of(net.minecraft.core.GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(BlockPos.ZERO))));
        helper.runAfterDelay(20, () -> {
            c.setPos(far);
            Wings.act(p, Wings.OPEN);
            for (int i = 0; i < 10; i++) LostCompanions.pass(p.server);
            helper.assertTrue(!c.isRemoved() && c.position().equals(far), "It should stay where it is during the glide");
            helper.assertFalse(c.shouldTryTeleportToOwner(), "And not try to reach its owner in the air");
            p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 3.5)));
            Wings.act(p, Wings.FOLD);
            LostCompanions.pass(p.server);
            helper.assertTrue(c.position().equals(far), "Its owner is still falling");
            p.setOnGround(true);
            LostCompanions.pass(p.server);
            helper.assertTrue(c.position().equals(far), "A touch of the ground isn't a landing");
            LostCompanions.pass(p.server);
            away(helper, p, 90, false);
            p.setData(Primordia.HOME, java.util.List.of());
            helper.assertTrue(!c.isRemoved() && c.distanceTo(p) < 8, "It should be with its owner, not " + c.distanceTo(p) + " blocks off");
            helper.assertTrue(c.fallDistance == 0 && c.getHealth() == c.getMaxHealth(), "And unhurt");
            c.discard();
            helper.succeed();
        });
    }

    /** A winged one that fell behind is beside its gliding owner again. */
    @GameTest(template = "floor", batch = "recall")
    public static void aWingedCompanionCatchesUpInTheAir(GameTestHelper helper) {
        ServerPlayer p = flier(helper);
        for (int x = -1; x < 8; x++) for (int y = 1; y < 9; y++) for (int z = -1; z < 8; z++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 5, 3.5)));
        CreatureEntity c = companion(helper, p, winged());
        var far = away(helper, p, 60, true);
        helper.runAfterDelay(20, () -> {
            c.setPos(far);
            Wings.act(p, Wings.OPEN);
            LostCompanions.pass(p.server);
            away(helper, p, 60, false);
            helper.assertTrue(c.distanceTo(p) < 6, "It should fly beside its owner, not " + c.distanceTo(p) + " blocks off");
            c.discard();
            helper.succeed();
        });
    }

    /** Joined treetops are no ground to put a companion on, however wide they are. */
    @GameTest(template = "floor", batch = "recall")
    public static void treetopsAreNoLanding(GameTestHelper helper) {
        ServerPlayer p = flier(helper);
        var leaves = Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true);
        for (int x = -4; x < 11; x++) for (int z = -4; z < 11; z++) for (int y = 5; y < 13; y++)
            helper.setBlock(new BlockPos(x, y, z), y == 7 ? leaves : Blocks.AIR.defaultBlockState());
        CreatureEntity c = walker(helper, p);
        BlockPos top = helper.absolutePos(new BlockPos(3, 8, 3));
        helper.assertTrue(dev.primordia.neoforge.entity.Unstick.landing(helper.getLevel(), c, top, 1, true, Integer.MAX_VALUE) == null, "It would be put on the leaves");
        helper.setBlock(new BlockPos(5, 7, 5), Blocks.OAK_PLANKS);
        helper.assertTrue(dev.primordia.neoforge.entity.Unstick.landing(helper.getLevel(), c, top, 1, true, Integer.MAX_VALUE) != null, "A floor among the leaves is a floor");
        c.discard();
        for (int x = -4; x < 11; x++) for (int z = -4; z < 11; z++) helper.setBlock(new BlockPos(x, 7, z), Blocks.AIR);
        helper.succeed();
    }

    /** Far out at sea every kind of body is put in the water beside its own owner, its head out of it unless it breathes there, and nobody else's is. */
    @GameTest(template = "floor", batch = "recall", timeoutTicks = 300)
    public static void companionsCrossTheSea(GameTestHelper helper) {
        ServerPlayer p = flier(helper), other = TestPlayers.mock(helper);
        other.moveTo(p.position());
        other.setOnGround(true);
        for (int x = -4; x < 11; x++) for (int z = -4; z < 11; z++) for (int y = 1; y < 9; y++)
            helper.setBlock(new BlockPos(x, y, z), y < 5 ? Blocks.WATER : Blocks.AIR);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 4.2, 3.5)));
        p.baseTick();
        helper.assertTrue(p.isInWater(), "Setup: the owner swims");
        java.util.List<CreatureEntity> pack = new ArrayList<>();
        for (String body : new String[]{"hexapod", "starter", "crawler", "winged", "big", "fish"}) {
            Genome g = switch (body) {
                case "winged" -> winged();
                case "big" -> dev.primordia.core.genome.GenomeEdits.reshape(Presets.ALL.get("starter").apply(UUID.randomUUID()), 2.6, 0.6);
                case "fish" -> Presets.ALL.get("starter").apply(UUID.randomUUID());
                default -> Presets.ALL.get(body).apply(UUID.randomUUID());
            };
            CreatureEntity c = companion(helper, p, g);
            if (body.equals("fish")) c.setDwelling(dev.primordia.core.dwell.Dwelling.WATER);
            c.setNoGravity(true);
            pack.add(c);
        }
        CreatureEntity theirs = walker(helper, other);
        var far = away(helper, p, 80, true);
        helper.runAfterDelay(20, () -> {
            for (CreatureEntity c : pack) c.setPos(far);
            theirs.setPos(p.position().add(12, 0, 0));
            var stood = theirs.position();
            for (int i = 0; i < 2; i++) LostCompanions.pass(p.server);
            away(helper, p, 80, false);
            for (CreatureEntity c : pack) {
                String who = c.genome().map(Genome::name).orElse("?") + " " + c.getBbWidth() + " wide";
                helper.assertTrue(!c.isRemoved() && c.distanceTo(p) < 9, who + " should swim beside its owner, not " + c.distanceTo(p) + " blocks off");
                c.baseTick();
                helper.assertTrue(c.isInWater(), who + " should be in the water, at " + helper.relativeVec(c.position()));
                helper.assertTrue(c.livesInWater() || c.getEyeY() > helper.absoluteVec(new net.minecraft.world.phys.Vec3(0, 4.88, 0)).y, who + " should have its head out of the water: eyes " + c.getEyeHeight() + " up, at " + helper.relativeVec(c.position()));
                c.setNoGravity(false);
            }
            helper.assertTrue(theirs.position().equals(stood), "Somebody else's companion was moved");
            theirs.discard();
        });
        helper.runAfterDelay(220, () -> { // ten seconds of swimming on their own
            for (CreatureEntity c : pack) {
                String who = c.genome().map(Genome::name).orElse("?") + " " + c.getBbWidth() + " wide";
                helper.assertTrue(!c.isRemoved() && c.distanceTo(p) < 20 && c.getHealth() == c.getMaxHealth(), who + " should swim by its owner unhurt: " + c.getHealth() + " of " + c.getMaxHealth() + ", at " + helper.relativeVec(c.position()));
            }
            pack.forEach(CreatureEntity::discard);
            for (int x = -4; x < 11; x++) for (int z = -4; z < 11; z++) for (int y = 1; y < 5; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
            helper.succeed();
        });
    }

    /** After a death even one whose land has unloaded comes to its owner, and one told to stay doesn't. */
    @GameTest(template = "floor", batch = "recall", timeoutTicks = 1200)
    public static void deathLeavesNoFollowerBehind(GameTestHelper helper) {
        ServerPlayer p = flier(helper);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 3.5)));
        CreatureEntity c = walker(helper, p), stays = walker(helper, p);
        stays.setOrder(dev.primordia.core.companion.Order.STAY);
        UUID id = c.getUUID(), other = stays.getUUID();
        var far = away(helper, p, 700, true);
        var level = helper.getLevel();
        p.setOnGround(false);
        Wings.act(p, Wings.OPEN); // so that they don't come back by themselves
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(level.isPositionEntityTicking(BlockPos.containing(far)), "Waiting for the far land"))
                .thenExecute(() -> {
                    c.setPos(far);
                    stays.setPos(far);
                })
                .thenExecuteAfter(5, () -> away(helper, p, 700, false))
                .thenWaitUntil(() -> helper.assertTrue(level.getEntity(id) == null, "Waiting for it to unload"))
                .thenExecute(() -> {
                    Wings.act(p, Wings.FOLD);
                    p.setLastDeathLocation(Optional.of(net.minecraft.core.GlobalPos.of(level.dimension(), p.blockPosition())));
                    CreatureEntity.bringCompanions(p, false);
                    p.setOnGround(true);
                    for (int i = 0; i < 2; i++) LostCompanions.pass(p.server);
                })
                .thenWaitUntil(() -> helper.assertTrue(level.getEntity(id) instanceof CreatureEntity back && back.distanceTo(p) < 8, "It should come to its owner"))
                .thenExecute(() -> {
                    helper.assertTrue(!(level.getEntity(other) instanceof CreatureEntity s) || s.distanceTo(p) > 600, "One told to stay stays");
                    level.getEntity(id).discard();
                })
                .thenSucceed();
    }

    /**
     * Wherever a companion is put, its owner's game is told of it there. It used to be told of the place it came from; that land isn't
     * loaded in the owner's game any more, where nothing in such land ever moves, so the companion was never seen again until they rejoined
     * (30 Dec 2026: "my companions are all invisible after i died").
     */
    @GameTest(template = "floor", batch = "recall", timeoutTicks = 200)
    public static void companionsAreSeenAfterADeath(GameTestHelper helper) {
        CreatureGameTests.clearArena(helper);
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        var level = helper.getLevel();
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 3.5)));
        BlockPos bed = p.blockPosition();
        var died = away(helper, p, 90, true);
        java.util.List<CreatureEntity> pack = new ArrayList<>();
        // One a tick: the game only notes where a creature is every few ticks, and the bug hid in between.
        for (int i = 0; i < 3; i++) helper.runAfterDelay(20 + i, () -> {
            CreatureEntity c = walker(helper, p);
            c.setNoAi(true);
            c.moveTo(died);
            pack.add(c);
        });
        helper.runAfterDelay(60, () -> {
            p.moveTo(died);
            level.getChunkSource().move(p);
            p.setRespawnPosition(level.dimension(), bed, 0, true, false);
            p.setLastDeathLocation(Optional.of(net.minecraft.core.GlobalPos.of(level.dimension(), BlockPos.containing(died))));
            var channel = (io.netty.channel.embedded.EmbeddedChannel) p.connection.getConnection().channel();
            channel.flushOutbound(); // sent, but held until the end of the tick
            channel.outboundMessages().clear();
            ServerPlayer back = p.server.getPlayerList().respawn(p, false, net.minecraft.world.entity.Entity.RemovalReason.KILLED);
            back.connection.chunkSender.sendNextChunks(back);
            back.connection.chunkSender.onChunkBatchReceivedByClient(64);
            for (int i = 0; i < 20; i++) back.connection.chunkSender.sendNextChunks(back);
            level.getChunkSource().move(back);
            away(helper, p, 90, false);
            channel.flushOutbound(); // sent, but held until the end of the tick
            var out = channel.outboundMessages();
            int seen = 0;
            for (Object m : out) for (Object one : m instanceof net.minecraft.network.protocol.game.ClientboundBundlePacket all ? all.subPackets() : java.util.List.of(m)) if (one instanceof net.minecraft.network.protocol.game.ClientboundAddEntityPacket add) for (CreatureEntity c : pack) {
                if (add.getId() != c.getId()) continue;
                double off = c.position().distanceTo(new net.minecraft.world.phys.Vec3(add.getX(), add.getY(), add.getZ()));
                helper.assertTrue(off < 2, "Its owner's game is told of it " + off + " blocks from where it is");
                seen++;
            }
            for (CreatureEntity c : pack) helper.assertTrue(c.distanceTo(back) < 8, "It came to its owner: " + c.distanceTo(back));
            helper.assertTrue(seen == 3, "The owner's game is told of all three, not " + seen + ", among " + out.size());
            pack.forEach(CreatureEntity::discard);
            p.server.getPlayerList().remove(back);
            helper.succeed();
        });
    }
}
