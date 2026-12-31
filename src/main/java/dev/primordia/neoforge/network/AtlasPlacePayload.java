package dev.primordia.neoforge.network;

import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.Doors;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.GenomeCodecs;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;

/**
 * Server → client: what the Atlas shows close by a met city at (x, z), sent when a player goes up to it there.
 *
 * @param leader who leads it, and {@code title} what they are
 * @param body   their body, if their species is known, and {@code dress} what they wear ({@code Dress.pack})
 * @param line   what it is, in one line: how large, and whose
 * @param guards how many guard it, as far as the town knows; {@code goods} what it sells
 * @param steps  what fills each of its bars next, in the order of {@code Bar}; empty for a city the town holds
 * @param limit  why its bars stop short of full, or ""
 * @param doors  how open it is to each way and why; empty for a city the town holds
 * @param walk   whether this is the player's first look at a rival city, which goes to its gate, its crowd and its market in turn
 * @param pick   the way they mean to win it, once they said
 */
public record AtlasPlacePayload(int x, int z, String leader, String title, Optional<Genome> body, int dress, String line, String guards, String goods,
                                List<String> steps, String limit, Optional<Doors> doors, boolean walk, Optional<Bar> pick) implements CustomPacketPayload {
    public static final Type<AtlasPlacePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "atlas_place"));
    private static final StreamCodec<ByteBuf, Optional<Genome>> BODY = ByteBufCodecs.optional(ByteBufCodecs.fromCodec(GenomeCodecs.GENOME));
    public static final StreamCodec<FriendlyByteBuf, AtlasPlacePayload> STREAM_CODEC = StreamCodec.of(AtlasPlacePayload::write, AtlasPlacePayload::read);

    private static void write(FriendlyByteBuf b, AtlasPlacePayload m) {
        b.writeInt(m.x);
        b.writeInt(m.z);
        b.writeUtf(m.leader);
        b.writeUtf(m.title);
        BODY.encode(b, m.body);
        b.writeInt(m.dress);
        b.writeUtf(m.line);
        b.writeUtf(m.guards);
        b.writeUtf(m.goods);
        b.writeCollection(m.steps, FriendlyByteBuf::writeUtf);
        b.writeUtf(m.limit);
        b.writeOptional(m.doors, (to, d) -> {
            FriendlyByteBuf o = new FriendlyByteBuf(to);
            o.writeVarInt(d.defenders());
            o.writeVarInt(d.soldiers());
            o.writeVarInt(d.machines());
            o.writeDouble(d.mood());
            o.writeInt(d.standing());
        });
        b.writeBoolean(m.walk);
        b.writeOptional(m.pick, (to, bar) -> new FriendlyByteBuf(to).writeEnum(bar));
    }

    private static AtlasPlacePayload read(FriendlyByteBuf b) {
        return new AtlasPlacePayload(b.readInt(), b.readInt(), b.readUtf(), b.readUtf(), BODY.decode(b), b.readInt(), b.readUtf(), b.readUtf(), b.readUtf(), b.readList(FriendlyByteBuf::readUtf), b.readUtf(),
                b.readOptional(from -> {
                    FriendlyByteBuf o = new FriendlyByteBuf(from);
                    return new Doors(o.readVarInt(), o.readVarInt(), o.readVarInt(), o.readDouble(), o.readInt());
                }), b.readBoolean(), b.readOptional(from -> new FriendlyByteBuf(from).readEnum(Bar.class)));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
