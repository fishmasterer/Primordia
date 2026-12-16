package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;

/** The Vehicle Workshop's two messages. Designs travel as {@code VehicleDesign.encode()} lines. */
public final class WorkshopPayloads {
    private WorkshopPayloads() {}

    /**
     * Server → client: open the Workshop screen at {@code pos}, starting from {@code design}, with the town's
     * blueprint book, and what it is building now ({@code building} empty if idle) with ticks left.
     */
    public record Open(BlockPos pos, String design, List<String> book, String building, int ticksLeft, String status)
            implements CustomPacketPayload {
        public static final Type<Open> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "open_vehicle_workshop"));
        public static final StreamCodec<ByteBuf, Open> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Open::pos,
                ByteBufCodecs.stringUtf8(256), Open::design,
                ByteBufCodecs.stringUtf8(256).apply(ByteBufCodecs.list(64)), Open::book,
                ByteBufCodecs.stringUtf8(256), Open::building,
                ByteBufCodecs.VAR_INT, Open::ticksLeft,
                ByteBufCodecs.stringUtf8(256), Open::status,
                Open::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: build this design, or only save it to the book. The server checks everything again. */
    public record Action(BlockPos pos, int action, String design) implements CustomPacketPayload {
        public static final int BUILD = 0, SAVE = 1;
        public static final Type<Action> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "vehicle_workshop_action"));
        public static final StreamCodec<ByteBuf, Action> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Action::pos,
                ByteBufCodecs.VAR_INT, Action::action,
                ByteBufCodecs.stringUtf8(256), Action::design,
                Action::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }

        public static void handle(Action msg, IPayloadContext ctx) {
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer p) Vehicles.action(p, msg.pos(), msg.action(), msg.design());
            });
        }
    }
}
