package dev.primordia.neoforge.client;

import dev.primordia.core.companion.Momentum;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;

/** Your body gathers and loses speed by its weight and its legs ({@link Momentum}). Your own game moves you, so the server needs no part in it. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class MomentumFeel {
    private MomentumFeel() {}

    private static final Momentum MOMENTUM = new Momentum();
    private static ClientForms.Form form;
    private static double size;
    private static dev.primordia.core.companion.MoveTuning tuning;
    private static Momentum.Body body = Momentum.Body.PLAYER;

    /** Last, once the keys, a thumb or a controller have said where to go. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void move(MovementInputUpdateEvent e) {
        if (!(e.getEntity() instanceof LocalPlayer p) || p != Minecraft.getInstance().player) return;
        var self = ClientForms.self().orElse(null);
        if (self == null || self.downed || !PrimordiaConfig.get(PrimordiaClientConfig.MOMENTUM) || p.isInWater() || p.isInLava() || p.onClimbable() || p.isPassenger()
                || p.isFallFlying() || p.isNoGravity() || p.getAbilities().flying || p.isSpectator()) {
            MOMENTUM.lets();
            return;
        }
        double scale = self.drawScale(p);
        if (self != form || tuning != dev.primordia.core.companion.MoveTuning.now() || Math.abs(scale - size) > 0.01) {
            form = self;
            tuning = dev.primordia.core.companion.MoveTuning.now();
            size = scale;
            body = Momentum.Body.of(self.rig().plan(), self.genome.spineLength() * scale, self.genome.maxRadius() * scale);
        }
        var in = e.getInput();
        double slow = 0.98 * (p.isUsingItem() ? 0.2 : 1), left = in.leftImpulse * slow, ahead = in.forwardImpulse * slow, much = Math.hypot(left, ahead);
        if (much > 1) {
            left /= much;
            ahead /= much;
        }
        var under = p.getBlockPosBelowThatAffectsMyMovement();
        double grip = p.level().getBlockState(under).getFriction(p.level(), under, p);
        double push = p.getSpeed() * (0.21600002 / (grip * grip * grip)), sin = Mth.sin(p.getYRot() * Mth.DEG_TO_RAD), cos = Mth.cos(p.getYRot() * Mth.DEG_TO_RAD);
        var v = p.getDeltaMovement();
        boolean ground = p.onGround(), stops = much < 1e-4;
        // Told to stop, it doesn't run on over an edge.
        boolean edge = stops && ground && v.horizontalDistanceSqr() > 1e-4 && p.level().noCollision(p, p.getBoundingBox().move(v.x * 4, -1.1, v.z * 4));
        double[] to = MOMENTUM.tick(body, v.x, v.z, new Momentum.Tick(push * (left * cos - ahead * sin), push * (ahead * cos + left * sin), ground, grip * Momentum.AIR,
                p.isSprinting(), edge || in.shiftKeyDown || p.isUsingItem() || p.horizontalCollision, p.hurtTime > 0 || p.swinging));
        if (to[0] != v.x || to[1] != v.z) p.setDeltaMovement(to[0], v.y, to[1]);
    }
}
