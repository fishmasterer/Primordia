package dev.primordia.neoforge.form;

import dev.primordia.core.anim.BodyFit;
import dev.primordia.core.companion.Abilities;
import dev.primordia.core.companion.CompanionRules;
import net.minecraft.world.entity.EntityAttachment;
import net.minecraft.world.entity.EntityAttachments;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * How it feels to move as your creature: a hitbox and eye height that fit the body, and gliding for winged
 * bodies. Player movement is simulated by the player's own client, so gliding runs there (it needs the body,
 * which the client keeps in the same attachment as the server).
 */
public final class Movement {
    private Movement() {}

    /** On a client: you are on the locked ground of a siege, where your own wings don't open ({@code civ.war.SiegeGround}). */
    public static volatile boolean localSiegeGround;

    static void register() {
        NeoForge.EVENT_BUS.addListener(Movement::size);
        NeoForge.EVENT_BUS.addListener(Movement::glide);
    }

    /**
     * Hitbox and eye height from the body. Heights follow the scale attribute up to a human's (see {@link #hitbox}),
     * widths follow the body within {@link BodyFit#MIN_WIDTH} and {@link BodyFit#MAX_WIDTH}, and the camera sits at
     * the head end instead of at a human's eyes. The name stays over the head as drawn.
     */
    private static void size(EntityEvent.Size e) {
        if (!(e.getEntity() instanceof Player p)) return;
        var genome = Forms.genome(p);
        if (genome.isEmpty()) return;
        Pose pose = e.getPose();
        if (pose != Pose.STANDING && pose != Pose.CROUCHING && pose != Pose.SWIMMING && pose != Pose.FALL_FLYING
                && pose != Pose.SPIN_ATTACK) return;
        EntityDimensions old = e.getNewSize();
        if (dev.primordia.neoforge.stage.Stages.isSpawnling(p)) {
            // A Spawnling is as wide as it is tall; the scale attribute already sets the height.
            int step = dev.primordia.neoforge.tidepool.TidePool.data(p).step();
            double w = dev.primordia.core.tidepool.TidePoolRules.width(step);
            e.setNewSize(EntityDimensions.scalable((float) w, old.height()).withEyeHeight(old.height() * 0.6f));
            return;
        }
        BodyFit fit = Forms.fit(genome.get());
        double height = hitbox(p, old).height();
        double eye = Math.min(height * 0.95, fit.eyeHeight() * height / fit.height());
        e.setNewSize(EntityDimensions.scalable((float) fit.width(), (float) height).withEyeHeight((float) eye)
                .withAttachments(EntityAttachments.builder().attach(EntityAttachment.NAME_TAG, 0, old.height(), 0)));
    }

    /**
     * Vanilla's size for a pose, cut down to a human's when the body is drawn bigger, so big bodies get through doors and
     * up ladders. Vanilla's "can I stand up here" check asks this too ({@code PlayerMixin}): it doesn't fire the size
     * event, and would make a tall body crawl in a doorway.
     */
    public static EntityDimensions hitbox(Player p, EntityDimensions vanilla) {
        return vanilla.scale((float) BodyFit.hitboxShare(Forms.bodyScale(p)));
    }

    /** How tall someone is as drawn, in their pose. Rules about big bodies ask this: a player's hitbox stops at a human's. */
    public static double drawnHeight(LivingEntity e) {
        return e instanceof Player ? e.getDimensions(e.getPose()).height() : e.getBbHeight();
    }

    /**
     * Winged bodies glide: falling slows to {@link CompanionRules#GLIDE_MAX_FALL} and they drift the way they look,
     * like a gentle elytra. Sneak to drop. No fall damage either way (see {@link Forms}).
     */
    private static void glide(PlayerTickEvent.Pre e) {
        Player p = e.getEntity();
        if (!p.isControlledByLocalInstance() || !isGliding(p)) return;
        Vec3 v = p.getDeltaMovement();
        Vec3 look = p.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0, look.z);
        double hx = v.x, hz = v.z;
        if (flat.lengthSqr() > 1e-6) {
            flat = flat.normalize();
            double along = hx * flat.x + hz * flat.z;
            if (along < CompanionRules.GLIDE_SPEED) { hx += flat.x * CompanionRules.GLIDE_PUSH; hz += flat.z * CompanionRules.GLIDE_PUSH; }
        }
        p.setDeltaMovement(hx, Math.max(v.y, -CompanionRules.GLIDE_MAX_FALL), hz);
        p.resetFallDistance();
    }

    /** True while a winged body is falling with its wings out (not sneaking, flying, swimming or on a ladder). */
    public static boolean isGliding(Player p) {
        if (p.onGround() || p.isShiftKeyDown() || p.getAbilities().flying || p.isInWater() || p.onClimbable()
                || p.isPassenger() || p.isFallFlying()) return false;
        if (localSiegeGround && p.level().isClientSide && p.isControlledByLocalInstance()) return false;
        return p.getDeltaMovement().y < -0.1 && Forms.has(p, Abilities.GLIDE);
    }
}
