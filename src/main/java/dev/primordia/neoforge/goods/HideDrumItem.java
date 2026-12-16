package dev.primordia.neoforge.goods;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.social.Display;
import dev.primordia.neoforge.clock.WorldClock;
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
 * A tribal instrument (Spore's social tools). Played near a wild creature you are impressing, it counts as a
 * Dance with {@link #BONUS} extra power, so a body with weak social parts can still win friends. Played at a
 * rival tribe's Totem by its rival chief, once a day, it is a performance that warms them like a large gift
 * (see {@code Rivals.use}).
 */
public class HideDrumItem extends Item {
    public static final int BONUS = 2, COOLDOWN = 40;
    /** How much a rival's meter rises for a performance, and how often it can be given. */
    public static final int RIVAL_METER = 6;
    public static final long RIVAL_EVERY = 24000;

    public HideDrumItem(Properties props) { super(props); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer sp) play(sp);
        player.getCooldowns().addCooldown(this, COOLDOWN);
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
        int power = Math.max(0, Social.power(p, Display.DANCE)) + BONUS;
        int answered = 0;
        for (CreatureEntity c : p.serverLevel().getEntitiesOfClass(CreatureEntity.class,
                new AABB(p.blockPosition()).inflate(dev.primordia.core.social.SocialRules.RANGE), c -> c.impress().includes(p))) {
            c.impress().answer(c, p, Display.DANCE, power);
            answered++;
        }
        return answered;
    }

    /** True (and spends the day's performance) if this rival hasn't heard the player's drum today. */
    public static boolean perform(ServerPlayer p, java.util.UUID rival) {
        if (!WorldClock.tryCooldown(p.server, "hide_drum_" + rival, p.getUUID(), RIVAL_EVERY)) {
            p.displayClientMessage(Component.literal("They heard your drum today. Come back tomorrow."), true);
            return false;
        }
        sound(p);
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.literal("Play it while impressing a wild creature: a strong Dance.").withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal("Play it at a rival Totem once a day to win them over.").withStyle(ChatFormatting.GRAY));
    }
}
