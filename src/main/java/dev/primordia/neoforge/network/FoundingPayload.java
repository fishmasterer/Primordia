package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: a tribe near here has become a city, and its members see it ({@link dev.primordia.core.moment.Founding}).
 *
 * @param totem    its Totem, or the Hall itself when that is too far off to be in the picture
 * @param palette  what the Hall will be built of, its {@code stage} and its street's {@code tier}: the client works its lines out from the same plan
 * @param citizens how many of the tribe are its first
 */
public record FoundingPayload(BlockPos totem, BlockPos hall, String palette, int stage, int tier, String name, int citizens) implements CustomPacketPayload {
    public static final Type<FoundingPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "founding"));
    public static final StreamCodec<FriendlyByteBuf, FoundingPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeBlockPos(m.totem);
        b.writeBlockPos(m.hall);
        b.writeUtf(m.palette);
        b.writeVarInt(m.stage);
        b.writeVarInt(m.tier);
        b.writeUtf(m.name);
        b.writeVarInt(m.citizens);
    }, b -> new FoundingPayload(b.readBlockPos(), b.readBlockPos(), b.readUtf(), b.readVarInt(), b.readVarInt(), b.readUtf(), b.readVarInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
