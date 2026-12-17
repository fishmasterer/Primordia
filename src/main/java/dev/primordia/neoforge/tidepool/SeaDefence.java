package dev.primordia.neoforge.tidepool;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.tidepool.SwimDefence;
import dev.primordia.neoforge.form.Forms;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/** The Spawnling's defences in the world ({@link SwimDefence}): thorns, poison and cover. */
public final class SeaDefence {
    private SeaDefence() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(SeaDefence::bitten);
    }

    /** Back spikes prick a sea creature that bites a Spawnling; a micro-swimmer then leaves Spawnlings alone a while. */
    private static void bitten(LivingIncomingDamageEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !TidePool.isSpawnling(p)) return;
        if (!(e.getSource().getDirectEntity() instanceof LivingEntity biter) || biter instanceof Player) return;
        prick(p, biter);
    }

    /** The Spawnling's back spikes prick a creature that bit it. */
    public static void prick(ServerPlayer p, LivingEntity biter) {
        float thorns = Forms.get(p).genome().map(SwimDefence::thorns).orElse(0f);
        if (thorns <= 0) return;
        // No attacker on the source: the Spawnling bite rule would otherwise turn it into an ordinary bite.
        biter.hurt(p.damageSources().source(net.minecraft.world.damagesource.DamageTypes.THORNS), thorns);
        if (biter instanceof MicroSwimmer m) m.wary();
        else if (biter instanceof Mob mob) mob.setTarget(null);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.SPINES.get(), SoundSource.PLAYERS, 0.4f, 1.8f);
    }

    /** Quills poison hunters that stay close: called each second for each Spawnling. */
    static void poison(ServerPlayer p) {
        float dose = Forms.get(p).genome().map(SwimDefence::poison).orElse(0f);
        if (dose <= 0) return;
        boolean any = false;
        for (MicroSwimmer m : p.serverLevel().getEntitiesOfClass(MicroSwimmer.class, p.getBoundingBox().inflate(SwimDefence.POISON_RANGE),
                m -> !m.isMate() && m.getTarget() == p)) {
            m.hurt(p.damageSources().magic(), dose);
            m.wary();
            any = true;
        }
        if (any) p.serverLevel().sendParticles(ParticleTypes.SNEEZE,
                p.getX(), p.getY() + p.getBbHeight() / 2, p.getZ(), 6, 0.2, 0.15, 0.2, 0.01);
    }

    /** Whether a Spawnling is hidden in kelp, seagrass or sea pickles. */
    public static boolean inCover(Player p) {
        BlockPos feet = p.blockPosition(), eyes = BlockPos.containing(p.getEyePosition());
        return DriftFood.isFoodPlant(p.level().getBlockState(feet)) || DriftFood.isFoodPlant(p.level().getBlockState(eyes));
    }
}
