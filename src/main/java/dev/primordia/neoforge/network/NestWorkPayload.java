package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.nest.NestWorkTab;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/**
 * Client → server from the Work tab: pin the creature {@code id}, now in {@code from} (pack, Nest or storage, as in
 * {@link OpenCreaturesPayload}), to {@code role} at the Nest at {@code pos}, bringing it to live there first if it
 * doesn't. An empty role hands it back to Auto. {@link #AUTO} for {@code from} turns Auto on (any role) or off ("").
 */
public record NestWorkPayload(BlockPos pos, UUID id, int from, String role) implements CustomPacketPayload {
    public static final int AUTO = -1;
    private static final UUID NOBODY = new UUID(0, 0);

    public static NestWorkPayload auto(BlockPos pos, boolean on) {
        return new NestWorkPayload(pos, NOBODY, AUTO, on ? "auto" : "");
    }

    public static final Type<NestWorkPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "nest_work"));
    public static final StreamCodec<ByteBuf, NestWorkPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, NestWorkPayload::pos,
            UUIDUtil.STREAM_CODEC, NestWorkPayload::id,
            ByteBufCodecs.VAR_INT, NestWorkPayload::from,
            ByteBufCodecs.stringUtf8(32), NestWorkPayload::role,
            NestWorkPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(NestWorkPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) NestWorkTab.act(p, msg);
        });
    }
}
