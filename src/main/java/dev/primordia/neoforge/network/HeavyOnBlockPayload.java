package dev.primordia.neoforge.network;

import dev.primordia.core.companion.MoveRules;
import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/** Server to client: the move the Heavy key makes at the block the player looks at, -1 when it works on none. */
public record HeavyOnBlockPayload(int move) implements CustomPacketPayload {
    public static final Type<HeavyOnBlockPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "heavy_on_block"));
    public static final StreamCodec<ByteBuf, HeavyOnBlockPayload> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, HeavyOnBlockPayload::move, HeavyOnBlockPayload::new);

    public static HeavyOnBlockPayload of(@Nullable MoveRules.Kind k) { return new HeavyOnBlockPayload(k == null ? -1 : k.ordinal()); }

    @Nullable
    public MoveRules.Kind kind() {
        MoveRules.Kind[] all = MoveRules.Kind.values();
        return move < 0 || move >= all.length ? null : all[move];
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
