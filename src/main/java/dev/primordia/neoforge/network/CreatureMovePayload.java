package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/**
 * Client → server: move one creature between the places of the Creatures tab ({@link OpenCreaturesPayload#PACK},
 * {@code NEST}, {@code STORAGE}) at the Nest at {@code pos}. The server checks owner, distance and room. {@code rests}: one of the
 * pack that goes into storage in its place.
 */
public record CreatureMovePayload(BlockPos pos, UUID creature, int from, int to, java.util.Optional<UUID> rests) implements CustomPacketPayload {
    public static final Type<CreatureMovePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "creature_move"));

    public static final StreamCodec<ByteBuf, CreatureMovePayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, CreatureMovePayload::pos,
            UUIDUtil.STREAM_CODEC, CreatureMovePayload::creature,
            ByteBufCodecs.VAR_INT, CreatureMovePayload::from,
            ByteBufCodecs.VAR_INT, CreatureMovePayload::to,
            ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), CreatureMovePayload::rests,
            CreatureMovePayload::new);

    public CreatureMovePayload(BlockPos pos, UUID creature, int from, int to) { this(pos, creature, from, to, java.util.Optional.empty()); }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(CreatureMovePayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) dev.primordia.neoforge.nest.CreatureMoves.move(p, msg.pos(), msg.creature(), msg.from(), msg.to(), msg.rests().orElse(null));
        });
    }
}
