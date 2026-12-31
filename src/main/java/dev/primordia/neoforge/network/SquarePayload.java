package dev.primordia.neoforge.network;

import dev.primordia.core.moment.SquareShow;
import dev.primordia.neoforge.Primordia;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Server → client: what goes on in the square round this Hall ({@link SquareShow}). Said again every five seconds while it lasts. */
public record SquarePayload(BlockPos hall, int kind) implements CustomPacketPayload {
    public static final Type<SquarePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "square"));
    public static final StreamCodec<FriendlyByteBuf, SquarePayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeBlockPos(m.hall);
        b.writeVarInt(m.kind);
    }, b -> new SquarePayload(b.readBlockPos(), b.readVarInt()));

    /** How far off it is seen from. */
    private static final int SEEN = 96;

    public static void show(ServerLevel level, BlockPos hall, SquareShow.Kind kind) {
        SquarePayload m = new SquarePayload(hall, kind.ordinal());
        for (ServerPlayer p : level.players()) if (p.blockPosition().closerThan(hall, SEEN)) Net.send(p, m);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
