package dev.primordia.neoforge.goods;

import dev.primordia.core.tribe.MusicRules.Instrument;
import dev.primordia.neoforge.tribe.RivalMusic;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * A tribal instrument other than the Hide Drum: the Reed Flute and the Tusk Horn. Rival tribes are befriended by
 * music ({@link RivalMusic}): bigger tribes call for more kinds of instrument, so a chief collects all three. Played
 * anywhere else it is a tune, and a strong Dance for a wild creature you are impressing, like the drum.
 */
public class InstrumentItem extends Item {
    /** Use cooldown in the open, and while answering a rival chief's calls. */
    public static final int COOLDOWN = 40, CALL_COOLDOWN = 10;
    private final Instrument kind;

    public InstrumentItem(Instrument kind, Properties props) {
        super(props);
        this.kind = kind;
    }

    public Instrument kind() { return kind; }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        int cooldown = COOLDOWN;
        if (player instanceof ServerPlayer sp) {
            if (RivalMusic.played(sp, kind)) cooldown = CALL_COOLDOWN;
            else {
                RivalMusic.phrase(sp.serverLevel(), sp.position(), kind, 1.0f);
                HideDrumItem.dance(sp);
            }
        }
        player.getCooldowns().addCooldown(this, cooldown);
        return InteractionResultHolder.consume(player.getItemInHand(hand));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Notify.text("goods.instrument_item.play_at_rival_totem").withStyle(ChatFormatting.GRAY));
        lines.add(Notify.text("goods.instrument_item.bigger_tribes_want_more").withStyle(ChatFormatting.GRAY));
    }
}
