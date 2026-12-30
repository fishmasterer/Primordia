package dev.primordia.neoforge.test;

import dev.primordia.core.claim.Claimant;
import dev.primordia.core.progress.DnaRewards;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.stage.StageRules;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.tribe.TotemBlock;
import dev.primordia.neoforge.tribe.TotemBlockEntity;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.nest.Migrations;
import dev.primordia.neoforge.nest.NestFeatures;
import dev.primordia.neoforge.nest.NestLedger;
import dev.primordia.neoforge.nest.NestList;
import dev.primordia.neoforge.nest.NestProgress;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Optional;
import java.util.UUID;

/** Founding a tribe at a Totem, its first kin and its food (Tribe stage, part 1). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class TribeGameTests {
    private TribeGameTests() {}

    private static final BlockPos NEST = new BlockPos(1, 1, 1), TOTEM = new BlockPos(4, 1, 4);

    /** A hatched player with a Nest of their own. {@code ready}: level 5, apex dealt, the creature stage finished. */
    private static ServerPlayer player(GameTestHelper helper, boolean ready) {
        for (int x = 0; x < 7; x++) for (int y = 1; y < 4; y++) for (int z = 0; z < 7; z++)
            helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.moveTo(helper.absoluteVec(new Vec3(3, 1, 3)));
        NestBlock.hatch(p);
        helper.setBlock(NEST, Primordia.NEST.get());
        ((NestBlockEntity) helper.getBlockEntity(NEST)).claim(p);
        if (ready) {
            EvolutionData d = Evolution.get(p).addDna(DnaRewards.nextLevelDna(DnaRewards.MAX_LEVEL - 1));
            Evolution.set(p, d.withGoals(d.goals().withApexDealt()).withDna(TribeRules.FOUNDING_DNA + 10));
            Stages.checkCreatureGoal(p);
        }
        return p;
    }

    /** An uncarved Totem raised by {@code p}, as placing the item leaves it. */
    private static TotemBlockEntity totem(GameTestHelper helper, ServerPlayer p) {
        helper.setBlock(TOTEM, Primordia.TOTEM.get().defaultBlockState());
        helper.setBlock(TOTEM.above(), Primordia.TOTEM.get().defaultBlockState().setValue(TotemBlock.HALF, DoubleBlockHalf.UPPER));
        TotemBlockEntity t = (TotemBlockEntity) helper.getBlockEntity(TOTEM);
        t.setPlacer(p.getUUID());
        return t;
    }

    // Founding refuses land that would cover another player's Nest, so the tests that found run in batches of their own.

    /** Hands any Nest left within a town's 7x7-chunk land by earlier tests to {@code p}, and takes the Totems away: founding is refused for it, or skips its chunk. */
    public static void ownNestsAround(GameTestHelper helper, ServerPlayer p) { ownNestsAround(helper, p, helper.absolutePos(TOTEM)); }

    private static void ownNestsAround(GameTestHelper helper, ServerPlayer p, BlockPos at) {
        var lo = new net.minecraft.world.level.ChunkPos(at.offset(-64, 0, -64));
        var hi = new net.minecraft.world.level.ChunkPos(at.offset(64, 0, 64));
        for (int x = lo.x; x <= hi.x; x++) for (int z = lo.z; z <= hi.z; z++) {
            if (!helper.getLevel().hasChunk(x, z)) continue;
            for (var be : java.util.List.copyOf(helper.getLevel().getChunk(x, z).getBlockEntities().values())) {
                if (be instanceof NestBlockEntity n && !n.isOwner(p)) n.claim(p);
                // A Totem left standing keeps its chunk out of the land just the same.
                if (be instanceof dev.primordia.neoforge.tribe.TotemBlockEntity t && t.tribe().isPresent() && !t.getBlockPos().equals(at)) helper.getLevel().removeBlockEntity(t.getBlockPos());
            }
        }
    }

    /** Other tests' claims can land near this one's Totem as the test grid shifts; free the land first. */
    public static void freeLand(GameTestHelper helper) {
        freeLand(helper, helper.absolutePos(TOTEM));
    }

    /** The same round a spot elsewhere, for a Totem that is moved there. */
    static void freeLand(GameTestHelper helper, BlockPos at) {
        var dim = helper.getLevel().dimension();
        for (int dx = -48; dx <= 48; dx += 16) for (int dz = -48; dz <= 48; dz += 16) {
            BlockPos b = at.offset(dx, 0, dz);
            Claims.ownerAt(helper.getLevel().getServer(), dim, b)
                    .ifPresent(o -> Claims.unclaim(helper.getLevel().getServer(), Claims.chunk(dim, b), o));
        }
        // Founding also treats other tribes' future land and rival camps as taken. Other tests' leftover records near
        // here (test spots are random each run) made founding flaky with CLAIM_TAKEN, so clear them too.
        var server = helper.getLevel().getServer();
        String d = dim.location().toString();
        for (Tribe o : java.util.List.copyOf(TribeSavedData.get(server).all()))
            if (o.totem().dim().equals(d) && Math.abs(o.totem().x() - at.getX()) <= 128 && Math.abs(o.totem().z() - at.getZ()) <= 128) {
                dev.primordia.neoforge.tribe.Rivals.forget(server, o.id());
                TribeSavedData.get(server).remove(o.id());
            }
        for (var r : java.util.List.copyOf(dev.primordia.neoforge.tribe.RivalSavedData.get(server).all()))
            if (r.camp().dim().equals(d) && Math.abs(r.camp().x() - at.getX()) <= 64 && Math.abs(r.camp().z() - at.getZ()) <= 64)
                dev.primordia.neoforge.tribe.Rivals.forget(server, r.tribe());
    }

    /** Tribes and their land outlive a test, so each test cleans up after itself. */
    private static void cleanUp(GameTestHelper helper, Tribe t) {
        SaveCorpusWriter.snapshot(helper.getLevel().getServer()); // no-op unless writing the save corpus
        var server = helper.getLevel().getServer();
        Claims.releaseAll(server, new Claimant(Claimant.SETTLEMENT, t.id()));
        TribeSavedData.get(server).remove(t.id());
    }

    /**
     * Nest levels design, step 4: the Totem goes on the founder's Nest, the Nest's residents become the first members,
     * and the camp's Creatures tab moves companions out of and into the tribe.
     */
    @GameTest(template = "floor", batch = "skip_tribe_nest")
    public static void foundingOnTheNest(GameTestHelper helper) {
        ServerPlayer p = player(helper, true);
        NestBlockEntity nest = (NestBlockEntity) helper.getBlockEntity(NEST);
        CreatureEntity resident = helper.spawn(Primordia.CREATURE.get(), new BlockPos(2, 1, 2));
        resident.setGenome(Presets.ALL.get("starter").apply(p.getUUID()));
        resident.tame(p);
        helper.assertTrue(dev.primordia.neoforge.entity.NestKeeping.settle(nest, resident) == null && nest.hasResident(resident.getUUID()), "Lives at the Nest");
        // It guards, by its owner's pick, and has long done so.
        helper.assertTrue(dev.primordia.neoforge.nest.NestJobs.pin(nest, resident.getUUID(), dev.primordia.core.sim.Roles.GUARD), "Pinned to Guard");
        nest.serve(resident.getUUID(), java.util.Map.of(dev.primordia.core.sim.Roles.GUARD, dev.primordia.core.nest.NestService.DAYS));
        dev.primordia.neoforge.nest.NestJobs.assign(nest);
        helper.assertTrue(TotemBlock.ownNestBelow(helper.getLevel(), p, helper.absolutePos(NEST.above())) == nest, "The Totem can go on your Nest");
        helper.assertTrue(TotemBlock.ownNestBelow(helper.getLevel(), p, helper.absolutePos(TOTEM)) == null, "Not off it");

        helper.setBlock(NEST.above(), Primordia.TOTEM.get().defaultBlockState());
        helper.setBlock(NEST.above(2), Primordia.TOTEM.get().defaultBlockState().setValue(TotemBlock.HALF, DoubleBlockHalf.UPPER));
        TotemBlockEntity t = (TotemBlockEntity) helper.getBlockEntity(NEST.above());
        t.setPlacer(p.getUUID());
        helper.assertTrue(nest.isCamp(), "The Nest is a camp now");
        ownNestsAround(helper, p);
        freeLand(helper);
        Optional<Tribe> founded = Tribes.found(p, t, "Nest Tribe");
        helper.assertTrue(p.getInventory().items.stream().filter(i -> dev.primordia.neoforge.tribe.RivalMusic.instrumentOf(i) != null).count() == 1,
                "A new chief has an instrument of their own");
        helper.assertTrue(founded.isPresent(), "Founded on the Nest: " + Tribes.foundingRefusal(p, t));
        Tribe tribe = TribeSavedData.get(p.server).get(founded.get().id()).orElseThrow();
        helper.assertTrue(tribe.has(resident.getUUID()) && !nest.hasResident(resident.getUUID()) && resident.groupOwner().isPresent(),
                "The resident is the tribe's first member and lives at the camp");
        String guard = dev.primordia.core.sim.Roles.GUARD;
        dev.primordia.neoforge.tribe.TribeRoles.recheck(p.server, tribe);
        tribe = TribeSavedData.get(p.server).get(tribe.id()).orElseThrow();
        helper.assertTrue(dev.primordia.neoforge.tribe.TribeRoles.roleOf(tribe, resident.getUUID()).equals(guard)
                && guard.equals(dev.primordia.neoforge.tribe.TribeRoles.work(p.server, tribe).pins().get(resident.getUUID())), "It still guards, pinned, with no Watch Post yet: "
                + dev.primordia.neoforge.tribe.TribeRoles.roleOf(tribe, resident.getUUID()));
        helper.assertFalse(dev.primordia.neoforge.tribe.TribeRoles.pin(p, tribe.id(), resident.getUUID(), dev.primordia.core.job.JobCatalogue.HEALER), "A role nobody brought still needs its hut");
        double seasoned = dev.primordia.neoforge.tribe.TribeRoles.skill(resident, guard);
        resident.work.setDays(java.util.Map.of());
        helper.assertTrue(seasoned > dev.primordia.neoforge.tribe.TribeRoles.skill(resident, guard), "Its long service counts in the tribe");

        int PACK = dev.primordia.neoforge.network.OpenCreaturesPayload.PACK, CAMP = dev.primordia.neoforge.network.OpenCreaturesPayload.NEST,
                STORE = dev.primordia.neoforge.network.OpenCreaturesPayload.STORAGE;
        helper.assertTrue(dev.primordia.neoforge.nest.CreatureMoves.tryMove(p, nest, resident.getUUID(), CAMP, STORE) == null, "Camp to storage");
        tribe = TribeSavedData.get(p.server).get(tribe.id()).orElseThrow();
        helper.assertTrue(!tribe.has(resident.getUUID()) && resident.isRemoved(), "Moving it out takes it out of the tribe");
        helper.assertTrue(dev.primordia.neoforge.nest.CreatureMoves.tryMove(p, nest, resident.getUUID(), STORE, CAMP) == null, "Storage to camp");
        tribe = TribeSavedData.get(p.server).get(tribe.id()).orElseThrow();
        helper.assertTrue(tribe.has(resident.getUUID()), "Back in the tribe");
        var kin = tribe.members().stream().filter(m -> m.kin()).findFirst();
        if (kin.isPresent()) helper.assertTrue(dev.primordia.neoforge.nest.CreatureMoves.nestRows(p, nest).get(0).id().equals(resident.getUUID()),
                "The friend is listed before the kin, who can't be moved");
        if (kin.isPresent()) helper.assertTrue("nest.creatures.kin_stay".equals(
                dev.primordia.neoforge.nest.CreatureMoves.tryMove(p, nest, kin.get().id(), CAMP, PACK)), "Kin stay");
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** At a camp: a Hauler, now a builder with nothing to build, clears the ground, a Scout, now a guard, finds a lead at dawn, and outposts send their goods to the Totem. */
    @GameTest(template = "floor", batch = "camp_nest_roles", timeoutTicks = 900)
    public static void campKeepsTheNestsRoles(GameTestHelper helper) {
        ServerPlayer p = player(helper, true);
        var level = helper.getLevel();
        NestBlockEntity nest = (NestBlockEntity) helper.getBlockEntity(NEST);
        CreatureEntity[] two = new CreatureEntity[2];
        String[] roles = {dev.primordia.core.job.JobCatalogue.HAULER, dev.primordia.core.job.JobCatalogue.SCOUT};
        for (int i = 0; i < 2; i++) {
            two[i] = helper.spawn(Primordia.CREATURE.get(), new BlockPos(2 + 2 * i, 1, 2));
            two[i].setGenome(dev.primordia.core.genome.GenomeEdits.addPart(Presets.ALL.get("starter").apply(p.getUUID()),
                    dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get("primordia:arm_grasper").orElseThrow())); // arms, to build with
            two[i].tame(p);
            two[i].work.setPin(roles[i]);
        }
        helper.setBlock(NEST.above(), Primordia.TOTEM.get().defaultBlockState());
        helper.setBlock(NEST.above(2), Primordia.TOTEM.get().defaultBlockState().setValue(TotemBlock.HALF, DoubleBlockHalf.UPPER));
        TotemBlockEntity totem = (TotemBlockEntity) helper.getBlockEntity(NEST.above());
        totem.setPlacer(p.getUUID());
        ownNestsAround(helper, p);
        freeLand(helper);
        Tribe founded = Tribes.found(p, totem, "Role Tribe").orElseThrow();
        dev.primordia.neoforge.tribe.TribeRoles.recheck(p.server, founded);
        Tribe tribe = TribeSavedData.get(p.server).get(founded.id()).orElseThrow();
        String[] now = {dev.primordia.core.sim.Roles.BUILDER, dev.primordia.core.sim.Roles.GUARD}; // a tribe's six jobs (JobFold)
        for (int i = 0; i < 2; i++) helper.assertTrue(dev.primordia.neoforge.tribe.TribeRoles.roleOf(tribe, two[i].getUUID()).equals(now[i]), "Pack pins come along: " + roles[i]
                + " is " + dev.primordia.neoforge.tribe.TribeRoles.roleOf(tribe, two[i].getUUID()));

        // An outpost with a Hauler sends what it holds to the camp, not to another home.
        var camp = net.minecraft.core.GlobalPos.of(level.dimension(), nest.getBlockPos());
        var far = net.minecraft.core.GlobalPos.of(level.dimension(), nest.getBlockPos().offset(0, 0, 100_000));
        dev.primordia.neoforge.nest.NestLedger.record(nest);
        dev.primordia.neoforge.nest.NestLedger.enter(p.server, far, new dev.primordia.neoforge.nest.NestLedger.Entry(p.getUUID(), 90, 1, "nest",
                java.util.List.of(new dev.primordia.neoforge.nest.Resident(java.util.UUID.randomUUID(), "Far", two[0].genome(), roles[0], true, roles[0])), 2, ""));
        dev.primordia.neoforge.nest.NestLedger.yard(p.server, far).store().setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_LOG, 4));
        helper.setBlock(new BlockPos(1, 1, 6), Primordia.FOSSIL.get());
        dev.primordia.neoforge.nest.NestDawnPay.pass(p.server);
        level.setDayTime(level.getDayTime() + 24000);
        dev.primordia.neoforge.nest.NestDawnPay.pass(p.server);
        helper.assertTrue(dev.primordia.neoforge.nest.NestLedger.yard(p.server, camp).lead().isPresent(), "The tribe's Scout found a lead");
        helper.assertTrue(dev.primordia.neoforge.nest.NestLedger.yard(p.server, far).store().isEmpty(), "The outpost's goods left");
        dev.primordia.neoforge.nest.NestJobs.tick(level, nest);
        helper.assertTrue(totem.countItem(net.minecraft.world.item.Items.OAK_LOG) == 4, "And are in the Totem's stores");
        dev.primordia.neoforge.nest.NestLedger.forget(level, far.pos());

        two[1].setNoAi(true);
        level.setDayTime(level.getDayTime() / 24000 * 24000 + 2000);
        // Food for days: under a day of it, the Hauler goes gathering instead, and whether it had that hung on the dusk before.
        TribeSavedData.get(p.server).put(TribeSavedData.get(p.server).get(tribe.id()).orElseThrow().storeFood(200).tribe());
        // Nothing else lying about: a Hauler goes for the nearest drop in its work range, even one behind the next arena's walls.
        level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(nest.getBlockPos()).inflate(48))
                .forEach(net.minecraft.world.entity.Entity::discard);
        var drop = new net.minecraft.world.entity.item.ItemEntity(level, helper.absoluteVec(new Vec3(5, 1, 2)).x, helper.absoluteVec(new Vec3(5, 1, 2)).y, helper.absoluteVec(new Vec3(5, 1, 2)).z,
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.CLAY_BALL, 3));
        drop.setDeltaMovement(Vec3.ZERO);
        // Old enough for a Hauler from the start: while it waited, it went foraging, now and then too far off to be back in time.
        var aged = drop.saveWithoutId(new net.minecraft.nbt.CompoundTag());
        aged.putShort("Age", (short) 200);
        drop.load(aged);
        level.addFreshEntity(drop);
        helper.succeedWhen(() -> {
            helper.assertTrue(totem.countItem(net.minecraft.world.item.Items.CLAY_BALL) == 3, "The Hauler brings what lies about to the Totem: "
                    + dev.primordia.neoforge.job.Activities.of(two[0].getUUID()));
            cleanUp(helper, TribeSavedData.get(p.server).get(tribe.id()).orElseThrow());
        });
    }

    /** The debug skip: an unhatched player ends ready to found, with a Totem and a Nest to place. */
    @GameTest(template = "floor", batch = "skip_tribe")
    public static void skipToTribeMakesAPlayerReady(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.moveTo(helper.absoluteVec(new Vec3(3, 1, 3)));
        helper.assertTrue(dev.primordia.neoforge.stage.SkipToTribe.run(p) == 1, "Skip runs");
        helper.assertTrue(Stages.readyToEnter(p) && Stages.current(p).equals(Stage.CREATURE), "Ready to found: " + Stages.current(p));
        helper.assertTrue(Evolution.get(p).dna() >= TribeRules.FOUNDING_DNA, "Enough DNA to found");
        helper.assertTrue(p.getInventory().contains(new net.minecraft.world.item.ItemStack(Primordia.TOTEM_ITEM.get())), "Has a Totem");
        helper.assertTrue(p.getInventory().contains(new net.minecraft.world.item.ItemStack(Primordia.NEST_ITEM.get())), "Has a Nest");
        Claims.releaseAll(p.server, dev.primordia.core.claim.Claimant.player(p.getUUID()));
        helper.succeed();
    }

    /** /primordia skip civilization: an unhatched player ends with a tribe and a town founded beside them. */
    @GameTest(template = "floor", batch = "skip_civ", timeoutTicks = 200)
    public static void skipToCivilizationFoundsTribeAndTown(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.moveTo(helper.absoluteVec(new Vec3(4.5, 1, 4.5)));
        ownNestsAround(helper, p);
        freeLand(helper);
        helper.assertTrue(dev.primordia.neoforge.stage.StageSkip.run(p, Stage.CIVILIZATION) == 1, "Skip runs");
        var server = helper.getLevel().getServer();
        Tribe t = TribeSavedData.get(server).ledBy(p.getUUID()).orElseThrow();
        helper.assertTrue(Stages.current(p).equals(Stage.CIVILIZATION), "In the civilization stage: " + Stages.current(p));
        helper.assertTrue(dev.primordia.neoforge.civ.Towns.ledBy(p).isPresent(), "Leads a town");
        helper.assertTrue(dev.primordia.neoforge.stage.StageSkip.run(p, Stage.TRIBE) == 0, "No skipping backwards");
        Claims.releaseAll(server, new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SETTLEMENT, t.id()));
        dev.primordia.neoforge.tribe.Rivals.forget(server, t.id());
        TribeSavedData.get(server).remove(t.id());
        dev.primordia.neoforge.civ.TownSavedData.get(server).remove(t.id());
        var rivals = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        for (java.util.UUID city : rivals.atlas(t.id())) dev.primordia.neoforge.civ.rival.RivalCityWorld.forget(server, city);
        rivals.forgetTown(t.id());
        helper.succeed();
    }

    /** /primordia skip tide_pool digs a pool if there is none and makes a Spawnling; skip creature then crawls it ashore. */
    @GameTest(template = "floor", batch = "skip_pool", timeoutTicks = 200)
    public static void skipToTidePoolThenCreature(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.moveTo(helper.absoluteVec(new Vec3(2.5, 1, 2.5)));
        helper.assertTrue(dev.primordia.neoforge.stage.StageSkip.run(p, Stage.TIDE_POOL) == 1, "Tide pool skip runs");
        helper.assertTrue(Stages.isSpawnling(p), "A Spawnling");
        helper.assertTrue(dev.primordia.neoforge.stage.StageSkip.run(p, Stage.CREATURE) == 1, "Creature skip runs");
        helper.assertTrue(Stages.current(p).equals(Stage.CREATURE) && !Stages.isSpawnling(p), "A creature: " + Stages.current(p));
        helper.succeed();
    }

    /**
     * Tribe playtest, Dec 2026: companions brought to the Totem after founding and creatures called out of the chief's
     * Nest join the tribe (so the Totem's members list shows them), the pack sidebar leaves tribe members to the tribe
     * strip, and a Town Chest on tribe land takes food before there is a town.
     */
    @GameTest(template = "floor", batch = "tribe_late_join", timeoutTicks = 200)
    public static void companionsJoinAfterFoundingAndTheChestTakesFood(GameTestHelper helper) {
        ServerPlayer p = player(helper, true);
        NestBlockEntity nest = (NestBlockEntity) helper.getBlockEntity(NEST);
        TotemBlockEntity t = totem(helper, p);
        ownNestsAround(helper, p);
        freeLand(helper);
        Tribe tribe = Tribes.found(p, t, "Late Joiners").orElseThrow();
        var data = TribeSavedData.get(p.server);

        // A companion befriended after founding joins at the next check by the Totem.
        CreatureEntity pet = helper.spawn(Primordia.CREATURE.get(), new BlockPos(5, 1, 2));
        pet.setGenome(Presets.ALL.get("starter").apply(p.getUUID()));
        pet.tame(p);
        helper.assertTrue(dev.primordia.neoforge.hud.HudSync.build(p).pack().size() == 1, "A companion outside the tribe is in the pack sidebar");
        Tribes.lateCompanions(p.server);
        helper.assertTrue(data.get(tribe.id()).orElseThrow().has(pet.getUUID()) && pet.groupOwner().isPresent() && pet.isOwnedBy(p),
                "A companion by the Totem joins the tribe when there is room");
        helper.assertTrue(dev.primordia.neoforge.hud.HudSync.build(p).pack().isEmpty(), "Tribe members are not in the pack sidebar");
        helper.assertTrue(Tribes.tabs(p, data.get(tribe.id()).orElseThrow()).workers().stream().anyMatch(w -> w.id().equals(pet.getUUID()) && !w.kin()),
                "It is on the Totem's members list as a companion");

        // One called out of the chief's storage joins the tribe too.
        CreatureEntity waiting = helper.spawn(Primordia.CREATURE.get(), new BlockPos(2, 1, 5));
        waiting.setGenome(Presets.ALL.get("starter").apply(p.getUUID()));
        waiting.tame(p);
        helper.assertTrue(dev.primordia.neoforge.nest.CreatureStorage.store(p, waiting, false) && dev.primordia.neoforge.nest.CreatureStorage.get(p.server).size(p.getUUID()) == 1, "It goes to storage");
        long companions = data.get(tribe.id()).orElseThrow().members().stream().filter(m -> !m.kin()).count();
        NestBlock.action(p, helper.absolutePos(NEST), dev.primordia.neoforge.network.NestActionPayload.CALL_OUT);
        helper.assertTrue(dev.primordia.neoforge.nest.CreatureStorage.get(p.server).size(p.getUUID()) == 0
                && data.get(tribe.id()).orElseThrow().members().stream().filter(m -> !m.kin()).count() == companions + 1,
                "Called out of storage, it joins the tribe");

        // A Town Chest on the tribe's land feeds the tribe's food store before any town.
        BlockPos at = new BlockPos(2, 1, 3);
        helper.setBlock(at, Primordia.TOWN_CHEST.get().defaultBlockState());
        var chest = (dev.primordia.neoforge.civ.TownChestBlockEntity) helper.getBlockEntity(at);
        int before = data.get(tribe.id()).orElseThrow().food();
        chest.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD, 2));
        chest.setItem(1, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_LOG, 4));
        var panel = dev.primordia.neoforge.civ.TownChests.panel(p, chest);
        helper.assertTrue(panel.tribe() && panel.town().equals("Late Joiners") && panel.goods().size() == 1, "On tribe land its page shows the tribe's food: " + panel);
        helper.runAfterDelay(45, () -> {
            int food = data.get(tribe.id()).orElseThrow().food();
            helper.assertTrue(food > before && chest.getItem(0).isEmpty(), "The bread went into the tribe's store: " + before + " to " + food);
            helper.assertTrue(chest.getItem(1).getCount() == 4, "Materials wait for the town");
            cleanUp(helper, data.get(tribe.id()).orElseThrow());
            helper.succeed();
        });
    }

    /** Puts the player on a migration to a site at their Nest, scent in hand. */
    private static void migrate(GameTestHelper helper, ServerPlayer p) {
        BlockPos site = helper.absolutePos(NEST);
        var dim = helper.getLevel().dimension();
        NestFeatures.set(p, NestFeatures.get(p).withScent(4, dim.location().toString(), site.getX(), site.getZ(), WorldClock.now(p.server), 0));
        p.getInventory().add(Migrations.scentFor(dim, site));
    }

    /** Why the player can't travel from {@link #NEST} to a second Nest of theirs, as the Nests tab says it; "" if they can. */
    private static String travelRefusal(GameTestHelper helper, ServerPlayer p) {
        BlockPos second = new BlockPos(5, 1, 1);
        if (!helper.getBlockState(second).is(Primordia.NEST.get())) helper.setBlock(second, Primordia.NEST.get());
        NestBlockEntity from = (NestBlockEntity) helper.getBlockEntity(NEST), to = (NestBlockEntity) helper.getBlockEntity(second);
        if (!to.isOwner(p)) to.claim(p);
        NestLedger.record(from);
        NestLedger.record(to);
        return NestList.cards(p, from.getBlockPos()).stream().filter(c -> c.at().pos().equals(to.getBlockPos())).findFirst().orElseThrow().travel().refusal();
    }

    private static boolean carriesScent(ServerPlayer p) {
        return p.getInventory().items.stream().anyMatch(Migrations::isScent);
    }

    /** Founding a tribe turns migration off, as its screen says: one still open ends, and Nest travel works again. */
    @GameTest(template = "floor", batch = "tribe_found_migrating")
    public static void foundingEndsAMigration(GameTestHelper helper) {
        ServerPlayer p = player(helper, true);
        migrate(helper, p);
        helper.assertTrue(travelRefusal(helper, p).equals("nest.travel.migrating"), "No travel on a migration: " + travelRefusal(helper, p));
        TotemBlockEntity t = totem(helper, p);
        ownNestsAround(helper, p);
        freeLand(helper);
        Tribe tribe = Tribes.found(p, t, "Settled Tribe").orElseThrow();
        helper.assertFalse(NestFeatures.get(p).migrating(), "Founding ends the migration");
        helper.assertFalse(carriesScent(p), "and takes the scent");
        helper.assertTrue(travelRefusal(helper, p).isEmpty(), "A chief travels: " + travelRefusal(helper, p));
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** A chief saved with a migration still open (up to 0.41.0 founding left it so) is freed by the next check. */
    @GameTest(template = "floor", batch = "tribe_found_stuck")
    public static void aChiefStuckMigratingIsFreed(GameTestHelper helper) {
        ServerPlayer p = player(helper, true);
        TotemBlockEntity t = totem(helper, p);
        ownNestsAround(helper, p);
        freeLand(helper);
        Tribe tribe = Tribes.found(p, t, "Stuck Tribe").orElseThrow();
        migrate(helper, p);
        var nbt = net.minecraft.nbt.NbtOps.INSTANCE;
        NestFeatures.set(p, NestProgress.CODEC.parse(nbt, NestProgress.CODEC.encodeStart(nbt, NestFeatures.get(p)).getOrThrow()).getOrThrow());
        helper.assertTrue(NestFeatures.get(p).migrating() && carriesScent(p), "The old save loads with its migration open");
        helper.assertTrue(travelRefusal(helper, p).isEmpty(), "It doesn't hold a chief back: " + travelRefusal(helper, p));
        helper.assertFalse(Migrations.tryArrive(p, (NestBlockEntity) helper.getBlockEntity(NEST)), "nor can a chief finish it");
        int dna = Evolution.get(p).dna();
        Migrations.check(p);
        helper.assertFalse(NestFeatures.get(p).migrating(), "The next check ends it");
        helper.assertTrue(!carriesScent(p) && Evolution.get(p).dna() == dna, "and takes the scent, with no reward");
        p.getInventory().add(Migrations.scentFor(helper.getLevel().dimension(), helper.absolutePos(NEST)));
        Migrations.check(p);
        helper.assertFalse(carriesScent(p), "A scent left in a chest goes too, once picked up");
        cleanUp(helper, tribe);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tribe_found", timeoutTicks = 200)
    public static void foundingATribe(GameTestHelper helper) {
        ServerPlayer p = player(helper, true);
        NestBlockEntity nest = (NestBlockEntity) helper.getBlockEntity(NEST);
        nest.addFood(50);
        CreatureEntity pet = helper.spawn(Primordia.CREATURE.get(), new BlockPos(5, 1, 2));
        pet.setGenome(Presets.ALL.get("starter").apply(p.getUUID()));
        pet.tame(p);
        helper.assertTrue(Stages.readyToEnter(p) && Stages.current(p).equals(Stage.CREATURE), "Ready, but still a creature");
        TotemBlockEntity t = totem(helper, p);
        int dna = Evolution.get(p).dna();
        ownNestsAround(helper, p);
        freeLand(helper); // other tests' Nests can be left nearby

        helper.assertTrue(Tribes.foundingRefusal(p, t).isEmpty(), "Every rule met: " + Tribes.foundingRefusal(p, t));
        Optional<Tribe> founded = Tribes.found(p, t, "Test Tribe");
        helper.assertTrue(founded.isPresent(), "Founded");
        Tribe tribe = founded.get();
        helper.assertTrue(dev.primordia.neoforge.stage.Transitions.has(p, dev.primordia.neoforge.stage.Transitions.READY), "Finishing the creature stage gives its advancement");
        var lineage = dev.primordia.neoforge.stage.Lineage.rows(p);
        helper.assertTrue(lineage.size() == 2 && lineage.get(0).mark() == dev.primordia.core.lineage.LineageRules.Mark.LANDBORN
                && lineage.get(1).stage().equals(Stage.CREATURE), "A land hatchling is Landborn, then gets its Creature mark: " + lineage);
        helper.assertTrue(dev.primordia.neoforge.stage.Lineage.active(p).filter(m -> m.stage.equals(Stage.CREATURE)).isPresent(),
                "In the Tribe the Creature mark is live");
        helper.assertTrue(dev.primordia.neoforge.stage.Transitions.has(p, dev.primordia.neoforge.stage.Transitions.FOUNDED)
                && dev.primordia.neoforge.stage.Transitions.ringRunning(), "Founding gives its advancement and runs the claim ring");
        dev.primordia.neoforge.stage.Transitions.tribeDone(p);
        helper.assertTrue(p.getInventory().items.stream().anyMatch(s -> s.is(dev.primordia.neoforge.goods.Goods.SPECIES_BANNER_ITEM.get())),
                "Finishing the tribe stage leaves a banner keepsake");
        helper.assertTrue(Evolution.get(p).dna() == dna - TribeRules.FOUNDING_DNA, "300 DNA taken");
        helper.assertTrue(Stages.current(p).equals(Stage.TRIBE) && Tribes.leadsTribe(p), "Now a chief in the tribe stage");
        helper.assertFalse(Stages.allows(p, StageRules.Feature.NEST_RAIDS), "Tribe raids replace Nest raids");
        helper.assertTrue(Stages.allows(p, StageRules.Feature.PACK) && Stages.allows(p, StageRules.Feature.TRIBE_CHIEF), "Keeps the pack, leads the tribe");
        helper.assertTrue(helper.getBlockState(TOTEM).getValue(TotemBlock.CARVED) && helper.getBlockState(TOTEM.above()).getValue(TotemBlock.CARVED), "Totem carved");
        helper.assertTrue(tribe.has(pet.getUUID()) && pet.groupOwner().isPresent(), "The pack joined as companions");
        helper.assertTrue(tribe.food() == 50 && nest.food() == 0, "The Nest's food moved to the Totem: " + tribe.food());
        helper.assertTrue(Claims.ownerAt(p.server, helper.getLevel().dimension(), helper.absolutePos(TOTEM))
                .filter(new Claimant(Claimant.SETTLEMENT, tribe.id())::equals).isPresent(), "The tribe claims its land");
        helper.assertTrue(pet.isOwnedBy(p), "The chief still leads the companion");

        // The first free kin: make the timer due and let the tribe check it.
        var data = TribeSavedData.get(p.server);
        Tribe due = data.get(tribe.id()).orElseThrow();
        data.put(new Tribe(due.id(), due.chief(), due.name(), due.totem(), due.copy(), due.food(), due.members(), due.dens(), due.larders(),
                due.finishedHuts(), due.freeHatched(), helper.getLevel().getGameTime(), due.starvingDays(), due.foundedDay(), due.joinCounter()));
        helper.runAfterDelay(40, () -> {
            Tribe now = data.get(tribe.id()).orElseThrow();
            helper.assertTrue(now.kinCount() == 1 && now.freeHatched() == 1, "One free kin hatched: " + now.kinCount());
            var kinId = now.members().stream().filter(m -> m.kin()).findFirst().orElseThrow().id();
            helper.assertTrue(helper.getLevel().getEntity(kinId) instanceof CreatureEntity kin && kin.groupOwner().isPresent() && kin.isOwnedBy(p),
                    "The kin belongs to the tribe and answers its chief");
            // 0.17 DNA upgrades: kin training and role mastery.
            CreatureEntity kinE = (CreatureEntity) helper.getLevel().getEntity(kinId);
            double before = kinE.getMaxHealth();
            Evolution.set(p, Evolution.get(p).withDna(1000));
            helper.assertTrue(dev.primordia.neoforge.tribe.TribeUpgradeData.trainKin(p), "Kin training bought");
            helper.assertTrue(kinE.getMaxHealth() > before, "Trained kin have more health (" + before + " to " + kinE.getMaxHealth() + ")");
            helper.assertTrue(kinE.training() == 1, "Trained kin wear the first training mark, a crest");
            helper.assertTrue(dev.primordia.neoforge.tribe.TribeUpgradeData.master(p, "hunter"), "Hunter mastery bought");
            helper.assertTrue(Evolution.get(p).dna() == 1000 - 150 - 60, "Both paid in DNA: " + Evolution.get(p).dna());
            helper.assertFalse(dev.primordia.neoforge.tribe.TribeUpgradeData.master(p, "dancer"), "Not a role");
            // 0.39.0 playtest: every job the menu offers mastery for can be mastered.
            int had = Evolution.get(p).dna();
            for (var r : Tribes.tabs(p, now).roles()) {
                Evolution.set(p, Evolution.get(p).withDna(1000));
                if (r.nextMasteryDna() > 0) helper.assertTrue(dev.primordia.neoforge.tribe.TribeUpgradeData.master(p, r.role()), "Mastered from the menu: " + r.role());
            }
            Evolution.set(p, Evolution.get(p).withDna(had));
            helper.assertTrue(Tribes.storeFood(p.server, tribe.id(), 1_000) == TribeRules.BASE_FOOD_CAP - 50, "Food fills to the cap");
            var hud = dev.primordia.neoforge.tribe.TribeHud.build(p);
            helper.assertTrue(hud.shown() && hud.population() == 2 && hud.members().size() == 2, "The HUD strip shows the tribe: " + hud);
            cleanUp(helper, now);
            helper.succeed();
        });
    }

    /** A Creature on the way to the crown isn't moved on with their team's tribe: it waits until they say so. A king goes at once. */
    @GameTest(template = "floor", batch = "team_tribe")
    public static void aTeamsTribeWaitsForTheCrown(GameTestHelper helper) {
        ServerPlayer chief = player(helper, true), mate = player(helper, true), king = player(helper, true);
        dev.primordia.neoforge.team.Teams.roster(chief.server).restore(UUID.randomUUID(), java.util.List.of(chief.getUUID(), mate.getUUID(), king.getUUID()));
        for (ServerPlayer p : java.util.List.of(mate, king)) {
            var d = Evolution.get(p);
            var g = d.goals().withApexDealt();
            g = g.withHunts(g.hunts().withDealt("PLAINS", true));
            Evolution.set(p, d.withGoals(p == king ? g.withHunts(g.hunts().withCrown("KINDRED")) : g));
        }
        TotemBlockEntity totem = totem(helper, chief);
        ownNestsAround(helper, chief);
        freeLand(helper);
        dev.primordia.neoforge.progress.Crowns.join(mate);
        helper.assertTrue(Stages.current(mate).equals(Stage.CREATURE), "No tribe to join yet");
        Tribe tribe = Tribes.found(chief, totem, "Waiting Tribe").orElseThrow();
        for (ServerPlayer p : java.util.List.of(mate, king)) dev.primordia.neoforge.stage.TeamStages.follow(p);
        helper.assertTrue(Stages.current(king).equals(Stage.TRIBE), "A king moves on with the team");
        var page = dev.primordia.neoforge.progress.Crowns.page(mate);
        helper.assertTrue(Stages.current(mate).equals(Stage.CREATURE) && page.atStake() && page.tribe().equals("Waiting Tribe"), "The tribe waits: " + page);
        dev.primordia.neoforge.progress.Crowns.join(mate);
        page = dev.primordia.neoforge.progress.Crowns.page(mate);
        helper.assertTrue(Stages.current(mate).equals(Stage.TRIBE) && !page.open() && page.tribe().isEmpty() && page.done() == 1, "Joined when they said so, and the crown is closed: " + page);
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** A team has one tribe and one town; teammates move through the stages with it, and may found again once alone. */
    @GameTest(template = "floor", batch = "team_tribe")
    public static void aTeamSharesOneTribeAndTown(GameTestHelper helper) {
        ServerPlayer chief = player(helper, true), mate = player(helper, true);
        var server = chief.server;
        var roster = dev.primordia.neoforge.team.Teams.roster(server);
        UUID team = UUID.randomUUID();
        roster.restore(team, java.util.List.of(chief.getUUID(), mate.getUUID()));
        TotemBlockEntity totem = totem(helper, chief);
        ownNestsAround(helper, chief);
        freeLand(helper);
        helper.assertTrue(Tribes.foundingRefusal(mate, totem).isEmpty(), "Before the tribe either may found: " + Tribes.foundingRefusal(mate, totem));
        dev.primordia.neoforge.stage.TeamStages.follow(mate);
        helper.assertTrue(Stages.current(mate).equals(Stage.CREATURE), "No tribe yet, nothing to follow");
        Tribe tribe = Tribes.found(chief, totem, "Team Tribe").orElseThrow();

        helper.assertTrue(Tribes.foundingRefusal(mate, totem).equals(Optional.of(dev.primordia.core.tribe.Founding.Refusal.CLAIM_TAKEN)),
                "A teammate may found their own, but not on the team tribe's land: " + Tribes.foundingRefusal(mate, totem));
        dev.primordia.neoforge.progress.Crowns.join(mate); // they give up the crown for it
        helper.assertTrue(Stages.current(mate).equals(Stage.TRIBE) && !Tribes.leadsTribe(mate), "The teammate is in the Tribe stage, leading nothing");
        helper.assertTrue(Tribes.teamTribe(mate).filter(t -> t.id().equals(tribe.id())).isPresent()
                && !dev.primordia.neoforge.progress.LoopGoals.goals(mate).isEmpty(), "Their goals are the team's tribe's");
        // They read whose goals these are, and their own way: a tribe of their own. The chief reads neither.
        var mateGoals = dev.primordia.neoforge.progress.LoopGoals.goals(mate);
        helper.assertTrue(mateGoals.get(0).text().startsWith("You live in Team Tribe") && mateGoals.get(mateGoals.size() - 1).text().startsWith("Your own way"),
                "The follower is told: " + mateGoals.get(0).text());
        helper.assertTrue(dev.primordia.neoforge.progress.LoopGoals.goals(chief).stream().noneMatch(g -> g.text().startsWith("You live in")), "Not the chief");
        dev.primordia.neoforge.stage.TeamStages.follow(mate);
        helper.assertFalse(Stages.readyToEnter(mate), "The Tribe stage isn't done before the tribe's goal is");

        // The chief's tribe becomes a town: the teammate finishes the stage and enters Civilization too.
        Stages.completeCurrent(chief);
        BlockPos hallAt = helper.absolutePos(TOTEM);
        dev.primordia.neoforge.civ.TownSavedData.get(server).put(new dev.primordia.core.civ.Town(tribe.id(), chief.getUUID(), "Team Town",
                new dev.primordia.core.civ.Town.Hall(tribe.totem().dim(), hallAt.getX() + 1, hallAt.getY(), hallAt.getZ()),
                dev.primordia.core.civ.TownStyle.MERCANTILE, 0, 0));
        dev.primordia.neoforge.stage.TeamStages.follow(mate);
        helper.assertTrue(Stages.current(mate).equals(Stage.CIVILIZATION), "Civilization with the team's town: " + Stages.current(mate));
        helper.assertTrue(dev.primordia.neoforge.civ.Towns.teamTown(mate).isPresent() && dev.primordia.neoforge.civ.Towns.ledBy(mate).isEmpty(), "In the town, not leading it");
        helper.assertTrue(dev.primordia.neoforge.progress.LoopGoals.goals(mate).get(0).text().startsWith("You live in Team Town"), "And in the town");

        // Once the town's Launch Pad stands, a member who finished Civilization moves on to Voyage, whoever placed it.
        dev.primordia.neoforge.stage.TeamStages.follow(chief);
        Stages.completeCurrent(chief);
        helper.assertTrue(Stages.current(chief).equals(Stage.CIVILIZATION), "No pad yet: " + Stages.current(chief));
        var voyage = dev.primordia.neoforge.voyage.Voyage.Data.get(server);
        voyage.setPad(tribe.id(), new dev.primordia.neoforge.voyage.Voyage.Site(tribe.totem().dim(), hallAt.offset(5, 0, 5)));
        dev.primordia.neoforge.stage.TeamStages.follow(chief);
        dev.primordia.neoforge.stage.TeamStages.follow(mate);
        helper.assertTrue(Stages.current(chief).equals(Stage.VOYAGE), "Voyage with the town's pad: " + Stages.current(chief));
        helper.assertTrue(Stages.current(mate).equals(Stage.CIVILIZATION), "Not before Civilization is done: " + Stages.current(mate));
        dev.primordia.neoforge.voyage.Voyage.forTestsForget(server, tribe.id(), java.util.List.of());

        // Alone again, a team of one: they may found their own.
        roster.leave(mate.getUUID());
        helper.assertTrue(Tribes.teamTribe(mate).isEmpty(), "No tribe of their own yet");
        helper.assertTrue(dev.primordia.neoforge.progress.LoopGoals.goals(mate).stream().noneMatch(g -> g.text().isBlank())
                && !dev.primordia.neoforge.progress.LoopGoals.goals(mate).isEmpty(), "And the tracker shows how");
        helper.assertFalse(dev.primordia.neoforge.civ.Towns.readyToFound(mate), "But a town needs a tribe that met its goal");

        // Two chiefs who team up both keep their tribes.
        Tribe other = Tribe.found(UUID.randomUUID(), mate.getUUID(), "Second Tribe", new Tribe.Totem(tribe.totem().dim(), hallAt.getX() + 500, 64, hallAt.getZ()),
                tribe.copy(), 0, 0, 0);
        TribeSavedData.get(server).put(other);
        roster.restore(UUID.randomUUID(), java.util.List.of(chief.getUUID(), mate.getUUID()));
        helper.assertTrue(Tribes.teamTribe(mate).filter(t -> t.id().equals(other.id())).isPresent()
                && Tribes.teamTribe(chief).filter(t -> t.id().equals(tribe.id())).isPresent(), "Each chief still leads their own");

        roster.leave(mate.getUUID());
        roster.leave(chief.getUUID());
        dev.primordia.neoforge.civ.TownSavedData.get(server).remove(tribe.id());
        cleanUp(helper, other);
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** A Totem raised on another Nest far off leaves no hut behind for good: each goes up again there for no food, and the old ones aren't touched. */
    @GameTest(template = "floor", batch = "tribe_moved_far", timeoutTicks = 200)
    public static void hutsOfAMovedTotemGoUpAgain(GameTestHelper helper) {
        ServerPlayer p = player(helper, true);
        var server = p.server;
        ServerLevel level = helper.getLevel();
        ownNestsAround(helper, p);
        freeLand(helper);
        BlockPos old = helper.absolutePos(TOTEM), far = old.offset(160, 0, 0);
        freeLand(helper, far);
        Tribe t = Tribes.found(p, totem(helper, p), "Moving Tribe").orElseThrow();
        var kind = dev.primordia.core.tribe.HutKind.LARDER;
        var works = dev.primordia.neoforge.tribe.TribeWorkData.get(server);
        var board = dev.primordia.neoforge.work.WorkData.get(server).board();
        String dim = level.dimension().location().toString();
        // As many Larders as a tribe may have stand at the old camp.
        java.util.List<UUID> orders = new java.util.ArrayList<>();
        for (int i = 0; i < kind.limit(); i++) {
            var o = new dev.primordia.core.work.WorkOrder(UUID.randomUUID(), dev.primordia.core.ownership.Owner.settlement(t.id()), kind.blueprint(), dim,
                    old.getX() + 3 + 5 * i, old.getY(), old.getZ() + 3, 0, true, 1, dev.primordia.core.work.WorkOrder.Status.DONE, "", 1);
            board.restore(o);
            orders.add(o.id());
            works.put(works.of(t).withHut(new dev.primordia.core.tribe.HutPlan(kind, o.id(), true, false)));
            t = TribeSavedData.get(server).get(t.id()).orElseThrow().withHutFinished(kind);
            TribeSavedData.get(server).put(t);
        }
        CreatureEntity kin = helper.spawn(Primordia.CREATURE.get(), TOTEM.offset(2, 0, 0));
        dev.primordia.neoforge.ownership.Ownership.assign(kin, dev.primordia.core.ownership.Owner.settlement(t.id()));
        t = t.join(kin.getUUID(), dev.primordia.core.tribe.TribeMember.Kind.KIN, Tribes.maxMembers());
        TribeSavedData.get(server).put(t);
        BlockPos byHand = old.offset(3, 0, 3);
        level.setBlockAndUpdate(byHand, net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState());
        UUID id = t.id();
        java.util.function.Supplier<dev.primordia.neoforge.tribe.TribeHuts.HutCard> card = () -> dev.primordia.neoforge.tribe.TribeHuts.cards(server, id).stream()
                .filter(c -> c.hut().equals(kind.id())).findFirst().orElseThrow();
        helper.assertTrue(card.get().built() == kind.limit() && card.get().refusal().isPresent(), "All of them stand: " + card.get());

        // Broken and put back where it stood: nothing is different.
        raise(p, level, old, old);
        helper.assertTrue(card.get().built() == kind.limit(), "Put back, the huts still count: " + card.get());

        raise(p, level, old, far);
        Tribe there = TribeSavedData.get(server).get(id).orElseThrow();
        helper.assertTrue(there.larders() == kind.limit() && there.finishedHuts() == kind.limit() && there.population() == t.population() && there.food() == t.food(), "The record is whole: " + there);
        helper.assertTrue(card.get().built() == 0 && card.get().refusal().isEmpty() && card.get().food() == 0, "None stands here, and each may go up for no food: " + card.get());
        helper.assertTrue(kin.distanceToSqr(far.getCenter()) < 32 * 32, "The kin came along: " + kin.blockPosition());
        helper.assertTrue(Claims.ownerAt(server, level.dimension(), old).isEmpty() && Claims.ownerAt(server, level.dimension(), far).isPresent(), "And the land");
        BlockPos spot = far.offset(4, 0, 4);
        for (BlockPos b : BlockPos.betweenClosed(spot.offset(-1, 0, -1), spot.offset(9, 9, 9))) level.setBlock(b, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
        var order = dev.primordia.neoforge.tribe.TribeHuts.stake(p, new dev.primordia.neoforge.tribe.TribeHuts.Stake(kind.id(), id, 0), spot);
        helper.assertTrue(order.isPresent(), "It goes up at the new camp");
        there = TribeSavedData.get(server).get(id).orElseThrow();
        helper.assertTrue(there.food() == t.food(), "For no food: " + there.food());
        helper.assertTrue(works.of(there).huts().size() == kind.limit(), "In the old one's place, not beside it: " + works.of(there).huts());
        var plan = works.of(there).huts().stream().filter(h -> h.order().equals(order.get().id())).findFirst().orElseThrow();
        helper.assertTrue(plan.repairing() && there.larders() == kind.limit() - 1, "It counts again when it stands, with no second reward");
        dev.primordia.neoforge.tribe.TribeHuts.finish(server, there, plan);
        there = TribeSavedData.get(server).get(id).orElseThrow();
        helper.assertTrue(there.larders() == kind.limit() && card.get().built() == 1, "And it stands: " + card.get());
        helper.assertTrue(level.getBlockState(byHand).is(net.minecraft.world.level.block.Blocks.COBBLESTONE), "Nothing at the old camp was touched");

        // One left in a chunk nobody is near is sent for; one at work close by is not.
        UUID lost = UUID.randomUUID(), near = UUID.randomUUID();
        Tribe more = there.join(lost, dev.primordia.core.tribe.TribeMember.Kind.KIN, 99).join(near, dev.primordia.core.tribe.TribeMember.Kind.KIN, 99);
        var roster = dev.primordia.neoforge.ownership.OwnershipData.get(server).roster();
        for (UUID m : java.util.List.of(lost, near))
            roster.put(new dev.primordia.core.ownership.Roster.Entry<>(m, dev.primordia.core.ownership.Owner.settlement(id), "Kin", dim,
                    far.getX() + (m == lost ? -800 : 40), far.getY(), far.getZ(), dev.primordia.core.ownership.Roster.State.UNLOADED, 0, new net.minecraft.nbt.CompoundTag()));
        helper.assertTrue(dev.primordia.neoforge.tribe.TribeMove.fetch(p, more) == 1 && dev.primordia.neoforge.entity.CompanionRecall.forTestsWaiting() == 1, "The lost one is sent for");
        dev.primordia.neoforge.entity.CompanionRecall.reset();
        roster.remove(lost);
        roster.remove(near);

        // A town's Totem stays on the ground round its Hall, whatever Nest is offered.
        var towns = dev.primordia.neoforge.civ.TownSavedData.get(server);
        level.removeBlock(far.above(), false);
        level.removeBlock(far, false);
        towns.put(new dev.primordia.core.civ.Town(id, p.getUUID(), "Moved Town", new dev.primordia.core.civ.Town.Hall(dim, far.getX(), far.getY(), far.getZ() + 2), dev.primordia.core.civ.TownStyle.values()[0], there.population(), 0));
        BlockPos onNest = helper.absolutePos(NEST.above());
        level.setBlockAndUpdate(onNest, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        helper.assertTrue(placeTotem(p, level, onNest) == null, "Not on a Nest far from its Hall");
        helper.assertTrue(placeTotem(p, level, far) != null, "But back where it stood");
        towns.remove(id);

        for (UUID o : orders) board.get(o).ifPresent(dev.primordia.core.work.WorkOrder::retire);
        order.get().retire();
        kin.discard();
        cleanUp(helper, there);
        helper.succeed();
    }

    /** Move camp: the hut comes down and what was built by hand stays, the stores go in the bag, the kin follow, and the hut is set out again as it stood. */
    @GameTest(template = "floor", batch = "tribe_moves_camp", timeoutTicks = 400)
    public static void aPackedCampIsSetOutAgain(GameTestHelper helper) { packAndMove(helper, false); }

    /** Where something stands on a hut's old place in the camp, it goes to another spot on the ground, and not under it. */
    @GameTest(template = "floor", batch = "tribe_moves_camp_blocked", timeoutTicks = 400)
    public static void aPackedHutFindsAnotherSpot(GameTestHelper helper) { packAndMove(helper, true); }

    private static void packAndMove(GameTestHelper helper, boolean blocked) {
        ServerPlayer p = player(helper, true);
        var server = p.server;
        ServerLevel level = helper.getLevel();
        ownNestsAround(helper, p);
        freeLand(helper);
        BlockPos old = helper.absolutePos(TOTEM), far = old.offset(160, 0, 0);
        freeLand(helper, far);
        TotemBlockEntity totem = totem(helper, p);
        Tribe t = Tribes.found(p, totem, "Packed Tribe").orElseThrow();
        UUID id = t.id();
        var kind = dev.primordia.core.tribe.HutKind.LARDER;
        var bp = dev.primordia.neoforge.tribe.TribeHuts.blueprint(kind).orElseThrow();
        var works = dev.primordia.neoforge.tribe.TribeWorkData.get(server);
        var board = dev.primordia.neoforge.work.WorkData.get(server).board();
        BlockPos off = new BlockPos(11, 0, 0), hutAt = old.offset(off);
        for (BlockPos b : BlockPos.betweenClosed(hutAt.offset(-6, 0, -6), hutAt.offset(10, 9, 10))) level.setBlock(b, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
        dev.primordia.neoforge.work.Building.placeAll(level, bp, hutAt, 0);
        var o = new dev.primordia.core.work.WorkOrder(UUID.randomUUID(), dev.primordia.core.ownership.Owner.settlement(id), kind.blueprint(), level.dimension().location().toString(),
                hutAt.getX(), hutAt.getY(), hutAt.getZ(), 0, true, 1, dev.primordia.core.work.WorkOrder.Status.DONE, "", 1);
        board.restore(o);
        works.put(works.of(t).withHut(new dev.primordia.core.tribe.HutPlan(kind, o.id(), true, false)));
        TribeSavedData.get(server).put(TribeSavedData.get(server).get(id).orElseThrow().withHutFinished(kind));
        var hut = dev.primordia.neoforge.tribe.TribeHuts.hutBlocks(o);
        BlockPos byHand = old.offset(-2, 0, 2);
        level.setBlockAndUpdate(byHand, net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState());
        totem.setItem(3, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_LOG, 7));

        ServerPlayer stranger = TestPlayers.mock(helper);
        helper.assertFalse(dev.primordia.neoforge.tribe.TribeMove.pack(stranger, totem), "Only the chief packs up");
        var before = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(old).inflate(6)); // other tests' litter
        helper.assertTrue(dev.primordia.neoforge.tribe.TribeMove.pack(p, totem), "Packed");
        helper.assertTrue(level.getBlockState(old).isAir() && level.getBlockState(old.above()).isAir(), "The Totem is down");
        helper.assertTrue(hut.stream().allMatch(b -> level.getBlockState(b).isAir()), "So is the hut, but for " + hut.stream().filter(b -> !level.getBlockState(b).isAir()).map(b -> b.subtract(hutAt).toShortString() + " " + level.getBlockState(b)).toList());
        helper.assertTrue(level.getBlockState(byHand).is(net.minecraft.world.level.block.Blocks.COBBLESTONE), "What was built by hand stays: " + level.getBlockState(byHand));
        var spilled = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(old).inflate(6), x -> !before.contains(x));
        helper.assertTrue(spilled.isEmpty(), "Nothing spilled: " + spilled);
        helper.assertTrue(dev.primordia.neoforge.tribe.TribeRoles.order(server, id) == dev.primordia.core.tribe.TribeOrder.RALLY, "The tribe follows its chief");
        int slot = p.getInventory().findSlotMatchingItem(p.getInventory().items.stream().filter(s -> s.is(Primordia.TOTEM_ITEM.get())).findFirst().orElseThrow());
        var bag = p.getInventory().getItem(slot);

        // Not on land another tribe will grow over, Nest or no Nest.
        BlockPos taken = far;
        ownNestsAround(helper, p, far);
        dev.primordia.neoforge.tribe.Rivals.forget(server, id); // its own rivals may have camped just there
        level.setBlockAndUpdate(taken.below(), Primordia.NEST.get().defaultBlockState());
        ((NestBlockEntity) level.getBlockEntity(taken.below())).claim(p);
        for (BlockPos b : BlockPos.betweenClosed(taken, taken.above(3))) level.setBlock(b, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
        Tribe other = Tribe.found(UUID.randomUUID(), UUID.randomUUID(), "Neighbours", new Tribe.Totem(t.totem().dim(), far.getX() + 48, 64, far.getZ()), t.copy(), 0, 0, 0);
        TribeSavedData.get(server).put(other);
        helper.assertTrue(placeTotem(p, level, taken) == null, "Not beside another tribe");
        TribeSavedData.get(server).remove(other.id());
        helper.assertTrue(placeTotem(p, level, taken) != null, "On a Nest of their own, in free land: " + Tribes.moveRefusal(p, level, taken, t) + " " + level.getBlockState(taken.above()));

        // As the item does it: the block, then what it carries, then who placed it.
        level.setBlockAndUpdate(far, Primordia.TOTEM.get().defaultBlockState());
        TotemBlockEntity raised = (TotemBlockEntity) level.getBlockEntity(far);
        raised.applyComponentsFromItemStack(bag);
        BlockPos ground = far.offset(off);
        for (BlockPos b : BlockPos.betweenClosed(ground.offset(-6, 0, -6), ground.offset(10, 9, 10))) level.setBlock(b, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
        for (BlockPos b : BlockPos.betweenClosed(ground.offset(-6, -1, -6), ground.offset(10, -1, 10))) level.setBlock(b, net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState(), 2);
        if (blocked) for (int y = 0; y < 14; y++) level.setBlock(ground.above(y), net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState(), 2);
        Primordia.TOTEM.get().setPlacedBy(level, far, level.getBlockState(far), p, bag);
        helper.assertTrue(raised.getItem(3).is(net.minecraft.world.item.Items.OAK_LOG) && raised.getItem(3).getCount() == 7, "The stores came in the bag");
        helper.assertFalse(dev.primordia.neoforge.tribe.TribeMove.underway(server, id), "Settled");
        helper.succeedWhen(() -> {
            var plans = works.of(TribeSavedData.get(server).get(id).orElseThrow()).huts();
            helper.assertTrue(plans.size() == 1 && !plans.get(0).order().equals(o.id()), "The hut is set out again: " + plans + ", at its place " + dev.primordia.neoforge.tribe.TribeHuts.trouble(level, bp, ground, 0, c -> Claims.ownerAt(server, level.dimension(), c).isPresent())
                    + ", others " + dev.primordia.neoforge.tribe.TribeHuts.suggestions(level, far, bp, 0, java.util.List.of()));
            var again = board.get(plans.get(0).order()).orElseThrow();
            BlockPos stands = new BlockPos(again.x(), again.y(), again.z());
            helper.assertTrue(plans.get(0).repairing() && (blocked ? !stands.equals(ground) && Math.abs(stands.getY() - ground.getY()) <= 1 : stands.equals(ground)), "For free, " + (blocked ? "elsewhere on the ground" : "where it stood from the Totem") + ": " + stands + ", its place was " + ground);
            if (blocked) for (int y = 0; y < 14; y++) level.setBlock(ground.above(y), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
            again.retire();
            level.removeBlock(far.above(), false);
            level.removeBlock(far, false);
            for (BlockPos b : BlockPos.betweenClosed(far.offset(-8, -1, -8), far.offset(8, -1, 8))) level.setBlock(b, net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState(), 2);
            for (BlockPos b : BlockPos.betweenClosed(far.offset(-8, 0, -8), far.offset(8, 4, 8))) level.setBlock(b, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2); // its fire too
            level.removeBlock(byHand, false);
            cleanUp(helper, TribeSavedData.get(server).get(id).orElseThrow());
        });
    }

    /** Breaks the Totem at {@code from} and has the chief raise it at {@code to}. */
    private static void raise(ServerPlayer p, ServerLevel level, BlockPos from, BlockPos to) {
        level.removeBlock(from.above(), false);
        level.removeBlock(from, false);
        level.setBlockAndUpdate(to, Primordia.TOTEM.get().defaultBlockState());
        Primordia.TOTEM.get().setPlacedBy(level, to, level.getBlockState(to), p, new net.minecraft.world.item.ItemStack(Primordia.TOTEM_ITEM.get()));
    }

    /** Totems stand only on the home planet, and a chief's old Totem counts whatever world it stands in. */
    @GameTest(template = "floor", batch = "team_tribe_worlds")
    public static void totemsStandOnlyOnTheHomePlanet(GameTestHelper helper) {
        ServerPlayer p = player(helper, true);
        var server = p.server;
        ServerLevel home = helper.getLevel(), nether = server.getLevel(net.minecraft.world.level.Level.NETHER);
        helper.assertTrue(((NestBlockEntity) helper.getBlockEntity(NEST)).isOwner(p), "Their own Nest");
        BlockPos onNest = helper.absolutePos(NEST.above()), far = new BlockPos(8, 100, 8);
        // The old Totem stands in the Nether (from before the rule).
        nether.setBlockAndUpdate(far, Primordia.TOTEM.get().defaultBlockState());
        Tribe t = Tribe.found(UUID.randomUUID(), p.getUUID(), "Far Tribe", new Tribe.Totem("minecraft:the_nether", 8, 100, 8),
                new dev.primordia.core.tribe.ChiefCopy(null, dev.primordia.core.progress.Diet.OMNIVORE, java.util.Set.of(), dev.primordia.core.progress.StageGoals.Style.KINDRED), 0, 0, 0);
        TribeSavedData.get(server).put(t);
        ((TotemBlockEntity) nether.getBlockEntity(far)).setTribe(t.id());

        helper.assertTrue(placeTotem(p, home, onNest) == null, "The old Totem still stands, in another world");
        nether.removeBlock(far, false);
        helper.assertTrue(placeTotem(p, nether, far) == null, "Not in the Nether, even near the old spot");
        ownNestsAround(helper, p);
        freeLand(helper); // moved there, it needs the room a new tribe does
        TribeSavedData.get(server).put(t);
        helper.assertTrue(placeTotem(p, home, onNest) != null, "Home on their own Nest, once the old one is gone");
        TribeSavedData.get(server).remove(t.id());
        helper.succeed();
    }

    private static net.minecraft.world.level.block.state.BlockState placeTotem(ServerPlayer p, ServerLevel level, BlockPos at) {
        var hit = new net.minecraft.world.phys.BlockHitResult(at.getCenter(), net.minecraft.core.Direction.UP, at, false);
        return Primordia.TOTEM.get().getStateForPlacement(new net.minecraft.world.item.context.BlockPlaceContext(level, p,
                net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(Primordia.TOTEM_ITEM.get()), hit));
    }

    @GameTest(template = "floor", batch = "tribe")
    public static void foundingNeedsTheGate(GameTestHelper helper) {
        ServerPlayer p = player(helper, false);
        Evolution.set(p, Evolution.get(p).withDna(1_000));
        TotemBlockEntity t = totem(helper, p);
        helper.assertTrue(Tribes.found(p, t, null).isEmpty(), "Refused before the creature stage is done");
        helper.assertTrue(Evolution.get(p).dna() == 1_000 && !Tribes.leadsTribe(p), "Nothing taken");
        helper.assertFalse(helper.getBlockState(TOTEM).getValue(TotemBlock.CARVED), "Still uncarved");
        helper.assertTrue(Stages.current(p).equals(Stage.CREATURE), "Still a creature");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tribe")
    public static void foundingNeedsDna(GameTestHelper helper) {
        ServerPlayer p = player(helper, true);
        Evolution.set(p, Evolution.get(p).withDna(TribeRules.FOUNDING_DNA - 1));
        TotemBlockEntity t = totem(helper, p);
        helper.assertTrue(Tribes.found(p, t, null).isEmpty() && !Tribes.leadsTribe(p), "Refused without 300 DNA");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tribe_dusk", timeoutTicks = 100)
    public static void tribesEatAtDusk(GameTestHelper helper) {
        ServerPlayer p = player(helper, true);
        TotemBlockEntity t = totem(helper, p);
        ownNestsAround(helper, p);
        freeLand(helper);
        helper.assertTrue(Tribes.foundingRefusal(p, t).isEmpty(), "Every rule met: " + Tribes.foundingRefusal(p, t));
        Tribe tribe = Tribes.found(p, t, null).orElseThrow();
        var server = p.server;
        Tribes.storeFood(server, tribe.id(), 100);
        CreatureEntity a = helper.spawn(Primordia.CREATURE.get(), new BlockPos(5, 1, 2));
        a.setGenome(Presets.ALL.get("starter").apply(p.getUUID()));
        var data = TribeSavedData.get(server);
        data.put(data.get(tribe.id()).orElseThrow().join(a.getUUID(), dev.primordia.core.tribe.TribeMember.Kind.KIN, TribeRules.MAX_MEMBERS));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new dev.primordia.api.event.WorldClockEvent.NightFell(server, 1));
        Tribe after = data.get(tribe.id()).orElseThrow();
        helper.assertTrue(after.food() == 100 - TribeRules.UPKEEP_PER_MEMBER, "One member ate 6 at dusk: " + after.food());
        a.kill();
        Tribe gone = data.get(tribe.id()).orElseThrow();
        helper.assertTrue(!gone.has(a.getUUID()) && gone.population() == 0, "A member that dies leaves the record");
        cleanUp(helper, gone);
        helper.succeed();
    }

    /** 0.25.9: a Miner's goal can tick once more after its trip ends and its rock face is cleared; 0.25.8 crashed there. */
    @GameTest(template = "floor", batch = "tribe_miner", timeoutTicks = 100)
    public static void minerWithNoRockFaceDoesNotCrash(GameTestHelper helper) {
        ServerPlayer p = player(helper, true);
        TotemBlockEntity t = totem(helper, p);
        ownNestsAround(helper, p);
        freeLand(helper);
        Tribe tribe = Tribes.found(p, t, null).orElseThrow();
        var data = TribeSavedData.get(p.server);
        CreatureEntity m = helper.spawn(Primordia.CREATURE.get(), new BlockPos(5, 1, 2));
        m.setGenome(Presets.ALL.get("starter").apply(p.getUUID()));
        data.put(data.get(tribe.id()).orElseThrow().join(m.getUUID(), dev.primordia.core.tribe.TribeMember.Kind.KIN, TribeRules.MAX_MEMBERS)
                .withRole(m.getUUID(), dev.primordia.core.job.JobCatalogue.MINER));
        m.setGroupOwner(dev.primordia.core.ownership.Owner.settlement(tribe.id()));
        var goal = new dev.primordia.neoforge.tribe.TownJobs.MineGoal(m);
        for (int i = 0; i < 3; i++) goal.tick(); // no face and no load: what follows a delivered trip
        helper.assertFalse(goal.canContinueToUse(), "With no face the goal stops and looks again");
        m.discard();
        cleanUp(helper, data.get(tribe.id()).orElseThrow());
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tribe_hatch", timeoutTicks = 100)
    public static void foundingFromTheScreenThenHatchingAndRenaming(GameTestHelper helper) {
        ServerPlayer p = player(helper, true);
        TotemBlockEntity t = totem(helper, p);
        ownNestsAround(helper, p);
        freeLand(helper);
        BlockPos at = helper.absolutePos(TOTEM);
        CreatureEntity pack = helper.spawn(Primordia.CREATURE.get(), new BlockPos(6, 1, 6));
        pack.setGenome(Presets.ALL.get("starter").apply(p.getUUID()));
        pack.tame(p);
        CreatureEntity wild = helper.spawn(Primordia.CREATURE.get(), new BlockPos(6, 1, 2));
        wild.setGenome(Presets.ALL.get("starter").apply(p.getUUID()));
        java.util.List<Integer> would = Tribes.joining(p, helper.getLevel(), at);
        helper.assertTrue(would.contains(pack.getId()) && !would.contains(wild.getId()), "The screen shows the creatures that would join, and no wild ones: " + would);
        Tribes.action(p, at, dev.primordia.neoforge.network.TotemActionPayload.FOUND, "Mossback\u00a7c Tribe");
        Tribe tribe = Tribes.ledBy(p).orElseThrow();
        helper.assertTrue(tribe.find(pack.getUUID()).isPresent(), "And they did");
        BlockPos fire = dev.primordia.neoforge.tribe.TribeLife.fire(helper.getLevel(), tribe);
        var burns = helper.getLevel().getBlockState(fire);
        helper.assertTrue(burns.getBlock() instanceof net.minecraft.world.level.block.CampfireBlock && burns.getValue(net.minecraft.world.level.block.CampfireBlock.LIT) && fire.closerThan(at, 5),
                "Its first fire burns by the Totem: " + burns + " at " + fire);
        helper.assertTrue(dev.primordia.neoforge.tribe.TribeView.build(p).looks().stream().anyMatch(l -> l.totem().equals(at) && l.name().equals(tribe.name())), "Everybody near is told the name the Totem bears");
        pack.discard();
        wild.discard();
        helper.assertTrue(tribe.name().equals("Mossbackc Tribe"), "Formatting codes are dropped from typed names: " + tribe.name());
        var data = TribeSavedData.get(p.server);
        data.put(new Tribe(tribe.id(), tribe.chief(), tribe.name(), tribe.totem(), tribe.copy(), 0, tribe.members(), 0, 0, 0,
                TribeRules.FREE_KIN, Long.MAX_VALUE, 0, 0, tribe.joinCounter()));
        Evolution.set(p, Evolution.get(p).withDna(TribeRules.HATCH_DNA));
        helper.assertFalse(Tribes.hatchPaid(p, tribe.id()), "No food, no hatch");
        Tribes.storeFood(p.server, tribe.id(), TribeRules.HATCH_FOOD);
        Tribes.action(p, at, dev.primordia.neoforge.network.TotemActionPayload.HATCH, "");
        Tribe after = data.get(tribe.id()).orElseThrow();
        helper.assertTrue(after.kinCount() == 1 && after.food() == 0 && Evolution.get(p).dna() == 0, "A paid hatch took food and DNA");
        Tribes.action(p, at, dev.primordia.neoforge.network.TotemActionPayload.RENAME, "Reedfolk");
        helper.assertTrue(data.get(tribe.id()).orElseThrow().name().equals("Reedfolk"), "The chief renamed the tribe");
        // In the world: an egg used on the Totem hatches kin at the button's price, and stays in hand.
        Tribes.storeFood(p.server, tribe.id(), TribeRules.HATCH_FOOD);
        Evolution.set(p, Evolution.get(p).withDna(TribeRules.HATCH_DNA));
        var egg = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.EGG);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, egg);
        helper.getLevel().getBlockState(at).useItemOn(egg, helper.getLevel(), p, net.minecraft.world.InteractionHand.MAIN_HAND,
                new net.minecraft.world.phys.BlockHitResult(at.getCenter(), net.minecraft.core.Direction.NORTH, at, false));
        Tribe egged = data.get(tribe.id()).orElseThrow();
        helper.assertTrue(egged.kinCount() == 2 && egged.food() == 0 && Evolution.get(p).dna() == 0 && egg.getCount() == 1,
                "The egg hatched kin for food and DNA, and is still there: " + egged.kinCount() + " kin, " + egged.food() + " food");
        // A crafted Hut Stake picks its hut in hand, with the food to plan one.
        Tribes.storeFood(p.server, tribe.id(), 200);
        var stake = new net.minecraft.world.item.ItemStack(dev.primordia.neoforge.tribe.TribeHuts.HUT_STAKE.get());
        helper.assertTrue(dev.primordia.neoforge.tribe.HutStakeItem.pick(p, stake, null) && stake.get(dev.primordia.neoforge.tribe.TribeHuts.STAKE.get()) != null,
                "The blank stake is now for a hut");
        var first = stake.get(dev.primordia.neoforge.tribe.TribeHuts.STAKE.get());
        helper.assertTrue(first.tribe().equals(tribe.id()) && !first.paid(), "Of this tribe, and paid for when staked");
        dev.primordia.neoforge.tribe.HutStakeItem.pick(p, stake, first);
        helper.assertTrue(!stake.get(dev.primordia.neoforge.tribe.TribeHuts.STAKE.get()).hut().equals(first.hut()), "Sneak-use at the sky picks another");
        cleanUp(helper, data.get(tribe.id()).orElseThrow());
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tribe_hatch", timeoutTicks = 100)
    public static void kinHatchedAfterEvolvingWearTheNewBody(GameTestHelper helper) {
        ServerPlayer p = player(helper, true);
        TotemBlockEntity t = totem(helper, p);
        ownNestsAround(helper, p);
        freeLand(helper);
        Tribe tribe = Tribes.found(p, t, null).orElseThrow();
        var data = TribeSavedData.get(p.server);
        // The chief evolves after founding (playtest: kin kept hatching in the old body).
        dev.primordia.core.genome.Genome evolved = Presets.ALL.get("hexapod").apply(p.getUUID());
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(evolved));
        helper.assertFalse(evolved.equals(data.get(tribe.id()).orElseThrow().copy().body()), "The copy still holds the founding body");
        Tribe now = data.get(tribe.id()).orElseThrow();
        data.put(new Tribe(now.id(), now.chief(), now.name(), now.totem(), now.copy(), 0, now.members(), 0, 0, 0,
                TribeRules.FREE_KIN, Long.MAX_VALUE, 0, 0, now.joinCounter()));
        Tribes.storeFood(p.server, tribe.id(), TribeRules.HATCH_FOOD);
        Evolution.set(p, Evolution.get(p).withDna(TribeRules.HATCH_DNA));
        helper.assertTrue(Tribes.hatchPaid(p, tribe.id()), "The paid hatch went through");
        Tribe after = data.get(tribe.id()).orElseThrow();
        helper.assertTrue(evolved.equals(after.copy().body()), "The tribe's copy took the chief's new body");
        boolean kinWearsIt = false;
        for (var m : after.members())
            if (p.serverLevel().getEntity(m.id()) instanceof CreatureEntity c && c.genome().filter(evolved::equals).isPresent()) kinWearsIt = true;
        helper.assertTrue(kinWearsIt, "The new kin hatched in the chief's current body");
        for (var m : after.members())
            if (p.serverLevel().getEntity(m.id()) instanceof CreatureEntity c)
                helper.assertTrue(c.growth() == 0f && c.getAgeScale() < 0.5f, "A paid kin hatches hatchling-sized: " + c.getAgeScale());
        helper.assertTrue(after.members().stream().anyMatch(m -> p.serverLevel().getEntity(m.id()) instanceof CreatureEntity c
                && c.getAge() == -TribeRules.PAID_KIN_GROWTH_TICKS), "A paid kin grows up in a quarter of a day");
        // The first free kin grow up in a minute but still hatch small (playtest: they came out adult-sized).
        CreatureEntity quick = helper.spawn(Primordia.CREATURE.get(), new BlockPos(5, 1, 2));
        quick.setGenome(evolved);
        quick.hatchYoung(TribeRules.FREE_KIN_GROWTH_TICKS);
        helper.assertTrue(quick.growth() == 0f && quick.getAgeScale() < 0.5f, "A free kin hatches hatchling-sized: " + quick.getAgeScale());
        quick.setAge(-TribeRules.FREE_KIN_GROWTH_TICKS / 2);
        helper.assertTrue(Math.abs(quick.growth() - 0.5f) < 0.01f, "Half its minute in, it is half grown: " + quick.growth());
        quick.discard();
        cleanUp(helper, after);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tribe_stores", timeoutTicks = 200)
    public static void hoppersFeedTheTotem(GameTestHelper helper) {
        ServerPlayer p = player(helper, true);
        TotemBlockEntity t = totem(helper, p);
        ownNestsAround(helper, p);
        freeLand(helper);
        Tribe tribe = Tribes.found(p, t, null).orElseThrow();
        // A hopper on top of the Totem's upper half, holding bread and planks.
        helper.setBlock(TOTEM.above(2), Blocks.HOPPER);
        var hopper = (net.minecraft.world.level.block.entity.HopperBlockEntity) helper.getBlockEntity(TOTEM.above(2));
        hopper.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD, 2));
        hopper.setItem(1, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_PLANKS, 3));
        helper.runAfterDelay(120, () -> {
            Tribe now = TribeSavedData.get(p.server).get(tribe.id()).orElseThrow();
            helper.assertTrue(now.food() == tribe.food() + 12, "Two bread (6 each) went into the tribe's food: " + now.food());
            int planks = 0;
            for (int i = 0; i < t.getContainerSize(); i++)
                if (t.getItem(i).is(net.minecraft.world.item.Items.OAK_PLANKS)) planks += t.getItem(i).getCount();
            helper.assertTrue(planks == 3, "Planks went into the stores: " + planks);
            cleanUp(helper, now);
            helper.succeed();
        });
    }

    /** A food farm can't feed a tribe on its own: the Totem takes a day's upkeep per member, the rest waits in its store. */
    @GameTest(template = "floor", batch = "tribe_intake", timeoutTicks = 200)
    public static void totemTakesADailyIntakeOfFarmFood(GameTestHelper helper) {
        ServerPlayer p = player(helper, true);
        TotemBlockEntity t = totem(helper, p);
        // The record alone: this test is about the Totem's store, not founding's land checks.
        BlockPos at = helper.absolutePos(TOTEM);
        Tribe tribe = Tribe.found(java.util.UUID.randomUUID(), p.getUUID(), "Intake Tribe",
                new Tribe.Totem(helper.getLevel().dimension().location().toString(), at.getX(), at.getY(), at.getZ()),
                new dev.primordia.core.tribe.ChiefCopy(null, dev.primordia.core.progress.Diet.OMNIVORE, java.util.Set.of(),
                        dev.primordia.core.progress.StageGoals.Style.KINDRED), 0, 0, 0);
        TribeSavedData.get(p.server).put(tribe);
        t.setTribe(tribe.id());
        int cap = TribeRules.dailyIntakeCap(tribe.population());
        t.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD, 64));
        helper.runAfterDelay(100, () -> {
            Tribe now = TribeSavedData.get(p.server).get(tribe.id()).orElseThrow();
            int taken = now.food() - tribe.food();
            helper.assertTrue(taken <= cap && taken > cap - 6, "The Totem took one day's intake (" + cap + "): " + taken);
            helper.assertTrue(t.getItem(0).getCount() == 64 - taken / 6, "The rest of the bread waits in the store: " + t.getItem(0).getCount());
            helper.assertTrue(Tribes.intakeRoom(p.server, tribe.id()) < 6, "No room left today");
            helper.assertTrue(Tribes.storeFood(p.server, tribe.id(), 10) == 10, "Members' gathering is not capped");
            cleanUp(helper, now);
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "tribe_disband", timeoutTicks = 100)
    public static void disbandingLeavesARuinAndAllowsANewTribe(GameTestHelper helper) {
        ServerPlayer p = player(helper, true);
        CreatureEntity pet = helper.spawn(Primordia.CREATURE.get(), new BlockPos(5, 1, 2));
        pet.setGenome(Presets.ALL.get("starter").apply(p.getUUID()));
        pet.tame(p);
        TotemBlockEntity t = totem(helper, p);
        ownNestsAround(helper, p);
        freeLand(helper);
        Tribe tribe = Tribes.found(p, t, "Short Lived").orElseThrow();
        helper.assertTrue(tribe.has(pet.getUUID()), "The pet joined");
        Evolution.set(p, Evolution.get(p).withDna(TribeRules.FOUNDING_DNA + 10));

        // Minecraft's hunger sets the food's worth: a steak feeds a tribe far more than rotten flesh.
        int steak = Tribes.foodValue(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COOKED_BEEF));
        int flesh = Tribes.foodValue(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ROTTEN_FLESH));
        helper.assertTrue(steak == 10 && flesh == 1, "Steak 10, rotten flesh 1: " + steak + ", " + flesh);

        Tribes.action(p, helper.absolutePos(TOTEM), dev.primordia.neoforge.network.TotemActionPayload.DISBAND, "");
        helper.assertTrue(TribeSavedData.get(p.server).get(tribe.id()).isEmpty() && !Tribes.leadsTribe(p), "The tribe is gone");
        helper.assertTrue(pet.groupOwner().isEmpty() && pet.isOwnedBy(p), "The companion went back to the chief's pack");
        helper.assertFalse(helper.getBlockState(TOTEM).getValue(TotemBlock.CARVED), "The Totem stands, uncarved, as a ruin");
        helper.assertTrue(Claims.ownerAt(p.server, helper.getLevel().dimension(), helper.absolutePos(TOTEM)).isEmpty(), "Its land is free");
        helper.assertTrue(Stages.current(p).equals(Stage.TRIBE), "The stage stays");
        helper.assertTrue(Stages.allows(p, StageRules.Feature.NEST_RAIDS), "Without a tribe, Nest raids are back");
        helper.assertTrue(Tribes.foundingRefusal(p, t).isEmpty(), "The old chief may found again at the ruin: " + Tribes.foundingRefusal(p, t));
        Tribe again = Tribes.found(p, t, "Second Try").orElseThrow();
        helper.assertTrue(Tribes.leadsTribe(p) && !again.id().equals(tribe.id()), "A new tribe");
        cleanUp(helper, again);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tribe_tabs", timeoutTicks = 100)
    public static void totemTabsShowRolesHutsAndRivals(GameTestHelper helper) {
        ServerPlayer p = player(helper, true);
        TotemBlockEntity t = totem(helper, p);
        ownNestsAround(helper, p);
        freeLand(helper);
        Tribe tribe = Tribes.found(p, t, "Tab Tribe").orElseThrow();
        var tabs = Tribes.tabs(p, tribe);
        helper.assertTrue(tabs.command() && tabs.order().equals("work"), "The chief commands; the order is work");
        helper.assertTrue(tabs.roles().size() == dev.primordia.core.job.JobCatalogue.tribe(dev.primordia.core.job.JobCatalogue.BUILTIN.values()).stream()
                .filter(d -> !d.unlock().equals("town")).count(), "One row per job, town jobs hidden: " + tabs.roles());
        helper.assertTrue(tabs.huts().size() == dev.primordia.core.tribe.HutKind.PLANNED.size() && tabs.huts().stream().anyMatch(h -> h.hut().equals("armoury")) && tabs.huts().stream().noneMatch(h -> h.hut().startsWith("rack_") || h.hut().startsWith("stand_")) && tabs.huts().stream().anyMatch(h -> h.hut().equals("den")) && tabs.huts().stream().anyMatch(h -> h.hut().equals("drum_circle")), "Den, Larder, Watch Post, Mender's Hut, Drum Circle and the Armoury, no racks: " + tabs.huts().size());
        String role = tabs.roles().stream().filter(r -> r.unlocked()).findFirst().orElseThrow().role();
        Tribes.action(p, helper.absolutePos(TOTEM), dev.primordia.neoforge.network.TotemActionPayload.ROLE, role + ":2");
        helper.assertTrue(Tribes.tabs(p, tribe).roles().stream().anyMatch(r -> r.role().equals(role) && r.target() == 2), "The + button sets the target");
        // Job system step 3: the Jobs tab rows come in job order with icons and the lock; members come with what they do.
        var jobs = Tribes.tabs(p, tribe);
        helper.assertTrue(jobs.auto() && jobs.roles().stream().anyMatch(r -> r.role().equals(role) && r.locked())
                && jobs.roles().stream().allMatch(r -> !r.icon().isEmpty()), "The set count is locked under Auto: " + jobs.roles());
        helper.assertTrue(jobs.roles().get(0).role().equals(dev.primordia.core.sim.Roles.GATHERER), "Gatherers head the job order");
        helper.assertTrue(jobs.workers().size() == tribe.members().size()
                && jobs.workers().stream().filter(w -> w.here()).allMatch(w -> w.skills().size() == jobs.roles().size()),
                "One worker per member, with a skill per job: " + jobs.workers());
        Tribes.action(p, helper.absolutePos(TOTEM), dev.primordia.neoforge.network.TotemActionPayload.UNLOCK_JOB, role);
        helper.assertTrue(Tribes.tabs(p, tribe).roles().stream().noneMatch(r -> r.locked()), "The lock hands the count back");
        Tribes.action(p, helper.absolutePos(TOTEM), dev.primordia.neoforge.network.TotemActionPayload.AUTO, "off");
        helper.assertTrue(!Tribes.tabs(p, tribe).auto(), "Auto switches off");
        if (!tribe.members().isEmpty()) {
            var first = tribe.members().get(0).id();
            Tribes.action(p, helper.absolutePos(TOTEM), dev.primordia.neoforge.network.TotemActionPayload.PIN, first + "|" + dev.primordia.core.sim.Roles.BUILDER);
            helper.assertTrue(Tribes.tabs(p, tribe).workers().stream().anyMatch(w -> w.id().equals(first) && w.pinned()), "A member is pinned from the screen");
            if (helper.getLevel().getEntity(first) instanceof dev.primordia.neoforge.entity.CreatureEntity c) {
                var wheel = dev.primordia.neoforge.job.JobWheel.wheel(p, c).orElseThrow();
                helper.assertTrue(wheel.pinned() && wheel.options().stream().anyMatch(o -> o.job().equals(dev.primordia.core.sim.Roles.GATHERER) && o.skill() > 0),
                        "The whistle wheel lists jobs with skills: " + wheel);
                helper.assertTrue(dev.primordia.neoforge.job.JobWheel.pick(p, c.getId(), ""), "Unpin from the wheel");
                helper.assertTrue(Tribes.tabs(p, tribe).workers().stream().noneMatch(w -> w.pinned()), "Unpinned");
                var look = dev.primordia.neoforge.network.LookQueryPayload.answer(p, c.getId()).orElseThrow();
                helper.assertTrue(look.tribe().equals(tribe.name()), "The look card names the tribe");
            }
        }
        helper.assertTrue(dev.primordia.neoforge.tribe.TribeHud.build(p).raid().isEmpty(), "No raid banner without a raid");
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** The Totem's screen is the camp itself: it is told where the fire, the huts and the rivals are, and stakes a hut from the picture. */
    @GameTest(template = "floor", batch = "tribe_tabs", timeoutTicks = 100)
    public static void totemHutsAreStakedFromThePicture(GameTestHelper helper) {
        ServerPlayer p = player(helper, true);
        TotemBlockEntity t = totem(helper, p);
        ownNestsAround(helper, p);
        freeLand(helper);
        Tribe tribe = Tribes.found(p, t, "Picture Tribe").orElseThrow();
        Tribes.storeFood(p.server, tribe.id(), 200);
        var scene = Tribes.scene(p, helper.getLevel(), tribe);
        helper.assertTrue(scene.huts().isEmpty() && scene.rivals().size() == Tribes.tabs(p, tribe).rivals().size(), "No huts yet, and one place for each rival: " + scene);
        helper.assertTrue(!Tribes.buildHut(p, tribe.id(), "den#0#0") && !Tribes.buildHut(p, tribe.id(), "den#0#x#0#0#0") && !Tribes.buildHut(p, tribe.id(), "palace#0#0#0#0#0"), "Nonsense is refused");
        BlockPos totem = helper.absolutePos(TOTEM), away = totem.offset(200, 0, 0);
        helper.assertTrue(!Tribes.buildHut(p, tribe.id(), "den#0#0#" + away.getX() + "#" + away.getY() + "#" + away.getZ()), "Not out of sight");
        var spots = dev.primordia.neoforge.tribe.TribeHuts.suggestions(helper.getLevel(), new dev.primordia.neoforge.tribe.TribeHuts.Stake("armoury", tribe.id(), 0, 0));
        if (!spots.isEmpty()) {
            BlockPos at = spots.get(0);
            // Pointing at the ground there puts its middle there; at something built, it stays on the ground below and says so.
            var level = helper.getLevel();
            var bp = new dev.primordia.neoforge.tribe.TribeHuts.Stake("armoury", tribe.id(), 0, 0).blueprint().orElseThrow();
            java.util.function.Predicate<BlockPos> land = c -> true;
            for (int turns = 0; turns < 8; turns++) {
                BlockPos put = dev.primordia.neoforge.tribe.TribeHuts.under(level, bp, at.below(), turns);
                var box = net.minecraft.world.level.levelgen.structure.BoundingBox.encapsulatingPositions(dev.primordia.neoforge.tribe.TribeHuts.footprint(bp, put, turns)).orElseThrow();
                helper.assertTrue(Math.abs(box.minX() + box.maxX() - 2 * at.getX()) <= 1 && Math.abs(box.minZ() + box.maxZ() - 2 * at.getZ()) <= 1, "The hut's middle is over the block, turned " + turns + ": " + box + " at " + at);
            }
            BlockPos cell = dev.primordia.neoforge.tribe.TribeHuts.footprint(bp, at, 0).get(0);
            var was = level.getBlockState(cell);
            level.setBlock(cell, net.minecraft.world.level.block.Blocks.BRICKS.defaultBlockState(), 2);
            helper.assertTrue(dev.primordia.neoforge.tribe.TribeHuts.trouble(level, bp, at, 0, land).equals(java.util.Optional.of(dev.primordia.neoforge.tribe.TribeHuts.Trouble.BUILT)), "Bricks are in the way");
            helper.assertTrue(!Tribes.buildHut(p, tribe.id(), "armoury#0#0#" + at.getX() + "#" + at.getY() + "#" + at.getZ()), "The server says no to it too");
            level.setBlock(cell, was, 2);
            helper.assertTrue(dev.primordia.neoforge.tribe.TribeHuts.trouble(level, bp, at, 0, c -> false).equals(java.util.Optional.of(dev.primordia.neoforge.tribe.TribeHuts.Trouble.OUTSIDE)), "Off the land");
            helper.assertTrue(dev.primordia.neoforge.tribe.TribeHuts.trouble(level, bp, at.above(9), 0, land).equals(java.util.Optional.of(dev.primordia.neoforge.tribe.TribeHuts.Trouble.STEEP)), "Nothing under it");
            helper.assertTrue(dev.primordia.neoforge.tribe.TribeHuts.trouble(level, bp, at, 0, land).isEmpty(), "It fits");
            Tribes.action(p, totem, dev.primordia.neoforge.network.TotemActionPayload.BUILD_HUT, "armoury#0#0#" + at.getX() + "#" + at.getY() + "#" + at.getZ());
            helper.assertTrue(dev.primordia.neoforge.tribe.TribeHuts.progress(p.server, tribe.id()).isPresent(), "The builders have it to build");
        }
        cleanUp(helper, tribe);
        helper.succeed();
    }
}
