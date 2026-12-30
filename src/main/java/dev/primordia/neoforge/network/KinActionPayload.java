package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.tribe.KinPage;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/** Client to server: a player asks for the page of one of their tribe, gives it a job ({@code job}), takes it into their pack, makes it a hero, or goes back to the camp's screen. The server checks it all again. */
public record KinActionPayload(Action action, UUID id, String job) implements CustomPacketPayload {
    public enum Action { ASK, JOB, PACK, HERO, BACK, GROW }

    public static final Type<KinActionPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "kin_action"));
    public static final StreamCodec<FriendlyByteBuf, KinActionPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeEnum(m.action);
        b.writeUUID(m.id);
        b.writeUtf(m.job, 32);
    }, b -> new KinActionPayload(b.readEnum(Action.class), b.readUUID(), b.readUtf(32)));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(KinActionPayload m, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) KinPage.act(p, m);
        });
    }
}
