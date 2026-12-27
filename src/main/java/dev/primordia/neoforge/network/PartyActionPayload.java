package dev.primordia.neoforge.network;

import dev.primordia.core.civ.war.PartyDraft;
import dev.primordia.core.civ.war.PartyDraft.Step;
import dev.primordia.core.civ.war.PartyDraft.What;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.war.PartyOrders;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Client → server from the Party screen: everything the player changed there, in the order they did it, once they are done.
 * The server does it all over again by its own rules.
 *
 * @param captain the hero whose party stands on the other side, or {@link #GARRISON}
 */
public record PartyActionPayload(Action action, UUID captain, List<Step> steps) implements CustomPacketPayload {
    /** Ask for the screen, settle the steps, take one of the town into the garrison, let the next companion lead it, tell the whole party what to do, or let a held city's garrison cost more or less. */
    public enum Action { ASK, DONE, CALL_UP, LEADER, MARCH, CAMP, HOME, WAGES_MORE, WAGES_LESS }

    public static final UUID GARRISON = new UUID(0, 0);

    public static final Type<PartyActionPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "party_action"));
    public static final StreamCodec<FriendlyByteBuf, PartyActionPayload> STREAM_CODEC = StreamCodec.of(PartyActionPayload::write, PartyActionPayload::read);

    public static PartyActionPayload of(Action a) {
        return new PartyActionPayload(a, GARRISON, List.of());
    }

    private static void write(FriendlyByteBuf b, PartyActionPayload m) {
        b.writeEnum(m.action);
        b.writeUUID(m.captain);
        b.writeCollection(m.steps, (o, s) -> {
            o.writeEnum(s.what());
            o.writeBoolean(s.mine());
            o.writeUUID(s.species());
            o.writeUtf(s.kind(), 64);
            o.writeUtf(s.to(), 64);
            o.writeVarInt(s.n());
        });
    }

    private static PartyActionPayload read(FriendlyByteBuf b) {
        return new PartyActionPayload(b.readEnum(Action.class), b.readUUID(), b.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, PartyDraft.MOST_STEPS),
                i -> new Step(i.readEnum(What.class), i.readBoolean(), i.readUUID(), i.readUtf(64), i.readUtf(64), i.readVarInt())));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(PartyActionPayload m, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) PartyOrders.act(p, m);
        });
    }
}
