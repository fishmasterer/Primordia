package dev.primordia.neoforge.voyage;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Voyage's messages: the star chart and the exposure meter. The server checks every jump again. */
public final class VoyagePayloads {
    private VoyagePayloads() {}

    /**
     * Server → client: open the star chart. {@code chart} holds the fuel, tank, drive ring, where the ship is, and
     * each planet's cover against the pilot's body ({@link Jumps#chart}). The planets themselves are synced content.
     */
    public record Chart(CompoundTag chart) implements CustomPacketPayload {
        public static final Type<Chart> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "star_chart"));
        public static final StreamCodec<ByteBuf, Chart> STREAM_CODEC = ByteBufCodecs.COMPOUND_TAG.map(Chart::new, Chart::chart);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: the pilot at the ceiling asks for the chart (they climbed into the clouds). */
    public record AskChart(int unused) implements CustomPacketPayload {
        public static final Type<AskChart> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ask_star_chart"));
        public static final StreamCodec<ByteBuf, AskChart> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(AskChart::new, AskChart::unused);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: jump to this planet id, or "home". */
    public record Jump(String target) implements CustomPacketPayload {
        public static final Type<Jump> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "jump"));
        public static final StreamCodec<ByteBuf, Jump> STREAM_CODEC = ByteBufCodecs.stringUtf8(128).map(Jump::new, Jump::target);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: the exposure meter, 0 to 1, and the hazard filling it ("" when nothing is). */
    public record Exposure(float meter, String hazard) implements CustomPacketPayload {
        public static final Type<Exposure> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "exposure"));
        public static final StreamCodec<ByteBuf, Exposure> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.FLOAT, Exposure::meter, ByteBufCodecs.stringUtf8(32), Exposure::hazard, Exposure::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: the journal's Planets tab ({@link PlanetLife#page}), sent just before the journal's pages. */
    public record PlanetPages(CompoundTag pages) implements CustomPacketPayload {
        public static final Type<PlanetPages> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "planet_pages"));
        public static final StreamCodec<ByteBuf, PlanetPages> STREAM_CODEC = ByteBufCodecs.COMPOUND_TAG.map(PlanetPages::new, PlanetPages::pages);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
