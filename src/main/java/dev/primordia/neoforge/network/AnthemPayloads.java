package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Anthems;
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

/** A town's anthem over the network. A tune is one short line ({@link dev.primordia.core.civ.Anthem#encode}), sent only to those who hear it. */
public final class AnthemPayloads {
    private AnthemPayloads() {}

    /** As long as a tune's line may be. */
    private static final int LINE = 96;

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(Primordia.MODID, name);
    }

    /** Server → client: a tune is played at {@code pos}, by the town or city {@code place}. {@code horn}: only its first notes, by a vehicle. */
    public record Play(UUID place, BlockPos pos, String tune, boolean horn) implements CustomPacketPayload {
        public static final Type<Play> TYPE = new Type<>(id("anthem_play"));
        public static final StreamCodec<ByteBuf, Play> STREAM_CODEC = StreamCodec.composite(UUIDUtil.STREAM_CODEC, Play::place, BlockPos.STREAM_CODEC, Play::pos,
                ByteBufCodecs.stringUtf8(LINE), Play::tune, ByteBufCodecs.BOOL, Play::horn, Play::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Server → client: opens the anthem's screen, at the Hall or an Anthem Stand.
     *
     * @param by    who wrote it, or ""
     * @param may   whether this player may change it
     * @param stand opened at a stand, where it can be played in
     */
    public record Open(BlockPos pos, String town, String tune, String by, boolean may, boolean stand) implements CustomPacketPayload {
        public static final Type<Open> TYPE = new Type<>(id("anthem_open"));
        public static final StreamCodec<ByteBuf, Open> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Open::pos, ByteBufCodecs.STRING_UTF8, Open::town,
                ByteBufCodecs.stringUtf8(LINE), Open::tune, ByteBufCodecs.STRING_UTF8, Open::by, ByteBufCodecs.BOOL, Open::may, ByteBufCodecs.BOOL, Open::stand, Open::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server, from the screen opened at {@code pos}: keep this tune, or, with none, listen to the note blocks by the stand. */
    public record Write(BlockPos pos, String tune) implements CustomPacketPayload {
        public static final Type<Write> TYPE = new Type<>(id("anthem_write"));
        public static final StreamCodec<ByteBuf, Write> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Write::pos,
                ByteBufCodecs.stringUtf8(LINE), Write::tune, Write::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }

        public static void handle(Write msg, IPayloadContext ctx) {
            ctx.enqueueWork(() -> {
                if (!(ctx.player() instanceof ServerPlayer p)) return;
                if (msg.tune().isEmpty()) Anthems.listen(p, msg.pos());
                else Anthems.write(p, msg.pos(), msg.tune());
            });
        }
    }
}
