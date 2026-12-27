package dev.primordia.neoforge;

import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The mod's own particles: 8 by 8 pixel pictures in {@code textures/particle}, made by {@code tools/art/make_motes.py}. How each
 * moves is in {@code client/ground/MoteParticle}. A kind that is grey in its picture takes a colour where it is made.
 */
public enum Motes {
    /** What a foot raises from dry ground, in that ground's colour. */ DUST,
    /** Snow off a foot. */ SNOW_PUFF,
    /** Mud off a foot. */ MUD,
    /** Stone grit off a foot, in caves. */ GRIT,
    /** Water off a wet body. */ DRIP,
    /** What a body raises from the bed of the sea. */ SILT;

    static final DeferredRegister<ParticleType<?>> TYPES = DeferredRegister.create(Registries.PARTICLE_TYPE, Primordia.MODID);

    static {
        for (Motes m : values()) m.type = TYPES.register(m.id(), () -> new SimpleParticleType(false));
    }

    private DeferredHolder<ParticleType<?>, SimpleParticleType> type;

    public String id() { return name().toLowerCase(java.util.Locale.ROOT); }

    public SimpleParticleType type() { return type.get(); }
}
