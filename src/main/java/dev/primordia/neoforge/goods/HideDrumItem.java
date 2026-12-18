package dev.primordia.neoforge.goods;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.social.Display;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.social.Social;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import java.util.List;

/**
 * A tribal instrument, the first a chief makes (the others are {@link InstrumentItem}s). Played near a wild creature
 * you are impressing, it counts as a Dance with {@link #BONUS} extra power, so a body with weak social parts can
 * still win friends. Used on a rival tribe's Totem it starts a performance, and during one it answers the rival
 * chief's call for the drum ({@code RivalMusic}).
 */
public class HideDrumItem extends Item {
    public static final int BONUS = 2, COOLDOWN = 40;
    public HideDrumItem(Properties props) { super(props); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        int cooldown = COOLDOWN;
        if (player instanceof ServerPlayer sp) {
            if (dev.primordia.neoforge.tribe.RivalMusic.played(sp, dev.primordia.core.tribe.MusicRules.Instrument.DRUM)) cooldown = InstrumentItem.CALL_COOLDOWN;
            else {
                play(sp);
                InstrumentItem.rouse(sp, dev.primordia.core.tribe.MusicRules.Instrument.DRUM);
            }
        }
        player.getCooldowns().addCooldown(this, cooldown);
        return InteractionResultHolder.consume(player.getItemInHand(hand));
    }

    public static void sound(ServerPlayer p) {
        Level level = p.level();
        for (int i = 0; i < 3; i++) {
            int delay = i * 5;
            float pitch = 0.6f + 0.1f * i;
            p.server.tell(new net.minecraft.server.TickTask(p.server.getTickCount() + delay,
                    () -> level.playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_DRUM.get(), SoundSource.PLAYERS, 1.0f, pitch)));
        }
        p.serverLevel().sendParticles(ParticleTypes.NOTE, p.getX(), p.getY() + 2.1, p.getZ(), 4, 0.4, 0.2, 0.4, 1);
    }

    /** Plays for the creatures around. Returns how many encounters it answered. */
    public static int play(ServerPlayer p) {
        sound(p);
        return dance(p);
    }

    /** Music as a Dance for the wild creatures the player is impressing. Returns how many encounters it answered. */
    public static int dance(ServerPlayer p) {
        int power = Math.max(0, Social.power(p, Display.DANCE)) + BONUS;
        int answered = 0;
        for (CreatureEntity c : p.serverLevel().getEntitiesOfClass(CreatureEntity.class,
                new AABB(p.blockPosition()).inflate(dev.primordia.core.social.SocialRules.RANGE), c -> c.impress().includes(p))) {
            c.impress().answer(c, p, Display.DANCE, power);
            answered++;
        }
        return answered;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Notify.text("goods.hide_drum_item.play_while_impressing_wild").withStyle(ChatFormatting.GRAY));
        lines.add(Notify.text("goods.hide_drum_item.play_at_rival_totem").withStyle(ChatFormatting.GRAY));
        lines.add(Notify.text("goods.instrument_item.rouse_tip_drum").withStyle(ChatFormatting.GRAY));
    }
}
