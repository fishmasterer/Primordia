package dev.primordia.neoforge.voyage;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Voyage's messages: the galaxy map and the exposure meter. The server checks every jump again. */
public final class VoyagePayloads {
    private VoyagePayloads() {}

    /**
     * Server → client: open the galaxy map. {@code chart} holds the fuel, tank, drive level, where the ship is, each
     * planet's cover against the pilot's body ({@link Jumps#chart}) and the stars the pilot's team knows
     * ({@link Galaxies#chart}). The planets themselves are synced content.
     */
    public record Chart(CompoundTag chart) implements CustomPacketPayload {
        public static final Type<Chart> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "star_chart"));
        public static final StreamCodec<ByteBuf, Chart> STREAM_CODEC = ByteBufCodecs.COMPOUND_TAG.map(Chart::new, Chart::chart);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: what the planets of the star the ship is at show from orbit ({@link Landings#scan}), once they are worked out. For a map that is open. */
    public record Scan(CompoundTag planets) implements CustomPacketPayload {
        public static final Type<Scan> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "planet_scan"));
        public static final StreamCodec<ByteBuf, Scan> STREAM_CODEC = ByteBufCodecs.COMPOUND_TAG.map(Scan::new, Scan::planets);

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

    /** Client → server: jump to this planet id, "home", or a star as "#" and its address ({@link Galaxies#STAR}). */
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

    /**
     * Server → client: open the Ship Editor at a pad, with the pilot's design ({@code ShipDesign.encode}), what they
     * have found (hulls and parts with an unlock) and the fuel in the tank.
     */
    public record ShipEditor(net.minecraft.core.BlockPos pos, String design, java.util.List<String> found, int fuel) implements CustomPacketPayload {
        public static final Type<ShipEditor> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_editor"));
        public static final StreamCodec<ByteBuf, ShipEditor> STREAM_CODEC = StreamCodec.composite(
                net.minecraft.core.BlockPos.STREAM_CODEC, ShipEditor::pos, ByteBufCodecs.stringUtf8(256), ShipEditor::design,
                ByteBufCodecs.stringUtf8(64).apply(ByteBufCodecs.list(64)), ShipEditor::found, ByteBufCodecs.VAR_INT, ShipEditor::fuel, ShipEditor::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: change my ship, parked at this pad, to this design. The server checks everything again. */
    public record Refit(net.minecraft.core.BlockPos pos, String design) implements CustomPacketPayload {
        public static final Type<Refit> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_refit"));
        public static final StreamCodec<ByteBuf, Refit> STREAM_CODEC = StreamCodec.composite(
                net.minecraft.core.BlockPos.STREAM_CODEC, Refit::pos, ByteBufCodecs.stringUtf8(256), Refit::design, Refit::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: open (or refresh) an envoy's screen at a Trade Post ({@link Empires#screen}). */
    public record Envoy(CompoundTag screen) implements CustomPacketPayload {
        public static final Type<Envoy> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "envoy"));
        public static final StreamCodec<ByteBuf, Envoy> STREAM_CODEC = ByteBufCodecs.COMPOUND_TAG.map(Envoy::new, Envoy::screen);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: do this at the envoy of this planet's post ({@link Empires#act}). The server checks everything again. */
    public record EnvoyAct(String planet, String act, String arg) implements CustomPacketPayload {
        public static final Type<EnvoyAct> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "envoy_act"));
        public static final StreamCodec<ByteBuf, EnvoyAct> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(128), EnvoyAct::planet, ByteBufCodecs.stringUtf8(16), EnvoyAct::act, ByteBufCodecs.stringUtf8(32), EnvoyAct::arg, EnvoyAct::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
