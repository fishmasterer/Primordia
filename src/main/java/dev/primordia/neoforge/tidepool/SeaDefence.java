package dev.primordia.neoforge.tidepool;

import dev.primordia.neoforge.util.Notify;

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
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, SeaDefence::chokingHit);
    }

    /**
     * A sea creature bites a Spawnling: side fins may twist it aside (a Stingbell's sting is contact, not a bite, and
     * always lands), otherwise back spikes prick the biter and a micro-swimmer then leaves Spawnlings alone a while.
     */
    private static void bitten(LivingIncomingDamageEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !TidePool.isSpawnling(p)) return;
        if (!(e.getSource().getDirectEntity() instanceof LivingEntity biter) || biter instanceof Player) return;
        if (dodged(p, biter)) {
            e.setCanceled(true);
            return;
        }
        prick(p, biter);
    }

    /** Whether the Spawnling's side fins dodge this bite (in water only: fins do nothing on land). */
    static boolean dodged(ServerPlayer p, LivingEntity biter) {
        if (!TidePool.inWater(p) || biter instanceof MicroSwimmer m && m.kind().role == dev.primordia.core.tidepool.MicroSwimmers.Role.DRIFTER) return false;
        var g = Forms.get(p).genome();
        if (g.isEmpty() || !dev.primordia.core.tidepool.SwimParts.dodges(g.get(), p.getRandom().nextDouble())) return false;
        p.serverLevel().sendParticles(ParticleTypes.BUBBLE, p.getX(), p.getY() + p.getBbHeight() / 2, p.getZ(), 6, 0.15, 0.1, 0.15, 0.05);
        p.serverLevel().playSound(null, p.blockPosition(), dev.primordia.neoforge.sound.PrimordiaSounds.FIN_DODGE.get(), SoundSource.PLAYERS, 0.5f, 1.8f);
        p.displayClientMessage(Notify.text("tidepool.sea_defence.dodged").withStyle(net.minecraft.ChatFormatting.AQUA), true);
        return true;
    }

    /** A choking Gulper takes {@link SwimDefence#CHOKE_DAMAGE} times the damage: its weak point is open. */
    private static void chokingHit(LivingIncomingDamageEvent e) {
        if (e.getEntity() instanceof MicroSwimmer m && m.isChoking()) e.setAmount(e.getAmount() * SwimDefence.CHOKE_DAMAGE);
    }

    /** The Spawnling's back spikes prick a creature that bit it, and a Gulper chokes on spikes or quills. */
    public static void prick(ServerPlayer p, LivingEntity biter) {
        var body = Forms.get(p).genome();
        if (body.isEmpty()) return;
        if (biter instanceof MicroSwimmer gulper && !gulper.isChoking() && SwimDefence.chokes(gulper.kind(), body.get())) {
            gulper.choke();
            p.displayClientMessage(Notify.text("tidepool.sea_defence.gulper_chokes_on_spines")
                    .withStyle(net.minecraft.ChatFormatting.GOLD), true);
            p.serverLevel().playSound(null, gulper.blockPosition(), PrimordiaSounds.SPINES.get(), SoundSource.HOSTILE, 0.8f, 0.6f);
        }
        float thorns = guarding(p, body.get(), biter);
        if (thorns <= 0) return;
        // A small swimmer that dies of it is the Spawnling's kill. Anything else is pricked with no attacker named, so the
        // Old One's fight doesn't start by itself and a drowned doesn't take it as an attack.
        if (biter instanceof MicroSwimmer m && m.kind() != dev.primordia.core.tidepool.MicroSwimmers.Kind.OLD_ONE)
            WaterPowers.byPart(() -> m.hurt(p.damageSources().thorns(p), thorns));
        else biter.hurt(p.damageSources().source(net.minecraft.world.damagesource.DamageTypes.THORNS), thorns);
        if (biter instanceof MicroSwimmer m) {
            m.wary();
            m.drivenOff(p);
        }
        else if (biter instanceof Mob mob) mob.setTarget(null);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.SPINES.get(), SoundSource.PLAYERS, 0.4f, 1.8f);
    }

    /** Thorns from the spikes on the side the biter came from ({@link SwimDefence#thornsToward}). */
    static float guarding(ServerPlayer p, dev.primordia.core.genome.Genome body, LivingEntity biter) {
        var fwd = p.getLookAngle();
        var right = fwd.cross(new net.minecraft.world.phys.Vec3(0, 1, 0));
        if (right.lengthSqr() < 1e-6) right = net.minecraft.world.phys.Vec3.directionFromRotation(0, p.getYRot() + 90);
        right = right.normalize();
        var up = right.cross(fwd).normalize();
        var to = biter.position().add(0, biter.getBbHeight() / 2, 0).subtract(p.position().add(0, p.getBbHeight() / 2, 0));
        return SwimDefence.thornsToward(body, to.dot(right), to.dot(up), to.dot(fwd));
    }

    /** Quills poison hunters that stay close: called each second for each Spawnling. */
    static void poison(ServerPlayer p) {
        float dose = Forms.get(p).genome().map(SwimDefence::poison).orElse(0f);
        if (dose <= 0) return;
        boolean any = false;
        for (MicroSwimmer m : p.serverLevel().getEntitiesOfClass(MicroSwimmer.class, p.getBoundingBox().inflate(SwimDefence.POISON_RANGE),
                m -> !m.isMate() && m.getTarget() == p)) {
            if (m.kind() == dev.primordia.core.tidepool.MicroSwimmers.Kind.OLD_ONE) m.hurt(p.damageSources().magic(), dose);
            else WaterPowers.byPart(() -> m.hurt(p.damageSources().indirectMagic(p, p), dose));
            m.wary();
            m.drivenOff(p);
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
