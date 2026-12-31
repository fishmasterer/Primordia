package dev.primordia.neoforge.network;

import dev.primordia.core.moment.LightRing;
import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * Server → client: a ring of light runs out from here while everyone keeps the controls ({@link LightRing}).
 *
 * @param light which of {@link LightRing.Light}
 * @param trail the colour behind it, RGB, or -1 for none
 */
public record RingPayload(double x, double y, double z, float far, float seconds, int light, int trail) implements CustomPacketPayload {
    public static final Type<RingPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ring"));
    public static final StreamCodec<FriendlyByteBuf, RingPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeDouble(m.x);
        b.writeDouble(m.y);
        b.writeDouble(m.z);
        b.writeFloat(m.far);
        b.writeFloat(m.seconds);
        b.writeVarInt(m.light);
        b.writeInt(m.trail);
    }, b -> new RingPayload(b.readDouble(), b.readDouble(), b.readDouble(), b.readFloat(), b.readFloat(), b.readVarInt(), b.readInt()));

    /** Runs one for everyone within {@code far} blocks of its edge. */
    public static void run(ServerLevel level, double x, double y, double z, double far, LightRing.Light light, int trail) {
        RingPayload m = new RingPayload(x, y, z, (float) far, (float) LightRing.seconds(far), light.ordinal(), trail);
        for (ServerPlayer p : level.players()) if (Math.hypot(p.getX() - x, p.getZ() - z) < far * 2) Net.send(p, m);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
