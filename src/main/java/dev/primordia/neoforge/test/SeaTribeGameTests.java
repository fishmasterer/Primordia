package dev.primordia.neoforge.test;

import dev.primordia.core.claim.Claimant;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.ChiefCopy;
import dev.primordia.core.tribe.Founding;
import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.tribe.ReefHut;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.core.work.Blueprint;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.tribe.CampGround;
import dev.primordia.neoforge.tribe.LowTribes;
import dev.primordia.neoforge.tribe.RivalRaids;
import dev.primordia.neoforge.tribe.SeaCamp;
import dev.primordia.neoforge.tribe.TotemBlock;
import dev.primordia.neoforge.tribe.TotemBlockEntity;
import dev.primordia.neoforge.tribe.TribeHuts;
import dev.primordia.neoforge.tribe.TribeLife;
import dev.primordia.neoforge.tribe.TribeRoles;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.TribeWorkData;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.wild.SeaMeals;
import dev.primordia.neoforge.work.Blueprints;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** A player's tribe on the sea floor (docs/low-tribes.md): who can found it, how its people live, and its huts of coral and shell. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class SeaTribeGameTests {
    private SeaTribeGameTests() {}

    /** Half the basin's width and how deep its water is. */
    private static final int HALF = 16, DEEP = 11;

    private static void fill(ServerLevel level, BlockPos a, BlockPos b, BlockState s) {
        for (BlockPos p : BlockPos.betweenClosed(a, b)) level.setBlock(p, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    private static BlockPos totem(GameTestHelper helper) { return helper.absolutePos(new BlockPos(4, 41, 4)); }

    /** A basin of water over sand, high over the arena, with a pole in the middle. */
    private static BlockPos sea(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos t = totem(helper);
        level.setDayTime(1000);
        fill(level, t.offset(-HALF - 1, -3, -HALF - 1), t.offset(HALF + 1, DEEP, HALF + 1), Blocks.STONE.defaultBlockState());
        fill(level, t.offset(-HALF, -1, -HALF), t.offset(HALF, -1, HALF), Blocks.SAND.defaultBlockState());
        fill(level, t.offset(-HALF, 0, -HALF), t.offset(HALF, DEEP, HALF), Blocks.WATER.defaultBlockState());
        fill(level, t, t.above(), Blocks.OAK_LOG.defaultBlockState());
        CampGround.forget();
        return t;
    }

    private static Genome body(UUID chief, boolean gills) {
        Genome g = GenomeEdits.addPart(Presets.ALL.get("starter").apply(chief), PartDataLoader.INSTANCE.get("primordia:arm_grasper").orElseThrow());
        return gills ? GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:gill_slits").orElseThrow()) : g;
    }

    private static Tribe tribe(GameTestHelper helper, UUID chief, BlockPos at, int n, List<CreatureEntity> out) {
        ServerLevel level = helper.getLevel();
        UUID id = UUID.randomUUID();
        List<TribeMember> members = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            c.moveTo(at.getX() + 1.5, at.getY() + 1, at.getZ() + 0.5 + i % 2, 0, 0);
            c.setGenome(body(chief, true));
            Ownership.assign(c, Owner.settlement(id));
            c.setPersistenceRequired();
            level.addFreshEntity(c);
            members.add(new TribeMember(c.getUUID(), TribeMember.Kind.KIN, Roles.IDLE, i + 1));
            out.add(c);
        }
        Tribe t = new Tribe(id, chief, "Reef Tribe", new Tribe.Totem(level.dimension().location().toString(), at.getX(), at.getY(), at.getZ()),
                new ChiefCopy(null, Diet.OMNIVORE, Set.of(), StageGoals.Style.KINDRED), 200, members, 0, 0, 0, TribeRules.FREE_KIN, Long.MAX_VALUE, 0, 0, n);
        TribeSavedData.get(level.getServer()).put(t);
        for (var chunk : TribeRules.claimChunks(t.totem().dim(), at.getX(), at.getZ(), 1))
            Claims.claim(level.getServer(), chunk, new Claimant(Claimant.SETTLEMENT, id), 0, chief);
        return t;
    }

    private static void targets(GameTestHelper helper, Tribe t, String role, int n) {
        TribeWorkData d = TribeWorkData.get(helper.getLevel().getServer());
        var w = d.of(t);
        for (String r : JobCatalogue.tribeIds()) w = w.withTarget(r, 0);
        d.put(w.withAuto(false).withTarget(role, n));
        TribeRoles.recheck(helper.getLevel().getServer(), t);
    }

    private static void done(GameTestHelper helper, Tribe t) {
        ServerLevel level = helper.getLevel();
        Claims.releaseAll(level.getServer(), new Claimant(Claimant.SETTLEMENT, t.id()));
        TribeSavedData.get(level.getServer()).remove(t.id());
        BlockPos at = totem(helper);
        for (Entity e : level.getEntitiesOfClass(Entity.class, new AABB(at).inflate(HALF + 6), e -> !(e instanceof ServerPlayer))) e.discard();
        fill(level, at.offset(-HALF - 1, -3, -HALF - 1), at.offset(HALF + 1, DEEP + 1, HALF + 1), Blocks.AIR.defaultBlockState());
        CampGround.forget();
        helper.succeed();
    }

    /** The Huts page over the sea floor: its view rises over a mound and stays in the water, and a hut pointed at the bottom stands on it. */
    @GameTest(template = "floor", batch = "sea_huts_view")
    public static void theHutsPageLooksThroughTheSea(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos t = sea(helper), eye = t.offset(10, 5, 0);
        helper.assertTrue(CampGround.wet(level, t) && CampGround.rise(level, eye, 4) == 0, "Over the flat bottom it stays: " + CampGround.rise(level, eye, 4));
        fill(level, eye.below(5), eye, Blocks.STONE.defaultBlockState());
        helper.assertTrue(CampGround.rise(level, eye, 4) == 5, "Four blocks clear over a mound: " + CampGround.rise(level, eye, 4));
        fill(level, eye, eye.above(4), Blocks.STONE.defaultBlockState());
        helper.assertTrue(CampGround.rise(level, eye, 4) == DEEP - 5, "Never out of the water: " + CampGround.rise(level, eye, 4));
        Blueprint den = Blueprints.get(ReefHut.id(HutKind.DEN)).orElseThrow();
        BlockPos floor = t.offset(-9, -1, 0), at = TribeHuts.under(level, den, floor, 0);
        helper.assertTrue(at.getY() == t.getY() && TribeHuts.fits(level, den, at, 0), "It stands on the bottom: " + at + ", " + TribeHuts.trouble(level, den, at, 0, p -> true));
        fill(level, t.offset(-HALF - 1, -3, -HALF - 1), t.offset(HALF + 1, DEEP + 1, HALF + 1), Blocks.AIR.defaultBlockState());
        CampGround.forget();
        helper.succeed();
    }

    /** Every hut has a twin for the sea of the same size: no air in it, every block real, and everything that can hold water does. */
    @GameTest(template = "floor")
    public static void everyHutHasAReefTwin(GameTestHelper helper) {
        for (HutKind k : HutKind.PLANNED) {
            if (!ReefHut.may(k)) continue;
            Blueprint land = Blueprints.get(k.blueprint()).orElseThrow(), reef = Blueprints.get(k.style(HutKind.REEF).blueprint()).orElseThrow();
            helper.assertTrue(land.cells().size() == reef.cells().size() && land.sizeX() == reef.sizeX() && land.sizeZ() == reef.sizeZ(), "Same size: " + k);
            for (int turns : new int[]{0, 1, Blueprint.MIRROR}) for (Blueprint.Placement p : Building.steps(reef, turns)) {
                BlockState s = Building.stateOf(p.block()).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("No such block: " + p.block()));
                helper.assertFalse(s.isAir(), "No air, and no block that isn't there: " + p.block() + " in the " + k);
                if (s.hasProperty(BlockStateProperties.WATERLOGGED))
                    helper.assertTrue(s.getValue(BlockStateProperties.WATERLOGGED), "Holds water: " + p.block() + " in the " + k);
            }
        }
        helper.succeed();
    }

    /** Its people swim, warm themselves at a vent that needs no logs, and take only those who breathe there. */
    @GameTest(template = "floor", batch = "sea_tribe_life", timeoutTicks = 400)
    public static void aSeaTribeSwimsRoundAVent(GameTestHelper helper) {
        BlockPos at = sea(helper);
        ServerLevel level = helper.getLevel();
        List<CreatureEntity> kin = new ArrayList<>();
        ServerPlayer chief = TestPlayers.mock(helper);
        Tribe t = tribe(helper, chief.getUUID(), at, 2, kin);
        helper.assertTrue(SeaCamp.at(level, t), "Its camp is in the sea");
        dev.primordia.neoforge.tribe.Firepit.forTestsDusk(level.getServer(), level, t);
        BlockPos fire = TribeLife.fire(level, t);
        helper.assertTrue(!fire.equals(at) && level.getBlockState(fire.below()).is(Blocks.MAGMA_BLOCK) && level.getFluidState(fire).is(FluidTags.WATER), "A warm vent: " + fire.subtract(at));
        helper.assertTrue(dev.primordia.neoforge.tribe.Firepit.lit(level.getServer(), t), "It burns with no logs");

        CreatureEntity walker = Primordia.CREATURE.get().create(level);
        walker.setGenome(body(chief.getUUID(), false));
        walker.moveTo(at.getX() + 3.5, at.getY() + 2, at.getZ() + 0.5, 0, 0);
        level.addFreshEntity(walker);
        walker.tame(chief);
        helper.assertFalse(Tribes.adopt(chief, walker), "One with lungs only would drown there");
        walker.discard();
        helper.runAfterDelay(300, () -> {
            for (CreatureEntity c : kin) helper.assertTrue(c.isAlive() && c.livesInWater() && c.getAirSupply() == c.getMaxAirSupply() && c.getHealth() == c.getMaxHealth(),
                    "Swims and breathes: " + c.livesInWater() + ", air " + c.getAirSupply() + ", health " + c.getHealth() + ", last hurt by " + c.getLastDamageSource());
            done(helper, t);
        });
    }

    /** Builders raise a Den of coral and shell under water, and it is full of water, not air. */
    @GameTest(template = "floor", batch = "sea_tribe_build", timeoutTicks = 9000)
    public static void buildersRaiseAReefDen(GameTestHelper helper) {
        BlockPos at = sea(helper);
        ServerLevel level = helper.getLevel();
        List<CreatureEntity> kin = new ArrayList<>();
        ServerPlayer chief = TestPlayers.mock(helper);
        Tribe t = tribe(helper, chief.getUUID(), at, 2, kin);
        targets(helper, t, Roles.BUILDER, 2);
        helper.assertTrue(TribeHuts.cards(level.getServer(), t.id()).stream().noneMatch(c -> c.hut().equals(HutKind.SMOKE_RACK.id())), "Nothing smokes under water");
        TribeHuts.Stake land = new TribeHuts.Stake("den", t.id(), 0), stake = new TribeHuts.Stake("den", t.id(), 0, HutKind.REEF);
        helper.assertTrue(TribeHuts.suggestions(level, land).isEmpty(), "A hut of sticks has no place here");
        List<BlockPos> spots = TribeHuts.suggestions(level, stake);
        helper.assertFalse(spots.isEmpty(), "A spot for a Den");
        helper.assertTrue(TribeHuts.under(level, stake.blueprint().orElseThrow(), at.offset(6, DEEP, 6), 0).getY() == at.getY(), "Pointed at from above, it goes to the bottom");
        var order = TribeHuts.stake(chief, land, spots.get(0)); // an old stake becomes a hut of the sea by itself
        helper.assertTrue(order.isPresent() && ReefHut.kind(order.get().blueprint()).equals(java.util.Optional.of(HutKind.DEN)), "Staked as a hut of the sea: " + order);
        helper.succeedWhen(() -> {
            level.setDayTime(2000);
            var o = WorkData.get(level.getServer()).board().get(order.get().id()).orElseThrow();
            helper.assertTrue(o.status() == dev.primordia.core.work.WorkOrder.Status.DONE, "Built: " + o.placed() + ", " + o.status()
                    + " builders " + kin.stream().map(c -> c.blockPosition().subtract(at).toShortString()).toList());
            for (BlockPos p : TribeHuts.footprint(stake.blueprint().orElseThrow(), spots.get(0), 0)) helper.assertFalse(level.getBlockState(p).isAir(), "No air in it: " + p.subtract(at));
            done(helper, t);
        });
    }

    /** Its Gatherers pry open Shell Beds; the bed stays. */
    @GameTest(template = "floor", batch = "sea_tribe_food", timeoutTicks = 3000)
    public static void aSeaTribeEatsFromShellBeds(GameTestHelper helper) {
        BlockPos at = sea(helper), bed = at.offset(5, 0, 2);
        ServerLevel level = helper.getLevel();
        level.setBlockAndUpdate(bed, SeaMeals.SHELL_BED.get().defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true));
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, UUID.randomUUID(), at, 1, kin);
        targets(helper, t, Roles.GATHERER, 1);
        helper.succeedWhen(() -> {
            level.setDayTime(2000);
            BlockState s = level.getBlockState(bed);
            helper.assertTrue(s.is(SeaMeals.SHELL_BED.get()) && !SeaMeals.ShellBed.full(s), "Opened: " + s + ", " + kin.get(0).blockPosition().subtract(at).toShortString() + " swims " + kin.get(0).livesInWater() + ", " + kin.get(0).activity()
                    + ", goals " + kin.get(0).goalSelector.getAvailableGoals().stream().filter(g -> g.isRunning()).map(g -> g.getGoal().getClass().getSimpleName()).toList()
                    + ", path " + kin.get(0).getNavigation().getPath());
            done(helper, t);
        });
    }

    /** Only a body that breathes there founds a tribe at a Reef Nest. Its kin swim, and moved to land the tribe takes its land along. */
    @GameTest(template = "floor", batch = "sea_tribe_found", timeoutTicks = 2400)
    public static void foundingAtAReefNest(GameTestHelper helper) {
        BlockPos at = sea(helper);
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.survival(helper);
        dev.primordia.neoforge.stage.SkipToTribe.prepare(p);
        Forms.set(p, java.util.Optional.of(body(p.getUUID(), false)));
        TribeGameTests.ownNestsAround(helper, p);
        TribeGameTests.freeLand(helper);
        TribeGameTests.freeLand(helper, at.offset(96, 0, 0)); // the Totem moves there
        p.moveTo(at.getX() + 3.5, at.getY() + 2, at.getZ() + 0.5);
        fill(level, at, at.above(), Blocks.WATER.defaultBlockState()); // no pole: a real Totem goes here
        level.setBlockAndUpdate(at, Primordia.NEST.get().defaultBlockState().setValue(NestBlock.WATERLOGGED, true));
        NestBlockEntity nest = (NestBlockEntity) level.getBlockEntity(at);
        nest.claim(p);
        nest.lookRound();
        level.setBlockAndUpdate(at.above(), Primordia.TOTEM.get().defaultBlockState());
        level.setBlockAndUpdate(at.above(2), Primordia.TOTEM.get().defaultBlockState().setValue(TotemBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        TotemBlockEntity totem = (TotemBlockEntity) level.getBlockEntity(at.above());
        totem.setPlacer(p.getUUID());
        nest.lookRound();
        helper.assertTrue(nest.place() == dev.primordia.core.dwell.Dwelling.WATER, "Still a Reef Nest with the Totem on it");
        helper.assertTrue(Tribes.foundingRefusal(p, totem).equals(java.util.Optional.of(Founding.Refusal.SEABED)), "Lungs only: " + Tribes.foundingRefusal(p, totem));
        Forms.set(p, java.util.Optional.of(body(p.getUUID(), true)));
        helper.assertTrue(Tribes.foundingRefusal(p, totem).isEmpty(), "With gills: " + Tribes.foundingRefusal(p, totem));
        Forms.set(p, java.util.Optional.of(body(p.getUUID(), false)));
        p.setData(Primordia.FORM, Forms.get(p).bornTo(dev.primordia.core.dwell.Dwelling.WATER));
        helper.assertTrue(Tribes.foundingRefusal(p, totem).isEmpty(), "Born to the sea, with no gills: " + Tribes.foundingRefusal(p, totem));
        Tribe t = Tribes.found(p, totem, "Reef Tribe").orElseThrow();
        helper.assertTrue(SeaCamp.at(level, t) && level.getBlockState(TribeLife.fire(level, t).below()).is(Blocks.MAGMA_BLOCK), "A camp in the sea, round a vent");
        helper.assertTrue(Claims.ownerAt(p.server, level.dimension(), at).equals(java.util.Optional.of(new Claimant(Claimant.SETTLEMENT, t.id()))), "On its own land");
        boolean[] moved = {false};
        helper.succeedWhen(() -> {
            Tribe now = TribeSavedData.get(p.server).get(t.id()).orElseThrow();
            // It moves once: tried again, a wrong claim below would read as kin that don't swim.
            helper.assertTrue(!moved[0], "The land didn't go with the Totem: at the old place " + Claims.ownerAt(p.server, level.dimension(), at) + ", at the new " + Claims.ownerAt(p.server, level.dimension(), at.offset(96, 0, 0)) + ", tribe " + t.id());
            helper.assertTrue(now.population() > 0, "The first kin hatch");
            for (TribeMember m : now.members()) helper.assertTrue(level.getEntity(m.id()) instanceof CreatureEntity c && c.livesInWater(), "They swim");
            // The Totem goes up on land far off: its old land is free, and nobody's home is left claimed under the sea.
            BlockPos far = at.offset(96, 0, 0);
            moved[0] = true;
            level.removeBlock(at.above(), false);
            level.setBlockAndUpdate(far, Primordia.TOTEM.get().defaultBlockState());
            Primordia.TOTEM.get().setPlacedBy(level, far, level.getBlockState(far), p, new net.minecraft.world.item.ItemStack(Primordia.TOTEM_ITEM.get()));
            helper.assertTrue(Claims.ownerAt(p.server, level.dimension(), at).isEmpty(), "The land in the sea is free again");
            helper.assertTrue(Claims.ownerAt(p.server, level.dimension(), far).equals(java.util.Optional.of(new Claimant(Claimant.SETTLEMENT, t.id()))), "The land goes with the Totem");
            level.removeBlock(far.above(), false);
            level.removeBlock(far, false);
            done(helper, now);
        });
    }

    /** Rivals of the sea swim in from every side and reach the food; those of the land and the caves don't come down. */
    @GameTest(template = "floor", batch = "sea_tribe_raid", timeoutTicks = 1200)
    public static void raidersSwimIn(GameTestHelper helper) {
        BlockPos at = sea(helper);
        ServerLevel level = helper.getLevel();
        level.setDayTime(6000);
        level.setBlock(at, Primordia.TOTEM.get().defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        level.setBlock(at.above(), Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        ServerPlayer chief = TestPlayers.mock(helper);
        chief.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        chief.moveTo(at.getX() - 1.5, at.getY(), at.getZ() - 1.5);
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, chief.getUUID(), at, 1, kin);
        kin.get(0).discard(); // nobody stands in the raiders' way here
        RivalTribe land = LowTribes.forTestsTribe(level, dev.primordia.core.dwell.Dwelling.UNDERGROUND, at.offset(-200, 0, 0), 5).adoptedBy(t.id(), 1, 4),
                sea = LowTribes.forTestsTribe(level, dev.primordia.core.dwell.Dwelling.WATER, at.offset(200, 0, 0), 6).adoptedBy(t.id(), 0, 4).placedAt(at.getY());
        helper.assertTrue(LowTribes.forTestsComes(level, t, sea) && !LowTribes.forTestsComes(level, t, land), "Only those of the sea come here");
        dev.primordia.neoforge.tribe.RivalSavedData.get(level.getServer()).remove(land.id());
        dev.primordia.neoforge.tribe.RivalSavedData.get(level.getServer()).put(sea);
        RivalRaids.reset();
        var raid = RivalRaids.start(level.getServer(), t, sea, 0);
        boolean[] swam = {true};
        helper.onEachTick(() -> {
            for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, new AABB(at).inflate(40), RivalRaids::isRaider)) swam[0] &= c.livesInWater() && c.getY() < at.getY() + DEEP + 1;
        });
        helper.succeedWhen(() -> {
            chief.moveTo(at.getX() - 1.5, at.getY(), at.getZ() - 1.5);
            helper.assertTrue(TribeSavedData.get(level.getServer()).get(t.id()).orElseThrow().food() < 200, "They reached the food: " + raid.standing(at));
            helper.assertTrue(swam[0], "All of them swam");
            RivalRaids.reset();
            dev.primordia.neoforge.tribe.RivalSavedData.get(level.getServer()).remove(sea.id());
            done(helper, t);
        });
    }
}
