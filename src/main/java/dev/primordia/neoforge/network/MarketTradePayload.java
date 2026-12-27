package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Client → server: a trade at a market ({@link MarketPayload}). {@code crates} is by item, above 0 for crates bought and below for
 * crates sold; {@code gets} and {@code costs} are the money the player was shown. The server works both out again, and nothing
 * changes hands unless they are the same. {@code weapons} are the player's own ones they sell, whose price is in {@code gets}.
 */
public record MarketTradePayload(int entity, Map<String, Integer> crates, Set<UUID> weapons, int gets, int costs) implements CustomPacketPayload {
    private static final int MOST = 64;

    public MarketTradePayload(int entity, Map<String, Integer> crates, int gets, int costs) { this(entity, crates, Set.of(), gets, costs); }

    public static final Type<MarketTradePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "market_trade"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MarketTradePayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeVarInt(m.entity);
        b.writeVarInt(m.crates.size());
        m.crates.forEach((item, n) -> {
            b.writeUtf(item, 128);
            b.writeInt(n);
        });
        b.writeVarInt(m.weapons.size());
        m.weapons.forEach(b::writeUUID);
        b.writeVarInt(m.gets);
        b.writeVarInt(m.costs);
    }, b -> {
        int entity = b.readVarInt(), n = b.readVarInt();
        if (n < 0 || n > MOST) throw new io.netty.handler.codec.DecoderException("Too many goods in a trade: " + n);
        Map<String, Integer> crates = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) crates.put(b.readUtf(128), b.readInt());
        int arms = b.readVarInt();
        if (arms < 0 || arms > MOST) throw new io.netty.handler.codec.DecoderException("Too many weapons in a trade: " + arms);
        Set<UUID> weapons = new LinkedHashSet<>();
        for (int i = 0; i < arms; i++) weapons.add(b.readUUID());
        return new MarketTradePayload(entity, crates, weapons, b.readVarInt(), b.readVarInt());
    });

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(MarketTradePayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) dev.primordia.neoforge.civ.rival.MarketDesk.trade(p, msg);
        });
    }
}
