package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.vehicle.DesignEntry;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleRules;
import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** The Vehicle Workshop's two messages. Designs travel as {@code VehicleDesign.encode()} lines. */
public final class WorkshopPayloads {
    private WorkshopPayloads() {}

    /**
     * A saved design in the player's garage or on the town's shelf: its line, perhaps one that can't be read here, who saved
     * it first ("" for the town), whether this player may change or delete it, and how many of the town's vehicles are built from it.
     */
    public record Card(UUID id, String name, String code, String author, boolean locked, boolean mine, int built) {
        private static final StreamCodec<ByteBuf, Card> STREAM_CODEC = StreamCodec.of((buf, c) -> {
            net.minecraft.core.UUIDUtil.STREAM_CODEC.encode(buf, c.id());
            ByteBufCodecs.STRING_UTF8.encode(buf, c.name());
            ByteBufCodecs.STRING_UTF8.encode(buf, c.code());
            ByteBufCodecs.STRING_UTF8.encode(buf, c.author());
            buf.writeBoolean(c.locked());
            buf.writeBoolean(c.mine());
            ByteBufCodecs.VAR_INT.encode(buf, c.built());
        }, buf -> new Card(net.minecraft.core.UUIDUtil.STREAM_CODEC.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf),
                buf.readBoolean(), buf.readBoolean(), ByteBufCodecs.VAR_INT.decode(buf)));

        private static StreamCodec<ByteBuf, List<Card>> list(int most) {
            return STREAM_CODEC.apply(ByteBufCodecs.list(most));
        }

        /** As it is saved, for the rules of {@code VehicleBook}. */
        public DesignEntry entry() {
            return new DesignEntry(id, name, code, author, Optional.empty(), 0, 0, locked);
        }
    }

    /** A vehicle the town lost, to be built again: its design's line, the day, and all that is remembered of it in words. */
    public record Lost(UUID id, String name, String code, long day, String about) {
        private static final StreamCodec<ByteBuf, List<Lost>> LIST = StreamCodec.<ByteBuf, Lost, UUID, String, String, Long, String>composite(net.minecraft.core.UUIDUtil.STREAM_CODEC, Lost::id, ByteBufCodecs.STRING_UTF8, Lost::name,
                ByteBufCodecs.STRING_UTF8, Lost::code, ByteBufCodecs.VAR_LONG, Lost::day, ByteBufCodecs.STRING_UTF8, Lost::about, Lost::new).apply(ByteBufCodecs.list(LostVehicle.MOST));
    }

    /**
     * Server → client: open the Workshop screen at {@code pos}, starting from {@code design}, with the player's garage, the
     * town's shelf (which one who {@code leads} may lock) and the vehicles it lost, and what it is building now ({@code building} empty if idle) with ticks left. {@code mine} is
     * every vehicle the town has, those that can be changed now first. {@code says} is word of what the player just did, for
     * a screen that is open already, or "". {@code air} is whether
     * the town builds what flies: {@link #AIR_OFF}, {@link #AIR_LATER} or {@link #AIR_OPEN}.
     */
    public record Open(BlockPos pos, String design, List<Card> garage, List<Card> shelf, boolean leads, List<Lost> lost, String says, String building, int ticksLeft, String status, List<Mine> mine, Fleet fleet, int air, Pad pad)
            implements CustomPacketPayload {
        public static final int AIR_OFF = 0, AIR_LATER = 1, AIR_OPEN = 2;
        public static final Type<Open> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "open_vehicle_workshop"));
        private static final StreamCodec<ByteBuf, String> LINE = ByteBufCodecs.stringUtf8(VehicleDesign.MAX_CODE);
        private static final StreamCodec<ByteBuf, List<Card>> GARAGE = Card.list(VehicleRules.GARAGE_SIZE), SHELF = Card.list(VehicleRules.SHELF_SIZE);
        public static final StreamCodec<ByteBuf, Open> STREAM_CODEC = StreamCodec.of((buf, m) -> {
            BlockPos.STREAM_CODEC.encode(buf, m.pos());
            LINE.encode(buf, m.design());
            GARAGE.encode(buf, m.garage());
            SHELF.encode(buf, m.shelf());
            buf.writeBoolean(m.leads());
            Lost.LIST.encode(buf, m.lost());
            ByteBufCodecs.STRING_UTF8.encode(buf, m.says());
            LINE.encode(buf, m.building());
            ByteBufCodecs.VAR_INT.encode(buf, m.ticksLeft());
            LINE.encode(buf, m.status());
            Mine.LIST.encode(buf, m.mine());
            Fleet.STREAM_CODEC.encode(buf, m.fleet());
            ByteBufCodecs.VAR_INT.encode(buf, m.air());
            Pad.STREAM_CODEC.encode(buf, m.pad());
        }, buf -> new Open(BlockPos.STREAM_CODEC.decode(buf), LINE.decode(buf), GARAGE.decode(buf), SHELF.decode(buf), buf.readBoolean(), Lost.LIST.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf), LINE.decode(buf),
                ByteBufCodecs.VAR_INT.decode(buf), LINE.decode(buf), Mine.LIST.decode(buf), Fleet.STREAM_CODEC.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), Pad.STREAM_CODEC.decode(buf)));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * The pad: which vehicle of the town's stands on it, what is in its way in words ("" for nothing), what the chests that touch it hold, and
     * the materials in the town's stockpile that this player may spend.
     */
    public record Pad(Optional<UUID> on, String blocked, Map<String, Integer> chests, long stock) {
        public static final Pad NONE = new Pad(Optional.empty(), "", Map.of(), 0);
        private static final StreamCodec<ByteBuf, Pad> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.optional(net.minecraft.core.UUIDUtil.STREAM_CODEC), Pad::on, ByteBufCodecs.STRING_UTF8, Pad::blocked,
                ByteBufCodecs.map(java.util.HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT), Pad::chests, ByteBufCodecs.VAR_LONG, Pad::stock, Pad::new);
    }

    /** Whether a vehicle the town has can be changed at the Workshop now, or what keeps it from that. */
    public enum Can { CHANGE, ABOARD, IN_WORK, KNOCKED_OUT, FLYING, /** Not on the pad. */ AWAY, /** On its way home. */ TOWED }

    /** One of the town's vehicles: its design as a line, or "" for one too far off to look at. */
    public record Mine(UUID id, String name, String design, Can can) {
        /** The most that are told of: more than any town may have by the rules. */
        static final int MOST = 128;
        private static final StreamCodec<ByteBuf, Mine> STREAM_CODEC = StreamCodec.composite(net.minecraft.core.UUIDUtil.STREAM_CODEC, Mine::id, ByteBufCodecs.STRING_UTF8, Mine::name,
                ByteBufCodecs.stringUtf8(VehicleDesign.MAX_CODE), Mine::design, ByteBufCodecs.idMapper(i -> Can.values()[Math.floorMod(i, Can.values().length)], Can::ordinal), Mine::can, Mine::new);
        static final StreamCodec<ByteBuf, List<Mine>> LIST = STREAM_CODEC.apply(ByteBufCodecs.list(MOST));
    }

    /**
     * What the town has: vehicles and those that harvest, each with the most it may have (-1 for no limit), and what its
     * cities are best at, as {@code Purpose} ordinals.
     */
    public record Fleet(int vehicles, int most, int harvesters, int mostHarvesters, List<Integer> best) {
        public static final Fleet NONE = new Fleet(0, -1, 0, -1, List.of());
        public static final StreamCodec<ByteBuf, Fleet> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Fleet::vehicles, ByteBufCodecs.VAR_INT, Fleet::most,
                ByteBufCodecs.VAR_INT, Fleet::harvesters, ByteBufCodecs.VAR_INT, Fleet::mostHarvesters, ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(16)), Fleet::best, Fleet::new);

        public int have(boolean harvester) {
            return harvester ? harvesters : vehicles;
        }

        public int most(boolean harvester) {
            return harvester ? mostHarvesters : most;
        }

        public boolean room(boolean harvester) {
            return most(harvester) < 0 || have(harvester) < most(harvester);
        }

        public java.util.Set<dev.primordia.core.civ.vehicle.FrameStats.Purpose> purposes() {
            var all = dev.primordia.core.civ.vehicle.FrameStats.Purpose.values();
            var out = java.util.EnumSet.noneOf(dev.primordia.core.civ.vehicle.FrameStats.Purpose.class);
            for (int i : best) if (i >= 0 && i < all.length) out.add(all[i]);
            return out;
        }
    }

    /**
     * Client → server: build this design ({@code which} is then the lost vehicle it is to be again, if it is one), save it to
     * the garage, share it on the town's shelf, or put it in place of the saved design {@code which} (REPLACE) or let that one
     * go to make room for it (SWAP); refit the town's vehicle {@code which} to it, or take that one apart (SELL); delete the saved design
     * {@code which}, or lock or unlock it; have the town's vehicle {@code which} towed home (TOW), or drive a copy of the design for a minute (TRY).
     * The server checks everything again.
     */
    public record Action(BlockPos pos, int action, String design, Optional<UUID> which) implements CustomPacketPayload {
        public static final int BUILD = 0, SAVE = 1, REFIT = 2, SELL = 3, SHARE = 4, REPLACE = 5, SWAP = 6, DELETE = 7, LOCK = 8, TOW = 9, TRY = 10;
        public static final Type<Action> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "vehicle_workshop_action"));
        public static final StreamCodec<ByteBuf, Action> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Action::pos,
                ByteBufCodecs.VAR_INT, Action::action,
                ByteBufCodecs.stringUtf8(VehicleDesign.MAX_CODE), Action::design,
                ByteBufCodecs.optional(net.minecraft.core.UUIDUtil.STREAM_CODEC), Action::which,
                Action::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }

        public static void handle(Action msg, IPayloadContext ctx) {
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer p) Vehicles.action(p, msg.pos(), msg.action(), msg.design(), msg.which().orElse(null));
            });
        }
    }
}
