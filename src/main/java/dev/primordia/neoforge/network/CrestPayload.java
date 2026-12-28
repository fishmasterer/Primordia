package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: the player with this entity id is a king.
 *
 * @param kind  their crown as King of creatures ({@code StageGoals.Style} name), or empty
 * @param worn  whether they wear it
 * @param world whether they are King of the world
 * @param crown whether they wear that crown, which then goes in the other's place
 */
public record CrestPayload(int entity, String kind, boolean worn, boolean world, boolean crown) implements CustomPacketPayload {
    public static final Type<CrestPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "crest"));
    public static final StreamCodec<ByteBuf, CrestPayload> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, CrestPayload::entity,
            ByteBufCodecs.STRING_UTF8, CrestPayload::kind, ByteBufCodecs.BOOL, CrestPayload::worn, ByteBufCodecs.BOOL, CrestPayload::world,
            ByteBufCodecs.BOOL, CrestPayload::crown, CrestPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
