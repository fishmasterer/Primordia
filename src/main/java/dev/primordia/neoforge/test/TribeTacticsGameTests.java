package dev.primordia.neoforge.test;

import dev.primordia.core.ownership.Owner;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.ChiefCopy;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.TribeOrder;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.core.tribe.TribeTactics;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.core.faction.Side;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.tribe.RivalCamps;
import dev.primordia.neoforge.tribe.RivalRaids;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.tribe.Tactics;
import dev.primordia.neoforge.tribe.TribeRoles;
import dev.primordia.neoforge.tribe.TribeSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Follow, Charge and Hold in the open world (docs/tribe-tools.md, "Orders in a fight"). Each test has a stone field high over its arena and a batch to itself. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class TribeTacticsGameTests {
    private TribeTacticsGameTests() {}

    /** A field, the tribe that fights on it and its chief, who can't be fought. */
    record Field(GameTestHelper helper, BlockPos at, int half, ServerPlayer chief, Tribe tribe, List<CreatureEntity> kin) {
        ServerLevel level() { return helper.getLevel(); }

        Vec3 spot(double x, double z) { return Vec3.atBottomCenterOf(at).add(x, 0, z); }

        void clear() {
            Tactics.reset();
            RivalRaids.reset();
            List<RivalTribe> rivals = List.copyOf(RivalSavedData.get(level().getServer()).of(tribe.id()));
            for (RivalTribe r : rivals) RivalCamps.forTestsHide(level().getServer(), r.id());
            level().getEntitiesOfClass(LivingEntity.class, new AABB(at).inflate(60, 12, 60), e -> !(e instanceof ServerPlayer)).forEach(LivingEntity::discard);
            TribeSavedData.get(level().getServer()).remove(tribe.id());
            fill(level(), at.offset(-half, -1, -half), at.offset(half, 2, half), Blocks.AIR.defaultBlockState());
            // Their camp's ground too: wild herds of a later test beside it would walk away from it and never lie down.
            rivals.forEach(r -> RivalSavedData.get(level().getServer()).remove(r.id()));
        }
    }

    private static void fill(ServerLevel level, BlockPos a, BlockPos b, BlockState s) {
        for (BlockPos p : BlockPos.betweenClosed(a, b)) if (level.getBlockState(p) != s) level.setBlock(p, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    static Field field(GameTestHelper helper, int half, int kin) {
        ServerLevel level = helper.getLevel();
        Tactics.reset();
        BlockPos at = helper.absolutePos(new BlockPos(4, 41, 4));
        fill(level, at.offset(-half, -1, -half), at.offset(half, -1, half), Blocks.STONE.defaultBlockState());
        fill(level, at.offset(-half, 0, -half), at.offset(half, 2, half), Blocks.AIR.defaultBlockState());
        level.setBlock(at, Primordia.TOTEM.get().defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        ServerPlayer chief = TestPlayers.mock(helper);
        chief.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        chief.moveTo(at.getX() + 0.5, at.getY(), at.getZ() - 1.5, 0, 0); // looks south, along +z
        UUID id = UUID.randomUUID();
        List<CreatureEntity> out = new ArrayList<>();
        List<TribeMember> members = new ArrayList<>();
        for (int i = 0; i < kin; i++) {
            CreatureEntity c = creature(level, Vec3.atBottomCenterOf(at).add(i * 2 - kin + 1, 0, 2), chief.getUUID());
            Ownership.assign(c, Owner.settlement(id));
            level.addFreshEntity(c);
            members.add(new TribeMember(c.getUUID(), TribeMember.Kind.KIN, Roles.IDLE, i + 1));
            out.add(c);
        }
        Tribe t = new Tribe(id, chief.getUUID(), "Line Tribe", new Tribe.Totem(level.dimension().location().toString(), at.getX(), at.getY(), at.getZ()),
                new ChiefCopy(null, Diet.OMNIVORE, Set.of(), StageGoals.Style.KINDRED), 200, members, 0, 0, 0, TribeRules.FREE_KIN, Long.MAX_VALUE, 0, 0, Math.max(1, kin));
        TribeSavedData.get(level.getServer()).put(t);
        return new Field(helper, at, half, chief, t, out);
    }

    private static CreatureEntity creature(ServerLevel level, Vec3 at, UUID line) {
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        c.moveTo(at.x, at.y, at.z, 0, 0);
        c.setGenome(Presets.ALL.get("starter").apply(line));
        c.setPersistenceRequired();
        return c;
    }

    private static Zombie zombie(Field f, double x, double z, boolean stands) {
        Zombie foe = EntityType.ZOMBIE.create(f.level());
        Vec3 at = f.spot(x, z);
        foe.moveTo(at.x, at.y, at.z, 180, 0);
        foe.setNoAi(stands);
        foe.setPersistenceRequired();
        foe.getAttribute(Attributes.MAX_HEALTH).setBaseValue(400);
        foe.setHealth(400);
        foe.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.LEATHER_HELMET));
        f.level().addFreshEntity(foe);
        return foe;
    }

    private static boolean stopped(CreatureEntity c) { return c.combatPhase() == dev.primordia.core.companion.MoveRules.Phase.STUNNED; }

    /** Runs {@code checks} and takes the field down, whether they hold or not. */
    private static Runnable last(Field f, Runnable checks) {
        return () -> {
            try {
                checks.run();
            } finally {
                f.clear();
            }
            f.helper.succeed();
        };
    }

    /** A charge breaks on one who holds and faces it, and lands on the same one from behind. */
    @GameTest(template = "floor", batch = "tactics_break")
    public static void aChargeBreaksOnALine(GameTestHelper helper) {
        Field f = field(helper, 10, 1);
        last(f, () -> {
            CreatureEntity kin = f.kin.get(0);
            kin.setNoAi(true);
            TribeRoles.setOrder(f.level().getServer(), f.tribe, TribeOrder.HOLD);
            Tactics.forTestsHold(f.level().getServer(), f.tribe, f.chief);
            Vec3 post = Tactics.forTestsPost(kin);
            helper.assertTrue(post != null, "It has a place in the line");
            kin.moveTo(post.x, post.y, post.z);
            float[] took = new float[2];
            for (int side = 0; side < 2; side++) {
                CreatureEntity raider = creature(f.level(), post.add(0, 0, side == 0 ? 1.5 : -1.5), UUID.randomUUID());
                raider.setNoAi(true);
                f.level().addFreshEntity(raider);
                kin.invulnerableTime = 0;
                kin.setHealth(kin.getMaxHealth());
                Tactics.forTestsArrive(raider, kin, 1.5);
                took[side] = kin.getMaxHealth() - kin.getHealth();
                helper.assertTrue(stopped(side == 0 ? raider : kin) && !stopped(side == 0 ? kin : raider), side == 0 ? "From the front the charger is stunned" : "From behind the one in line is stopped");
                raider.discard();
            }
            helper.assertTrue(took[0] > 0 && took[1] > took[0] * 2, "It breaks at the front, " + took[0] + ", and lands from behind, " + took[1]);
        }).run();
    }

    /** Told to hold they take their places and keep them, though a foe stands ten blocks off; told to charge they run at it and strike. */
    @GameTest(template = "floor", batch = "tactics_orders", timeoutTicks = 400)
    public static void kinHoldThenCharge(GameTestHelper helper) {
        Field f = field(helper, 18, 4);
        Zombie foe = zombie(f, 0, 11, true);
        f.chief.moveTo(f.spot(0, 1).x, f.at.getY(), f.spot(0, 1).z, 0, 0);
        helper.assertTrue(TribeRoles.giveOrder(f.chief, TribeOrder.HOLD), "The chief commands them");
        helper.runAfterDelay(140, () -> {
            boolean ok = false;
            try {
                for (CreatureEntity c : f.kin) {
                    Vec3 post = Tactics.forTestsPost(c);
                    helper.assertTrue(post != null && post.subtract(c.position()).horizontalDistance() < 1.5, "In its place: " + c.position().subtract(f.spot(0, 0)) + " for " + (post == null ? "none" : post.subtract(f.spot(0, 0))));
                }
                helper.assertTrue(foe.getHealth() == 400, "Nobody left the line for the foe");
                helper.assertTrue(f.kin.stream().allMatch(CreatureEntity::isAggressive), "They are seen to stand ready");
                helper.assertTrue(Tactics.charge(f.chief), "They charge");
                helper.assertTrue(f.kin.stream().allMatch(Tactics::rushes), "All four run");
                helper.assertTrue(TribeRoles.order(f.level().getServer(), f.tribe.id()) == TribeOrder.FOLLOW, "and follow after");
                ok = true;
            } finally {
                if (!ok) f.clear();
            }
        });
        helper.runAfterDelay(300, last(f, () -> {
            helper.assertTrue(foe.getHealth() < 400, "The charge came home: " + foe.getHealth());
            helper.assertTrue(f.kin.stream().noneMatch(Tactics::holds), "Nobody holds any more");
        }));
    }

    /** One of them is struck at work: those near by come to help it. One badly hurt leaves the fight. */
    @GameTest(template = "floor", batch = "tactics_help", timeoutTicks = 200)
    public static void kinHelpAndFallBack(GameTestHelper helper) {
        Field f = field(helper, 14, 4);
        Zombie foe = zombie(f, 0, 9, true);
        CreatureEntity struck = f.kin.get(0), hurt = f.kin.get(1);
        struck.hurt(foe.damageSources().mobAttack(foe), 1);
        long helping = f.kin.stream().filter(c -> c != struck && c.getTarget() == foe).count();
        hurt.setHealth(hurt.getMaxHealth() * 0.15f);
        hurt.setTarget(foe);
        helper.runAfterDelay(20, last(f, () -> {
            helper.assertTrue(helping == 3, "Three come to help: " + helping);
            helper.assertTrue(hurt.packFight().fallingBack() && hurt.getTarget() == null, "The badly hurt one falls back");
        }));
    }

    static RivalTribe rival(Field f, int x, int members) {
        var server = f.level().getServer();
        RivalTribe r = Rivals.appear(server, f.tribe).get(0);
        r = new RivalTribe(r.id(), r.tribe(), r.index(), r.name(), r.seed(), r.species(), r.diet(), r.colour(),
                new Tribe.Totem(f.tribe.totem().dim(), f.at.getX() + x, f.at.getY(), f.at.getZ()), members, Math.max(members, r.size()), r.food(), true, 0, 0, null, null, null, null).placedAt(f.at.getY());
        RivalSavedData.get(server).put(r);
        return r;
    }

    /** A raid that holds: the others stand in line and keep it while one goes round them to the food. */
    @GameTest(template = "floor", batch = "tactics_raid", timeoutTicks = 2000)
    public static void aRaidHoldsWhileOneSneaksIn(GameTestHelper helper) {
        Field f = field(helper, 36, 1);
        f.kin.get(0).discard(); // nobody stands in the thief's way
        RivalTribe r = rival(f, -200, 6);
        RivalRaids.reset();
        var raid = RivalRaids.start(f.level().getServer(), f.tribe, r, 0);
        raid.forTestsWay(TribeTactics.Raid.HOLD);
        int[] stood = {0};
        helper.onEachTick(() -> {
            if (raid.thief() == null || RivalRaids.raidOn(f.tribe.id()).isEmpty()) return;
            List<CreatureEntity> all = f.level().getEntitiesOfClass(CreatureEntity.class, new AABB(f.at).inflate(60), RivalRaids::isRaider);
            stood[0] = Math.max(stood[0], (int) all.stream().filter(c -> c != raid.thief() && Tactics.holds(c) && Tactics.forTestsPost(c).subtract(c.position()).horizontalDistance() < 2).count());
        });
        helper.succeedWhen(() -> {
            f.chief.moveTo(f.spot(0, -1.5));
            helper.assertTrue(raid.spawned(), "They came");
            helper.assertTrue(TribeSavedData.get(f.level().getServer()).get(f.tribe.id()).orElseThrow().food() < 200, "The thief reached the food; " + stood[0] + " stood in line, way " + raid.way()
                    + (raid.thief() == null ? ", no thief" : ", thief at " + raid.thief().position().subtract(f.spot(0, 0))));
            helper.assertTrue(raid.way() == TribeTactics.Raid.HOLD && stood[0] >= 2, "The others stood in line: " + stood[0] + ", way " + raid.way());
            f.clear();
        });
    }

    /** The guards of a hostile camp stand in a line before their Totem and face who comes. Shot at from afar they charge. */
    @GameTest(template = "floor", batch = "tactics_camp", timeoutTicks = 300)
    public static void aCampsGuardsHoldBeforeTheirTotem(GameTestHelper helper) {
        Field f = field(helper, 24, 1);
        var server = f.level().getServer();
        RivalTribe r = rival(f, 12, 4);
        BlockPos camp = f.at.offset(12, 0, 0);
        f.level().setBlock(camp, Primordia.RIVAL_TOTEM.get().defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        Relations.change(server, Side.tribe(r.tribe()), Side.tribe(r.id()), -200);
        CreatureEntity kin = f.kin.get(0);
        kin.setNoAi(true);
        kin.moveTo(f.spot(1, 0));
        RivalCamps.forTestsShow(server, r);
        RivalCamps.forTestsDefend(server, r);
        List<CreatureEntity> guards = f.level().getEntitiesOfClass(CreatureEntity.class, new AABB(camp).inflate(24), c -> !RivalCamps.isChief(c) && RivalCamps.rivalOf(c).filter(r.id()::equals).isPresent());
        last(f, () -> {
            helper.assertTrue(guards.size() == 4 && guards.stream().allMatch(Tactics::holds), "All four stand in line: " + guards.stream().filter(Tactics::holds).count() + " of " + guards.size());
            for (CreatureEntity g : guards)
                helper.assertTrue(Tactics.forTestsPost(g).x < camp.getX() && Tactics.forTestsPost(g).distanceTo(Vec3.atBottomCenterOf(camp)) < 12, "Between their Totem and who comes: " + Tactics.forTestsPost(g).subtract(f.spot(0, 0)));
            CreatureEntity g = guards.get(0);
            Vec3 far = f.spot(-4, 0);
            kin.moveTo(far);
            g.hurt(kin.damageSources().mobAttack(kin), 1);
            RivalCamps.forTestsDefend(server, r);
            helper.assertTrue(guards.stream().noneMatch(Tactics::holds) && guards.stream().anyMatch(Tactics::rushes), "Shot at from afar, they charge");
        }).run();
    }

    /** Whoever is at the Totem behind the guards' backs brings them down on itself. */
    @GameTest(template = "floor", batch = "tactics_totem", timeoutTicks = 300)
    public static void nobodyTakesATotemBehindTheLine(GameTestHelper helper) {
        Field f = field(helper, 24, 1);
        var server = f.level().getServer();
        RivalTribe r = rival(f, 12, 4);
        BlockPos camp = f.at.offset(12, 0, 0);
        f.level().setBlock(camp, Primordia.RIVAL_TOTEM.get().defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        Relations.change(server, Side.tribe(r.tribe()), Side.tribe(r.id()), -200);
        CreatureEntity kin = f.kin.get(0);
        kin.setNoAi(true);
        kin.moveTo(f.spot(1, 0));
        RivalCamps.forTestsShow(server, r);
        RivalCamps.forTestsDefend(server, r);
        List<CreatureEntity> guards = f.level().getEntitiesOfClass(CreatureEntity.class, new AABB(camp).inflate(24), c -> !RivalCamps.isChief(c) && RivalCamps.rivalOf(c).filter(r.id()::equals).isPresent());
        last(f, () -> {
            helper.assertTrue(guards.stream().allMatch(Tactics::holds), "They stand in line");
            for (CreatureEntity g : guards) g.moveTo(Tactics.forTestsPost(g));
            kin.moveTo(f.spot(14, 0));
            RivalCamps.forTestsDefend(server, r);
            helper.assertTrue(guards.stream().noneMatch(Tactics::holds) && guards.stream().anyMatch(g -> g.getTarget() == kin), "They turn on whoever is at their Totem");
        }).run();
    }

    /** The alarm puts everyone in a line before the Totem, on the side the raid comes from. */
    @GameTest(template = "floor", batch = "tactics_alarm")
    public static void theAlarmFormsALine(GameTestHelper helper) {
        Field f = field(helper, 14, 3);
        var server = f.level().getServer();
        RivalTribe r = rival(f, -200, 3);
        RivalRaids.reset();
        RivalRaids.start(server, f.tribe, r, 2000);
        last(f, () -> {
            helper.assertTrue(dev.primordia.neoforge.tribe.TribeTools.sound(server, f.tribe, "Test"), "The alarm sounds");
            for (CreatureEntity c : f.kin) {
                Vec3 post = Tactics.forTestsPost(c);
                helper.assertTrue(post != null && post.x < f.spot(-3, 0).x, "In line to the west: " + (post == null ? "none" : post.subtract(f.spot(0, 0))));
            }
        }).run();
    }

    /** A drum on the field, on land that is the tribe's, with redstone dust beside it. */
    private static BlockPos drum(Field f, int x) {
        var server = f.level().getServer();
        BlockPos at = f.at.offset(x, 0, 0);
        dev.primordia.neoforge.tribe.DrumPosts.reset();
        dev.primordia.neoforge.claim.Claims.claim(server, dev.primordia.neoforge.claim.Claims.chunk(f.level().dimension(), at),
                new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SETTLEMENT, f.tribe.id()), 0, f.chief.getUUID());
        f.level().setBlockAndUpdate(at, dev.primordia.neoforge.tribe.TribeTools.ALARM_DRUM.get().defaultBlockState());
        f.level().setBlockAndUpdate(at.north(), Blocks.REDSTONE_WIRE.defaultBlockState());
        return at;
    }

    private static void signal(Field f, BlockPos drum, boolean on) {
        f.level().setBlockAndUpdate(drum.south(), (on ? Blocks.REDSTONE_BLOCK : Blocks.AIR).defaultBlockState());
    }

    private static boolean sounds(Field f, BlockPos drum) {
        return f.level().getBlockState(drum).getValue(dev.primordia.neoforge.tribe.AlarmDrumBlock.POWERED);
    }

    private static void done(Field f) {
        dev.primordia.neoforge.claim.Claims.releaseAll(f.level().getServer(), new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SETTLEMENT, f.tribe.id()));
        dev.primordia.neoforge.tribe.DrumPosts.reset();
        f.clear();
    }

    /** In a raid a wire calls everyone to its drum, armed; when the raiders come from the other side the line goes back before the Totem. */
    @GameTest(template = "floor", batch = "tactics_drum_raid", timeoutTicks = 400)
    public static void aWireCallsTheTribeToItsDrum(GameTestHelper helper) {
        Field f = field(helper, 34, 3);
        var server = f.level().getServer();
        RivalTribe r = rival(f, -200, 3);
        RivalRaids.reset();
        BlockPos drum = drum(f, 10);
        var raid = RivalRaids.start(server, f.tribe, r, 60);
        signal(f, drum, true);
        try {
            for (CreatureEntity c : f.kin) {
                Vec3 post = Tactics.forTestsPost(c);
                helper.assertTrue(post != null && post.x > f.spot(10, 0).x, "In line outside the drum: " + (post == null ? "none" : post.subtract(f.spot(0, 0))));
            }
            helper.assertTrue(TribeRoles.work(server, f.tribe).gear().toArms() && sounds(f, drum), "They are at arms and the drum gives its signal");
            helper.assertTrue(f.level().getBlockState(drum).getAnalogOutputSignal(f.level(), drum) == 15, "A comparator reads it");
        } catch (RuntimeException e) {
            done(f);
            throw e;
        }
        helper.runAfterDelay(120, () -> {
            try {
                helper.assertTrue(raid.spawned(), "The raiders are here");
                Vec3 post = Tactics.forTestsPost(f.kin.get(0));
                helper.assertTrue(post != null && post.x < f.spot(0, 0).x, "The line is before the Totem again: " + (post == null ? "none" : post.subtract(f.spot(0, 0))));
                helper.assertTrue(!sounds(f, drum) && TribeRoles.work(server, f.tribe).gear().toArms(), "The drum is quiet, and they are still at arms");
            } finally {
                done(f);
            }
            helper.succeed();
        });
    }

    /** With no raid on they come to look, go back to work, and don't heed that drum for a while; its own wires never set it off. */
    @GameTest(template = "floor", batch = "tactics_drum_false", timeoutTicks = 500)
    public static void aDrumThatCallsForNothingIsNotHeeded(GameTestHelper helper) {
        Field f = field(helper, 16, 2);
        var server = f.level().getServer();
        RivalRaids.reset();
        BlockPos drum = drum(f, 10);
        signal(f, drum, true);
        boolean came = f.kin.stream().allMatch(Tactics::holds), works = TribeRoles.order(server, f.tribe.id()) == TribeOrder.WORK;
        signal(f, drum, false);
        helper.runAfterDelay(400, () -> {
            try {
                helper.assertTrue(came && works, "They came, and the order is still Work");
                helper.assertTrue(f.kin.stream().noneMatch(Tactics::holds) && !sounds(f, drum), "They have gone back and the drum is quiet");
                signal(f, drum, true);
                helper.assertTrue(f.kin.stream().noneMatch(Tactics::holds), "Nobody heeds it so soon");
                TribeRoles.setOrder(server, f.tribe, TribeOrder.FOLLOW);
                dev.primordia.neoforge.tribe.DrumPosts.reset();
                signal(f, drum, false);
                signal(f, drum, true);
                helper.assertTrue(f.kin.stream().noneMatch(Tactics::holds), "The chief's order comes before a wire");
                TribeRoles.setOrder(server, f.tribe, TribeOrder.WORK);
                signal(f, drum, false);
                signal(f, drum, true);
                helper.assertTrue(f.kin.stream().allMatch(Tactics::holds), "At work they come again");
            } finally {
                done(f);
            }
            helper.succeed();
        });
    }

    /** Two drums that call three each: three stand at each, the rest before the Totem, and each three go back when the raid isn't theirs. */
    @GameTest(template = "floor", batch = "tactics_drum_crews", timeoutTicks = 400)
    public static void twoDrumsCallThreeEach(GameTestHelper helper) {
        Field f = field(helper, 34, 8);
        var server = f.level().getServer();
        RivalTribe r = rival(f, -200, 3);
        RivalRaids.reset();
        BlockPos east = drum(f, 10), west = drum(f, -10);
        for (BlockPos d : List.of(east, west))
            f.level().setBlockAndUpdate(d, f.level().getBlockState(d).setValue(dev.primordia.neoforge.tribe.AlarmDrumBlock.CREW, 1));
        try {
            signal(f, east, true);
            helper.assertTrue(f.kin.stream().filter(Tactics::holds).count() == 3 && TribeRoles.order(server, f.tribe.id()) == TribeOrder.WORK, "With no raid on three come and the others work");
            signal(f, east, false);
            dev.primordia.neoforge.tribe.DrumPosts.reset();
            f.kin.forEach(c -> c.setTarget(null));
            Tactics.reset();
            f.level().setBlockAndUpdate(east, f.level().getBlockState(east).setValue(dev.primordia.neoforge.tribe.AlarmDrumBlock.POWERED, false).setValue(dev.primordia.neoforge.tribe.AlarmDrumBlock.TRIGGERED, false));
            RivalRaids.start(server, f.tribe, r, 60);
            signal(f, east, true);
            signal(f, west, true);
            helper.assertTrue(at(f, 10, 20) == 3 && at(f, -20, -10) == 3 && at(f, -9, 9) == 2, "Three, three and two: " + at(f, 10, 20) + " " + at(f, -20, -10) + " " + at(f, -9, 9));
        } catch (RuntimeException e) {
            done(f);
            throw e;
        }
        helper.runAfterDelay(100, () -> {
            try {
                helper.assertTrue(at(f, 10, 20) == 0 && !sounds(f, east), "Nobody waits in the east for a raid from the west: " + at(f, 10, 20));
            } finally {
                done(f);
            }
            helper.succeed();
        });
    }

    /** How many of the kin are posted between these two blocks, east of the Totem. */
    private static long at(Field f, double from, double to) {
        return f.kin.stream().map(Tactics::forTestsPost).filter(p -> p != null && p.x - f.spot(0, 0).x >= from && p.x - f.spot(0, 0).x <= to).count();
    }

    /** Redstone under a drum sends those who stand there charging, and does nothing with nobody there. */
    @GameTest(template = "floor", batch = "tactics_drum_ambush", timeoutTicks = 300)
    public static void redstoneUnderADrumIsAnAmbush(GameTestHelper helper) {
        Field f = field(helper, 26, 3);
        RivalRaids.reset();
        BlockPos drum = drum(f, 10);
        Zombie foe = zombie(f, 20, 0, true);
        f.level().setBlockAndUpdate(drum.below(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        boolean early = f.kin.stream().anyMatch(Tactics::rushes) || f.kin.stream().anyMatch(Tactics::holds);
        f.level().setBlockAndUpdate(drum.below(), Blocks.STONE.defaultBlockState());
        signal(f, drum, true);
        boolean stand = f.kin.stream().allMatch(Tactics::holds);
        f.level().setBlockAndUpdate(drum.below(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        try {
            helper.assertTrue(!early, "From below it calls nobody");
            helper.assertTrue(stand, "From the side it calls them");
            helper.assertTrue(f.kin.stream().allMatch(Tactics::rushes) && f.kin.stream().allMatch(c -> c.getTarget() == foe), "From below it sends them charging");
        } catch (RuntimeException e) {
            done(f);
            throw e;
        }
        helper.runAfterDelay(150, () -> {
            try {
                helper.assertTrue(f.kin.stream().allMatch(Tactics::holds), "They form up again");
            } finally {
                done(f);
            }
            helper.succeed();
        });
    }

    /** A rival beaten twice at a drum comes by another way with a minute's warning, and a frightened one stops at the drum. */
    @GameTest(template = "floor", batch = "tactics_drum_learnt", timeoutTicks = 1500)
    public static void aRivalBeatenTwiceAtADrumComesAnotherWay(GameTestHelper helper) {
        Field f = field(helper, 36, 3);
        var server = f.level().getServer();
        RivalTribe r = rival(f, -200, 3);
        var data = RivalSavedData.get(server);
        RivalRaids.reset();
        BlockPos drum = drum(f, -10);
        try {
            for (int i = 1; i <= 2; i++) {
                var raid = RivalRaids.start(server, f.tribe, r, 200);
                signal(f, drum, true);
                RivalRaids.endForTests(server, raid, RivalRaids.Outcome.DEFENDED);
                TribeRoles.setOrder(server, f.tribe, TribeOrder.WORK);
                dev.primordia.neoforge.tribe.TribeWorkData w = dev.primordia.neoforge.tribe.TribeWorkData.get(server);
                w.put(w.of(f.tribe).withGear(w.of(f.tribe).gear().stoodDown()));
                Tactics.reset();
                dev.primordia.neoforge.tribe.DrumPosts.reset();
                signal(f, drum, false);
                f.level().setBlockAndUpdate(drum, dev.primordia.neoforge.tribe.TribeTools.ALARM_DRUM.get().defaultBlockState());
                helper.assertTrue(data.beatenAtDrum(r.id()) == i, "Beaten at a drum " + i + " times: " + data.beatenAtDrum(r.id()));
            }
            helper.assertTrue(RivalSavedData.load(data.save(new net.minecraft.nbt.CompoundTag(), f.level().registryAccess()), f.level().registryAccess()).beatenAtDrum(r.id()) == 2, "And it is saved");
            RivalRaids.start(server, f.tribe, r, 0);
            var view = RivalRaids.view(server, f.tribe.id());
            double off = Math.abs(view.bearing() - 270);
            helper.assertTrue(view.secondsLeft() >= 59, "A minute's warning: " + view.secondsLeft());
            helper.assertTrue(off >= 44 && off <= 91, "An eighth to a quarter round from the west: " + view.bearing());
        } finally {
            done(f);
        }
        helper.succeed();
    }
}
