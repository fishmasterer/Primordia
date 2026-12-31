package dev.primordia.neoforge.voyage;

import dev.primordia.core.journal.DeedPage;
import dev.primordia.core.lineage.Path;
import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** The messages behind the Deeds tab and the ship power. */
public final class DeedPayloads {
    private DeedPayloads() {}

    /** Server → client: the player's philosophy, rank and badges. Sent on login, on a change and before the journal opens. */
    public record Page(DeedPage page) implements CustomPacketPayload {
        public static final Type<Page> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "deed_page"));
        public static final StreamCodec<FriendlyByteBuf, Page> STREAM_CODEC = StreamCodec.of((b, m) -> {
            b.writeUtf(m.page.philosophy());
            b.writeCollection(m.page.paths(), (bb, p) -> bb.writeEnum(p));
            b.writeBoolean(m.page.ready());
            b.writeVarInt(m.page.points());
            b.writeCollection(m.page.counts(), (bb, n) -> bb.writeVarInt(n));
            b.writeCollection(m.page.early(), (bb, n) -> bb.writeVarInt(n));
        }, b -> new Page(new DeedPage(b.readUtf(), b.readList(bb -> bb.readEnum(Path.class)), b.readBoolean(), b.readVarInt(), b.readList(bb -> bb.readVarInt()), b.readList(bb -> bb.readVarInt()))));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: the pilot uses their philosophy's ship power. The server checks everything. */
    public record UsePower() implements CustomPacketPayload {
        public static final UsePower INSTANCE = new UsePower();
        public static final Type<UsePower> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_power"));
        public static final StreamCodec<ByteBuf, UsePower> STREAM_CODEC = StreamCodec.unit(INSTANCE);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
