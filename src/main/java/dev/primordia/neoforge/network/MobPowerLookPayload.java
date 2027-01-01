package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: what is to be seen of a player's mob power.
 *
 * @param power its place in the list, or -1 when none is under way
 * @param age   ticks it has gone on for
 * @param lasts ticks their body shows it in all
 * @param count rods still in the ring
 * @param bare  the parts that are spent for now, a bit for each power
 */
public record MobPowerLookPayload(int player, int power, int age, int lasts, int count, int bare) implements CustomPacketPayload {
    public static final Type<MobPowerLookPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "mob_power_look"));
    public static final StreamCodec<ByteBuf, MobPowerLookPayload> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, MobPowerLookPayload::player, ByteBufCodecs.VAR_INT, MobPowerLookPayload::power,
            ByteBufCodecs.VAR_INT, MobPowerLookPayload::age, ByteBufCodecs.VAR_INT, MobPowerLookPayload::lasts, ByteBufCodecs.VAR_INT, MobPowerLookPayload::count, ByteBufCodecs.VAR_INT, MobPowerLookPayload::bare, MobPowerLookPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
