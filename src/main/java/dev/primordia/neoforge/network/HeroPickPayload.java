package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.UUID;

/** Server to client: a small list to pick one thing from, of what a hero could do or of who could govern a place (docs/heroes.md). */
public record HeroPickPayload(Component title, List<Row> rows) implements CustomPacketPayload {
    /**
     * @param hero whom it is about
     * @param duty what to ask for with {@code DUTY}, or {@link #PLACE}
     * @param more a line under it: what it does, or what stops it where {@code can} is false
     * @param now  whether it is so already
     */
    public record Row(UUID hero, String duty, Component label, Component more, boolean can, boolean now) {}

    /** The row that asks for a spot on the map. */
    public static final String PLACE = "place";

    public static final Type<HeroPickPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "hero_pick"));
    public static final StreamCodec<RegistryFriendlyByteBuf, HeroPickPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        ComponentSerialization.STREAM_CODEC.encode(b, m.title);
        b.writeCollection(m.rows, (o, r) -> {
            o.writeUUID(r.hero);
            o.writeUtf(r.duty, HeroActionPayload.TEXT);
            ComponentSerialization.STREAM_CODEC.encode(b, r.label);
            ComponentSerialization.STREAM_CODEC.encode(b, r.more);
            o.writeBoolean(r.can);
            o.writeBoolean(r.now);
        });
    }, b -> new HeroPickPayload(ComponentSerialization.STREAM_CODEC.decode(b), b.readList(o -> new Row(o.readUUID(), o.readUtf(HeroActionPayload.TEXT),
            ComponentSerialization.STREAM_CODEC.decode(b), ComponentSerialization.STREAM_CODEC.decode(b), o.readBoolean(), o.readBoolean()))));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
