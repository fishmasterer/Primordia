package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Server → client, about every second near your town and only when it changed: how many are in each crew of the order
 * wheel, by its id, and the befriended creatures close enough to wear a name tag, with their jobs.
 */
public record TownPeoplePayload(Map<String, Integer> crews, List<Tag> tags) implements CustomPacketPayload {
    public static final TownPeoplePayload NONE = new TownPeoplePayload(Map.of(), List.of());

    /** One friend's tag. The name and the health are the creature's own, which the client has already. */
    public record Tag(int entityId, String job) {
        static final StreamCodec<ByteBuf, Tag> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Tag::entityId,
                ByteBufCodecs.STRING_UTF8, Tag::job,
                Tag::new);
    }

    public static final Type<TownPeoplePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "town_people"));
    public static final StreamCodec<ByteBuf, TownPeoplePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT), TownPeoplePayload::crews,
            Tag.CODEC.apply(ByteBufCodecs.list()), TownPeoplePayload::tags,
            TownPeoplePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
