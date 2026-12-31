package dev.primordia.neoforge.network;

import dev.primordia.core.civ.rival.AtlasRace;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.GenomeCodecs;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import io.netty.buffer.ByteBuf;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Server to client: something to pick for a hero to do, or somebody to pick for a place (docs/heroes.md).
 *
 * @param talk   whether one hero is asked what to do, and not one of several chosen
 * @param under  a line under the title
 * @param who    everybody the rows are about
 * @param yard   what they stand before, or nothing for round the player, and {@code colour} the town's colour
 * @param city   where whoever is chosen goes, if they are sent to a city: then there is a row for each hero and each way
 * @param home   the soldiers they could take along, where they could set out with a party from home
 */
public record HeroPickPayload(boolean talk, Component title, Component under, List<Row> rows, List<Who> who, Optional<PartyPayload.Yard> yard, int colour, Optional<City> city, Optional<Home> home) implements CustomPacketPayload {
    public HeroPickPayload(boolean talk, Component title, Component under, List<Row> rows, List<Who> who, Optional<PartyPayload.Yard> yard, int colour) {
        this(talk, title, under, rows, who, yard, colour, Optional.empty(), Optional.empty());
    }

    /** Soldiers a hero could take along from home: how many are {@code there}, the {@code most} they may lead, the town's food, and what they look like. */
    public record Home(int there, int most, int food, List<Genome> bodies) {}

    /** What can be done at a city, by the group of its rows, and a line about each. */
    public record Way(String group, Component under) {}

    /** A city somebody is sent to: the ways there are, and who leads which bar there. */
    public record City(List<Way> ways, List<AtlasRace.Lead> leads) {}

    /**
     * @param hero  whom it is about
     * @param duty  what to ask for with {@code DUTY}, or {@link #PLACE}
     * @param group what kind of thing it is: those of one kind stand under one word, and the button is named after it
     * @param brief what is shown over them, or the name of the place where rows of one kind differ only by that
     * @param more  what it does, or what stops it where {@code can} is false
     * @param now   whether it is so already
     */
    public record Row(UUID hero, String duty, String group, Component label, Component brief, Component more, boolean can, boolean now) {}

    /** Somebody to be seen. {@code hero} is whether they have a hero's page. */
    public record Who(UUID id, String name, Optional<Genome> body, boolean hero) {}

    /** The row that asks for a spot on the map. */
    public static final String PLACE = "place";
    /** To lead a party; with soldiers from home it is this, how many of them and what else is asked for, each after a colon. */
    public static final String LEAD = "lead";
    /** A row that asks who goes to a city, before the city's id. */
    public static final String SEND = "send:";

    public static final Type<HeroPickPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "hero_pick"));
    private static final StreamCodec<ByteBuf, Optional<Genome>> BODY = ByteBufCodecs.optional(ByteBufCodecs.fromCodec(GenomeCodecs.GENOME));
    private static final StreamCodec<RegistryFriendlyByteBuf, Component> TEXT = ComponentSerialization.STREAM_CODEC;
    public static final StreamCodec<RegistryFriendlyByteBuf, HeroPickPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeBoolean(m.talk);
        TEXT.encode(b, m.title);
        TEXT.encode(b, m.under);
        b.writeCollection(m.rows, (o, r) -> {
            o.writeUUID(r.hero);
            o.writeUtf(r.duty, HeroActionPayload.TEXT);
            o.writeUtf(r.group);
            TEXT.encode(b, r.label);
            TEXT.encode(b, r.brief);
            TEXT.encode(b, r.more);
            o.writeBoolean(r.can);
            o.writeBoolean(r.now);
        });
        b.writeCollection(m.who, (o, w) -> {
            o.writeUUID(w.id);
            o.writeUtf(w.name);
            BODY.encode(o, w.body);
            o.writeBoolean(w.hero);
        });
        b.writeOptional(m.yard, (o, y) -> o.writeBlockPos(y.middle()).writeBlockPos(y.door()));
        b.writeInt(m.colour);
        b.writeOptional(m.city, (o, c) -> {
            o.writeCollection(c.ways, (q, x) -> {
                q.writeUtf(x.group);
                TEXT.encode(b, x.under);
            });
            o.writeCollection(c.leads, (q, l) -> {
                q.writeEnum(l.bar());
                q.writeVarInt(l.points());
                q.writeUtf(l.who());
                q.writeInt(l.colour());
                q.writeBoolean(l.yours());
            });
        });
        b.writeOptional(m.home, (o, h) -> {
            o.writeVarInt(h.there);
            o.writeVarInt(h.most);
            o.writeVarInt(h.food);
            o.writeCollection(h.bodies, (q, g) -> BODY.encode(q, Optional.of(g)));
        });
    }, b -> new HeroPickPayload(b.readBoolean(), TEXT.decode(b), TEXT.decode(b),
            b.readList(o -> new Row(o.readUUID(), o.readUtf(HeroActionPayload.TEXT), o.readUtf(), TEXT.decode(b), TEXT.decode(b), TEXT.decode(b), o.readBoolean(), o.readBoolean())),
            b.readList(o -> new Who(o.readUUID(), o.readUtf(), BODY.decode(o), o.readBoolean())),
            b.readOptional(o -> new PartyPayload.Yard(o.readBlockPos(), o.readBlockPos())), b.readInt(),
            b.readOptional(o -> new City(o.readList(q -> new Way(q.readUtf(), TEXT.decode(b))), o.readList(q -> new AtlasRace.Lead(q.readEnum(Bar.class), q.readVarInt(), q.readUtf(), q.readInt(), q.readBoolean())))),
            b.readOptional(o -> new Home(o.readVarInt(), o.readVarInt(), o.readVarInt(), o.readList(q -> BODY.decode(q).orElseThrow())))));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
