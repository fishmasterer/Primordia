package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: open the Work or Stores tab ({@link NestActionPayload#WORK} or {@link NestActionPayload#STORES}) of the
 * Nest at {@code pos}. Their contents come with the Nest's roles and item store; until then the tab says so.
 */
public record OpenNestTabPayload(BlockPos pos, OpenCreaturesPayload.Shell shell, int tab, int food, int foodCapacity)
        implements CustomPacketPayload {
    public static final Type<OpenNestTabPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "open_nest_tab"));
    public static final StreamCodec<ByteBuf, OpenNestTabPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, OpenNestTabPayload::pos,
            OpenCreaturesPayload.Shell.CODEC, OpenNestTabPayload::shell,
            ByteBufCodecs.VAR_INT, OpenNestTabPayload::tab,
            ByteBufCodecs.VAR_INT, OpenNestTabPayload::food,
            ByteBufCodecs.VAR_INT, OpenNestTabPayload::foodCapacity,
            OpenNestTabPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
