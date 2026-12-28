package dev.primordia.neoforge.network;

import dev.primordia.core.arena.ArenaLand;
import dev.primordia.core.arena.ArenaPlan;
import dev.primordia.core.arena.Gathering;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.GenomeCodecs;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Server → client: how it stands at the gate of an apex's arena, for {@code GateScreen}.
 *
 * @param now  empty when they are not at one any more: the screen closes
 * @param open whether to open the screen, or only to bring an open one up to date
 * @param fire where the fire of its picture is
 * @param x    the way from the gate to the viewer, flat and one block long
 */
public record GatheringPayload(Optional<Gathering> now, boolean open, BlockPos fire, double x, double z) implements CustomPacketPayload {
    public static final GatheringPayload CLOSED = new GatheringPayload(Optional.empty(), false, BlockPos.ZERO, 0, 1);
    public static final Type<GatheringPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "gathering"));

    private static final int MOST = 256;
    private static final StreamCodec<ByteBuf, String> TEXT = ByteBufCodecs.stringUtf8(256);
    private static final StreamCodec<ByteBuf, Optional<Genome>> BODY = ByteBufCodecs.optional(ByteBufCodecs.fromCodec(GenomeCodecs.GENOME));
    private static final StreamCodec<ByteBuf, Gathering.Beast> BEAST = StreamCodec.composite(UUIDUtil.STREAM_CODEC, Gathering.Beast::id, TEXT, Gathering.Beast::name,
            BODY, b -> Optional.ofNullable(b.design()), ByteBufCodecs.BOOL, Gathering.Beast::coming, TEXT, Gathering.Beast::stop,
            (id, name, design, coming, stop) -> new Gathering.Beast(id, name, design.orElse(null), coming, stop));
    private static final StreamCodec<ByteBuf, List<Gathering.Beast>> BEASTS = BEAST.apply(ByteBufCodecs.list(MOST));
    private static final StreamCodec<ByteBuf, Gathering.Guest> GUEST = StreamCodec.composite(UUIDUtil.STREAM_CODEC, Gathering.Guest::id, TEXT, Gathering.Guest::name,
            BODY, g -> Optional.ofNullable(g.design()), ByteBufCodecs.BOOL, Gathering.Guest::ready, BEASTS, Gathering.Guest::pack,
            (id, name, design, ready, pack) -> new Gathering.Guest(id, name, design.orElse(null), ready, pack));
    private static final StreamCodec<ByteBuf, Gathering.Friend> FRIEND = StreamCodec.composite(UUIDUtil.STREAM_CODEC, Gathering.Friend::id, TEXT, Gathering.Friend::name,
            ByteBufCodecs.BOOL, Gathering.Friend::asked, TEXT, Gathering.Friend::stop, Gathering.Friend::new);
    private static final StreamCodec<ByteBuf, Gathering.Apex> APEX = StreamCodec.composite(ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), a -> Optional.ofNullable(a.body()),
            TEXT, Gathering.Apex::name, BODY, a -> Optional.ofNullable(a.design()), ByteBufCodecs.DOUBLE, Gathering.Apex::size,
            (body, name, design, size) -> new Gathering.Apex(body.orElse(null), name, design.orElse(null), size));
    private static final StreamCodec<ByteBuf, Gathering.Strength> STRENGTH = StreamCodec.composite(ByteBufCodecs.VAR_INT, Gathering.Strength::step,
            ByteBufCodecs.VAR_INT, Gathering.Strength::health, ByteBufCodecs.VAR_INT, Gathering.Strength::each, Gathering.Strength::new);
    private static final StreamCodec<ByteBuf, Gathering.Stops> STOPS = StreamCodec.composite(TEXT, Gathering.Stops::fight, TEXT, Gathering.Stops::befriend,
            TEXT, Gathering.Stops::ready, Gathering.Stops::new);
    private static final StreamCodec<ByteBuf, List<Gathering.Kin>> KIN = StreamCodec.composite(TEXT, Gathering.Kin::name, ByteBufCodecs.BOOL, Gathering.Kin::allied, Gathering.Kin::new)
            .apply(ByteBufCodecs.list(MOST));
    private static final StreamCodec<ByteBuf, Gathering.Worth> WORTH = StreamCodec.composite(ByteBufCodecs.DOUBLE, Gathering.Worth::attack, ByteBufCodecs.DOUBLE, Gathering.Worth::defence,
            ByteBufCodecs.DOUBLE, Gathering.Worth::gearAttack, ByteBufCodecs.DOUBLE, Gathering.Worth::gearDefence, Gathering.Worth::new);
    private static final StreamCodec<ByteBuf, List<Gathering.Guest>> GUESTS = GUEST.apply(ByteBufCodecs.list(ArenaPlan.PLAYERS));
    private static final StreamCodec<ByteBuf, List<Gathering.Friend>> FRIENDS = FRIEND.apply(ByteBufCodecs.list(MOST));

    private static final StreamCodec<ByteBuf, Gathering> GATHERING = StreamCodec.of((b, g) -> {
        ByteBufCodecs.VAR_INT.encode(b, g.land().ordinal());
        APEX.encode(b, g.apex());
        UUIDUtil.STREAM_CODEC.encode(b, g.you());
        b.writeBoolean(g.befriend());
        STRENGTH.encode(b, g.strength());
        GUESTS.encode(b, g.guests());
        BEASTS.encode(b, g.yours());
        FRIENDS.encode(b, g.friends());
        ByteBufCodecs.VAR_INT.encode(b, g.crowns());
        ByteBufCodecs.VAR_INT.encode(b, g.all());
        KIN.encode(b, g.kin());
        ByteBufCodecs.VAR_INT.encode(b, g.needs());
        WORTH.encode(b, g.worth());
        STOPS.encode(b, g.stops());
    }, b -> {
        ArenaLand land = ArenaLand.values()[Math.floorMod(ByteBufCodecs.VAR_INT.decode(b), ArenaLand.values().length)];
        Gathering.Apex apex = APEX.decode(b);
        UUID you = UUIDUtil.STREAM_CODEC.decode(b);
        return new Gathering(land, apex, you, b.readBoolean(), STRENGTH.decode(b), GUESTS.decode(b), BEASTS.decode(b), FRIENDS.decode(b),
                ByteBufCodecs.VAR_INT.decode(b), ByteBufCodecs.VAR_INT.decode(b), KIN.decode(b), ByteBufCodecs.VAR_INT.decode(b), WORTH.decode(b), STOPS.decode(b));
    });

    public static final StreamCodec<ByteBuf, GatheringPayload> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.optional(GATHERING), GatheringPayload::now,
            ByteBufCodecs.BOOL, GatheringPayload::open, BlockPos.STREAM_CODEC, GatheringPayload::fire, ByteBufCodecs.DOUBLE, GatheringPayload::x,
            ByteBufCodecs.DOUBLE, GatheringPayload::z, GatheringPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
