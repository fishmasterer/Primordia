package dev.primordia.neoforge.form;

import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.work.BodyWork;
import dev.primordia.core.work.BodyWork.Kind;
import dev.primordia.core.work.WorkMoves;
import dev.primordia.core.work.WorkMoves.At;
import dev.primordia.neoforge.civ.vehicle.Works;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.nest.PackSkills;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

/** A player's move on the block they look at: {@link WorkMoves} in Minecraft's world. Each block goes as one broken bare does ({@link BareWork#take}). */
final class WorkStrikes {
    private WorkStrikes() {}

    /** The block a player's move would work on, or null: none in reach, a creature in the way, a tool in hand, or a body that does no work. */
    @Nullable
    static BlockPos aim(ServerPlayer p) {
        if (BareWork.holdsTool(p) || p.isCreative() || p.isSpectator() || BareWork.of(p).isEmpty()) return null;
        if (!(p.pick(p.blockInteractionRange(), 1, false) instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return null;
        Vec3 eye = p.getEyePosition();
        if (ProjectileUtil.getEntityHitResult(p, eye, hit.getLocation(), new AABB(eye, hit.getLocation()).inflate(1), (Entity e) -> e.isPickable() && !e.isSpectator(), eye.distanceToSqr(hit.getLocation())) != null)
            return null;
        return hit.getBlockPos().immutable();
    }

    /**
     * A move lands on the block it was aimed at.
     *
     * @param gives the parts that give the move
     * @param at    from {@link #aim}, as the move began
     * @return how many blocks it took
     */
    static int land(ServerPlayer p, Predicate<PartDefinition> gives, @Nullable BlockPos at) {
        if (at == null || BareWork.holdsTool(p) || p.isCreative() || !p.canInteractWithBlock(at, 1) || !p.serverLevel().isLoaded(at)) return 0;
        Genome g = Forms.genome(p).orElse(null);
        if (g == null) return 0;
        BlockState hit = p.serverLevel().getBlockState(at);
        for (WorkMoves m : WorkMoves.values()) {
            int tier = on(hit, m) && BareWork.kinds(hit).contains(m.kind) ? WorkMoves.tier(g, PartDataLoader.INSTANCE, gives, m.kind) : 0;
            if (tier == 0) continue;
            int n = switch (m) {
                case FELL -> fell(p, at, hit, tier);
                case CRACK -> crack(p, at, hit, tier);
                case SWEEP -> sweep(p, at, hit, tier);
            };
            if (n > 0) return n;
        }
        return 0;
    }

    /** What each is for. Nothing that holds or does something (a furnace, a spawner, a Town Hall) is cracked at one blow. */
    private static boolean on(BlockState s, WorkMoves m) {
        return switch (m) {
            case FELL -> s.is(BlockTags.LOGS);
            case CRACK -> !s.hasBlockEntity();
            case SWEEP -> s.getBlock() instanceof CropBlock c && c.isMaxAge(s);
        };
    }

    /** Whether a part that gives this move works on the block it is aimed at. */
    static boolean fits(ServerPlayer p, MoveRules.Kind move, BlockPos at) {
        BlockState s = p.serverLevel().getBlockState(at);
        return BareWork.gets(p, s) && Forms.genome(p).filter(g -> Arrays.stream(WorkMoves.values()).anyMatch(m -> on(s, m) && BareWork.kinds(s).contains(m.kind)
                && WorkMoves.tier(g, PartDataLoader.INSTANCE, d -> d.moves().contains(move.id()), m.kind) > 0)).isPresent();
    }

    private static Function<At, BlockState> round(ServerLevel level, BlockPos at) { return a -> level.getBlockState(at.offset(a.x(), a.y(), a.z())); }

    private static int fell(ServerPlayer p, BlockPos at, BlockState hit, int tier) {
        var round = round(p.serverLevel(), at);
        return take(p, at, Kind.WOOD, WorkMoves.fell(tier, a -> round.apply(a).is(hit.getBlock()),
                a -> round.apply(a).getBlock() instanceof LeavesBlock && !round.apply(a).getValue(LeavesBlock.PERSISTENT), a -> Works.built(round.apply(a))));
    }

    private static int crack(ServerPlayer p, BlockPos at, BlockState hit, int tier) {
        var round = round(p.serverLevel(), at);
        return take(p, at, Kind.STONE, WorkMoves.crack(tier, a -> round.apply(a).is(hit.getBlock())));
    }

    /** One after another. If the one that was hit may not go, none do. */
    private static int take(ServerPlayer p, BlockPos at, Kind kind, List<At> all) {
        int n = 0;
        for (At a : all) {
            if (BareWork.take(p, at.offset(a.x(), a.y(), a.z()), kind)) n++;
            else if (n == 0) return 0;
        }
        return n;
    }

    private static int sweep(ServerPlayer p, BlockPos at, BlockState hit, int tier) {
        CropBlock crop = (CropBlock) hit.getBlock();
        Direction right = p.getDirection().getClockWise();
        var round = round(p.serverLevel(), at);
        int n = 0;
        for (At a : WorkMoves.sweep(tier, right.getStepX(), right.getStepZ(), a -> round.apply(a).is(crop) && crop.isMaxAge(round.apply(a)))) {
            if (reap(p, at.offset(a.x(), a.y(), a.z()))) n++;
            else if (n == 0) return 0;
        }
        return n;
    }

    /** Harvests a ripe crop and plants it again from what it gave. */
    private static boolean reap(ServerPlayer p, BlockPos at) {
        ServerLevel level = p.serverLevel();
        BlockState ripe = level.getBlockState(at);
        if (!BareWork.may(p, at, ripe)) return false;
        level.levelEvent(2001, at, Block.getId(ripe));
        for (var drop : PackSkills.reap(level, at, p)) Block.popResource(level, at, drop);
        p.awardStat(net.minecraft.stats.Stats.BLOCK_MINED.get(ripe.getBlock()));
        p.causeFoodExhaustion(BareWork.PLAIN + BodyWork.EXHAUSTION);
        return true;
    }
}
