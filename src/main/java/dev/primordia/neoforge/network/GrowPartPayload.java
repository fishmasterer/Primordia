package dev.primordia.neoforge.network;

import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.entity.BondGrowth;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;
import java.util.UUID;

/** Client → server: the part picked for a companion whose bond has grown, or "" to be shown the choice. */
public record GrowPartPayload(UUID creature, String part) implements CustomPacketPayload {
    public static final Type<GrowPartPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "grow_part"));
    public static final StreamCodec<ByteBuf, GrowPartPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, GrowPartPayload::creature, ByteBufCodecs.stringUtf8(128), GrowPartPayload::part, GrowPartPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(GrowPartPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) BondGrowth.pick(p, msg.creature, msg.part);
        });
    }

    /** Server → client: the choice. {@code tier} is the one this pick is for, an ordinal of {@code Bond.Tier}. */
    public record Offer(UUID creature, String name, int tier, String land, Genome body, List<String> parts) implements CustomPacketPayload {
        public static final Type<Offer> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "grow_part_offer"));
        public static final StreamCodec<ByteBuf, Offer> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Offer::creature, ByteBufCodecs.STRING_UTF8, Offer::name, ByteBufCodecs.VAR_INT, Offer::tier, ByteBufCodecs.STRING_UTF8, Offer::land,
                ByteBufCodecs.fromCodec(GenomeCodecs.GENOME), Offer::body, ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(8)), Offer::parts, Offer::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
