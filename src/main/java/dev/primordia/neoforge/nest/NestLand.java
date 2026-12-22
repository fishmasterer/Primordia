package dev.primordia.neoforge.nest;

import dev.primordia.core.nest.NestDawn;
import dev.primordia.core.nest.NestWork;
import dev.primordia.core.sim.Roles;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.tribe.Fetch;
import dev.primordia.neoforge.tribe.TribeGoals;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A look over a loaded Nest's ground: what Gatherers can pick there, what Hunters can hunt without taking the last of a
 * kind, and which wood and stone Builders can fetch. The dawn pay and the Work tab's "This land gives" read it.
 */
final class NestLand {
    private NestLand() {}

    /** What a hunted animal is worth, by weight: mostly meat, some hide or wool, some bone. */
    private static final Map<EntityType<?>, Map<Item, Integer>> KILLS = Map.of(
            EntityType.COW, Map.of(Items.BEEF, 2, Items.LEATHER, 1, Items.BONE, 1),
            EntityType.MOOSHROOM, Map.of(Items.BEEF, 2, Items.LEATHER, 1, Items.BONE, 1),
            EntityType.PIG, Map.of(Items.PORKCHOP, 3, Items.BONE, 1),
            EntityType.SHEEP, Map.of(Items.MUTTON, 2, Items.WHITE_WOOL, 1, Items.BONE, 1),
            EntityType.CHICKEN, Map.of(Items.CHICKEN, 3, Items.FEATHER, 1),
            EntityType.RABBIT, Map.of(Items.RABBIT, 3, Items.RABBIT_HIDE, 1));

    static NestDawn.Land look(ServerLevel level, NestBlockEntity nest) {
        BlockPos at = nest.getBlockPos();
        int radius = nest.radius();
        Map<String, Integer> plants = new LinkedHashMap<>(), fetched = new LinkedHashMap<>(), hunted = new LinkedHashMap<>();
        Map<Block, String> yields = new HashMap<>();
        for (BlockPos p : NestJobs.find(level, at, radius, 8, NestGoals.PLANT, 4096)) {
            BlockState s = level.getBlockState(p);
            // Tall plants count by the stalk: only what stands over the lowest block is cut.
            if (NestGoals.tallPlant(s) && !(level.getBlockState(p.below()).is(s.getBlock()) && !level.getBlockState(p.below(2)).is(s.getBlock()))) continue;
            plants.merge(yields.computeIfAbsent(s.getBlock(), b -> plantYield(level, p, s)), 1, Integer::sum);
        }
        // Trees, rock and forage, from a grid of columns: every one near a small Nest, every other near a large one.
        int step = radius > 24 ? 2 : 1, grass = 0, water = 0;
        for (int dx = -radius; dx <= radius; dx += step)
            for (int dz = -radius; dz <= radius; dz += step) {
                if (dx * dx + dz * dz > radius * radius || !level.hasChunk((at.getX() + dx) >> 4, (at.getZ() + dz) >> 4)) continue;
                BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.offset(dx, 0, dz));
                BlockPos ground = top.below();
                if (Math.abs(ground.getY() - at.getY()) > 24) continue;
                BlockState s = level.getBlockState(ground);
                if (s.is(net.minecraft.tags.BlockTags.LOGS)) {
                    if (Fetch.treeLog(level, ground, "")) fetched.merge(id(s.getBlock().asItem()), step * step, Integer::sum);
                } else if (Fetch.rockFace(level, ground)) fetched.merge(id(Items.COBBLESTONE), step * step, Integer::sum);
                else if (s.getFluidState().is(FluidTags.WATER)) water++;
                else if (TribeGoals.forageValue(level, top) > 0) grass++;
            }
        double r = radius + NestWork.HUNT_BEYOND;
        for (Animal a : level.getEntitiesOfClass(Animal.class, new AABB(at).inflate(r, 12, r), a -> KILLS.containsKey(a.getType()) && TribeGoals.prey(null, a)))
            KILLS.get(a.getType()).forEach((item, n) -> hunted.merge(id(item), n, Integer::sum));
        Map<String, Map<String, Integer>> gives = new LinkedHashMap<>();
        if (!plants.isEmpty()) gives.put(Roles.GATHERER, plants);
        if (!hunted.isEmpty()) gives.put(Roles.HUNTER, hunted);
        if (!fetched.isEmpty()) gives.put(Roles.BUILDER, fetched);
        return new NestDawn.Land(gives, water > grass ? id(Items.COD) : grass > 0 || water > 0 ? id(Items.BEETROOT) : "");
    }

    private static String id(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    /** What picking this plant is for: its food if it has any, else its first drop. */
    private static String plantYield(ServerLevel level, BlockPos p, BlockState s) {
        if (s.is(Blocks.MELON)) return id(Items.MELON);
        if (s.is(Blocks.SWEET_BERRY_BUSH)) return id(Items.SWEET_BERRIES);
        if (s.is(net.minecraft.tags.BlockTags.CAVE_VINES)) return id(Items.GLOW_BERRIES);
        BlockState ripe = s.getBlock() instanceof CropBlock crop ? crop.getStateForAge(crop.getMaxAge()) : s;
        List<ItemStack> drops = Block.getDrops(ripe, level, p, null);
        return drops.stream().filter(d -> NestJobs.foodValue(d) > 0).findFirst().or(() -> drops.stream().filter(d -> !d.isEmpty()).findFirst())
                .map(d -> id(d.getItem())).orElseGet(() -> id(s.getBlock().asItem()));
    }
}
