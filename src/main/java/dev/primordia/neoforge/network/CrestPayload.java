package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: the player with this entity id is a King of creatures, of this kind ({@code StageGoals.Style} name), and whether they wear the crest. */
public record CrestPayload(int entity, String kind, boolean worn) implements CustomPacketPayload {
    public static final Type<CrestPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "crest"));
    public static final StreamCodec<ByteBuf, CrestPayload> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, CrestPayload::entity,
            ByteBufCodecs.STRING_UTF8, CrestPayload::kind, ByteBufCodecs.BOOL, CrestPayload::worn, CrestPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
