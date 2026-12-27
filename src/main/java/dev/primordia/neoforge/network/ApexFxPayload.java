package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Server → client: a move's drawn effect ({@code core.fx}) begins, or, for one that {@link What#LASTS}, is still there
 * and now here. Only a picture: what the move does is the server's.
 *
 * @param id     which one it is, for those that last: the boss's id, or a bubble's own
 * @param target the creature its tongue holds, or -1
 * @param a      with b, c and d: what each kind says of itself
 */
public record ApexFxPayload(What what, int id, int target, double x, double y, double z, float a, float b, float c, float d) implements CustomPacketPayload {
    public enum What {
        /** a yaw, b from, c to, d how long the tell takes. */
        TONGUE_LINE(true),
        /** a, b, c: from its mouth to the end of it, if it holds nobody. */
        TONGUE(true),
        /** a how wide. */
        FROTH(true), BUBBLE(true),
        /** a more than 0: it harms. */
        POP(false),
        /** a how wide, b yaw, d how long its leap takes. */
        SHADOW(true),
        /** a how wide its body, b how far the mud. */
        SPLASH(false),
        /** a how wide. */
        CROAK_EDGE(true),
        /** a from, b to. */
        CROAK(false);

        /** Whether it is there for as long as it is told of, and not for a time of its own. */
        public final boolean LASTS;

        What(boolean lasts) { this.LASTS = lasts; }
    }

    /** One that lasts is told of at least this often, ticks, and is gone when it hasn't been for {@link #GONE}. */
    public static final int EVERY = 3, GONE = 6;
    private static final double SEEN_FROM = 72;

    public static final Type<ApexFxPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "apex_fx"));

    public static final StreamCodec<FriendlyByteBuf, ApexFxPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeEnum(m.what);
        b.writeVarInt(m.id);
        b.writeVarInt(m.target + 1);
        b.writeDouble(m.x);
        b.writeDouble(m.y);
        b.writeDouble(m.z);
        b.writeFloat(m.a);
        b.writeFloat(m.b);
        b.writeFloat(m.c);
        b.writeFloat(m.d);
    }, b -> new ApexFxPayload(b.readEnum(What.class), b.readVarInt(), b.readVarInt() - 1, b.readDouble(), b.readDouble(), b.readDouble(),
            b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat()));

    /** Shows it to everyone near enough to see. */
    public static void show(ServerLevel level, What what, int id, int target, Vec3 at, double a, double b, double c, double d) {
        ApexFxPayload msg = new ApexFxPayload(what, id, target, at.x, at.y, at.z, (float) a, (float) b, (float) c, (float) d);
        for (ServerPlayer p : level.players()) if (p.distanceToSqr(at) < SEEN_FROM * SEEN_FROM) Net.send(p, msg);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
