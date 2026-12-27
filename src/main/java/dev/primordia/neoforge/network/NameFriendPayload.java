package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringUtil;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server: the name for a creature that has just come to trust this player. */
public record NameFriendPayload(int creature, String name) implements CustomPacketPayload {
    public static final Type<NameFriendPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "name_friend"));
    public static final StreamCodec<ByteBuf, NameFriendPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, NameFriendPayload::creature, ByteBufCodecs.stringUtf8(CreatureEntity.MAX_GIVEN_NAME * 4), NameFriendPayload::name, NameFriendPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(NameFriendPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p && p.level().getEntity(msg.creature) instanceof CreatureEntity c) name(p, c, msg.name);
        });
    }

    /** Names it, if this player has just won it over: later that takes a Name Tag. */
    public static boolean name(ServerPlayer p, CreatureEntity c, String name) {
        String clean = StringUtil.filterText(name).strip();
        if (clean.isEmpty() || !c.isAlive() || !c.impress().mayName(c, p) || c.distanceToSqr(p) > 64 * 64) return false;
        c.setGivenName(clean);
        return true;
    }
}
