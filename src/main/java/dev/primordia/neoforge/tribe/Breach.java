package dev.primordia.neoforge.tribe;

import dev.primordia.core.tribe.LowTribeRules;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Raiders of the caves come through the rock (docs/low-tribes.md): to a camp with no way in they dig one, straight and three
 * wide, through natural rock only, and it closes behind them when the raid is over. Never through anything built.
 */
final class Breach {
    private Breach() {}

    /** What stood where a tunnel is now, by the tribe it leads to. */
    private record Tunnel(Map<BlockPos, BlockState> was) {}
    private static final ServerScoped<Map<UUID, Tunnel>> OPEN = ServerScoped.of(HashMap::new); // memory-only: a server that stops ends its raids first, which closes them; after a crash a tunnel stays

    /** Digs a tunnel into the camp from about {@code angle}. Gives the floor spots at its far end; empty if there is no rock to come through. */
    static List<BlockPos> dig(ServerLevel level, UUID tribe, BlockPos totem, double angle) {
        if (OPEN.get().containsKey(tribe) || !level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) return List.of();
        double ax = Math.cos(angle), az = Math.sin(angle);
        List<Direction> ways = Direction.Plane.HORIZONTAL.stream().sorted(Comparator.comparingDouble(d -> -(d.getStepX() * ax + d.getStepZ() * az))).toList();
        List<BlockPos> floors = CampGround.look(level, totem, LowTribeRules.BREACH_NEAR).spots().stream()
                .filter(p -> Math.abs(p.getY() - totem.getY()) <= 4).sorted(Comparator.comparingDouble(p -> p.distSqr(totem))).toList();
        for (Direction d : ways) for (BlockPos p : floors) {
            if (CampGround.clear(level, p.relative(d))) continue; // not at a wall
            Map<BlockPos, BlockState> was = through(level, p, d);
            if (was.isEmpty()) continue;
            was.keySet().forEach(q -> level.setBlock(q, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL));
            OPEN.get().put(tribe, new Tunnel(was));
            CampGround.forget();
            CampWay.forget();
            BlockPos mouth = p.relative(d);
            level.playSound(null, mouth, SoundEvents.DEEPSLATE_BREAK, SoundSource.HOSTILE, 2, 0.6f);
            level.playSound(null, mouth, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.HOSTILE, 0.8f, 0.5f);
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, was.get(mouth.above()) == null ? Blocks.STONE.defaultBlockState() : was.get(mouth.above())), mouth.getX() + 0.5, mouth.getY() + 1, mouth.getZ() + 0.5, 60, 0.8, 1, 0.8, 0.1);
            List<BlockPos> ends = new ArrayList<>();
            Direction side = d.getClockWise();
            for (int i = LowTribeRules.BREACH; i > LowTribeRules.BREACH - 4; i--) for (int s : new int[]{0, 1, -1}) ends.add(p.relative(d, i).relative(side, s));
            return ends;
        }
        return List.of();
    }

    /** The rock a tunnel from {@code p} out that way would take, or nothing if something built, some water or a cave is in the way. */
    private static Map<BlockPos, BlockState> through(ServerLevel level, BlockPos p, Direction d) {
        Direction side = d.getClockWise();
        Map<BlockPos, BlockState> out = new LinkedHashMap<>();
        for (int i = 1; i <= LowTribeRules.BREACH + 1; i++) for (int s = -2; s <= 2; s++) for (int y = -1; y <= 3; y++) {
            BlockPos q = p.relative(d, i).relative(side, s).above(y);
            if (!level.isLoaded(q)) return Map.of();
            BlockState b = level.getBlockState(q);
            boolean inside = i <= LowTribeRules.BREACH && Math.abs(s) <= 1 && y >= 0 && y < 3;
            if (inside ? !rock(b) : !b.getFluidState().isEmpty() || !b.isSolidRender(level, q) && y < 0) return Map.of();
            if (inside) out.put(q, b);
        }
        return out;
    }

    private static boolean rock(BlockState s) {
        return s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.DIRT) || s.is(Blocks.GRAVEL) || s.is(Blocks.DRIPSTONE_BLOCK) || s.is(Blocks.CALCITE);
    }

    /** The raid is over: the rock closes again, but on nobody, and not over anything put there. */
    static void close(ServerLevel level, UUID tribe) {
        Tunnel t = OPEN.get().remove(tribe);
        if (t == null) return;
        t.was().forEach((p, s) -> {
            if (level.getBlockState(p).isAir() && level.getEntitiesOfClass(LivingEntity.class, new AABB(p).inflate(1), LivingEntity::isAlive).isEmpty()) level.setBlock(p, s, Block.UPDATE_ALL);
        });
        CampGround.forget();
        CampWay.forget();
    }
}
