package dev.primordia.neoforge.network;

import dev.primordia.core.companion.MobPower;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.mobpower.MobPowers;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server: the button of the mobs' powers goes down or up, or another power is to be the ready one. The server checks it all. */
public record MobPowerAskPayload(int what, int of) implements CustomPacketPayload {
    public static final int PRESS = 0, RELEASE = 1, READY = 2;
    public static final Type<MobPowerAskPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "mob_power_ask"));
    public static final StreamCodec<ByteBuf, MobPowerAskPayload> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, MobPowerAskPayload::what, ByteBufCodecs.VAR_INT, MobPowerAskPayload::of, MobPowerAskPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(MobPowerAskPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer p)) return;
            switch (msg.what) {
                case PRESS -> MobPowers.press(p);
                case RELEASE -> MobPowers.release(p);
                case READY -> { if (msg.of >= 0 && msg.of < MobPower.values().length) MobPowers.choose(p, MobPower.values()[msg.of]); }
                default -> {}
            }
        });
    }
}
