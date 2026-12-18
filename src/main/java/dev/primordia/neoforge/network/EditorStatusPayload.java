package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: this player started or stopped editing their own body, so other players can see why they stand
 * still ("evolving" on the name tag). Sent to everyone tracking them, and to a player who starts tracking them.
 */
public record EditorStatusPayload(int entityId, boolean editing) implements CustomPacketPayload {
    public static final Type<EditorStatusPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "editor_status"));
    public static final StreamCodec<ByteBuf, EditorStatusPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, EditorStatusPayload::entityId, ByteBufCodecs.BOOL, EditorStatusPayload::editing, EditorStatusPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
