package dev.primordia.neoforge.network;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.tribe.JobBodies;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.tribe.JobBodyData;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Optional;

/** Client → server: the body for a tribe's fighters or workers ({@code JobBodies.Plan}), or without one to be shown it in the editor. With no plan, the chief's own body is meant. */
public record JobBodyPayload(String plan, Optional<Genome> body) implements CustomPacketPayload {
    public static final Type<JobBodyPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "job_body"));
    public static final StreamCodec<ByteBuf, JobBodyPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(16), JobBodyPayload::plan, ByteBufCodecs.optional(ByteBufCodecs.fromCodec(GenomeCodecs.GENOME)), JobBodyPayload::body, JobBodyPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(JobBodyPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer p)) return;
            if (msg.plan.isEmpty()) {
                if (msg.body.isEmpty() && NestBlock.nestNear(p.level(), p.blockPosition())) Primordia.openSelfEditor(p);
                return;
            }
            JobBodies.Plan.byId(msg.plan).ifPresent(plan -> {
                if (msg.body.isEmpty()) JobBodyData.open(p, plan);
                else {
                    var r = JobBodyData.save(p, plan, msg.body.get());
                    if (!r.message().isEmpty()) p.displayClientMessage(Component.literal(r.message()), true);
                }
            });
        });
    }

    /** Server → client: open the editor on that body; {@code you}: the chief is by a Nest, where their own can be shaped too. */
    public record Open(String plan, Genome body, boolean you) implements CustomPacketPayload {
        public static final Type<Open> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "job_body_open"));
        public static final StreamCodec<ByteBuf, Open> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(16), Open::plan, ByteBufCodecs.fromCodec(GenomeCodecs.GENOME), Open::body, ByteBufCodecs.BOOL, Open::you, Open::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
