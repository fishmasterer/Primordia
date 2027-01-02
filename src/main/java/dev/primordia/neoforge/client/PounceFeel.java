package dev.primordia.neoforge.client;

import dev.primordia.core.companion.Pounce;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.skill.TechniqueRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;

/** Your body slides and pounces ({@link Pounce}), on Sneak and Jump alone. Your own game moves you, so the server needs no part in it. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class PounceFeel {
    private PounceFeel() {}

    private static final Pounce POUNCE = new Pounce();
    private static int pounced = -100;

    /** Whether the leap your body is taking off in is a pounce. */
    static boolean pounced(Player p) { return Math.abs(p.tickCount - pounced) <= 2; }

    /** How fast a player slides, blocks a tick, or 0. Nobody sneaks nearly so fast, so everyone's game can see it. */
    static double slides(Player p) {
        double speed = Math.hypot(p.getX() - p.xo, p.getZ() - p.zo);
        return p.isCrouching() && p.onGround() && !p.isPassenger() && (p == Minecraft.getInstance().player ? POUNCE.slides() : speed > 0.17) ? speed : 0;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void move(MovementInputUpdateEvent e) {
        if (!(e.getEntity() instanceof LocalPlayer p) || p != Minecraft.getInstance().player) return;
        var self = ClientForms.self().orElse(null);
        var in = e.getInput();
        boolean able = self != null && !self.downed && PrimordiaConfig.get(PrimordiaClientConfig.POUNCE) && !p.isUsingItem() && p.hurtTime == 0 && !p.isInWater() && !p.isInLava() && !p.onClimbable()
                && !p.isPassenger() && !p.isFallFlying() && !p.isNoGravity() && !p.getAbilities().flying && !p.isSpectator() && !ScrambleFeel.on() && !WallFeel.on() && !dev.primordia.neoforge.form.Movement.isGliding(p);
        double scale = self == null ? 1 : self.drawScale(p);
        var body = self == null ? new Pounce.Body(0.9, 1) : Pounce.Body.of(self.rig().plan(), self.genome.spineLength() * scale, self.genome.maxRadius() * scale);
        var knows = ClientSkills.sheet().talents();
        body = body.knows(knows.contains(Talent.LONG_SLIDE) ? TechniqueRules.SLIDE_FURTHER : 1, knows.contains(Talent.SLIDE_SPRING) ? TechniqueRules.SPRING : 1);
        var does = POUNCE.tick(body, new Pounce.Tick(able, p.onGround(), in.shiftKeyDown, in.jumping, in.forwardImpulse > 0, p.isSprinting(), p.getX(), p.getZ(),
                -Math.toRadians(p.getYRot()), p.getLookAngle().y, p.getMainHandItem().getItem() instanceof BlockItem || p.getOffhandItem().getItem() instanceof BlockItem));
        if (does == null) return;
        if (does.leaps()) {
            p.jumpFromGround();
            in.jumping = false; // it has jumped
            pounced = p.tickCount;
            p.setDeltaMovement(does.x(), does.up(), does.z());
        } else p.setDeltaMovement(does.x(), p.getDeltaMovement().y, does.z());
    }

    /** One tick of what a slide throws up. */
    static void dust(Player p) {
        var on = p.getBlockStateOn();
        if (on.isAir()) return;
        double dx = p.getX() - p.xo, dz = p.getZ() - p.zo;
        for (int i = 0; i < 2; i++) p.level().addParticle(new BlockParticleOption(ParticleTypes.BLOCK, on), p.getRandomX(0.5), p.getY() + 0.1, p.getRandomZ(0.5), -dx * 4, 1, -dz * 4);
        if (p.tickCount % 4 == 0) {
            var s = on.getSoundType();
            p.level().playLocalSound(p.getX(), p.getY(), p.getZ(), s.getStepSound(), SoundSource.PLAYERS, s.getVolume() * 0.25f, s.getPitch() * 0.7f, false);
        }
    }
}
