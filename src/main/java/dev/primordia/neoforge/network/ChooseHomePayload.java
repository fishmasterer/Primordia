package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.nest.NestList;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server from the Nests tab open at {@code pos}: make the Nest at {@code home} the player's home. */
public record ChooseHomePayload(BlockPos pos, GlobalPos home) implements CustomPacketPayload {
    public static final Type<ChooseHomePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "choose_home"));
    public static final StreamCodec<ByteBuf, ChooseHomePayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, ChooseHomePayload::pos,
            GlobalPos.STREAM_CODEC, ChooseHomePayload::home,
            ChooseHomePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(ChooseHomePayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) NestList.chooseHome(p, msg.pos(), msg.home());
        });
    }
}
