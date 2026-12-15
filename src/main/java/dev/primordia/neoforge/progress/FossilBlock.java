package dev.primordia.neoforge.progress;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Found underground everywhere in the Overworld. Mining one with a pickaxe gives DNA, and sometimes a part
 * that belongs to the biome it was found in (see each part's "unlock" in its JSON).
 */
public class FossilBlock extends Block {
    public FossilBlock(Properties props) {
        super(props);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (level instanceof ServerLevel server && player instanceof ServerPlayer sp
                && (sp.isCreative() || sp.hasCorrectToolForDrops(state, level, pos))) {
            Progression.openFossil(sp, server, pos);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }
}
