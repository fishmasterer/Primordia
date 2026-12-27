package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.NestBlockEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Optional;

/** What the look-at label says about a Nest: only the server knows how full it is, so the player looking at one asks ({@link LookQueryPayload} is the same for creatures). */
public final class LookNest {
    private LookNest() {}

    /** Client to server: I'm looking at the Nest here. */
    public record Ask(BlockPos pos) implements CustomPacketPayload {
        public static final Type<Ask> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "look_nest_ask"));
        public static final StreamCodec<ByteBuf, Ask> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Ask::pos, Ask::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }

        public static void handle(Ask msg, IPayloadContext ctx) {
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer p) answer(p, msg.pos()).ifPresent(a -> PacketDistributor.sendToPlayer(p, a));
            });
        }
    }

    /** Server to client. {@code owner} is "" when nobody has claimed it. */
    public record Answer(BlockPos pos, String owner, boolean yours, int residents, int room, int food) implements CustomPacketPayload {
        public static final Type<Answer> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "look_nest"));
        public static final StreamCodec<ByteBuf, Answer> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Answer::pos, ByteBufCodecs.STRING_UTF8, Answer::owner,
                ByteBufCodecs.BOOL, Answer::yours, ByteBufCodecs.VAR_INT, Answer::residents, ByteBufCodecs.VAR_INT, Answer::room, ByteBufCodecs.VAR_INT, Answer::food, Answer::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** What the player may read off the Nest here, if it is near enough to be looked at. */
    public static Optional<Answer> answer(ServerPlayer p, BlockPos pos) {
        if (p.distanceToSqr(pos.getCenter()) > LookQueryPayload.RANGE * LookQueryPayload.RANGE || !p.serverLevel().isLoaded(pos)
                || !(p.serverLevel().getBlockEntity(pos) instanceof NestBlockEntity n)) return Optional.empty();
        return Optional.of(new Answer(pos, n.owner() == null ? "" : n.ownerName(), n.isOwner(p), n.residentCount(), n.residentCapacity(), n.food()));
    }
}
