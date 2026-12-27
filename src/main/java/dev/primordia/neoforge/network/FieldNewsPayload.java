package dev.primordia.neoforge.network;

import dev.primordia.core.civ.war.Troop;
import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: something happened in the battle a player leads that its own line should say.
 *
 * @param sort whom they felled; of no matter for an army that breaks
 * @param all  how many they have felled by now
 */
public record FieldNewsPayload(What what, Troop.Group sort, int all) implements CustomPacketPayload {
    public enum What { FELLED, OURS_BREAKS, THEIRS_BREAKS }

    public static final Type<FieldNewsPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "field_news"));
    public static final StreamCodec<FriendlyByteBuf, FieldNewsPayload> STREAM_CODEC = StreamCodec.of((b, p) -> {
        b.writeEnum(p.what);
        b.writeEnum(p.sort);
        b.writeVarInt(p.all);
    }, b -> new FieldNewsPayload(b.readEnum(What.class), b.readEnum(Troop.Group.class), b.readVarInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
