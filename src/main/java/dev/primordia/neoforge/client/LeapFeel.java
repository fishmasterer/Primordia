package dev.primordia.neoforge.client;

import dev.primordia.core.companion.RunningLeap;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.skill.TechniqueRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.form.Movement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;

/** Your body leaps further out of a sprint ({@link RunningLeap}). Your own game moves you, so the server needs no part in it. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class LeapFeel {
    private LeapFeel() {}

    private static final RunningLeap LEAP = new RunningLeap();

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void leap(MovementInputUpdateEvent e) {
        if (!(e.getEntity() instanceof LocalPlayer p) || p != Minecraft.getInstance().player) return;
        var self = ClientForms.self().orElse(null);
        boolean able = self != null && !self.downed && ClientSkills.sheet().talents().contains(Talent.RUNNING_LEAP) && !p.isInWater() && !p.isInLava() && !p.onClimbable() && !p.isPassenger()
                && !p.isFallFlying() && !p.isNoGravity() && !p.getAbilities().flying && !p.isSpectator() && !ScrambleFeel.on() && !WallFeel.on() && !Movement.isGliding(p);
        Vec3 v = p.getDeltaMovement();
        if (!LEAP.tick(able, p.onGround(), p.isSprinting(), e.getInput().jumping, v.y, PounceFeel.pounced(p))) return;
        Vec3 along = new Vec3(v.x, 0, v.z);
        if (along.lengthSqr() > 1e-4) p.setDeltaMovement(v.add(along.normalize().scale(TechniqueRules.LEAP_PUSH)));
    }
}
