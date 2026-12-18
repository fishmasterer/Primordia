package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Server → client: where this player's teammates are in the same dimension, so the client can label them in the
 * world (like a tribe marker) even past render range. Downed teammates are left to {@link DownedAlliesPayload}.
 * Sent when it changes, checked twice a second.
 */
public record TeammatesPayload(List<Mate> mates) implements CustomPacketPayload {
    public static final Type<TeammatesPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "teammates"));
    public static final TeammatesPayload EMPTY = new TeammatesPayload(List.of());
    public static final int MAX = 16;

    /** One teammate: entity id, name, position (whole blocks) and whether they lead the team. */
    public record Mate(int entityId, String name, int x, int y, int z, boolean leader) {
        public static final StreamCodec<ByteBuf, Mate> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Mate::entityId,
                ByteBufCodecs.STRING_UTF8, Mate::name,
                ByteBufCodecs.VAR_INT, Mate::x,
                ByteBufCodecs.VAR_INT, Mate::y,
                ByteBufCodecs.VAR_INT, Mate::z,
                ByteBufCodecs.BOOL, Mate::leader,
                Mate::new);
    }

    public static final StreamCodec<ByteBuf, TeammatesPayload> STREAM_CODEC =
            Mate.STREAM_CODEC.apply(ByteBufCodecs.list(MAX)).map(TeammatesPayload::new, TeammatesPayload::mates);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
