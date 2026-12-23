package dev.primordia.neoforge.test;

import dev.primordia.core.wild.events.StarfallRules;
import dev.primordia.core.wild.events.WildEventKind;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.wild.events.WildEventData;
import dev.primordia.neoforge.wild.events.WildEventDirector;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Optional;
import java.util.UUID;

/** In-game checks for wild events (brief L). Each test starts its own event on its own players, past the clock and the roll. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class WildEventGameTests {
    private WildEventGameTests() {}

    /** A hatched Creature-stage player at a spot of the test. */
    private static ServerPlayer creature(GameTestHelper helper, double x, double z) {
        ServerPlayer p = TestPlayers.mock(helper);
        Forms.set(p, Optional.of(Presets.ALL.get("starter").apply(p.getUUID())));
        p.moveTo(helper.absoluteVec(new Vec3(x, 1, z)));
        p.setGameMode(GameType.SURVIVAL); // mock players start in creative
        if (p.isCreative()) p.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        return p;
    }

    private static CreatureEntity wild(GameTestHelper helper, double x, double z) {
        CreatureEntity c = Primordia.CREATURE.get().create(helper.getLevel());
        c.setGenome(Presets.ALL.get("starter").apply(UUID.randomUUID()));
        c.moveTo(helper.absoluteVec(new Vec3(x, 1, z)));
        helper.getLevel().addFreshEntity(c);
        return c;
    }

    /** The Night Lurker won't go for a player standing in a ring of torches; out of the light, it hunts them. */
    @GameTest(template = "floor", batch = "wild_events", timeoutTicks = 400)
    public static void lurkerStopsAtATorchRing(GameTestHelper helper) {
        ServerPlayer p = creature(helper, 3.5, 3.5);
        BlockPos[] torches = {new BlockPos(2, 1, 2), new BlockPos(4, 1, 2), new BlockPos(2, 1, 4), new BlockPos(4, 1, 4)};
        for (BlockPos t : torches) helper.setBlock(t, Blocks.TORCH);
        WildEventDirector.Live[] started = new WildEventDirector.Live[1];
        helper.runAfterDelay(20, () -> { // once the light has spread
            helper.assertTrue(WildEventDirector.ForTests.heldOff(helper.getLevel(), p.blockPosition()), "Torchlight holds it off (light " + helper.getLevel().getBrightness(net.minecraft.world.level.LightLayer.BLOCK, p.blockPosition())
                    + " at " + p.blockPosition() + ", torch " + helper.getLevel().getBlockState(helper.absolutePos(torches[0])) + ")");
            WildEventDirector.ForTests.lurkerDistance(9);
            started[0] = WildEventDirector.ForTests.start(p, WildEventKind.NIGHT_LURKER);
            WildEventDirector.ForTests.lurkerDistance(0);
            helper.assertTrue(started[0] != null, "The Lurker's event starts");
        });
        float health = p.getMaxHealth();
        helper.runAfterDelay(100, () -> {
            WildEventDirector.Live live = started[0];
            Entity e = WildEventDirector.ForTests.creature(live);
            helper.assertTrue(e instanceof CreatureEntity, "The Lurker came out of the dark");
            CreatureEntity c = (CreatureEntity) e;
            helper.assertTrue(c.getTarget() != p && p.getHealth() >= health, "It leaves the player in the torch ring alone");
            for (BlockPos t : torches) helper.setBlock(t, Blocks.AIR);
        });
        // The light engine may take a moment to clear the torchlight, so this waits for the hunt rather than a set tick.
        helper.succeedWhen(() -> {
            helper.assertTrue(helper.getTick() > 100, "The torches are still up");
            WildEventDirector.Live live = started[0];
            CreatureEntity c = (CreatureEntity) WildEventDirector.ForTests.creature(live);
            helper.assertTrue(c != null && c.getTarget() == p, "With the torches gone, it hunts the player");
            WildEventDirector.ForTests.end(live);
            helper.assertTrue(c.isRemoved(), "Ended, it leaves");
        });
    }

    /** The Tidemaw never leaves the water, however it is pushed, and through all three lunges. */
    @GameTest(template = "floor", batch = "wild_events", timeoutTicks = 900)
    public static void tidemawNeverLeavesWater(GameTestHelper helper) {
        // A pool 7 by 7 and 4 deep, sunk under the floor; the player stands on its rim.
        for (int x = 0; x < 7; x++) for (int z = 0; z < 4; z++) for (int y = -3; y <= 0; y++)
            helper.setBlock(new BlockPos(x, y, z), Blocks.WATER);
        for (int x = 0; x < 7; x++) for (int y = -4; y <= -4; y++) for (int z = 0; z < 4; z++) helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        ServerPlayer p = creature(helper, 3.5, 5.5);
        WildEventDirector.Live live = WildEventDirector.ForTests.tidemaw(p, helper.absolutePos(new BlockPos(3, 0, 1)));
        int[] checks = {0};
        boolean[] pushed = {false};
        helper.onEachTick(() -> {
            Entity e = WildEventDirector.ForTests.creature(live);
            if (e == null || e.isRemoved()) return;
            checks[0]++;
            if (!pushed[0] && checks[0] > 20) {
                pushed[0] = true;
                e.teleportTo(p.getX(), p.getY() + 1, p.getZ()); // thrown out onto the rim
                return;
            }
            p.setHealth(p.getMaxHealth()); // it lunges at the player three times; the test is about the water
            if (checks[0] > 22) helper.assertTrue(WildEventDirector.ForTests.tidemawInWater(live), "The Tidemaw is in the water (tick " + checks[0] + ")");
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(pushed[0] && !WildEventDirector.ForTests.running(live), "It made its lunges and sank");
            p.setHealth(p.getMaxHealth());
        });
    }

    /** A Starfall Shard pays the one who breaks it, and no one else. */
    @GameTest(template = "floor", batch = "wild_events")
    public static void shardPaysItsBreaker(GameTestHelper helper) {
        ServerPlayer breaker = creature(helper, 2.5, 3.5), other = creature(helper, 4.5, 3.5);
        BlockPos at = new BlockPos(3, 1, 3);
        helper.setBlock(at, WildEventDirector.shardBlock());
        BlockPos abs = helper.absolutePos(at);
        String dim = helper.getLevel().dimension().location().toString();
        WildEventData.get(helper.getLevel().getServer()).update(l -> l.withShard(new dev.primordia.core.wild.events.EventLedger.Shard(dim,
                abs.getX(), abs.getY(), abs.getZ(), helper.getLevel().getGameTime())));
        int mine = Evolution.get(breaker).dna(), theirs = Evolution.get(other).dna();
        helper.assertTrue(breaker.gameMode.destroyBlock(abs), "The shard breaks by hand");
        helper.assertTrue(Evolution.get(breaker).dna() >= mine + StarfallRules.SHARD_DNA, "The breaker is paid (" + mine + " -> " + Evolution.get(breaker).dna()
                + ", creative " + breaker.isCreative() + ", block now " + helper.getLevel().getBlockState(abs) + ")");
        helper.assertTrue(Evolution.get(other).dna() == theirs, "Nobody else is");
        helper.assertTrue(WildEventData.get(helper.getLevel().getServer()).get().shardAt(dim, abs.getX(), abs.getY(), abs.getZ()).isEmpty(), "The shard is forgotten");
        helper.succeed();
    }

    /** The Visitors lift a grown wild creature, and never a pack creature, even one nearer. */
    @GameTest(template = "floor", batch = "wild_events", timeoutTicks = 700)
    public static void visitorsLiftAWildCreatureNeverAPackOne(GameTestHelper helper) {
        ServerPlayer p = creature(helper, 0.5, 0.5);
        CreatureEntity pack = wild(helper, 1.5, 1.5);
        pack.tame(p);
        CreatureEntity grown = wild(helper, 5.5, 5.5);
        helper.assertTrue(!WildEventDirector.ForTests.mayLift(pack) && WildEventDirector.ForTests.mayLift(grown), "Only the wild one may be lifted");
        WildEventDirector.Live live = WildEventDirector.ForTests.visitors(p, grown);
        helper.runAfterDelay(5, () -> helper.assertTrue(WildEventDirector.ForTests.visitorsTarget(live) == grown, "They come for the wild one"));
        helper.succeedWhen(() -> {
            helper.assertTrue(WildEventDirector.ForTests.visitorsLifted(live), "The wild one is lifted");
            helper.assertTrue(grown.isRemoved() && pack.isAlive() && !pack.isRemoved(), "The pack creature stays");
        });
    }

    /** An event cut off by a crash ends on the next start: its creature never comes back, and its cooldown stands. */
    @GameTest(template = "floor", batch = "wild_events", timeoutTicks = 100)
    public static void eventInProgressEndsOnRestart(GameTestHelper helper) {
        ServerPlayer p = creature(helper, 3.5, 3.5);
        WildEventDirector.ForTests.lurkerDistance(3);
        WildEventDirector.Live live = WildEventDirector.ForTests.start(p, WildEventKind.NIGHT_LURKER);
        WildEventDirector.ForTests.lurkerDistance(0);
        helper.assertTrue(live != null, "The event starts");
        helper.runAfterDelay(5, () -> {
            Entity e = WildEventDirector.ForTests.creature(live);
            helper.assertTrue(e != null, "Its creature came");
            CompoundTag saved = new CompoundTag();
            e.save(saved);
            var server = helper.getLevel().getServer();
            WildEventDirector.ForTests.crash(live);
            e.discard(); // the world closing took it
            helper.assertTrue(WildEventData.get(server).get().runningIn(live.area).isEmpty(), "Nothing is running after the restart");
            helper.assertTrue(WildEventData.get(server).get().refusal(live.area, live.def, dev.primordia.neoforge.clock.WorldClock.day(server)) != null,
                    "The cooldown stands");
            Entity back = EntityType.loadEntityRecursive(saved, helper.getLevel(), x -> x);
            helper.assertTrue(back != null && !helper.getLevel().addFreshEntity(back), "Its creature is refused as it loads");
            helper.succeed();
        });
    }

    /**
     * A falling star hurts the wild creatures where it lands, never a villager, and never a pack creature whose owner is
     * away. (Players it hurts as an explosion does, which the test server's peaceful world turns to nothing.)
     */
    @GameTest(template = "floor", batch = "wild_events", timeoutTicks = 100)
    public static void starfallSparesVillagersAndAbsentOwnersPets(GameTestHelper helper) {
        ServerPlayer p = creature(helper, 3.5, 4.5);
        CreatureEntity wild = wild(helper, 4.5, 3.5);
        CreatureEntity pet = wild(helper, 2.5, 3.5);
        ServerPlayer away = creature(helper, 3.5, 3.5);
        pet.tame(away);
        away.moveTo(away.getX() + 60, away.getY(), away.getZ()); // the owner is off over the hills
        net.minecraft.world.entity.npc.Villager villager = EntityType.VILLAGER.create(helper.getLevel());
        villager.moveTo(helper.absoluteVec(new Vec3(3.5, 1, 2.5)));
        villager.setNoAi(true);
        helper.getLevel().addFreshEntity(villager);
        float wH = wild.getHealth(), petH = pet.getHealth(), vH = villager.getHealth();
        BlockPos at = helper.absolutePos(new BlockPos(3, 1, 3));
        helper.runAfterDelay(2, () -> {
            WildEventDirector.Live live = WildEventDirector.ForTests.starfallLand(p, at);
            helper.assertTrue(live != null, "The Starfall starts");
            helper.assertTrue(wild.getHealth() < wH, "It hurts a wild creature where it lands");
            helper.assertTrue(villager.getHealth() >= vH, "It never hurts a villager");
            helper.assertTrue(pet.getHealth() >= petH, "It never hurts a pack creature whose owner is away");
            WildEventDirector.ForTests.end(live);
            helper.succeed();
        });
    }
}
