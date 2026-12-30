package dev.primordia.neoforge.network;

import dev.primordia.core.tribe.ApexMove;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.apexmove.ApexPowers;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server: do the apex's move that is ready, make another one ready, or say how it once ended with an apex. The server checks it all. */
public record ApexMoveAskPayload(String what, String of) implements CustomPacketPayload {
    public static final String USE = "use", READY = "ready", FRIEND = "friend", BEATEN = "beaten";
    public static final Type<ApexMoveAskPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "apex_move_ask"));
    public static final StreamCodec<ByteBuf, ApexMoveAskPayload> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(32), ApexMoveAskPayload::what,
            ByteBufCodecs.stringUtf8(32), ApexMoveAskPayload::of, ApexMoveAskPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(ApexMoveAskPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer p)) return;
            switch (msg.what) {
                case USE -> ApexPowers.use(p);
                case READY -> { for (ApexMove m : ApexMove.values()) if (m.name().equals(msg.of)) ApexPowers.choose(p, m); }
                case FRIEND, BEATEN -> ApexPowers.tell(p, msg.of, msg.what.equals(FRIEND));
                default -> {}
            }
        });
    }
}
