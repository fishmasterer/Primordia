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
     * Server → client: open the galaxy map. {@code chart} holds the energy, tank, drive level, where the ship is, each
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
     * Server → client: open the Shipyard at a pad, with the pilot's ship ({@code ShipLayout.encode}), what they have found
     * (the unlocks of modules and tools), the energy in the tank, who and what is aboard, and what the ship owes ({@code ShipRecord.owed}).
     */
    public record ShipEditor(net.minecraft.core.BlockPos pos, String design, java.util.List<String> found, int fuel, Aboard aboard,
                             java.util.Map<String, Integer> owed) implements CustomPacketPayload {
        public static final Type<ShipEditor> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_editor"));
        public static final StreamCodec<ByteBuf, ShipEditor> STREAM_CODEC = StreamCodec.composite(
                net.minecraft.core.BlockPos.STREAM_CODEC, ShipEditor::pos, ByteBufCodecs.stringUtf8(dev.primordia.core.voyage.ship.ShipLayout.MAX_CODE * 2), ShipEditor::design,
                ByteBufCodecs.stringUtf8(64).apply(ByteBufCodecs.list(64)), ShipEditor::found, ByteBufCodecs.VAR_INT, ShipEditor::fuel,
                Aboard.STREAM_CODEC, ShipEditor::aboard,
                ByteBufCodecs.map(java.util.HashMap::new, ByteBufCodecs.stringUtf8(256), ByteBufCodecs.VAR_INT), ShipEditor::owed, ShipEditor::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Who and what is aboard a parked ship: people in its seats, slots with items in, and slots its creatures take. */
    public record Aboard(int crew, int stacks, int creatures) {
        public static final StreamCodec<ByteBuf, Aboard> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Aboard::crew, ByteBufCodecs.VAR_INT, Aboard::stacks, ByteBufCodecs.VAR_INT, Aboard::creatures, Aboard::new);
    }

    /** Client → server: change my ship, parked at this pad, to this design. The server checks everything again. */
    public record Refit(net.minecraft.core.BlockPos pos, String design) implements CustomPacketPayload {
        public static final Type<Refit> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_refit"));
        public static final StreamCodec<ByteBuf, Refit> STREAM_CODEC = StreamCodec.composite(
                net.minecraft.core.BlockPos.STREAM_CODEC, Refit::pos, ByteBufCodecs.stringUtf8(dev.primordia.core.voyage.ship.ShipLayout.MAX_CODE * 2), Refit::design, Refit::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: a crew member's button on a belt slot. The server checks seat, energy, cooldown and all else. */
    public record UseTool(int slot, int button) implements CustomPacketPayload {
        /** The attack button went down, the use button went down, or whichever was down came up. */
        public static final int ATTACK = 0, USE = 1, RELEASE = 2;
        public static final Type<UseTool> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_use_tool"));
        public static final StreamCodec<ByteBuf, UseTool> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, UseTool::slot, ByteBufCodecs.VAR_INT, UseTool::button, UseTool::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: move a pip of power into a system ({@code PowerSystem}'s number) or out of it. The server checks the seat and the sum. */
    public record ShiftPower(int system, boolean up) implements CustomPacketPayload {
        public static final Type<ShiftPower> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_shift_power"));
        public static final StreamCodec<ByteBuf, ShiftPower> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, ShiftPower::system, ByteBufCodecs.BOOL, ShiftPower::up, ShiftPower::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: take me aboard my ship on this pad, from the Shipyard. */
    public record Board(net.minecraft.core.BlockPos pos) implements CustomPacketPayload {
        public static final Type<Board> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_board"));
        public static final StreamCodec<ByteBuf, Board> STREAM_CODEC = net.minecraft.core.BlockPos.STREAM_CODEC.map(Board::new, Board::pos);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: move me to the next free seat of the ship I sit in. */
    public record NextSeat() implements CustomPacketPayload {
        public static final Type<NextSeat> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_next_seat"));
        public static final StreamCodec<ByteBuf, NextSeat> STREAM_CODEC = StreamCodec.unit(new NextSeat());

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: a tool on your ship's belt was used and is ready again after this many ticks. */
    public record ToolUsed(String part, int cooldown) implements CustomPacketPayload {
        public static final Type<ToolUsed> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_tool_used"));
        public static final StreamCodec<ByteBuf, ToolUsed> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(64), ToolUsed::part, ByteBufCodecs.VAR_INT, ToolUsed::cooldown, ToolUsed::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: open (or refresh) the Specimens screen of a parked ship ({@link Specimens#open}). */
    public record SpecimenList(CompoundTag list) implements CustomPacketPayload {
        public static final Type<SpecimenList> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_specimens"));
        public static final StreamCodec<ByteBuf, SpecimenList> STREAM_CODEC = ByteBufCodecs.COMPOUND_TAG.map(SpecimenList::new, SpecimenList::list);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: move this creature aboard from Storage, or the other way. */
    public record MoveSpecimen(java.util.UUID creature, boolean aboard) implements CustomPacketPayload {
        public static final Type<MoveSpecimen> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_move_specimen"));
        public static final StreamCodec<ByteBuf, MoveSpecimen> STREAM_CODEC = StreamCodec.composite(
                net.minecraft.core.UUIDUtil.STREAM_CODEC, MoveSpecimen::creature, ByteBufCodecs.BOOL, MoveSpecimen::aboard, MoveSpecimen::new);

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
