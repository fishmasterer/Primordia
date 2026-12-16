package dev.primordia.neoforge.goods;

import dev.primordia.core.companion.Order;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.team.Teams;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * A rally call. Blowing it tells every online teammate where you are (direction and distance, with the horn heard
 * from your side), makes you glow for a few seconds so they can find you, and brings every befriended creature of
 * your side within {@link #PACK_RANGE} blocks running to you. Your own creatures switch to following you.
 */
public class CallHornItem extends Item {
    public static final int COOLDOWN = 20 * 30, GLOW_TICKS = 20 * 8;
    public static final double PACK_RANGE = 48;

    public CallHornItem(Properties props) { super(props); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer sp) {
            call(sp);
            dev.primordia.neoforge.tribe.Alliances.horn(sp); // at an allied rival's Totem: ask for a war party
        }
        player.getCooldowns().addCooldown(this, COOLDOWN);
        return InteractionResultHolder.consume(stack);
    }

    /** Blows the horn. Returns how many creatures answered. */
    public static int call(ServerPlayer p) {
        Level level = p.level();
        level.playSound(null, p.blockPosition(), SoundEvents.GOAT_HORN_SOUND_VARIANTS.get(0).value(), SoundSource.PLAYERS, 6.0f, 0.8f);
        p.addEffect(new MobEffectInstance(MobEffects.GLOWING, GLOW_TICKS, 0, false, false));
        for (ServerPlayer mate : Teams.onlineTeammates(p)) {
            if (mate == p) continue;
            if (mate.level() != level) {
                mate.sendSystemMessage(Component.literal(p.getScoreboardName() + " blew a Call Horn in another world.").withStyle(ChatFormatting.GOLD));
                continue;
            }
            Vec3 to = p.position().subtract(mate.position());
            mate.sendSystemMessage(Component.literal(p.getScoreboardName() + " calls you: " + (int) to.horizontalDistance()
                    + " blocks " + compass(to) + ".").withStyle(ChatFormatting.GOLD));
            Vec3 heard = mate.position().add(to.normalize().scale(Math.min(8, to.length())));
            mate.playNotifySound(SoundEvents.GOAT_HORN_SOUND_VARIANTS.get(0).value(), SoundSource.PLAYERS, 1.0f, 0.8f);
            mate.serverLevel().sendParticles(mate, net.minecraft.core.particles.ParticleTypes.NOTE, true,
                    heard.x, mate.getEyeY(), heard.z, 3, 0.2, 0.2, 0.2, 0);
        }
        int answered = 0;
        for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, new AABB(p.blockPosition()).inflate(PACK_RANGE),
                c -> c.isAlive() && c.isTame() && !c.isDowned() && c.groupOwner().isEmpty() && Teams.allied(c, p)
                        && c.order().inPack())) { // creatures living at a Nest keep guarding it
            if (c.isOwnedBy(p)) c.setOrder(Order.FOLLOW);
            c.getNavigation().moveTo(p, 1.3);
            answered++;
        }
        p.displayClientMessage(Component.literal(answered == 0 ? "You blow the horn." : "You blow the horn. " + answered + " creatures answer."), true);
        return answered;
    }

    /** Eight-point compass direction of a vector (north is -z). */
    public static String compass(Vec3 v) {
        double deg = (Math.toDegrees(Math.atan2(v.x, -v.z)) + 360 + 22.5) % 360;
        return new String[]{"north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west"}[(int) (deg / 45)];
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.literal("Calls your teammates and your side's pack to you.").withStyle(ChatFormatting.GRAY));
    }
}
