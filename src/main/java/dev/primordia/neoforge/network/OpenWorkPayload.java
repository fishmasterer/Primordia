package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Server → client: the Nest's Work tab (Nest system design, step 3). {@code rows} are the player's pack nearby, the
 * residents and the player's storage, as on the Creatures tab, so the tab can say who could do a role; {@code workers} is what each
 * resident is doing. {@code ground} is how far the Nest's
 * ground reaches and what it gives.
 */
public record OpenWorkPayload(BlockPos pos, OpenCreaturesPayload.Shell shell, Ground ground,
                              List<Worker> workers, List<OpenCreaturesPayload.Row> rows) implements CustomPacketPayload {
    /** Whether Auto is on, how far the ground reaches, and the items each role brings from it, most first ({@code NestDawn.Land}). */
    public record Ground(boolean auto, int radius, java.util.Map<String, List<String>> gives) {
        static final StreamCodec<ByteBuf, Ground> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, Ground::auto,
                ByteBufCodecs.VAR_INT, Ground::radius,
                ByteBufCodecs.map(java.util.HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list())), Ground::gives,
                Ground::new);
    }

    public boolean auto() { return ground.auto(); }

    public int radius() { return ground.radius(); }

    /** One resident: whether its owner pinned its role, and its task or why it waits ("" for unknown, when it isn't loaded). */
    public record Worker(UUID id, String role, boolean pinned, String task, String reason) {
        static final StreamCodec<ByteBuf, Worker> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Worker::id,
                ByteBufCodecs.STRING_UTF8, Worker::role,
                ByteBufCodecs.BOOL, Worker::pinned,
                ByteBufCodecs.STRING_UTF8, Worker::task,
                ByteBufCodecs.STRING_UTF8, Worker::reason,
                Worker::new);
    }

    /** Whether the player owns this Nest. */
    public boolean owner() {
        return shell.owner();
    }

    public Optional<Worker> worker(UUID id) {
        return workers.stream().filter(w -> w.id().equals(id)).findFirst();
    }

    public static final Type<OpenWorkPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "open_work"));
    public static final StreamCodec<ByteBuf, OpenWorkPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, OpenWorkPayload::pos,
            OpenCreaturesPayload.Shell.CODEC, OpenWorkPayload::shell,
            Ground.CODEC, OpenWorkPayload::ground,
            Worker.CODEC.apply(ByteBufCodecs.list()), OpenWorkPayload::workers,
            OpenCreaturesPayload.Row.CODEC.apply(ByteBufCodecs.list()), OpenWorkPayload::rows,
            OpenWorkPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
