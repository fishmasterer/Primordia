package dev.primordia.neoforge.tidepool;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.tidepool.TidePoolLife;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The Tide Pool's newer parts keep working once you crawl ashore, as every swim part does: the spark gland's touch
 * shock (the next bite stuns), the ink sac's puff (a chaser loses you), and the sucker mouth's drain bite (a bite
 * heals a little). Land bodies only: a Spawnling uses them in the water ({@link WaterPowers}).
 */
public final class SwimPartsAshore {
    private SwimPartsAshore() {}

    /** When each player's gland and sac were last spent (game time). */
    private static final ServerScoped<Map<UUID, Long>> shockAt = ServerScoped.perPlayer(HashMap::new); // memory-only: recharge
    private static final ServerScoped<Map<UUID, Long>> puffAt = ServerScoped.perPlayer(HashMap::new); // memory-only: recharge
    /** Mobs that lost a player in ink: mob to (player, game time it may look again). */
    record Lost(UUID player, long until) {}
    private static final ServerScoped<Map<UUID, Lost>> lost = ServerScoped.of(HashMap::new); // memory-only: 3 seconds

    public static void register() {
        NeoForge.EVENT_BUS.addListener(SwimPartsAshore::incoming);
        NeoForge.EVENT_BUS.addListener(SwimPartsAshore::dealt);
        NeoForge.EVENT_BUS.addListener(SwimPartsAshore::retarget);
    }

    private static boolean land(ServerPlayer p) {
        return !Stages.isSpawnling(p) && Forms.isEvolved(p);
    }

    private static void incoming(LivingIncomingDamageEvent e) {
        long now = e.getEntity().level().getGameTime();
        // Touch shock: a bite (a hit by hand, up close) from a body with a spark gland stuns.
        if (e.getSource().getEntity() instanceof ServerPlayer p && e.getSource().getDirectEntity() == p && land(p)
                && Forms.abilities(p).contains(Abilities.TOUCH_SHOCK) && now >= shockAt.get().getOrDefault(p.getUUID(), -100000L) + TidePoolLife.SHOCK_RECHARGE) {
            LivingEntity v = e.getEntity();
            shockAt.get().put(p.getUUID(), now);
            v.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, TidePoolLife.SHOCK_STUN, 9));
            if (v instanceof Mob m) m.getNavigation().stop();
            p.serverLevel().sendParticles(ParticleTypes.ELECTRIC_SPARK, v.getX(), v.getY(0.6), v.getZ(), 10, v.getBbWidth() / 2, 0.3, v.getBbWidth() / 2, 0.2);
            p.serverLevel().playSound(null, v.blockPosition(), SoundEvents.COPPER_BULB_TURN_ON, SoundSource.PLAYERS, 0.6f, 1.8f);
        }
        // Ink puff: hurt by a mob, a body with an ink sac leaves a cloud behind and the mob loses it.
        if (e.getEntity() instanceof ServerPlayer p && land(p) && e.getSource().getEntity() instanceof Mob m
                && Forms.abilities(p).contains(Abilities.INK_PUFF) && now >= puffAt.get().getOrDefault(p.getUUID(), -100000L) + TidePoolLife.PUFF_LAND_RECHARGE) {
            puffAt.get().put(p.getUUID(), now);
            m.setTarget(null);
            m.getNavigation().stop();
            m.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, TidePoolLife.PUFF_LAND_LOST, 0));
            lost.get().put(m.getUUID(), new Lost(p.getUUID(), now + TidePoolLife.PUFF_LAND_LOST));
            var back = p.position().subtract(p.getLookAngle().scale(0.6));
            p.serverLevel().sendParticles(ParticleTypes.SQUID_INK, back.x, p.getY(0.5), back.z, 20, 0.4, 0.4, 0.4, 0.02);
            p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.SQUID_SQUIRT, SoundSource.PLAYERS, 0.6f, 1.2f);
        }
    }

    /** Drain bite: a bite heals the biter for a share of the damage it did. */
    private static void dealt(LivingDamageEvent.Post e) {
        if (e.getSource().getEntity() instanceof ServerPlayer p && e.getSource().getDirectEntity() == p && land(p)
                && Forms.abilities(p).contains(Abilities.DRAIN_BITE) && e.getNewDamage() > 0)
            p.heal(e.getNewDamage() * TidePoolLife.DRAIN_SHARE);
    }

    /** A mob that lost someone in ink can't take them back as a target until the ink clears. */
    private static void retarget(LivingChangeTargetEvent e) {
        Lost l = lost.get().get(e.getEntity().getUUID());
        if (l == null) return;
        if (e.getEntity().level().getGameTime() >= l.until) {
            lost.get().remove(e.getEntity().getUUID());
            return;
        }
        if (e.getNewAboutToBeSetTarget() != null && e.getNewAboutToBeSetTarget().getUUID().equals(l.player)) e.setCanceled(true);
    }
}
