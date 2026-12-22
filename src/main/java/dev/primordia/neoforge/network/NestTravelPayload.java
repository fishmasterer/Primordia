package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.nest.NestList;
import dev.primordia.neoforge.nest.NestTravels;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server from the Nests tab open at {@code pos}: travel to the Nest at {@code nest}, or open or close it to teammates. */
public record NestTravelPayload(BlockPos pos, GlobalPos nest, int action) implements CustomPacketPayload {
    public static final int TRAVEL = 0, OPEN = 1, CLOSE = 2;

    public static final Type<NestTravelPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "nest_travel"));
    public static final StreamCodec<ByteBuf, NestTravelPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, NestTravelPayload::pos,
            GlobalPos.STREAM_CODEC, NestTravelPayload::nest,
            ByteBufCodecs.VAR_INT, NestTravelPayload::action,
            NestTravelPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(NestTravelPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer p)) return;
            if (msg.action() == TRAVEL) NestTravels.start(p, msg.pos(), msg.nest());
            else NestList.setOpen(p, msg.pos(), msg.nest(), msg.action() == OPEN);
        });
    }
}
