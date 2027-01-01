package dev.primordia.neoforge.form;

import dev.primordia.core.claim.ClaimAction;
import dev.primordia.core.work.BodyWork.Kind;
import dev.primordia.core.work.Grazing;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A player with a grazing mouth eats grass and leaves with an empty hand ({@link Grazing}). It is no meal as {@link Forms#ate} counts them: it pays
 * no DNA and teaches nothing. A held button sends a click every four ticks, and those are what is counted.
 */
public final class Grazes {
    private Grazes() {}

    private static final ServerScoped<Map<UUID, Grazing>> MOUTHFULS = ServerScoped.perPlayer(HashMap::new); // memory-only: what is being eaten right now

    static void register() { NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, Grazes::click); }

    private static boolean food(BlockState s) {
        return s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.SHORT_GRASS) || s.is(Blocks.TALL_GRASS) || s.is(Blocks.FERN) || s.is(Blocks.LARGE_FERN) || s.is(BlockTags.LEAVES);
    }

    /** Whether this player would eat this block now. Both sides know it. */
    private static boolean eats(Player p, BlockState s) {
        return food(s) && p.getMainHandItem().isEmpty() && !p.isUsingItem() && !p.isCreative() && !p.isSpectator() && p.getFoodData().needsFood()
                && !Forms.isDowned(p) && BareWork.of(p).containsKey(Kind.GRAZE);
    }

    /** For the movement of a player who holds the use button. */
    public static boolean looksAtFood(Player p) {
        return p.pick(p.blockInteractionRange(), 1, false) instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK && eats(p, p.level().getBlockState(hit.getBlockPos()));
    }

    /** Last, so that a claim or anything else has had its say. */
    private static void click(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || e.getHand() != InteractionHand.MAIN_HAND) return;
        BlockPos at = e.getPos();
        ServerLevel level = p.serverLevel();
        BlockState s = level.getBlockState(at);
        if (e.getUseBlock() == TriState.FALSE || !eats(p, s) || !Claims.may(p, level.dimension(), at, ClaimAction.BREAK)) {
            MOUTHFULS.get().remove(p.getUUID());
            return;
        }
        long now = level.getGameTime();
        Grazing g = Grazing.click(MOUTHFULS.get().get(p.getUUID()), at.asLong(), now);
        MOUTHFULS.get().put(p.getUUID(), g);
        level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.GENERIC_EAT, SoundSource.PLAYERS, 0.4f, 1.1f);
        var hit = e.getHitVec().getLocation();
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), hit.x, hit.y, hit.z, 4, 0.15, 0.1, 0.15, 0.02);
        if (!g.done()) return;
        MOUTHFULS.get().remove(p.getUUID());
        swallow(p, level, at, s);
    }

    private static void swallow(ServerPlayer p, ServerLevel level, BlockPos at, BlockState s) {
        if (!BareWork.may(p, at, s)) return;
        level.levelEvent(2001, at, Block.getId(s));
        if (s.is(Blocks.GRASS_BLOCK)) level.setBlockAndUpdate(at, Blocks.DIRT.defaultBlockState());
        else {
            // Both halves of a tall plant go at once, and neither drops anything.
            BlockPos other = !(s.getBlock() instanceof DoublePlantBlock) ? null : s.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.LOWER ? at.above() : at.below();
            if (other != null && level.getBlockState(other).is(s.getBlock())) level.setBlock(other, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_KNOWN_SHAPE);
            level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        p.getFoodData().eat(Grazing.FOOD, Grazing.MODIFIER);
    }
}
