package dev.primordia.neoforge.civ.rival;

import com.mojang.serialization.MapCodec;
import dev.primordia.neoforge.claim.ClaimExempt;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A rival city's Hall, on its plaza under the city bell: the place to talk to it. Anyone may use it on the city's
 * claimed land ({@link ClaimExempt}); it can't be broken. Using it shows the city's card in chat and meets the city.
 */
public class RivalHallBlock extends Block implements ClaimExempt {
    public static final MapCodec<RivalHallBlock> CODEC = simpleCodec(RivalHallBlock::new);

    public RivalHallBlock(Properties props) {
        super(props);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer p) RivalCityWorld.hallUsed(p, pos);
        return InteractionResult.sidedSuccess(level.isClientSide());
    }
}
