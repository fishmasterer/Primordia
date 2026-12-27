package dev.primordia.neoforge.tribe;

import dev.primordia.core.tribe.CampPlan;
import dev.primordia.core.tribe.RivalKind;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.neoforge.work.Building;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Puts a rival camp in the world from its {@link CampPlan}: the land's kit, the rival's colour and its fixed trait's
 * props, turned by the rival's id. The trees over the clearing come down and the ground is levelled first. Blocks
 * that hang on others (banners, carpets, ladders, flowers) go in after the rest.
 */
public final class RivalCampBuilder {
    private RivalCampBuilder() {}

    /** The plan for this rival at this spot. */
    public static Map<CampPlan.Pos, String> plan(ServerLevel level, RivalTribe r, BlockPos totemSpot) {
        return CampPlan.turned(CampPlan.camp(land(level, totemSpot), CampPlan.colour(r.index()), (int) r.seed(),
                CampPlan.mood(r.personality().fixed()), RivalKind.ofIndex(r.index())), turns(r));
    }

    /** What the land there gives a camp to build with. */
    static CampPlan.Biome land(ServerLevel level, BlockPos totemSpot) {
        return CampPlan.biome(level.getBiome(totemSpot).unwrapKey().map(k -> k.location().toString()).orElse(""));
    }

    static int turns(RivalTribe r) {
        return Math.floorMod(r.id().hashCode(), 4);
    }

    /**
     * Builds the camp so its Totem's lower half stands at {@code totem}'s x and z, on the ground there. Returns the
     * Totem's lower half.
     */
    public static BlockPos build(ServerLevel level, RivalTribe r, int x, int z) {
        return build(level, r, x, z, Rivals.padY(level, x, z)); // the clearing's middle height, not the Totem spot's
    }

    /**
     * As above, on ground at {@code groundY} (a Nether camp's cavern floor, which no heightmap finds). A Nether camp
     * clears more head room and fills under itself with netherrack, not dirt.
     */
    public static BlockPos build(ServerLevel level, RivalTribe r, int x, int z, int groundY) {
        Map<CampPlan.Pos, String> plan = plan(level, r, new BlockPos(x, groundY, z));
        CampPlan.Pos t = CampPlan.totem(turns(r));
        // World position of the plan's origin (the fire, at ground level).
        BlockPos fire = new BlockPos(x - t.x(), groundY - 1, z - t.z());
        clearTrees(level, fire);
        if (r.nether()) Rivals.levelGround(level, fire.above(), CampPlan.RADIUS, dev.primordia.core.tribe.NetherCampRules.CLEAR_ABOVE,
                Blocks.NETHERRACK.defaultBlockState());
        else {
            Rivals.levelGround(level, fire.above(), CampPlan.RADIUS);
            Rivals.taper(level, fire.above(), CampPlan.RADIUS); // graded into the land, not a pad with sheer sides
        }
        place(level, fire, plan);
        Rivals.stockBarrels(level, fire.above(), CampPlan.REACH, r.seed(), r.nether());
        return fire.offset(t.x(), t.y(), t.z());
    }

    /**
     * Builds any camp plan (a planet's people's, say) with its fire's ground at {@code fire}: the trees come down, the
     * clearing is levelled and graded into the land with {@code ground} over {@code under}, and the blocks go in, hanging ones last. The barrels stay empty.
     */
    public static void buildPlan(ServerLevel level, BlockPos fire, Map<CampPlan.Pos, String> plan, BlockState ground, BlockState under) {
        clearTrees(level, fire);
        Rivals.levelGround(level, fire.above(), CampPlan.RADIUS, Rivals.CAMP_STEEP + 6, Rivals.CAMP_STEEP + 4, under);
        Rivals.taper(level, fire.above(), CampPlan.RADIUS, ground, under);
        place(level, fire, plan);
    }

    private static void place(ServerLevel level, BlockPos fire, Map<CampPlan.Pos, String> plan) {
        List<Map.Entry<CampPlan.Pos, String>> later = new ArrayList<>();
        for (var e : plan.entrySet()) {
            if (hangs(e.getValue())) later.add(e);
            else put(level, fire, e.getKey(), e.getValue());
        }
        for (var e : later) put(level, fire, e.getKey(), e.getValue());
    }

    /** The things of a tribe's camp that go with the ground under them ({@link CampBlocks.Thing}). */
    private static final List<String> THINGS = List.of("primordia:log_seat", "primordia:food_basket", "primordia:spear_stand", "primordia:training_dummy");

    /** Blocks that need something under or behind them. */
    static boolean hangs(String block) {
        return block.contains("banner") || block.contains("carpet") || block.contains("ladder") || block.contains("dead_bush")
                || block.contains("poppy") || block.contains("dandelion") || block.contains("cornflower") || block.contains("daisy")
                || block.contains("sweet_berry") || block.contains("rival_totem[half=upper") || block.endsWith("_roots")
                || block.contains("torch") || block.contains("lily_pad") || THINGS.stream().anyMatch(block::startsWith);
    }

    private static void put(ServerLevel level, BlockPos fire, CampPlan.Pos p, String block) {
        BlockPos at = fire.offset(p.x(), p.y(), p.z());
        if (!level.isLoaded(at) || level.getBlockState(at).getDestroySpeed(level, at) < 0) return;
        Optional<BlockState> s = Building.stateOf(block);
        if (s.isEmpty()) return;
        // Fences and walls join up with their neighbours; hanging things go in as planned (a banner on a fence post
        // would otherwise be judged unsupported and dropped).
        BlockState want = hangs(block) ? s.get() : Block.updateFromNeighbourShapes(s.get(), level, at);
        level.setBlock(at, want, Block.UPDATE_CLIENTS);
    }

    /** Takes down trees over the clearing, so no trunk stands in a hut or floats over its roof. */
    static void clearTrees(ServerLevel level, BlockPos fire) {
        int r = CampPlan.REACH + 2;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++)
                for (int dy = 1; dy <= Building.CLEAR_ABOVE + 8; dy++) {
                    at.set(fire.getX() + dx, fire.getY() + dy, fire.getZ() + dz);
                    if (level.isLoaded(at) && Building.treePart(level.getBlockState(at)))
                        level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
    }
}
