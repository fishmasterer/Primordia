package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.war.Recruits;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

/** Client → server from the Recruits screen: hire those in the cart, or, where a beaten place is, take them all for nothing. */
public record RecruitsActionPayload(boolean force, List<Pick> picks) implements CustomPacketPayload {
    /** One recruit: whose, which of theirs, and the troop the player saw there. */
    public record Pick(String voice, int slot, String troop) {}

    private static final int MOST = 32;

    public static final Type<RecruitsActionPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "recruits_action"));
    public static final StreamCodec<FriendlyByteBuf, RecruitsActionPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeBoolean(m.force);
        b.writeCollection(m.picks, (o, x) -> {
            o.writeUtf(x.voice, 32);
            o.writeByte(x.slot);
            o.writeUtf(x.troop, 64);
        });
    }, b -> new RecruitsActionPayload(b.readBoolean(), b.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, MOST), i -> new Pick(i.readUtf(32), i.readByte(), i.readUtf(64)))));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(RecruitsActionPayload m, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) Recruits.act(p, m);
        });
    }
}
