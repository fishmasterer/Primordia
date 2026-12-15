package dev.primordia.neoforge.entity;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.form.Forms;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

import java.util.Optional;

/**
 * Your home. The first right-click hatches you: you become your creature. After that, right-clicking it opens
 * the editor for your own body. Either way it becomes your respawn point, like a bed you can use by day.
 */
public class NestBlock extends Block {
    /** How close to a Nest you must be to save edits to your body. */
    public static final int EDIT_RANGE = 6;

    public NestBlock(Properties props) {
        super(props);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        sp.setRespawnPosition(server.dimension(), pos.above(), sp.getYRot(), true, false);
        if (!Forms.isEvolved(sp)) {
            hatch(sp);
            server.playSound(null, pos, SoundEvents.TURTLE_EGG_HATCH, SoundSource.BLOCKS, 1.0f, 1.0f);
            sp.sendSystemMessage(Component.literal("You hatched as a creature! Right-click your Nest again to evolve your body.")
                    .withStyle(ChatFormatting.GREEN));
        } else {
            Primordia.openSelfEditor(sp);
        }
        return InteractionResult.CONSUME;
    }

    public static void hatch(ServerPlayer sp) {
        var g = Presets.ALL.get("starter").apply(sp.getUUID());
        Forms.set(sp, Optional.of(dev.primordia.core.genome.GenomeEdits.withName(g, sp.getName().getString())));
    }

    /** True if a Nest is within {@link #EDIT_RANGE} blocks of {@code pos}. */
    public static boolean nestNear(Level level, BlockPos pos) {
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-EDIT_RANGE, -3, -EDIT_RANGE), pos.offset(EDIT_RANGE, 3, EDIT_RANGE))) {
            if (level.getBlockState(p).is(Primordia.NEST.get())) return true;
        }
        return false;
    }
}
