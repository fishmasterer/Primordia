package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Server → client: every kind of data-driven content as the JSON text the server loaded (kind folder → id →
 * JSON). Sent on login and after /reload. Clients decode it with the same codecs and rules as the server, so
 * new content kinds need no payload of their own.
 */
public record SyncContentPayload(Map<String, Map<String, String>> content) implements CustomPacketPayload {
    public static final Type<SyncContentPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "sync_content"));

    private static final StreamCodec<ByteBuf, Map<String, String>> FILES =
            ByteBufCodecs.map(LinkedHashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.stringUtf8(1 << 20));

    public static final StreamCodec<ByteBuf, SyncContentPayload> STREAM_CODEC = ByteBufCodecs
            .<ByteBuf, String, Map<String, String>, Map<String, Map<String, String>>>map(LinkedHashMap::new, ByteBufCodecs.STRING_UTF8, FILES)
            .map(SyncContentPayload::new, SyncContentPayload::content);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
