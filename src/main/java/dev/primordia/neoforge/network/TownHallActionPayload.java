package dev.primordia.neoforge.network;

import dev.primordia.core.civ.TownRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Towns;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client → server from the Town Hall screen: one action at the Hall at {@code pos}, with {@code text} for a name (and, when
 * founding, the palette after a tab). The
 * server checks range, the gate and who may do it.
 */
public record TownHallActionPayload(BlockPos pos, int action, String text) implements CustomPacketPayload {
    public static final int FOUND = 0, RENAME = 1, RING = 2, BLUEPRINT = 3, FOCUS = 4, CITIZENS = 5, TOWNS = 6, OFFERS = 7,
            OFFER_ACCEPT = 8, OFFER_DECLINE = 9, PARTY = 10, PROMISE = 11, PALETTE = 12, ANTHEM = 13, PLANNER = 14, HALL = 15;
    /** One of the town's tabs that the Hall opens from beside it: text is its key in {@link dev.primordia.neoforge.civ.HallDoors}. */
    public static final int DOOR = 16;
    /** The sheet of the town (no text) or of a city it knows (its id), and what the builders do with nothing to build (its id). */
    public static final int SHEET = 17, WORK = 18;
    /** Whether the citizens may level the town: "yes" or "no". */
    public static final int RESHAPE = 19;
    /** They have been shown round the town's screen, or closed it on the way. */
    public static final int WALKED = 20;
    /** Room for a name or an id (a UUID is 36 characters, longer than a town's name may be). */
    static final int MAX_TEXT = 64;
    public static final Type<TownHallActionPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "town_hall_action"));
    public static final StreamCodec<ByteBuf, TownHallActionPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, TownHallActionPayload::pos,
            ByteBufCodecs.VAR_INT, TownHallActionPayload::action,
            ByteBufCodecs.stringUtf8(MAX_TEXT), TownHallActionPayload::text,
            TownHallActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(TownHallActionPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) Towns.action(p, msg.pos(), msg.action(), msg.text());
        });
    }
}
