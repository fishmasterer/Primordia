package dev.primordia.neoforge.goods;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.entity.Bonds;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.team.Teams;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;

import java.util.List;

/**
 * A shared meal. Like a cake it is eaten a slice at a time, but anyone can take a slice even when full, and each
 * slice gives a short Regeneration and heals every befriended creature on the eater's side within
 * {@link #RADIUS} blocks. The eater's own pack also counts it as being fed (bond). Spore's tribal feast.
 */
public class FeastCakeBlock extends CakeBlock {
    public static final double RADIUS = 8;
    public static final int NUTRITION = 3, REGEN_TICKS = 160;
    public static final float CREATURE_HEAL = 6;

    public FeastCakeBlock(Properties props) {
        super(props);
    }

    /** Candles don't go on it (the vanilla cake would swap it for a candle cake). */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        slice(level, pos, state, player);
        return InteractionResult.CONSUME;
    }

    /** Eats one slice. Returns how many creatures it healed. */
    public static int slice(Level level, BlockPos pos, BlockState state, Player player) {
        player.awardStat(Stats.EAT_CAKE_SLICE);
        player.getFoodData().eat(NUTRITION, 0.4f);
        player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, REGEN_TICKS, 0));
        level.playSound(null, pos, PrimordiaSounds.EAT.get(), SoundSource.PLAYERS, 0.8f, 1.0f);
        int bites = state.getValue(BITES);
        level.gameEvent(player, GameEvent.EAT, pos);
        if (bites < MAX_BITES) level.setBlock(pos, state.setValue(BITES, bites + 1), 3);
        else {
            level.removeBlock(pos, false);
            level.gameEvent(player, GameEvent.BLOCK_DESTROY, pos);
        }
        int healed = 0;
        List<CreatureEntity> near = level.getEntitiesOfClass(CreatureEntity.class, new AABB(pos).inflate(RADIUS),
                c -> c.isAlive() && c.isTame() && !c.isDowned() && Teams.allied(c, player));
        ItemStack slice = new ItemStack(Goods.FEAST_CAKE_ITEM.get());
        for (CreatureEntity c : near) {
            c.heal(CREATURE_HEAL);
            if (player instanceof ServerPlayer sp && c.isOwnedBy(player) && c.groupOwner().isEmpty()) Bonds.fed(c, sp, slice);
            level.broadcastEntityEvent(c, (byte) 7); // hearts
            healed++;
        }
        if (level instanceof ServerLevel sl)
            sl.sendParticles(ParticleTypes.HEART, pos.getX() + 0.5, pos.getY() + 0.8, pos.getZ() + 0.5, 3, 0.3, 0.2, 0.3, 0);
        return healed;
    }
}
