package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Client to server: a swap with a rival tribe's chief ({@link TribeTradePayload}), as crates by item of the player's and of the tribe's. The
 * server works out for itself whether the chief agrees.
 */
public record TribeSwapPayload(int entity, Map<String, Integer> yours, Map<String, Integer> theirs) implements CustomPacketPayload {
    private static final int MOST = 64;

    public static final Type<TribeSwapPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "tribe_swap"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TribeSwapPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeVarInt(m.entity);
        write(b, m.yours);
        write(b, m.theirs);
    }, b -> new TribeSwapPayload(b.readVarInt(), read(b), read(b)));

    private static void write(RegistryFriendlyByteBuf b, Map<String, Integer> crates) {
        b.writeVarInt(crates.size());
        crates.forEach((item, n) -> {
            b.writeUtf(item, 128);
            b.writeVarInt(n);
        });
    }

    private static Map<String, Integer> read(RegistryFriendlyByteBuf b) {
        int n = b.readVarInt();
        if (n < 0 || n > MOST) throw new io.netty.handler.codec.DecoderException("Too many goods in a swap: " + n);
        Map<String, Integer> out = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) out.put(b.readUtf(128), b.readVarInt());
        return out;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(TribeSwapPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) dev.primordia.neoforge.tribe.TribeTrade.swap(p, msg);
        });
    }
}
