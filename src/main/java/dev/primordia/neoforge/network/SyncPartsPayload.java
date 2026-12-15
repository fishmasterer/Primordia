package dev.primordia.neoforge.network;

import com.mojang.serialization.Codec;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.GenomeCodecs;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;

/**
 * Server → client: every loaded part definition, sent on login and after /reload. Lets clients on a
 * dedicated server render creatures and run the editor with the server's parts (datapack parts included).
 */
public record SyncPartsPayload(Map<String, GenomeCodecs.PartJson> parts) implements CustomPacketPayload {
    public static final Type<SyncPartsPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "sync_parts"));

    public static final StreamCodec<ByteBuf, SyncPartsPayload> STREAM_CODEC = ByteBufCodecs
            .fromCodec(Codec.unboundedMap(Codec.STRING, GenomeCodecs.PART_JSON))
            .map(SyncPartsPayload::new, SyncPartsPayload::parts);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
