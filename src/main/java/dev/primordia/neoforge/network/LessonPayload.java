package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client, for the introductions at a first city ({@code civ.CivLessons}): a light over the place a lesson sends the player to,
 * no light, or the card that says what came along from the tribe.
 *
 * @param what  {@link #DARK}, {@link #LIGHT} or {@link #CARD}
 * @param name  what stands under the light
 */
public record LessonPayload(int what, String name, String dim, int x, int z) implements CustomPacketPayload {
    public static final int DARK = 0, LIGHT = 1, CARD = 2;

    public static final Type<LessonPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "lesson"));
    public static final StreamCodec<FriendlyByteBuf, LessonPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeVarInt(m.what);
        b.writeUtf(m.name);
        b.writeUtf(m.dim);
        b.writeInt(m.x);
        b.writeInt(m.z);
    }, b -> new LessonPayload(b.readVarInt(), b.readUtf(), b.readUtf(), b.readInt(), b.readInt()));

    public static LessonPayload dark() { return new LessonPayload(DARK, "", "", 0, 0); }

    public static LessonPayload light(String name, String dim, int x, int z) { return new LessonPayload(LIGHT, name, dim, x, z); }

    public static LessonPayload card() { return new LessonPayload(CARD, "", "", 0, 0); }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
