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

import java.util.List;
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

    /** Striking the Visitors' ship as a creature earns the advancement: not for a bystander, nor for a player with no creature body. */
    @GameTest(template = "floor", batch = "wild_events", timeoutTicks = 200)
    public static void drivingOffTheVisitorsIsAnAdvancement(GameTestHelper helper) {
        String path = "discover/ship_driven_off";
        ServerPlayer striker = creature(helper, 0.5, 0.5), bystander = creature(helper, 1.5, 0.5), human = TestPlayers.mock(helper);
        human.moveTo(helper.absoluteVec(new Vec3(0.5, 1, 1.5)));
        CreatureEntity first = wild(helper, 5.5, 5.5), second = wild(helper, 2.5, 5.5);
        WildEventDirector.Live byCreature = WildEventDirector.ForTests.visitors(striker, first);
        WildEventDirector.Live byHuman = WildEventDirector.ForTests.visitors(human, second);
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(!dev.primordia.neoforge.stage.Transitions.has(striker, path), "Seeing the ship is not enough");
            WildEventDirector.ForTests.visitorsShip(byCreature).hurt(helper.getLevel().damageSources().playerAttack(striker), 1);
            WildEventDirector.ForTests.visitorsShip(byHuman).hurt(helper.getLevel().damageSources().playerAttack(human), 1);
            helper.assertTrue(WildEventDirector.ForTests.visitorsTarget(byCreature) == null && first.isAlive(), "The ship lets go");
            helper.assertTrue(WildEventDirector.ForTests.visitorsTarget(byHuman) == null, "It lets go for anyone");
            helper.assertTrue(dev.primordia.neoforge.stage.Transitions.has(striker, path), "The creature that struck it has the advancement");
            helper.assertTrue(!dev.primordia.neoforge.stage.Transitions.has(bystander, path), "A bystander does not");
            helper.assertTrue(!dev.primordia.neoforge.stage.Transitions.has(human, path), "A player with no creature body does not");
            WildEventDirector.ForTests.end(byCreature);
            WildEventDirector.ForTests.end(byHuman);
            helper.succeed();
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

    // ---- the 13:10 section: Spore's own mechanics -------------------------------------------------------------------

    /** A hungry pack comes for its player from two sides, two to four of one species; all down, the fighters are paid. */
    @GameTest(template = "floor", batch = "wild_events", timeoutTicks = 100)
    public static void creatureAttackComesFromTwoSides(GameTestHelper helper) {
        ServerPlayer p = creature(helper, 3.5, 3.5);
        BlockPos one = helper.absolutePos(new BlockPos(1, 1, 1)), two = helper.absolutePos(new BlockPos(4, 1, 4)); // clear of the test's walls, which would push a big body out
        WildEventDirector.Live live = WildEventDirector.ForTests.creatureAttack(p, one, two);
        helper.assertTrue(live != null, "The attack starts");
        int dna = Evolution.get(p).dna();
        helper.runAfterDelay(3, () -> {
            var pack = List.copyOf(WildEventDirector.ForTests.attackPack(live));
            helper.assertTrue(pack.size() >= 2 && pack.size() <= 4, "Two to four hunters come: " + pack.size());
            boolean fromOne = pack.stream().anyMatch(c -> c.distanceToSqr(one.getCenter()) < 9), fromTwo = pack.stream().anyMatch(c -> c.distanceToSqr(two.getCenter()) < 9);
            helper.assertTrue(fromOne && fromTwo, "They come from both sides: " + pack.stream().map(c -> helper.relativePos(c.blockPosition()).toShortString()).toList());
            helper.assertTrue(pack.stream().map(c -> dev.primordia.neoforge.social.Social.species(c)).distinct().count() == 1, "One species, one pack");
        });
        // Their own minds may glance elsewhere for a tick; the event turns them back to the player within half a second.
        boolean[] allAfter = {false};
        helper.onEachTick(() -> {
            var pack = List.copyOf(WildEventDirector.ForTests.attackPack(live));
            if (allAfter[0] || helper.getTick() < 4 || pack.isEmpty() || !pack.stream().allMatch(c -> c.getTarget() == p)) return;
            allAfter[0] = true;
            for (CreatureEntity c : pack) c.hurt(helper.getLevel().damageSources().playerAttack(p), 10_000);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(allAfter[0], "They are all after the player");
            helper.assertTrue(WildEventDirector.ForTests.attackBeaten(live) && !WildEventDirector.ForTests.running(live), "The pack is beaten");
            helper.assertTrue(Evolution.get(p).dna() >= dna + dev.primordia.core.wild.events.EventCreatureRules.ATTACK_DNA, "The one who fought it is paid");
        });
    }

    /** Out at sea the Tidemaw comes up under a swimmer, wherever they swim. */
    @GameTest(template = "floor", batch = "wild_events", timeoutTicks = 600)
    public static void tidemawRisesUnderASwimmer(GameTestHelper helper) {
        for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++) {
            for (int y = -3; y <= 0; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.WATER);
            helper.setBlock(new BlockPos(x, -4, z), Blocks.STONE);
        }
        ServerPlayer p = creature(helper, 3.5, 3.5);
        p.moveTo(helper.absoluteVec(new Vec3(3.5, 0.2, 3.5)));
        WildEventDirector.Live live = WildEventDirector.ForTests.tidemawDeep(p, helper.absolutePos(new BlockPos(3, 0, 3)));
        boolean[] hit = {false};
        helper.onEachTick(() -> {
            p.moveTo(helper.absoluteVec(new Vec3(3.5, 0.2, 3.5)));
            if (p.getHealth() < p.getMaxHealth() && p.getLastDamageSource() != null && p.getLastDamageSource().getEntity() == WildEventDirector.ForTests.creature(live)) hit[0] = true;
            p.setHealth(p.getMaxHealth());
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(hit[0], "Its lunge comes up under the swimmer");
            WildEventDirector.ForTests.end(live);
        });
    }

    /** The Visitors come first for the wild kin of a creature in a player's pack, even past a nearer stranger. */
    @GameTest(template = "floor", batch = "wild_events", timeoutTicks = 60)
    public static void visitorsTakePackKinFirst(GameTestHelper helper) {
        ServerPlayer p = creature(helper, 0.5, 0.5);
        var kinBody = Presets.ALL.get("starter").apply(UUID.randomUUID());
        CreatureEntity mate = wild(helper, 1.5, 0.5);
        mate.setGenome(kinBody);
        mate.tame(p);
        CreatureEntity stranger = wild(helper, 2.5, 2.5);
        CreatureEntity kin = wild(helper, 6.5, 6.5);
        kin.setGenome(kinBody);
        helper.runAfterDelay(2, () -> {
            CreatureEntity pick = WildEventDirector.ForTests.visitorsWouldTake(p, List.of(p));
            helper.assertTrue(pick == kin, "They come for the pack mate's kin: " + (pick == stranger ? "the stranger" : String.valueOf(pick)));
            helper.succeed();
        });
    }

    /** Losing a fight, a player gets an Allied herd close by, unasked, once a day. */
    @GameTest(template = "floor", batch = "wild_events", timeoutTicks = 60)
    public static void alliedHerdComesToAPlayerInTrouble(GameTestHelper helper) {
        ServerPlayer p = creature(helper, 0.5, 0.5);
        CreatureEntity ally = wild(helper, 5.5, 5.5);
        CreatureEntity foe = wild(helper, 1.5, 1.5);
        String species = dev.primordia.neoforge.social.Social.species(ally);
        dev.primordia.neoforge.faction.Relations.changeStanding(p, species, 100);
        helper.runAfterDelay(2, () -> {
            var source = helper.getLevel().damageSources().mobAttack(foe);
            p.setHealth(p.getMaxHealth());
            WildEventDirector.ForTests.hurtInFight(p, source);
            helper.assertTrue(!ally.isHelping(), "Not while the player is well");
            p.setHealth(p.getMaxHealth() * 0.2f);
            WildEventDirector.ForTests.hurtInFight(p, source);
            helper.assertTrue(ally.isHelping(), "The Allied herd comes to help");
            CreatureEntity second = wild(helper, 6.5, 4.5);
            second.setGenome(ally.genome().orElseThrow());
            WildEventDirector.ForTests.hurtInFight(p, source);
            helper.assertTrue(!second.isHelping(), "Only once a day");
            p.setHealth(p.getMaxHealth());
            helper.succeed();
        });
    }

    /** A Visitors' catch whose body no longer reads is dropped alone: the days, the running events and the shards stay. */
    @GameTest(template = "floor", batch = "wild_events", timeoutTicks = 20)
    public static void anUnreadableCatchDropsAloneFromTheLedger(GameTestHelper helper) {
        var body = Presets.ALL.get("starter").apply(UUID.randomUUID());
        var ledger = dev.primordia.core.wild.events.EventLedger.EMPTY
                .happened(dev.primordia.core.wild.events.WildEvents.area(0, 0), WildEventKind.STARFALL, 3)
                .withShard(new dev.primordia.core.wild.events.EventLedger.Shard("minecraft:overworld", 1, 2, 3, 40))
                .withTaken(new dev.primordia.core.wild.events.EventLedger.Taken("sp", "Kin", body, 2, "minecraft:overworld", 5, 6));
        CompoundTag saved = (CompoundTag) WildEventData.write(ledger);
        CompoundTag bad = new CompoundTag();
        bad.putString("Species", "gone");
        bad.putString("Body", "not a body");
        ((net.minecraft.nbt.ListTag) saved.get("Taken")).add(bad);
        var back = WildEventData.read(saved);
        helper.assertTrue(back.taken().size() == 1 && back.taken().get(0).species().equals("sp"), "Only the unreadable catch is dropped: " + back.taken().size());
        helper.assertTrue(back.lastDay().equals(ledger.lastDay()) && back.shards().equals(ledger.shards()), "The days and shards stay");
        helper.succeed();
    }
}
