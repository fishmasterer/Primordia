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

    /**
     * One teammate: entity id, name, position (whole blocks) and whether they lead the team. {@code ally} marks a
     * player of an allied town who is no teammate: they get a marker too, in another colour.
     */
    public record Mate(int entityId, String name, int x, int y, int z, boolean leader, boolean ally) {
        public Mate(int entityId, String name, int x, int y, int z, boolean leader) {
            this(entityId, name, x, y, z, leader, false);
        }

        public static final StreamCodec<ByteBuf, Mate> STREAM_CODEC = new StreamCodec<>() {
            @Override
            public Mate decode(ByteBuf b) {
                return new Mate(ByteBufCodecs.VAR_INT.decode(b), ByteBufCodecs.STRING_UTF8.decode(b), ByteBufCodecs.VAR_INT.decode(b),
                        ByteBufCodecs.VAR_INT.decode(b), ByteBufCodecs.VAR_INT.decode(b), b.readBoolean(), b.readBoolean());
            }

            @Override
            public void encode(ByteBuf b, Mate m) {
                ByteBufCodecs.VAR_INT.encode(b, m.entityId);
                ByteBufCodecs.STRING_UTF8.encode(b, m.name);
                ByteBufCodecs.VAR_INT.encode(b, m.x);
                ByteBufCodecs.VAR_INT.encode(b, m.y);
                ByteBufCodecs.VAR_INT.encode(b, m.z);
                b.writeBoolean(m.leader);
                b.writeBoolean(m.ally);
            }
        };
    }

    public static final StreamCodec<ByteBuf, TeammatesPayload> STREAM_CODEC =
            Mate.STREAM_CODEC.apply(ByteBufCodecs.list(MAX)).map(TeammatesPayload::new, TeammatesPayload::mates);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
