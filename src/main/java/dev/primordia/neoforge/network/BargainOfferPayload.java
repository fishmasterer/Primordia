package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Client to server: the deal a player offers a chief ({@link BargainPayload}). {@code crates} is by item, above 0 for goods asked for and
 * below for goods laid down; {@code promises} are ids of the payload's. {@code goods} and {@code wants} are what the player was shown they are
 * worth: the server works both out again, and nothing changes hands unless they are the same and the chief accepts.
 */
public record BargainOfferPayload(int entity, int pays, int asks, Map<String, Integer> crates, List<String> promises, int goods, int wants) implements CustomPacketPayload {
    private static final int MOST = 64;

    public static final Type<BargainOfferPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "bargain_offer"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BargainOfferPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeVarInt(m.entity);
        b.writeVarInt(m.pays);
        b.writeVarInt(m.asks);
        b.writeVarInt(m.crates.size());
        m.crates.forEach((item, n) -> {
            b.writeUtf(item, 128);
            b.writeInt(n);
        });
        b.writeVarInt(m.promises.size());
        for (String s : m.promises) b.writeUtf(s, 64);
        b.writeVarInt(m.goods);
        b.writeVarInt(m.wants);
    }, b -> {
        int entity = b.readVarInt(), pays = b.readVarInt(), asks = b.readVarInt(), n = most(b.readVarInt());
        Map<String, Integer> crates = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) crates.put(b.readUtf(128), b.readInt());
        List<String> promises = new ArrayList<>();
        for (int i = most(b.readVarInt()); i > 0; i--) promises.add(b.readUtf(64));
        return new BargainOfferPayload(entity, pays, asks, crates, promises, b.readVarInt(), b.readVarInt());
    });

    private static int most(int n) {
        if (n < 0 || n > MOST) throw new io.netty.handler.codec.DecoderException("Too much on the table: " + n);
        return n;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(BargainOfferPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) dev.primordia.neoforge.civ.rival.Bargains.offer(p, msg);
        });
    }
}
