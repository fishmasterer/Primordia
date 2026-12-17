package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** Server → client: the op debug overlay's lines ({@code /primordia debug}); an empty list hides it. */
public record DebugOverlayPayload(List<String> lines) implements CustomPacketPayload {
    public static final Type<DebugOverlayPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "debug_overlay"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DebugOverlayPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(512).apply(ByteBufCodecs.list(64)), DebugOverlayPayload::lines,
            DebugOverlayPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
