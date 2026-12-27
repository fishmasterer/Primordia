package dev.primordia.neoforge.network;

import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Server → client: a move's drawn effect ({@link ApexFx}) begins, or, for one that {@link ApexFx#lasts}, is still there
 * and now here. Only a picture: what the move does is the server's.
 *
 * @param id     which one it is, for those that last: the boss's id, or a number of its own
 * @param target the creature its tongue holds, or -1
 * @param v      what each kind is told of itself
 */
public record ApexFxPayload(ApexFx what, Dye dye, int id, int target, double x, double y, double z, float[] v) implements CustomPacketPayload {
    /** One that lasts is told of at least this often, ticks, and is gone when it hasn't been for {@link #GONE}. */
    public static final int EVERY = 3, GONE = 6;
    private static final double SEEN_FROM = 72;

    public static final Type<ApexFxPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "apex_fx"));

    public static final StreamCodec<FriendlyByteBuf, ApexFxPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeEnum(m.what);
        b.writeEnum(m.dye);
        b.writeVarInt(m.id);
        b.writeVarInt(m.target + 1);
        b.writeDouble(m.x);
        b.writeDouble(m.y);
        b.writeDouble(m.z);
        b.writeByte(m.v.length);
        for (float f : m.v) b.writeFloat(f);
    }, b -> new ApexFxPayload(b.readEnum(ApexFx.class), b.readEnum(Dye.class), b.readVarInt(), b.readVarInt() - 1, b.readDouble(), b.readDouble(), b.readDouble(), numbers(b)));

    private static float[] numbers(FriendlyByteBuf b) {
        int n = b.readByte();
        if (n < 0 || n > ApexFx.MOST) throw new io.netty.handler.codec.DecoderException("An effect with " + n + " numbers");
        float[] v = new float[n];
        for (int i = 0; i < n; i++) v[i] = b.readFloat();
        return v;
    }

    /** Shows it to everyone near enough to see. */
    public static void show(ServerLevel level, ApexFx what, Dye dye, int id, Vec3 at, double... v) { showHeld(level, what, dye, id, -1, at, v); }

    /** The same, of one that holds {@code target}. */
    public static void showHeld(ServerLevel level, ApexFx what, Dye dye, int id, int target, Vec3 at, double... v) {
        ApexFxPayload msg = of(what, dye, id, target, at, v);
        for (ServerPlayer p : level.players()) if (p.distanceToSqr(at) < SEEN_FROM * SEEN_FROM) Net.send(p, msg);
    }

    /** Shows it to one player alone. */
    public static void showTo(ServerPlayer p, ApexFx what, Dye dye, int id, Vec3 at, double... v) { Net.send(p, of(what, dye, id, -1, at, v)); }

    private static ApexFxPayload of(ApexFx what, Dye dye, int id, int target, Vec3 at, double[] v) {
        float[] f = new float[v.length];
        for (int i = 0; i < v.length; i++) f[i] = (float) v[i];
        return new ApexFxPayload(what, dye, id, target, at.x, at.y, at.z, f);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
