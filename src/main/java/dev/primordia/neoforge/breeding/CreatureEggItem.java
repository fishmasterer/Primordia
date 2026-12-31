package dev.primordia.neoforge.breeding;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.breeding.BreedingRules;
import dev.primordia.neoforge.Primordia;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * A creature egg. Set it down on a block and it incubates; warm it next to a Nest or a fire to hatch it faster.
 * Whoever sets it down raises the hatchling, so eggs can be traded.
 */
public class CreatureEggItem extends Item {
    public CreatureEggItem(Properties props) {
        super(props);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        ItemStack stack = ctx.getItemInHand();
        EggData data = stack.get(Primordia.EGG_DATA.get());
        if (data == null) return InteractionResult.FAIL;
        BlockPlaceContext place = new BlockPlaceContext(ctx);
        if (!place.canPlace()) return InteractionResult.FAIL;
        BlockPos pos = place.getClickedPos();
        Level level = ctx.getLevel();
        BlockState state = Primordia.CREATURE_EGG.get().defaultBlockState();
        if (!state.canSurvive(level, pos)) return InteractionResult.FAIL;
        if (!level.isClientSide) {
            level.setBlock(pos, state, 3);
            if (level.getBlockEntity(pos) instanceof EggBlockEntity egg) egg.setDown(stack, data, ctx.getPlayer());
            level.playSound(null, pos, PrimordiaSounds.EGG_LAY.get(), SoundSource.BLOCKS, 1.0f, 1.0f);
            if (ctx.getPlayer() != null) {
                boolean speaks = level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof EggBlockEntity egg && egg.landSpeaks(server);
                ctx.getPlayer().displayClientMessage(speaks ? ((EggBlockEntity) level.getBlockEntity(pos)).state((ServerLevel) level)
                        : Notify.text("breeding.creature_egg_item.egg_will_hatch_in", BreedingRules.INCUBATION_TICKS / 1200), true);
            }
            stack.consume(1, ctx.getPlayer());
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public Component getName(ItemStack stack) {
        EggData data = stack.get(Primordia.EGG_DATA.get());
        return data == null ? super.getName(stack) : Notify.text("breeding.creature_egg_item.egg", data.genome().name());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        EggData data = stack.get(Primordia.EGG_DATA.get());
        if (data == null) {
            lines.add(Notify.text("breeding.creature_egg_item.empty_shell").withStyle(ChatFormatting.GRAY));
            return;
        }
        if (!data.parents().isEmpty()) lines.add(Notify.text("breeding.creature_egg_item.laid_by", data.parents()).withStyle(ChatFormatting.GRAY));
        for (String n : data.notes()) lines.add(Notify.text("breeding.creature_egg_item.mutation", n).withStyle(ChatFormatting.LIGHT_PURPLE));
        for (String id : data.lines()) lines.add(Notify.text("breeding.land." + id + ".line").withStyle(ChatFormatting.AQUA));
        if (stack.has(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA)) lines.add(Notify.text("breeding.creature_egg_item.goes_on").withStyle(ChatFormatting.GOLD));
        lines.add(Notify.text("breeding.creature_egg_item.place_incubate_moss_nest").withStyle(ChatFormatting.DARK_GRAY));
    }
}
