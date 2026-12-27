package dev.primordia.neoforge.entity;

import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.HitKind;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Guarded and soft sides (deeper combat, step 2): sorts a hit by where it came from relative to the body it hit,
 * and plays the hit's sound. Shared by wild creatures, pack creatures and evolved players, so the plates and shell
 * on the creature you build protect the same sides they protect on a wild one.
 */
public final class HitSides {
    private HitSides() {}

    /** The sides a body has: from its parts for creatures and evolved players, plain for anything else. */
    public static MoveRules.Sides sidesOf(LivingEntity body) {
        if (body instanceof CreatureEntity c) return c.fight().sides();
        if (body instanceof Player p) return dev.primordia.neoforge.form.Forms.fight(p).sides();
        return MoveRules.Sides.PLAIN;
    }

    /** How a hit from {@code from} lands on {@code victim}. */
    public static HitKind of(LivingEntity victim, Vec3 from) {
        var zone = MoveRules.zone(victim.yBodyRot, from.x - victim.getX(), from.z - victim.getZ());
        if (victim instanceof CreatureEntity boss && boss.weakness().applies()) return boss.weakness().hit(zone);
        boolean open = victim instanceof CreatureEntity c && c.isOpen();
        boolean exposed = victim instanceof CreatureEntity c && c.rearExposed();
        return sidesOf(victim).hit(zone, open, exposed);
    }

    /** How a hit from this source lands, or null when it has no place to come from (falls, fire, /kill). */
    public static HitKind of(LivingEntity victim, DamageSource source) {
        if (!(source.getEntity() instanceof LivingEntity) || source.getSourcePosition() == null) return null;
        if (source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return null;
        return of(victim, source.getSourcePosition());
    }

    /** A hollow knock and sparks off armour. */
    static void clang(ServerLevel level, LivingEntity victim) {
        double w = victim.getBbWidth() * 0.3;
        level.playSound(null, victim.getX(), victim.getY(0.6), victim.getZ(), PrimordiaSounds.HIT_GUARDED.get(), SoundSource.HOSTILE, 0.8f, 1.0f);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, victim.getX(), victim.getY(0.6), victim.getZ(), 10, w, 0.25, w, 0.25);
    }

    /** A hollow knock and sparks off armour, a thud on the soft side, a crunch on an open body. Plain hits stay vanilla. */
    public static void feedback(LivingEntity victim, HitKind hit, DamageSource source) {
        if (hit == null || hit == HitKind.PLAIN || !(victim.level() instanceof ServerLevel sl)) return;
        double x = victim.getX(), y = victim.getY(0.6), z = victim.getZ(), w = victim.getBbWidth() * 0.3;
        switch (hit) {
            case GUARDED -> clang(sl, victim);
            case SOFT -> {
                sl.playSound(null, x, y, z, PrimordiaSounds.HIT_SOFT.get(), SoundSource.HOSTILE, 1.0f, 0.9f);
                sl.sendParticles(Motes.HIT.type(), x, y, z, 10, w, 0.25, w, 0.25);
            }
            case OPEN -> {
                sl.playSound(null, x, y, z, PrimordiaSounds.HIT_OPEN.get(), SoundSource.HOSTILE, 1.0f, 0.8f);
                sl.playSound(null, x, y, z, PrimordiaSounds.BONE_CRACK.get(), SoundSource.HOSTILE, 1.0f, 0.9f);
                sl.sendParticles(Motes.HIT.type(), x, y, z, 16, w, 0.3, w, 0.35);
                if (source.getEntity() instanceof ServerPlayer p)
                    dev.primordia.neoforge.network.Net.send(p, dev.primordia.neoforge.network.CombatFeedbackPayload.shake(0.2));
            }
            default -> {}
        }
    }
}
