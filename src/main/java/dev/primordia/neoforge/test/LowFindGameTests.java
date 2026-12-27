package dev.primordia.neoforge.test;

import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.home.HomeFindShapes.Look;
import dev.primordia.core.home.HomeFinds;
import dev.primordia.core.home.HomeFinds.Kind;
import dev.primordia.core.progress.Instincts;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.dwell.PlayerElements;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.home.HomeFindWork;
import dev.primordia.neoforge.home.HomeFindsSetup;
import dev.primordia.neoforge.home.HomeFindsWorld;
import dev.primordia.neoforge.progress.DailyInstincts;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;

/** In-game checks for the finds on the sea floor and in the caves (docs/home-finds.md), and for the days of who was born there. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class LowFindGameTests {
    private LowFindGameTests() {}

    private static final int R = 34;

    private static void fill(ServerLevel level, BlockPos from, BlockPos to, BlockState s) {
        for (BlockPos p : BlockPos.betweenClosed(from, to)) level.setBlock(p, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    private static ServerPlayer at(GameTestHelper helper, BlockPos pos) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        dev.primordia.neoforge.form.Forms.set(p, Optional.of(Presets.ALL.get("starter").apply(p.getUUID())));
        p.moveTo(Vec3.atBottomCenterOf(pos));
        return p;
    }

    private static List<HomeFindsWorld.At> works(HomeFindsWorld.Placed f, Look look) {
        return HomeFindsWorld.works(f).stream().filter(a -> a.work().look() == look).toList();
    }

    /** Where a working block really is, looked for in its own column. */
    private static BlockPos stands(GameTestHelper helper, HomeFindsWorld.At a) {
        for (int y = a.find().y() + 10; y > a.find().y() - 10; y--) {
            BlockPos pos = new BlockPos(a.x(), y, a.z());
            if (helper.getLevel().getBlockState(pos).is(HomeFindsSetup.HOME_FIND.get())) return pos;
        }
        helper.fail(a.find().kind() + ": no " + a.work().look() + " in its column");
        return null;
    }

    private static int dna(ServerPlayer p) {
        return Evolution.get(p).lifetimeDna();
    }

    /** Each cave find hollows its own room in solid rock, shuts out water beside it, leaves what was built, and pays once at its own height. */
    @GameTest(template = "floor", batch = "low_finds_caves", timeoutTicks = 200)
    public static void caveFindsHollowTheirOwnRoom(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos mid = helper.absolutePos(new BlockPos(3, 60, 3));
        for (Kind kind : List.of(Kind.CRYSTAL_CHAMBER, Kind.BONE_PIT, Kind.PAINTED_WALL)) {
            HomeFindWork.forTestsReset(level.getServer());
            fill(level, mid.offset(-R, -4, -R), mid.offset(R, 14, R), Blocks.STONE.defaultBlockState());
            BlockPos planks = mid.offset(-4, 2, 0), wet = mid.offset(0, kind == Kind.CRYSTAL_CHAMBER ? 9 : kind == Kind.BONE_PIT ? 8 : 7, 0);
            level.setBlockAndUpdate(planks, Blocks.OAK_PLANKS.defaultBlockState());
            fill(level, wet, wet.above(2), Blocks.WATER.defaultBlockState());
            var f = HomeFindsWorld.placeForTest(level, kind, mid, 0);
            BlockPos open = mid.offset(0, 1, kind == Kind.CRYSTAL_CHAMBER ? 0 : 5); // crystals may stand anywhere but in the middle, and great bones lie there
            helper.assertTrue(level.getBlockState(open).isAir() && level.getBlockState(open.above()).isAir(), kind + ": hollow in the middle");
            helper.assertTrue(level.getBlockState(planks).is(Blocks.OAK_PLANKS), kind + ": what was built stays");
            for (int y = 0; y < 8; y++) helper.assertTrue(!level.getFluidState(mid.above(y)).is(FluidTags.WATER) || !level.getBlockState(mid.above(y - 1)).isAir(), kind + ": no water hangs over the room at " + y);

            ServerPlayer p = at(helper, mid.above(40));
            int before = dna(p);
            HomeFindWork.forTestsSecond(p);
            helper.assertTrue(dna(p) == before, kind + ": not found from 40 blocks over it");
            p.moveTo(Vec3.atBottomCenterOf(mid));
            HomeFindWork.forTestsSecond(p);
            HomeFindWork.forTestsSecond(p);
            helper.assertTrue(dna(p) == before + HomeFinds.FOUND, kind + ": found once, " + (dna(p) - before));
            for (var a : HomeFindsWorld.works(f)) {
                BlockPos pos = stands(helper, a);
                for (int twice = 0; twice < 2; twice++) {
                    if (a.work().look() == Look.RIB) HomeFindWork.forTestsDig(p, pos);
                    else if (a.work().look() != Look.SKULL) HomeFindWork.forTestsUse(p, pos);
                }
                if (a.work().look() != Look.SKULL) helper.assertTrue(!HomeFindsWorld.forTestsOpen(p, pos), kind + ": spent for them");
            }
            helper.assertTrue(dna(p) == before + HomeFinds.dna(kind), kind + " pays " + HomeFinds.dna(kind) + ", not " + (dna(p) - before));
            if (kind == Kind.BONE_PIT) {
                int parts = Evolution.get(p).unlockedParts().size(), had = dna(p);
                HomeFindWork.forTestsDig(p, stands(helper, works(f, Look.SKULL).get(0)));
                helper.assertTrue(Evolution.get(p).unlockedParts().size() > parts || dna(p) > had, "The skull gives a part, or DNA");
            }
            helper.assertTrue(HomeFindWork.forTestsRefusesFounding(level, mid) && !HomeFindWork.forTestsRefusesFounding(level, mid.above(40)), kind + ": a home may stand on the ground over it");
            HomeFindsWorld.forgetTestFinds();
        }
        fill(level, mid.offset(-R, -4, -R), mid.offset(R, 14, R), Blocks.AIR.defaultBlockState());
        HomeFindWork.forTestsReset(level.getServer());
        helper.succeed();
    }

    /** Sea finds lie on a floor that rolls, under water, and each player opens them once; the ring's water heals. */
    @GameTest(template = "floor", batch = "low_finds_sea", timeoutTicks = 200)
    public static void seaFindsLieOnTheSeaFloor(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos mid = helper.absolutePos(new BlockPos(3, 60, 3));
        int r = 22;
        for (Kind kind : List.of(Kind.SUNKEN_RIBS, Kind.SHELL_FIELD, Kind.CHIMNEY_RING)) {
            HomeFindWork.forTestsReset(level.getServer());
            fill(level, mid.offset(-r - 1, -5, -r - 1), mid.offset(r + 1, 10, r + 1), Blocks.STONE.defaultBlockState());
            for (int x = -r; x <= r; x++) {
                int roll = Math.floorDiv(x, 9); // -3 to 2: the floor climbs from west to east
                fill(level, mid.offset(x, roll - 1, -r), mid.offset(x, roll - 1, r), Blocks.GRAVEL.defaultBlockState());
                fill(level, mid.offset(x, roll, -r), mid.offset(x, 10, r), Blocks.WATER.defaultBlockState());
            }
            var f = HomeFindsWorld.placeForTest(level, kind, mid, 0);
            ServerPlayer p = at(helper, mid.above(1));
            int before = dna(p);
            HomeFindWork.forTestsSecond(p);
            helper.assertTrue(dna(p) == before + HomeFinds.FOUND, kind + ": found");
            for (var a : HomeFindsWorld.works(f)) {
                BlockPos pos = stands(helper, a);
                int bed = mid.getY() + Math.floorDiv(a.x() - mid.getX(), 9);
                helper.assertTrue(pos.getY() == bed, kind + ": its " + a.work().look() + " lies on the floor, " + (pos.getY() - bed) + " off it");
                if (a.work().look() == Look.RIB) HomeFindWork.forTestsDig(p, pos);
                else if (a.work().look() != Look.SKULL) HomeFindWork.forTestsUse(p, pos);
            }
            helper.assertTrue(dna(p) == before + HomeFinds.dna(kind), kind + " pays " + HomeFinds.dna(kind) + ", not " + (dna(p) - before));
            HomeFindsWorld.forgetTestFinds();
        }
        fill(level, mid.offset(-r - 1, -5, -r - 1), mid.offset(r + 1, 40, r + 1), Blocks.AIR.defaultBlockState());
        HomeFindWork.forTestsReset(level.getServer());
        helper.succeed();
    }

    /** One born to the sea or the caves is never asked for a new biome: 250 blocks from the Nest does instead, once a day. */
    @GameTest(template = "floor", batch = "low_instincts")
    public static void whoIsBornBelowRoamsInstead(GameTestHelper helper) {
        for (Dwelling born : List.of(Dwelling.WATER, Dwelling.UNDERGROUND)) {
            ServerPlayer p = at(helper, helper.absolutePos(new BlockPos(3, 1, 3)));
            PlayerElements.bear(p, born);
            BlockPos at = helper.absolutePos(new BlockPos(3, 1, 3));
            helper.getLevel().setBlockAndUpdate(at, Primordia.NEST.get().defaultBlockState());
            ((dev.primordia.neoforge.entity.NestBlockEntity) helper.getLevel().getBlockEntity(at)).claim(p);
            var today = DailyInstincts.today(p).stream().map(DailyInstincts.Today::kind).toList();
            helper.assertTrue(!today.contains(Instincts.Kind.BIOME), born + " isn't asked for a biome: " + today);
            DailyInstincts.forTestsGive(p, Instincts.Kind.ROAM);
            DailyInstincts.roam(p);
            helper.assertTrue(DailyInstincts.today(p).stream().noneMatch(t -> t.kind() == Instincts.Kind.ROAM && t.done()), "Not at home");
            p.moveTo(at.getX() + Instincts.ROAM_BLOCKS + 2, at.getY(), at.getZ());
            DailyInstincts.roam(p);
            helper.assertTrue(DailyInstincts.today(p).stream().anyMatch(t -> t.kind() == Instincts.Kind.ROAM && t.done()), born + ": far enough counts");
            helper.getLevel().removeBlock(at, false);
        }
        helper.succeed();
    }
}
