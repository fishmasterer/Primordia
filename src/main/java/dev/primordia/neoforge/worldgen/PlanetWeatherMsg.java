package dev.primordia.neoforge.worldgen;

import dev.primordia.core.galaxy.PlanetCharacter;
import dev.primordia.core.galaxy.PlanetWeather;
import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Server → client: a planet's weather now (docs/planet-sky.md, "Weather"). Sent on arrival, to those inside a ship
 * over it, and when its kind changes. From it a client works out the same storm cells as the server every tick
 * ({@link PlanetWeather#cells}), so nothing more is sent while they drift.
 *
 * @param dimension the planet's world
 * @param seed      the recipe's seed, which the cells follow
 * @param kind      {@link PlanetCharacter.WeatherKind}, by place
 * @param share     how much of the time a cell is somewhere on the map
 * @param aurora    whether its nights have an aurora
 * @param edge      half the width of its charted area
 */
public record PlanetWeatherMsg(ResourceLocation dimension, long seed, int kind, float share, boolean aurora, int edge) implements CustomPacketPayload {
    public static final Type<PlanetWeatherMsg> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "planet_weather"));
    public static final StreamCodec<ByteBuf, PlanetWeatherMsg> STREAM_CODEC = StreamCodec.of((b, m) -> {
        ResourceLocation.STREAM_CODEC.encode(b, m.dimension);
        b.writeLong(m.seed);
        b.writeByte(m.kind);
        b.writeFloat(m.share);
        b.writeBoolean(m.aurora);
        b.writeInt(m.edge);
    }, b -> new PlanetWeatherMsg(ResourceLocation.STREAM_CODEC.decode(b), b.readLong(), b.readByte(), b.readFloat(), b.readBoolean(), b.readInt()));

    public PlanetCharacter.WeatherKind weatherKind() {
        PlanetCharacter.WeatherKind[] kinds = PlanetCharacter.WeatherKind.values();
        return kinds[Math.floorMod(kind, kinds.length)];
    }

    /** The storm cells at a game time. */
    public List<PlanetWeather.Cell> cells(long gameTime) {
        return weatherKind() == PlanetCharacter.WeatherKind.CLEAR ? List.of() : PlanetWeather.cells(seed, Math.min(0.6, share), gameTime, edge);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
