package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Server → client: where this player's downed allies lie (their own companions, teammates, and teammates'
 * companions), so the client can mark them in the world and point to them from the HUD. Positions come from the
 * server because a downed ally may be outside the client's render range. Sent when it changes, checked twice a second.
 */
public record DownedAlliesPayload(List<Marker> markers) implements CustomPacketPayload {
    public static final Type<DownedAlliesPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "downed_allies"));
    public static final DownedAlliesPayload EMPTY = new DownedAlliesPayload(List.of());
    /** At most this many markers are sent, nearest first. */
    public static final int MAX = 12;

    /** One downed ally: its entity id, name, where it lies, the revive seconds left, and whether it is a player. */
    public record Marker(int entityId, String name, double x, double y, double z, int seconds, boolean player) {
        public static final StreamCodec<ByteBuf, Marker> STREAM_CODEC = new StreamCodec<>() {
            @Override
            public Marker decode(ByteBuf b) {
                return new Marker(ByteBufCodecs.VAR_INT.decode(b), ByteBufCodecs.STRING_UTF8.decode(b), b.readDouble(), b.readDouble(),
                        b.readDouble(), ByteBufCodecs.VAR_INT.decode(b), b.readBoolean());
            }

            @Override
            public void encode(ByteBuf b, Marker m) {
                ByteBufCodecs.VAR_INT.encode(b, m.entityId);
                ByteBufCodecs.STRING_UTF8.encode(b, m.name);
                b.writeDouble(m.x);
                b.writeDouble(m.y);
                b.writeDouble(m.z);
                ByteBufCodecs.VAR_INT.encode(b, m.seconds);
                b.writeBoolean(m.player);
            }
        };
    }

    public static final StreamCodec<ByteBuf, DownedAlliesPayload> STREAM_CODEC =
            Marker.STREAM_CODEC.apply(ByteBufCodecs.list(MAX)).map(DownedAlliesPayload::new, DownedAlliesPayload::markers);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
