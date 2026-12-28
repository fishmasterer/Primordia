package dev.primordia.neoforge.network;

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
 */
public record HeroPickPayload(boolean talk, Component title, Component under, List<Row> rows, List<Who> who, Optional<PartyPayload.Yard> yard, int colour) implements CustomPacketPayload {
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
    }, b -> new HeroPickPayload(b.readBoolean(), TEXT.decode(b), TEXT.decode(b),
            b.readList(o -> new Row(o.readUUID(), o.readUtf(HeroActionPayload.TEXT), o.readUtf(), TEXT.decode(b), TEXT.decode(b), TEXT.decode(b), o.readBoolean(), o.readBoolean())),
            b.readList(o -> new Who(o.readUUID(), o.readUtf(), BODY.decode(o), o.readBoolean())),
            b.readOptional(o -> new PartyPayload.Yard(o.readBlockPos(), o.readBlockPos())), b.readInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
