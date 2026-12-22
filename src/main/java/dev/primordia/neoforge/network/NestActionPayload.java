package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.NestBlock;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server from the Nest screen: an action at the Nest at {@code pos}. The server checks range and owner. */
public record NestActionPayload(BlockPos pos, int action) implements CustomPacketPayload {
    public static final int EVOLVE = 0, CALL_OUT = 1, NEW_GENERATION = 2, SLEEP = 3, CREATURES = 4, BACK = 5, UPGRADE = 6, MAKE_HOME = 7;
    /** From a camp's Nest screen: back to the Totem's own tabs. */
    public static final int TRIBE = 8;
    /** The Nest screen's other tabs. */
    public static final int WORK = 9, STORES = 10, NESTS = 11;
    public static final Type<NestActionPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "nest_action"));
    public static final StreamCodec<ByteBuf, NestActionPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, NestActionPayload::pos,
            ByteBufCodecs.VAR_INT, NestActionPayload::action,
            NestActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(NestActionPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) NestBlock.action(p, msg.pos(), msg.action());
        });
    }
}
