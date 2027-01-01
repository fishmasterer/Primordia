package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: the mobs' powers this player's body has ({@link dev.primordia.core.companion.MobPower}).
 *
 * @param has   a bit for each
 * @param at    the place of the one under way in their list, or -1 with none
 * @param until when it may be used, by the server's clock
 * @param rests ticks until then
 * @param fleeceUntil when a shed fleece is back, and {@code fleece} the ticks until then
 */
public record MobPowersPayload(int has, int at, long until, int rests, long fleeceUntil, int fleece) implements CustomPacketPayload {
    public static final MobPowersPayload NONE = new MobPowersPayload(0, -1, 0, 0, 0, 0);
    public static final Type<MobPowersPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "mob_powers"));
    public static final StreamCodec<ByteBuf, MobPowersPayload> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, MobPowersPayload::has, ByteBufCodecs.VAR_INT, MobPowersPayload::at,
            ByteBufCodecs.VAR_LONG, MobPowersPayload::until, ByteBufCodecs.VAR_INT, MobPowersPayload::rests, ByteBufCodecs.VAR_LONG, MobPowersPayload::fleeceUntil, ByteBufCodecs.VAR_INT, MobPowersPayload::fleece, MobPowersPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
