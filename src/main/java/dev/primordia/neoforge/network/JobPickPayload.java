package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server: the job picked on the whistle's job wheel ("" unpins a tribe member). The server checks everything. */
public record JobPickPayload(int entityId, String job) implements CustomPacketPayload {
    public static final Type<JobPickPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "job_pick"));
    public static final StreamCodec<ByteBuf, JobPickPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, JobPickPayload::entityId,
            ByteBufCodecs.stringUtf8(32), JobPickPayload::job,
            JobPickPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(JobPickPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) dev.primordia.neoforge.job.JobWheel.pick(p, msg.entityId(), msg.job());
        });
    }
}
