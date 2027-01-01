package dev.primordia.neoforge.client;

import dev.primordia.core.companion.JumpGrace;
import dev.primordia.neoforge.Primordia;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;

/** Forgives a jump pressed a moment too early or too late ({@link JumpGrace}), by key, touch or controller. Your own game moves you, so the server needs no part in it. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class JumpFeel {
    private JumpFeel() {}

    private static final JumpGrace GRACE = new JumpGrace();

    /** Last, after all that takes the keys away or presses them for you. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void jump(MovementInputUpdateEvent e) {
        if (!(e.getEntity() instanceof LocalPlayer p) || p != Minecraft.getInstance().player) return;
        // In creative a second press is for flying.
        boolean able = !WallFeel.on() && !p.mayFly() && !p.isInWater() && !p.isInLava() && !p.onClimbable() && !p.isPassenger() && !p.isFallFlying() && !p.isNoGravity();
        switch (GRACE.tick(e.getInput().jumping, p.onGround(), able, WingsClient.takesJump(p) || GearClient.takesJump(p), p.getDeltaMovement().y)) {
            case JUMP_NOW -> p.jumpFromGround();
            case PRESS -> e.getInput().jumping = true;
            case NOTHING -> {}
        }
    }
}
