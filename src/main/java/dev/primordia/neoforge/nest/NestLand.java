package dev.primordia.neoforge.nest;

import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.nest.NestDawn;
import dev.primordia.core.nest.NestWork;
import dev.primordia.core.sim.Roles;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.tribe.Fetch;
import dev.primordia.neoforge.tribe.TribeGoals;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.AbstractFish;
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
            EntityType.COD, Map.of(Items.COD, 1),
            EntityType.SALMON, Map.of(Items.SALMON, 1),
            EntityType.TROPICAL_FISH, Map.of(Items.TROPICAL_FISH, 1),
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
        Dwelling place = nest.place();
        for (BlockPos p : NestJobs.find(level, at, radius, NestPlaces.plantsUp(place), s -> NestPlaces.plant(place, s), 4096)) {
            BlockState s = level.getBlockState(p);
            if (place != Dwelling.LAND && (place == Dwelling.WATER || s.is(dev.primordia.neoforge.wild.CaveMeals.GRUB_NEST.get())) && !NestPlaces.ripe(level, p)) continue;
            // Tall plants count by the stalk: only what stands over the lowest block is cut.
            if (NestGoals.tallPlant(s) && !(level.getBlockState(p.below()).is(s.getBlock()) && !level.getBlockState(p.below(2)).is(s.getBlock()))) continue;
            plants.merge(yields.computeIfAbsent(s.getBlock(), b -> plantYield(level, p, s)), 1, Integer::sum);
        }
        // Trees, rock and forage, from a grid of columns: every one near a small Nest, every other near a large one.
        int step = radius > 24 ? 2 : 1, grass = 0, water = 0;
        Map<Item, Integer> found = new HashMap<>();
        if (place == Dwelling.UNDERGROUND) {
            for (BlockPos p : NestPlaces.floors(level, nest).spots()) {
                if (!NestJobs.inGround(nest, p, 0)) continue;
                for (BlockPos q : new BlockPos[]{p, p.below()}) if (NestPlaces.forage(place, level, q) instanceof Item i) found.merge(i, 1, Integer::sum);
                for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                    if (NestPlaces.forage(place, level, p.relative(d).below()) == Items.COD) found.merge(Items.COD, 1, Integer::sum);
                    if (Fetch.rockFace(level, p.relative(d))) fetched.merge(id(Items.COBBLESTONE), 1, Integer::sum);
                }
            }
        } else if (place == Dwelling.WATER) {
            for (int dx = -radius; dx <= radius; dx += step) for (int dz = -radius; dz <= radius; dz += step) {
                if (dx * dx + dz * dz > radius * radius) continue;
                NestPlaces.spot(level, nest, dx, dz).ifPresent(p -> {
                    Fetch.bed(level, p.below(2)).ifPresent(id -> fetched.merge(id, 1, Integer::sum));
                    for (BlockPos q : new BlockPos[]{p, p.below()}) if (NestPlaces.forage(place, level, q) instanceof Item i) found.merge(i, 1, Integer::sum);
                });
            }
        } else for (int dx = -radius; dx <= radius; dx += step)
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
        for (LivingEntity a : prey(level, nest, radius + NestWork.HUNT_BEYOND, null))
            if (KILLS.containsKey(a.getType())) KILLS.get(a.getType()).forEach((item, n) -> hunted.merge(id(item), n, Integer::sum));
        Map<String, Map<String, Integer>> gives = new LinkedHashMap<>();
        if (!plants.isEmpty()) gives.put(Roles.GATHERER, plants);
        if (!hunted.isEmpty()) gives.put(Roles.HUNTER, hunted);
        if (!fetched.isEmpty()) gives.put(Roles.BUILDER, fetched);
        if (place != Dwelling.LAND) return new NestDawn.Land(gives, found.entrySet().stream().max(Map.Entry.<Item, Integer>comparingByValue().thenComparing(e -> id(e.getKey()))).map(e -> id(e.getKey())).orElse(""));
        return new NestDawn.Land(gives, water > grass ? id(Items.COD) : grass > 0 || water > 0 ? id(Items.BEETROOT) : "");
    }

    /** Fish a Reef Nest's Hunters catch: the game's own shoals that are good to eat. */
    static boolean catchable(LivingEntity e) {
        return e.getType() == EntityType.COD || e.getType() == EntityType.SALMON || e.getType() == EntityType.TROPICAL_FISH;
    }

    /**
     * What a Nest's Hunters may take within {@code r} blocks: animals on land, only those that can be walked to round a
     * Den, and fish round a Reef Nest. The last few of a kind are always left.
     */
    static List<? extends LivingEntity> prey(ServerLevel level, NestBlockEntity nest, int r, CreatureEntity hunter) {
        BlockPos at = nest.getBlockPos();
        Dwelling place = nest.place();
        if (place == Dwelling.WATER) {
            List<AbstractFish> shoal = level.getEntitiesOfClass(AbstractFish.class, new AABB(at).inflate(r, 24, r), f -> f.isAlive() && catchable(f) && NestJobs.inGround(nest, f.blockPosition(), NestWork.HUNT_BEYOND));
            return shoal.stream().filter(f -> dev.primordia.core.tribe.TribeWorkRules.aboveBreedingFloor((int) shoal.stream().filter(o -> o.getType() == f.getType()).count())).toList();
        }
        var floors = place == Dwelling.UNDERGROUND ? NestPlaces.floors(level, nest) : null;
        return level.getEntitiesOfClass(Animal.class, new AABB(at).inflate(r, 12, r), a -> NestJobs.inGround(nest, a.blockPosition(), NestWork.HUNT_BEYOND)
                && (floors == null || floors.level(a.blockPosition(), 1).isPresent()) && TribeGoals.prey(hunter, a));
    }

    private static String id(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    /** What picking this plant is for: its food if it has any, else its first drop. */
    private static String plantYield(ServerLevel level, BlockPos p, BlockState s) {
        if (s.is(dev.primordia.neoforge.wild.SeaMeals.SHELL_BED.get())) return id(dev.primordia.neoforge.wild.SeaMeals.SHELL_MEAT.get());
        if (s.is(dev.primordia.neoforge.wild.CaveMeals.GRUB_NEST.get())) return id(dev.primordia.neoforge.wild.CaveMeals.GRUBS.get());
        if (s.is(Blocks.MELON)) return id(Items.MELON);
        if (s.is(Blocks.SWEET_BERRY_BUSH)) return id(Items.SWEET_BERRIES);
        if (s.is(net.minecraft.tags.BlockTags.CAVE_VINES)) return id(Items.GLOW_BERRIES);
        BlockState ripe = s.getBlock() instanceof CropBlock crop ? crop.getStateForAge(crop.getMaxAge()) : s;
        List<ItemStack> drops = Block.getDrops(ripe, level, p, null);
        return drops.stream().filter(d -> NestJobs.foodValue(d) > 0).findFirst().or(() -> drops.stream().filter(d -> !d.isEmpty()).findFirst())
                .map(d -> id(d.getItem())).orElseGet(() -> id(s.getBlock().asItem()));
    }
}
