package dev.primordia.neoforge.social;

import dev.primordia.core.social.Display;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/** What a display looks and sounds like to everyone nearby: vanilla particles and sounds. */
final class Effects {
    private Effects() {}

    static void display(ServerPlayer p, Display d) {
        var level = p.serverLevel();
        double x = p.getX(), y = p.getY() + p.getBbHeight() * 0.8, z = p.getZ();
        switch (d) {
            case CALL -> {
                level.playSound(null, p.blockPosition(), SoundEvents.NOTE_BLOCK_FLUTE.value(), SoundSource.PLAYERS, 1.0f, 0.8f + p.getRandom().nextFloat() * 0.6f);
                level.sendParticles(ParticleTypes.NOTE, x, y + 0.4, z, 3, 0.3, 0.2, 0.3, 1.0);
            }
            case DANCE -> {
                level.playSound(null, p.blockPosition(), SoundEvents.NOTE_BLOCK_BASEDRUM.value(), SoundSource.PLAYERS, 1.0f, 1.0f);
                level.sendParticles(ParticleTypes.POOF, x, p.getY() + 0.1, z, 8, 0.4, 0.05, 0.4, 0.02);
                if (p.onGround()) p.setDeltaMovement(p.getDeltaMovement().add(0, 0.3, 0)); else return;
                p.hurtMarked = true;
            }
            case FLARE -> {
                level.playSound(null, p.blockPosition(), SoundEvents.ARMOR_EQUIP_ELYTRA.value(), SoundSource.PLAYERS, 1.0f, 1.3f);
                level.sendParticles(ParticleTypes.CRIT, x, y, z, 12, 0.4, 0.3, 0.4, 0.2);
            }
            case GLOW -> {
                level.playSound(null, p.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0f, 1.2f);
                level.sendParticles(ParticleTypes.GLOW, x, y, z, 10, 0.4, 0.4, 0.4, 0.05);
            }
        }
    }
}
