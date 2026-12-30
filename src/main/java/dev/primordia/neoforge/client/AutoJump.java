package dev.primordia.neoforge.client;

import dev.primordia.core.companion.CompanionRules;
import dev.primordia.neoforge.Primordia;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingEvent;

/**
 * The game's auto-jump, for bodies that jump high: it takes a step with a jump as high as the step needs
 * ({@link CompanionRules#autoJump}). A jump the player presses stays at full strength.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class AutoJump {
    /** Whether auto-jump, and not the player, presses jump this tick. Set by {@code LocalPlayerMixin}. */
    public static boolean now;

    private AutoJump() {}

    @SubscribeEvent
    static void jumped(LivingEvent.LivingJumpEvent e) {
        if (!now || !(e.getEntity() instanceof LocalPlayer p)) return;
        var potion = p.getEffect(MobEffects.JUMP);
        double full = p.getAttributeValue(Attributes.JUMP_STRENGTH) + p.getJumpBoostPower();
        double most = CompanionRules.autoJump(full, potion == null ? 0 : potion.getAmplifier() + 1, p.getGravity());
        Vec3 v = p.getDeltaMovement();
        if (v.y > most) p.setDeltaMovement(v.x, most, v.z);
    }
}
