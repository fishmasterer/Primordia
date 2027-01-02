package dev.primordia.neoforge.client;

import dev.primordia.core.companion.WallCatch;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.skill.TechniqueRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.form.Movement;
import dev.primordia.neoforge.form.WallCatches;
import dev.primordia.neoforge.network.CaughtWallPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Your body catches a wall it jumps at, and leaps off it ({@link WallCatch}). Your own game moves you, and tells the server only that the fall is over. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class WallFeel {
    private WallFeel() {}

    private static final WallCatch CATCH = new WallCatch();
    /** The press of Jump that leapt is nobody else's: not the wings', a jump pack's or a second leap's. */
    private static boolean swallowed;

    /** Whether your own body hangs on a wall just now. */
    static boolean on() { return CATCH.on(); }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void hang(MovementInputUpdateEvent e) {
        if (!(e.getEntity() instanceof LocalPlayer p) || p != Minecraft.getInstance().player) return;
        var in = e.getInput();
        if (!in.jumping) swallowed = false;
        var self = ClientForms.self().orElse(null);
        boolean able = self != null && !self.downed && PrimordiaConfig.get(PrimordiaClientConfig.WALL_CATCH) && ClientSkills.sheet().talents().contains(Talent.WALL_CATCH)
                && !p.isInLava() && !p.onClimbable() && !p.isPassenger() && !p.isFallFlying() && !p.isNoGravity() && !p.getAbilities().flying && !p.isSpectator()
                && !ScrambleFeel.on() && !Movement.isGliding(p) && (CATCH.on() || p.hurtTime == 0 && !p.isUsingItem());
        Direction wall = able && (CATCH.on() || p.horizontalCollision) ? WallCatches.wall(p, 0.1) : null;
        var does = CATCH.tick(new WallCatch.Tick(able, p.onGround(), wall != null, p.isInWater(), p.getDeltaMovement().y, in.shiftKeyDown, in.jumping));
        if (does == WallCatch.Does.LEAPS) {
            p.setDeltaMovement(-wall.getStepX() * TechniqueRules.LEAP_OFF, TechniqueRules.LEAP_UP, -wall.getStepZ() * TechniqueRules.LEAP_OFF);
            p.hasImpulse = true;
            sound(p, wall);
            swallowed = true;
        }
        if (does == WallCatch.Does.CATCHES) {
            PacketDistributor.sendToServer(new CaughtWallPayload());
            sound(p, wall);
        }
        if (CATCH.on()) {
            p.setDeltaMovement(Vec3.ZERO);
            p.resetFallDistance();
            in.leftImpulse = in.forwardImpulse = 0;
        }
        if (CATCH.on() || swallowed) in.jumping = false;
    }

    private static void sound(LocalPlayer p, Direction wall) {
        var s = p.level().getBlockState(BlockPos.containing(p.getX() + wall.getStepX() * (p.getBbWidth() / 2 + 0.1), p.getY() + p.getBbHeight() / 2, p.getZ() + wall.getStepZ() * (p.getBbWidth() / 2 + 0.1))).getSoundType();
        p.playSound(s.getHitSound(), 0.6f, s.getPitch() * 0.8f);
    }
}
