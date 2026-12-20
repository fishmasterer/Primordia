package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: open the Nest screen for the Nest at {@code pos}, with what it holds. {@code seaBlocked} is why a
 * new generation can't start here (a lang key, see {@link dev.primordia.core.tidepool.NewGeneration#blocked}), or ""
 * if it can. {@code stored} is how many creatures the player has in storage.
 */
public record OpenNestPayload(BlockPos pos, String owner, int food, int foodCapacity, int stored, int residents,
                              int residentCapacity, int pack, int packLimit, String seaBlocked) implements CustomPacketPayload {
    public static final Type<OpenNestPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "open_nest"));

    public static final StreamCodec<ByteBuf, OpenNestPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public OpenNestPayload decode(ByteBuf b) {
            return new OpenNestPayload(BlockPos.STREAM_CODEC.decode(b), ByteBufCodecs.STRING_UTF8.decode(b),
                    ByteBufCodecs.VAR_INT.decode(b), ByteBufCodecs.VAR_INT.decode(b), ByteBufCodecs.VAR_INT.decode(b),
                    ByteBufCodecs.VAR_INT.decode(b), ByteBufCodecs.VAR_INT.decode(b), ByteBufCodecs.VAR_INT.decode(b),
                    ByteBufCodecs.VAR_INT.decode(b), ByteBufCodecs.STRING_UTF8.decode(b));
        }

        @Override
        public void encode(ByteBuf b, OpenNestPayload m) {
            BlockPos.STREAM_CODEC.encode(b, m.pos);
            ByteBufCodecs.STRING_UTF8.encode(b, m.owner);
            ByteBufCodecs.VAR_INT.encode(b, m.food);
            ByteBufCodecs.VAR_INT.encode(b, m.foodCapacity);
            ByteBufCodecs.VAR_INT.encode(b, m.stored);
            ByteBufCodecs.VAR_INT.encode(b, m.residents);
            ByteBufCodecs.VAR_INT.encode(b, m.residentCapacity);
            ByteBufCodecs.VAR_INT.encode(b, m.pack);
            ByteBufCodecs.VAR_INT.encode(b, m.packLimit);
            ByteBufCodecs.STRING_UTF8.encode(b, m.seaBlocked);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
