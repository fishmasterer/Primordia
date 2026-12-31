package dev.primordia.neoforge.network;

import dev.primordia.core.civ.act.GrandAct;
import dev.primordia.core.lineage.LineageRules.Mark;
import dev.primordia.neoforge.Primordia;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Server to client: the grand acts of a player's town, to pick one from (docs/grand-acts.md, "Picking one").
 *
 * @param cities how many the town has, itself among them, and {@code fund} what its fund holds
 * @param may    whether this player may call one
 * @param voting whether a vote on a last act is open
 * @param yard   the Hall the stones stand before, or nothing for round the player
 */
public record ActRowPayload(List<Row> rows, int cities, int fund, boolean may, boolean voting, Optional<PartyPayload.Yard> yard) implements CustomPacketPayload {
    /** How an act stands: it can be called, it rests for days, it needs more cities, it waits for a siege, or something else is in its way. */
    public enum State { READY, RESTS, CITIES, WAITS, NO }

    /**
     * @param any   whether it stands for whichever last act the town will have
     * @param n     the days or the cities of the state, and {@code why} what is in its way in words, empty for {@code READY}
     * @param pays  whether the fund or this player can pay the price
     * @param from  the mark of an earlier stage that gave it; none for a last act
     * @param about what it does, wherever it is used
     * @param on    where it can be used. One for the town itself or for all that are left, with no name
     */
    public record Row(GrandAct act, boolean any, State state, int n, Component why, int price, boolean pays, int rest, Optional<Mark> from, Component about, List<Place> on) {}

    /** @param does what it would do there in a sentence */
    public record Place(UUID city, String name, Component does, List<Change> changes) {}

    /** Something that would be different: what, and how it is before and after. {@code bad} is a change for the worse for the player. */
    public record Change(Component what, Side before, Side after, boolean bad) {}

    /** @param band the ordinal of a {@code Reputation.Band}, which has a face and a colour, or -1 */
    public record Side(Component text, int band) {}

    public static final Type<ActRowPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "act_row"));
    private static final StreamCodec<RegistryFriendlyByteBuf, Component> TEXT = ComponentSerialization.STREAM_CODEC;
    private static final StreamCodec<RegistryFriendlyByteBuf, Side> SIDE = StreamCodec.of((b, s) -> {
        TEXT.encode(b, s.text);
        b.writeByte(s.band);
    }, b -> new Side(TEXT.decode(b), b.readByte()));

    public static final StreamCodec<RegistryFriendlyByteBuf, ActRowPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeCollection(m.rows, (o, r) -> {
            b.writeEnum(r.act);
            b.writeBoolean(r.any);
            b.writeEnum(r.state);
            b.writeVarInt(r.n);
            TEXT.encode(b, r.why);
            b.writeVarInt(r.price);
            b.writeBoolean(r.pays);
            b.writeVarInt(r.rest);
            b.writeOptional(r.from, (q, x) -> q.writeEnum(x));
            TEXT.encode(b, r.about);
            b.writeCollection(r.on, (q, x) -> {
                b.writeUUID(x.city);
                b.writeUtf(x.name);
                TEXT.encode(b, x.does);
                b.writeCollection(x.changes, (z, c) -> {
                    TEXT.encode(b, c.what);
                    SIDE.encode(b, c.before);
                    SIDE.encode(b, c.after);
                    b.writeBoolean(c.bad);
                });
            });
        });
        b.writeVarInt(m.cities);
        b.writeVarInt(m.fund);
        b.writeBoolean(m.may);
        b.writeBoolean(m.voting);
        b.writeOptional(m.yard, (o, y) -> o.writeBlockPos(y.middle()).writeBlockPos(y.door()));
    }, b -> new ActRowPayload(b.readList(o -> new Row(b.readEnum(GrandAct.class), b.readBoolean(), b.readEnum(State.class), b.readVarInt(), TEXT.decode(b), b.readVarInt(), b.readBoolean(), b.readVarInt(),
            b.readOptional(q -> q.readEnum(Mark.class)), TEXT.decode(b),
            b.readList(q -> new Place(b.readUUID(), b.readUtf(), TEXT.decode(b), b.readList(z -> new Change(TEXT.decode(b), SIDE.decode(b), SIDE.decode(b), b.readBoolean())))))),
            b.readVarInt(), b.readVarInt(), b.readBoolean(), b.readBoolean(), b.readOptional(o -> new PartyPayload.Yard(o.readBlockPos(), o.readBlockPos()))));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
