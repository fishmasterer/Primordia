package dev.primordia.neoforge.network;

import dev.primordia.core.battle.Impact;
import dev.primordia.core.companion.MoveRules.HitKind;
import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: a blow landed on a battlefield. Each client makes the shove, the pause, the chips, the dust and the sound of it.
 *
 * @param to  whom it landed on, by entity id
 * @param by  who struck
 * @param way the way it threw them, radians from +x towards +z
 * @param on  what it landed on: a guarded side, a soft one, or neither
 */
public record BlowPayload(int to, int by, float way, Impact impact, HitKind on) implements CustomPacketPayload {
    public static final Type<BlowPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "blow"));

    public static final StreamCodec<ByteBuf, BlowPayload> STREAM_CODEC = StreamCodec.of(
            (b, p) -> {
                b.writeInt(p.to).writeInt(p.by).writeByte(Math.round(p.way * 128 / (float) Math.PI));
                b.writeByte(p.impact.kind().ordinal() | (p.impact.heavy() ? 1 << 3 : 0) | p.impact.hold() << 4);
                b.writeByte((int) Math.round(p.impact.shove() * 200)).writeByte(p.on.ordinal());
            },
            b -> {
                int to = b.readInt(), by = b.readInt();
                float way = b.readByte() * (float) Math.PI / 128;
                int bits = b.readUnsignedByte();
                double shove = b.readUnsignedByte() / 200.0;
                return new BlowPayload(to, by, way, new Impact(of(Impact.Kind.values(), bits & 7), shove, bits >> 4, (bits & 8) != 0), of(HitKind.values(), b.readUnsignedByte()));
            });

    private static <T> T of(T[] all, int n) {
        return all[Math.min(n, all.length - 1)];
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
