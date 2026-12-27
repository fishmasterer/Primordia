package dev.primordia.neoforge;

import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.jetbrains.annotations.Nullable;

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
    /** What a body raises from the bed of the sea. */ SILT,

    // What the server sends too. A client that draws creatures plainly shows the game's own in its place.
    /** Fondness, or healing. */ BOND(ParticleTypes.HEART),
    /** A song, in the colour of who sings. */ NOTE(ParticleTypes.NOTE),
    /** A threat, or anger. */ ANGRY(ParticleTypes.ANGRY_VILLAGER),
    /** Something went well among kin. */ KIN(ParticleTypes.HAPPY_VILLAGER),
    /** A blow that lands: a flash, and bits of what the body is covered in. */ HIT(ParticleTypes.CRIT),
    /** The path of claws or a tail. */ CLAW(ParticleTypes.SWEEP_ATTACK),
    /** What a rush or a leap throws up. */ CHARGE(ParticleTypes.CLOUD),
    /** Bits of an egg. */ SHELL(ParticleTypes.POOF),

    /** The way a scent leads. */ SCENT(ParticleTypes.SPORE_BLOSSOM_AIR),
    /** Light running out along the ground from who reached a new level. */ LEVEL(ParticleTypes.END_ROD),

    // Made by each client.
    /** Breath in cold air. */ BREATH,
    /** Off a hunter's jaw. */ DROOL,
    /** Over the badly hurt. */ FLY,
    /** Over a sleeper. */ SLEEP,
    /** Bits of a body, in its colours. */ FUR, FEATHER, SCALE, PLATE,
    /** DNA on its way to the player. */ DNA,
    /** Life in the air of a place. */ INSECT, FIREFLY, SEED,
    /** Off a camp's fire. */ EMBER,
    /** What the wind carries: sand, snow, wisps of cloud. */ STREAK,
    /** In water. */ BUBBLE, PLANKTON,
    /** Under the ground. */ SPORE, GLOWDUST;

    /** What stands in for it where creatures are drawn plainly, or null: nothing. */
    @Nullable public final SimpleParticleType plain;

    Motes() { this(null); }

    Motes(@Nullable SimpleParticleType plain) { this.plain = plain; }

    static final DeferredRegister<ParticleType<?>> TYPES = DeferredRegister.create(Registries.PARTICLE_TYPE, Primordia.MODID);

    static {
        for (Motes m : values()) m.type = TYPES.register(m.id(), () -> new SimpleParticleType(false));
    }

    private DeferredHolder<ParticleType<?>, SimpleParticleType> type;

    public String id() { return name().toLowerCase(java.util.Locale.ROOT); }

    public SimpleParticleType type() { return type.get(); }
}
