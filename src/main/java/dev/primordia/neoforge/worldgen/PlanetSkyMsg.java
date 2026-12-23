package dev.primordia.neoforge.worldgen;

import dev.primordia.core.galaxy.PlanetCharacter;
import dev.primordia.core.galaxy.PlanetClock;
import dev.primordia.core.galaxy.PlanetHeavens;
import dev.primordia.core.galaxy.Star;
import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: a planet's day and what hangs in its sky (docs/planet-sky.md). Sent on arrival, to those inside a
 * ship over it, and again when a night is slept through there. From it a client works out the same time of day as the
 * server, every tick, with nothing more sent.
 *
 * @param dimension the planet's world
 * @param seed      the recipe's seed, where its day starts and its giant hangs
 * @param length    ticks from dawn to dawn
 * @param spin      {@link PlanetCharacter.Spin}, by place
 * @param slept     game ticks skipped there by sleeping
 * @param star      {@link Star.Kind} of its sun and a double star's pair ({@link PlanetHeavens#packStar})
 * @param sky       its moons, ring, second sun and giant ({@link PlanetHeavens#pack})
 */
public record PlanetSkyMsg(ResourceLocation dimension, long seed, int length, int spin, long slept, int star, int[] sky) implements CustomPacketPayload {
    public static final Type<PlanetSkyMsg> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "planet_sky"));
    public static final StreamCodec<ByteBuf, PlanetSkyMsg> STREAM_CODEC = StreamCodec.of((b, m) -> {
        ResourceLocation.STREAM_CODEC.encode(b, m.dimension);
        b.writeLong(m.seed).writeInt(m.length);
        b.writeByte(m.spin);
        b.writeLong(m.slept);
        b.writeByte(m.star);
        ByteBufCodecs.VAR_INT.encode(b, m.sky.length);
        for (int v : m.sky) b.writeInt(v);
    }, b -> {
        ResourceLocation dim = ResourceLocation.STREAM_CODEC.decode(b);
        long seed = b.readLong();
        int length = b.readInt(), spin = b.readByte();
        long slept = b.readLong();
        int star = b.readUnsignedByte(), n = Math.min(64, ByteBufCodecs.VAR_INT.decode(b));
        int[] sky = new int[n];
        for (int i = 0; i < n; i++) sky[i] = b.readInt();
        return new PlanetSkyMsg(dim, seed, length, spin, slept, star, sky);
    });

    public PlanetCharacter.Day day() {
        PlanetCharacter.Spin[] spins = PlanetCharacter.Spin.values();
        int l = Math.max(PlanetCharacter.Day.SHORTEST, Math.min(PlanetCharacter.Day.LONGEST, length));
        return new PlanetCharacter.Day(l, spins[Math.floorMod(spin, spins.length)]);
    }

    public PlanetCharacter.Sky heavens() {
        return PlanetHeavens.unpack(sky);
    }

    public Star.Kind starKind() {
        return PlanetHeavens.kindOf(star);
    }

    /** A double star's two suns, if its star is one. */
    public java.util.Optional<dev.primordia.core.galaxy.StarPairs.Pair> pair() {
        return PlanetHeavens.pairOf(star);
    }

    /** The planet's suns. */
    public PlanetHeavens.Sun sun() {
        return PlanetHeavens.sun(starKind(), heavens().secondSun(), pair());
    }

    /** The planet's time of day, in the game's units, at a game time. */
    public long dayTime(long gameTime) {
        return PlanetClock.dayTime(day(), seed, gameTime, slept);
    }

    /** How many of its days have gone by, for its moons. */
    public double days(long gameTime) {
        return PlanetClock.days(day(), seed, gameTime, slept);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
