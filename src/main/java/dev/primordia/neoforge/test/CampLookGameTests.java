package dev.primordia.neoforge.test;

import dev.primordia.core.claim.Claimant;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.tribe.ChiefCopy;
import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.tribe.HutPlan;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.core.work.Blueprint;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.tribe.CampBlocks;
import dev.primordia.neoforge.tribe.CampGround;
import dev.primordia.neoforge.tribe.CampLand;
import dev.primordia.neoforge.tribe.Land;
import dev.primordia.neoforge.tribe.TotemBlock;
import dev.primordia.neoforge.tribe.TotemBlockEntity;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.TribeWorkData;
import dev.primordia.neoforge.work.Blueprints;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * How a tribe's camp looks after itself (docs/camp-look.md). Each test lays a lawn round its Totem and puts back what was
 * there, all within one tick, in a batch of its own.
 */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class CampLookGameTests {
    private CampLookGameTests() {}

    private static final int R = 16;

    private record Camp(ServerLevel level, Tribe tribe, BlockPos totem) {
        void sweep(int times) { CampLand.forTestsSweep(level.getServer(), tribe, times); }

        BlockState at(int x, int y, int z) { return level.getBlockState(totem.offset(x, y, z)); }

        void set(int x, int y, int z, Block b) { level.setBlock(totem.offset(x, y, z), b.defaultBlockState(), Block.UPDATE_CLIENTS); }

        List<BlockPos> things() {
            List<BlockPos> out = new ArrayList<>();
            for (BlockPos p : BlockPos.betweenClosed(totem.offset(-R, 0, -R), totem.offset(R, 0, R))) if (CampBlocks.isThing(level.getBlockState(p))) out.add(p.immutable());
            return out;
        }

        long worn() {
            return BlockPos.betweenClosedStream(totem.offset(-R, -1, -R), totem.offset(R, -1, R)).filter(p -> level.getBlockState(p).is(CampBlocks.TRODDEN.get())).count();
        }
    }

    /** A founded tribe of one on a lawn of its own land, with an unlit campfire four blocks south. */
    private static void camp(GameTestHelper helper, Consumer<Camp> test) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        BlockPos totem = helper.absolutePos(new BlockPos(3, 1, 3));
        long time = level.getDayTime();
        Map<BlockPos, BlockState> was = new LinkedHashMap<>();
        for (BlockPos p : BlockPos.betweenClosed(totem.offset(-R, -1, -R), totem.offset(R, 7, R))) was.put(p.immutable(), level.getBlockState(p));
        // The test's cage may have its roof over the Totem, and a camp under a roof has no land to wear. A block set and taken
        // away has the world count its height anew.
        for (int y = 8; y < 40; y++) was.put(totem.above(y), level.getBlockState(totem.above(y)));
        // Nor may anything stay up in the sky that another test left there (arenas are 80 blocks up): the whole camp needs open land.
        for (BlockPos c : BlockPos.betweenClosed(totem.offset(-R, 0, -R), totem.offset(R, 0, R)))
            for (int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c.getX(), c.getZ()) - 1; y > totem.getY() + 7; y--) {
                BlockPos p = c.atY(y);
                if (!level.getBlockState(p).isAir()) was.putIfAbsent(p, level.getBlockState(p));
            }
        UUID id = UUID.randomUUID(), chief = UUID.randomUUID();
        Tribe t = new Tribe(id, chief, "Look Tribe", new Tribe.Totem(level.dimension().location().toString(), totem.getX(), totem.getY(), totem.getZ()),
                new ChiefCopy(null, Diet.HERBIVORE, Set.of(), StageGoals.Style.KINDRED), 100, List.of(), 0, 1, 0, TribeRules.FREE_KIN, Long.MAX_VALUE, 0, 0, 1);
        Claimant land = new Claimant(Claimant.SETTLEMENT, id);
        try {
            was.keySet().forEach(p -> level.setBlock(p, (p.getY() < totem.getY() ? Blocks.GRASS_BLOCK : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS));
            for (Block b : new Block[]{Blocks.STONE, Blocks.AIR}) level.setBlock(totem.above(39), b.defaultBlockState(), Block.UPDATE_CLIENTS);
            for (int x = -R; x <= R + 15; x += 16) for (int z = -R; z <= R + 15; z += 16)
                Claims.claim(server, Claims.chunk(level.dimension(), totem.offset(Math.min(x, R), 0, Math.min(z, R))), land, 0, chief);
            BlockState pole = Primordia.TOTEM.get().defaultBlockState().setValue(TotemBlock.CARVED, true);
            level.setBlock(totem, pole, Block.UPDATE_CLIENTS);
            level.setBlock(totem.above(), pole.setValue(TotemBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS);
            ((TotemBlockEntity) level.getBlockEntity(totem)).setTribe(id);
            TribeSavedData.get(server).put(t);
            level.setBlock(totem.south(4), Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false), Block.UPDATE_CLIENTS);
            level.setDayTime(time - Math.floorMod(time, 24_000L) + 6_000);
            test.accept(new Camp(level, t, totem));
        } finally {
            level.setDayTime(time);
            TribeSavedData.get(server).remove(id);
            Claims.releaseAll(server, land);
            was.forEach((p, s) -> level.setBlock(p, s, Block.UPDATE_CLIENTS));
        }
    }

    /** Ground wears and things go up, a flower and a player's floor stay, and what a player takes away stays away. */
    @GameTest(template = "floor", batch = "camp_look")
    public static void aCampDressesItselfAndLeavesBuildsAlone(GameTestHelper helper) {
        camp(helper, c -> {
            for (int x = -2; x <= 2; x++) for (int z = 5; z <= 7; z++) c.set(x, -1, z, Blocks.OAK_PLANKS);
            c.set(1, 0, 2, Blocks.POPPY);
            for (int x = -4; x <= 0; x++) for (int z = 1; z <= 4; z++) if (c.at(x, 0, z).isAir()) c.set(x, 0, z, Blocks.SHORT_GRASS);
            c.sweep(1);
            long first = c.worn();
            helper.assertTrue(first > 0 && first <= 12, "It wears a little at a time: " + first);
            c.sweep(150);
            helper.assertTrue(c.worn() > 60, "In the end the whole ground round the fire is worn: " + c.worn());
            helper.assertTrue(c.at(0, -1, 5).is(Blocks.OAK_PLANKS) && c.at(2, -1, 7).is(Blocks.OAK_PLANKS), "A player's floor is left alone");
            helper.assertTrue(c.at(1, 0, 2).is(Blocks.POPPY), "So is a flower");
            // Which ground is worn most differs from camp to camp.
            int flat = 0;
            for (int x = -4; x <= 0; x++) for (int z = 1; z <= 4; z++) {
                if (!c.at(x, -1, z).is(CampBlocks.TRODDEN.get()) || c.at(x, -1, z).getValue(CampBlocks.Trodden.WEAR) < 2) continue;
                helper.assertFalse(c.at(x, 0, z).is(Blocks.SHORT_GRASS), "Grass is trodden flat at " + x + " " + z);
                flat++;
            }
            helper.assertTrue(flat > 4, "Grass was trodden flat in places: " + flat);
            List<BlockPos> things = c.things();
            helper.assertTrue(things.size() >= 4, "Torches, seats and stores stand about: " + things.size());
            BlockPos gone = things.get(0);
            c.level.removeBlock(gone, false);
            c.sweep(20);
            helper.assertTrue(c.level.getBlockState(gone).isAir(), "What a player takes away is not put back");
            helper.assertTrue(c.things().size() == things.size() - 1, "and the rest stays");
            // What is kept with the Totem comes back with the world.
            var tag = c.level.getBlockEntity(c.totem).saveWithoutMetadata(c.level.registryAccess());
            var read = new TotemBlockEntity(c.totem, c.level.getBlockState(c.totem));
            read.loadWithComponents(tag, c.level.registryAccess());
            helper.assertTrue(read.saveWithoutMetadata(c.level.registryAccess()).equals(tag) && tag.getLongArray("CampThings").length == things.size() - 1, "The Totem remembers its things");
            // Not in another's land.
            Claims.releaseAll(c.level.getServer(), new Claimant(Claimant.SETTLEMENT, c.tribe.id()));
            c.level.destroyBlock(c.totem, false);
            helper.assertTrue(c.things().isEmpty(), "With the Totem gone, so is all the camp put out");
        });
        helper.succeed();
    }

    /** Nothing is worn or put up outside the tribe's own land. */
    @GameTest(template = "floor", batch = "camp_look")
    public static void aCampKeepsToItsOwnLand(GameTestHelper helper) {
        camp(helper, c -> {
            Claims.releaseAll(c.level.getServer(), new Claimant(Claimant.SETTLEMENT, c.tribe.id()));
            c.sweep(30);
            helper.assertTrue(c.worn() == 0 && c.things().isEmpty(), "Nothing changes on land that isn't the tribe's");
        });
        helper.succeed();
    }

    /** The hearth's campfire becomes the stone firepit, still a campfire, low by day and high from dusk. */
    @GameTest(template = "floor", batch = "camp_look")
    public static void theFirepitBurnsHighAtDusk(GameTestHelper helper) {
        camp(helper, c -> {
            c.sweep(1);
            BlockState pit = c.at(0, 0, 4);
            helper.assertTrue(pit.is(CampBlocks.FIREPIT.get()) && !pit.getValue(CampfireBlock.LIT) && !pit.getValue(CampBlocks.Firepit.HIGH), "The campfire has its ring of stones, and is no more lit than it was");
            helper.assertTrue(CampfireBlock.canLight(pit) && c.level.getBlockEntity(c.totem.south(4)) instanceof net.minecraft.world.level.block.entity.CampfireBlockEntity, "It lights and cooks like any campfire");
            c.level.setBlock(c.totem.south(4), pit.setValue(CampfireBlock.LIT, true), Block.UPDATE_ALL);
            c.level.setDayTime(c.level.getDayTime() + 6_500);
            c.sweep(1);
            helper.assertTrue(c.at(0, 0, 4).getValue(CampBlocks.Firepit.HIGH) && c.at(0, 0, 4).getLightEmission(c.level, c.totem.south(4)) == 15, "At dusk it burns high");
            c.level.setDayTime(c.level.getDayTime() - 6_500);
            c.sweep(1);
            helper.assertFalse(c.at(0, 0, 4).getValue(CampBlocks.Firepit.HIGH), "By day it burns low");
        });
        helper.succeed();
    }

    /** Each rival won is a carved head on the pole; with a hopper over the Totem they are the small ones round its top. */
    @GameTest(template = "floor", batch = "camp_look")
    public static void thePoleGrowsAHeadForEachRivalWon(GameTestHelper helper) {
        camp(helper, c -> {
            TotemBlock.setTrophies(c.level, c.totem, List.of(0, 1, 6));
            for (int i = 0; i < 3; i++)
                helper.assertTrue(c.at(0, 2 + i, 0).is(CampBlocks.TOTEM_HEAD.get()) && c.at(0, 2 + i, 0).getValue(CampBlocks.TotemHead.NUMBER) == i
                        && c.at(0, 2 + i, 0).getValue(CampBlocks.TotemHead.CARVING) == List.of(0, 1, 1).get(i)
                        && c.at(0, 2 + i, 0).getValue(CampBlocks.TotemHead.TOP) == (i == 2), "Head " + i + " stands on the pole");
            helper.assertTrue(c.at(0, 5, 0).isAir(), "and no more than three");
            helper.assertFalse(CampGround.covered(c.level, c.totem), "The pole's own heads are no roof");
            TotemBlock.alert(c.level, c.totem, true);
            helper.assertTrue(c.at(0, 1, 0).getValue(TotemBlock.ALERT) && c.at(0, 4, 0).getValue(TotemBlock.ALERT), "In a raid every eye burns");
            c.set(0, 2, 0, Blocks.HOPPER);
            TotemBlock.setTrophies(c.level, c.totem, List.of(0, 1, 6));
            helper.assertTrue(c.at(0, 2, 0).is(Blocks.HOPPER) && !c.at(0, 1, 0).getValue(TotemBlock.TALL) && c.at(0, 1, 0).getValue(TotemBlock.TROPHIES) == 3, "A hopper on the Totem stays, and the pole shows small heads");
            c.set(0, 2, 0, Blocks.AIR);
            for (int i = 3; i < 6; i++) c.set(0, i, 0, Blocks.AIR);
            TotemBlock.setTrophies(c.level, c.totem, List.of(4, 0, 1, 2, 3));
            helper.assertTrue(c.at(0, 6, 0).is(CampBlocks.TOTEM_HEAD.get()), "Five rivals, five heads");
            c.level.destroyBlock(c.totem, false);
            helper.assertTrue(c.at(0, 2, 0).isAir(), "The heads go with the Totem");
        });
        helper.succeed();
    }

    /** Each sculpted hut is whole: its blocks exist, it goes up turned and flipped, and planks pay for every part. */
    @GameTest(template = "floor", batch = "camp_look")
    public static void theSculptedHutsGoUp(GameTestHelper helper) {
        List<String> ids = new ArrayList<>(List.of("primordia:armoury"));
        for (HutKind k : HutKind.values()) if (k.blueprint().endsWith("_camp")) ids.add(k.blueprint());
        helper.assertTrue(ids.size() == 7, "Seven huts are sculpted, the Pen being the eighth: " + ids);
        for (String id : ids) {
            Blueprint bp = Blueprints.get(id).orElse(null);
            helper.assertTrue(bp != null, id + " loads");
            for (int turns = 0; turns < 8; turns++) for (var p : Building.steps(bp, turns)) {
                if (p.isAir()) continue;
                BlockState s = Building.stateOf(p.block()).orElse(null);
                helper.assertTrue(s != null, id + " names a block that isn't there: " + p.block());
                helper.assertTrue(Building.costOf(s) != Items.AIR, "Nothing pays for " + p.block() + " in " + id);
                helper.assertTrue(p.block().equals(Blueprint.blockId(p.block())) || Blueprint.states(p.block()).keySet().stream().allMatch(n -> s.getProperties().stream().anyMatch(q -> q.getName().equals(n))),
                        id + " names a state that isn't there: " + p.block());
            }
        }
        for (HutKind k : HutKind.values()) {
            // A standing hut keeps the blueprint it was built from, so the old ones must stay.
            helper.assertTrue(Blueprints.get("primordia:" + k.id()).isPresent(), "Huts built before still have their plan: " + k.id());
            var first = Blueprints.get(k.blueprint()).orElseThrow();
            for (var st : k.styles()) {
                var bp = Blueprints.get(st.blueprint()).orElseThrow();
                helper.assertTrue(bp.sizeX() == first.sizeX() && bp.sizeZ() == first.sizeZ(), st.blueprint() + " covers the same ground as " + k.blueprint());
            }
        }
        helper.succeed();
    }

    /** Every land the rivals' camps know has its own materials here, and builders and the camp use those of where it stands. */
    @GameTest(template = "floor", batch = "camp_look")
    public static void theCampIsOfItsLand(GameTestHelper helper) {
        List<String> lands = new ArrayList<>();
        dev.primordia.core.tribe.CampPlan.ALL.forEach(b -> lands.add(b.name()));
        dev.primordia.core.tribe.CampPlan.NETHER.forEach(k -> lands.add(k.kit().name()));
        helper.assertTrue(java.util.Arrays.stream(Land.values()).map(Land::getSerializedName).toList().equals(lands), "The same lands: " + lands);
        camp(helper, c -> {
            Land here = Land.at(c.level, c.totem);
            Land other = here == Land.DESERT ? Land.SNOW : Land.DESERT;
            c.sweep(150);
            BlockPos fence = c.things().stream().findFirst().orElseThrow();
            c.level.setBlock(fence, other.of(c.level.getBlockState(fence)), Block.UPDATE_CLIENTS);
            c.sweep(1);
            for (BlockPos p : c.things()) helper.assertTrue(c.level.getBlockState(p).getValue(Land.LAND) == here, "The camp is of its own land at " + p);
            helper.assertTrue(c.at(0, 0, 4).getValue(Land.LAND) == here, "So is its fire");
        });
        helper.succeed();
    }

    /** The wood pile is one log, and grows and shrinks with the logs in the tribe's stores. */
    @GameTest(template = "floor", batch = "camp_look_wood")
    public static void theWoodPileShowsTheLogs(GameTestHelper helper) {
        camp(helper, c -> {
            c.sweep(60);
            BlockPos pile = c.things().stream().filter(p -> net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(c.level.getBlockState(p).getBlock()).getPath().equals("wood_pile")).findFirst().orElseThrow();
            var store = (TotemBlockEntity) c.level.getBlockEntity(c.totem);
            for (int[] want : new int[][]{{0, 0}, {5, 1}, {30, 2}, {64, 3}, {2, 1}}) {
                store.setItem(0, new net.minecraft.world.item.ItemStack(want[0] == 30 ? Items.BIRCH_LOG : Items.OAK_LOG, want[0]));
                c.sweep(1);
                int now = c.level.getBlockState(pile).getValue(CampBlocks.Basket.FILL);
                helper.assertTrue(now == want[1], want[0] + " logs pile up to " + want[1] + ", not " + now);
            }
            store.clearContent();
        });
        helper.succeed();
    }

    /** The Larder's baskets fill with the tribe's food and empty again, and stay part of the hut as builders see it. */
    @GameTest(template = "floor", batch = "camp_look")
    public static void theLarderShowsTheFood(GameTestHelper helper) {
        camp(helper, c -> {
            var server = c.level.getServer();
            var board = WorkData.get(server).board();
            BlockPos at = c.totem.offset(-7, 0, -7);
            WorkOrder o = new WorkOrder(UUID.randomUUID(), Owner.settlement(c.tribe.id()), HutKind.LARDER.blueprint(), c.level.dimension().location().toString(), at.getX(), at.getY(), at.getZ(), 0, true);
            var steps = Building.steps(Blueprints.get(o.blueprint()).orElseThrow(), 0);
            List<BlockPos> baskets = new ArrayList<>();
            for (var p : steps) {
                BlockPos pos = Building.posOf(o, p);
                BlockState s = p.isAir() ? Blocks.AIR.defaultBlockState() : Building.stateOf(p.block()).orElseThrow();
                c.level.setBlock(pos, s, Block.UPDATE_CLIENTS);
                if (s.getBlock() instanceof CampBlocks.Basket) baskets.add(pos);
            }
            helper.assertTrue(!baskets.isEmpty(), "The Larder has baskets");
            board.add(o, 0);
            try {
                TribeWorkData data = TribeWorkData.get(server);
                data.put(data.of(c.tribe).withHut(new HutPlan(HutKind.LARDER, o.id(), true, false)));
                c.sweep(1);
                int some = c.level.getBlockState(baskets.get(0)).getValue(CampBlocks.Basket.FILL);
                helper.assertTrue(some > 0, "A hundred food shows");
                for (var p : steps) helper.assertTrue(Building.matches(c.level, Building.posOf(o, p), p.block()), "Builders see nothing to mend at " + p);
                Tribe hungry = c.tribe.spendFood(c.tribe.food());
                CampLand.forTestsSweep(server, hungry, 1);
                helper.assertTrue(baskets.stream().allMatch(b -> c.level.getBlockState(b).getValue(CampBlocks.Basket.FILL) == 0), "No food, empty baskets");
            } finally {
                o.cancel();
                TribeWorkData data = TribeWorkData.get(server);
                data.put(data.of(c.tribe).withoutHut(o.id()));
            }
        });
        helper.succeed();
    }
}
