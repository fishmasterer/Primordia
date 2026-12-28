package dev.primordia.neoforge.network;

import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.field.FieldFeed;
import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.Optional;

/** Server → client: somebody fell in the battle a player leads ({@link FieldFeed}), and to whom, if that is known. */
public record FieldFeedPayload(Optional<FieldFeed.Who> by, FieldFeed.Who fell) implements CustomPacketPayload {
    public static final Type<FieldFeedPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "field_feed"));
    /** The longest name of somebody. */
    private static final int NAME = 64;
    private static final StreamCodec<FriendlyByteBuf, FieldFeed.Who> WHO = StreamCodec.of((b, w) -> {
        b.writeUtf(w.name().length() > NAME ? w.name().substring(0, NAME) : w.name(), NAME);
        b.writeEnum(w.sort());
        b.writeBoolean(w.ours());
    }, b -> new FieldFeed.Who(b.readUtf(NAME), b.readEnum(Troop.Group.class), b.readBoolean()));
    public static final StreamCodec<FriendlyByteBuf, FieldFeedPayload> STREAM_CODEC = StreamCodec.of((b, p) -> {
        b.writeOptional(p.by, WHO);
        WHO.encode(b, p.fell);
    }, b -> new FieldFeedPayload(b.readOptional(WHO), WHO.decode(b)));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
