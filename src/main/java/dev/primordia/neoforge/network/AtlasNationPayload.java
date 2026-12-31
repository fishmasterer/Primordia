package dev.primordia.neoforge.network;

import dev.primordia.core.civ.rival.Bar;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.AtlasNations;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;
import java.util.Optional;

/**
 * Server → client: what a rival nation is up to, as far as a town knows, sent when a player chooses it in the Atlas's list ({@link Ask}).
 *
 * @param places the places it has to do with; {@code ruler} who speaks for it, at its seat, or "" if the town hasn't met that
 * @param way    the way it leans to, or that of its move
 * @param move   its move against the town, once that is told
 */
public record AtlasNationPayload(String name, int colour, List<Place> places, String ruler, Bar way, Optional<Move> move) implements CustomPacketPayload {
    public enum Role { SEAT, CITY, FRIEND, ENEMY }

    /** Why it does it: the town is its nemesis, it thinks badly of the town, or it wants more cities. */
    public enum Why { NEMESIS, DISLIKE, GROW }

    public record Place(int x, int z, Role role) {}

    /**
     * @param fromX  the city it sets out from, and {@code x} the one it is for, or the town's Hall ({@code first})
     * @param points how far it is with its way there, of 100
     * @param days   dawns until it lands, 0 once it is under way; {@code early} if a Watchtower told of it sooner
     */
    public record Move(int fromX, int fromZ, int x, int z, String target, boolean first, int points, int days, boolean early, Why why) {}

    public static final Type<AtlasNationPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "atlas_nation"));
    public static final StreamCodec<FriendlyByteBuf, AtlasNationPayload> STREAM_CODEC = StreamCodec.of(AtlasNationPayload::write, AtlasNationPayload::read);

    private static void write(FriendlyByteBuf b, AtlasNationPayload m) {
        b.writeUtf(m.name);
        b.writeInt(m.colour);
        b.writeCollection(m.places, (o, p) -> {
            o.writeInt(p.x);
            o.writeInt(p.z);
            o.writeEnum(p.role);
        });
        b.writeUtf(m.ruler);
        b.writeEnum(m.way);
        b.writeOptional(m.move, (o, v) -> {
            o.writeInt(v.fromX);
            o.writeInt(v.fromZ);
            o.writeInt(v.x);
            o.writeInt(v.z);
            o.writeUtf(v.target);
            o.writeBoolean(v.first);
            o.writeVarInt(v.points);
            o.writeVarInt(v.days);
            o.writeBoolean(v.early);
            o.writeEnum(v.why);
        });
    }

    private static AtlasNationPayload read(FriendlyByteBuf b) {
        return new AtlasNationPayload(b.readUtf(), b.readInt(), b.readList(o -> new Place(o.readInt(), o.readInt(), o.readEnum(Role.class))), b.readUtf(), b.readEnum(Bar.class),
                b.readOptional(o -> new Move(o.readInt(), o.readInt(), o.readInt(), o.readInt(), o.readUtf(), o.readBoolean(), o.readVarInt(), o.readVarInt(), o.readBoolean(), o.readEnum(Why.class))));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    /** Client → server: a nation was chosen in the list, by the name and colour it has there. */
    public record Ask(String name, int colour) implements CustomPacketPayload {
        public static final Type<Ask> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "atlas_nation_ask"));
        public static final StreamCodec<FriendlyByteBuf, Ask> STREAM_CODEC = StreamCodec.of((b, m) -> {
            b.writeUtf(m.name, 128);
            b.writeInt(m.colour);
        }, b -> new Ask(b.readUtf(128), b.readInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }

        public static void handle(Ask msg, IPayloadContext ctx) {
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer p) AtlasNations.look(p, msg.name, msg.colour);
            });
        }
    }
}
