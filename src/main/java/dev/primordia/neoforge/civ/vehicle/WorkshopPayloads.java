package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.vehicle.DesignEntry;
import dev.primordia.core.civ.vehicle.FleetRules;
import dev.primordia.core.civ.vehicle.FrameStats;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehiclePart;
import dev.primordia.core.civ.vehicle.VehicleRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.util.Notify;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.MutableComponent;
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

    /**
     * A vehicle the town lost, to be built again: its design's line, the day and where in words, what it carried, what is on its
     * plate, each perhaps "", and how many days its wreck stays, 0 where that is gone.
     */
    public record Lost(UUID id, String name, String code, long day, String where, String carried, String plate, int wreck) {
        private static final StreamCodec<ByteBuf, List<Lost>> LIST = StreamCodec.<ByteBuf, Lost>of((buf, l) -> {
            net.minecraft.core.UUIDUtil.STREAM_CODEC.encode(buf, l.id());
            for (String s : List.of(l.name(), l.code())) ByteBufCodecs.STRING_UTF8.encode(buf, s);
            ByteBufCodecs.VAR_LONG.encode(buf, l.day());
            for (String s : List.of(l.where(), l.carried(), l.plate())) ByteBufCodecs.STRING_UTF8.encode(buf, s);
            ByteBufCodecs.VAR_INT.encode(buf, l.wreck());
        }, buf -> new Lost(net.minecraft.core.UUIDUtil.STREAM_CODEC.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.VAR_LONG.decode(buf),
                ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.VAR_INT.decode(buf))).apply(ByteBufCodecs.list(LostVehicle.MOST));
    }

    /**
     * Server → client: open the Workshop screen at {@code pos}, starting from {@code design}, with the player's garage, the
     * town's shelf (which one who {@code leads} may lock) and the vehicles it lost, and what it is building now ({@code building} empty if idle) with ticks left. {@code mine} is
     * every vehicle the town has, those that can be changed now first. {@code says} is word of what the player just did, for
     * a screen that is open already, or "". {@code air} is whether
     * the town builds what flies: {@link #AIR_OFF}, {@link #AIR_LATER} or {@link #AIR_OPEN}. At a Field Workshop all of it is of the
     * player's {@code own} vehicles, not a town's, and none of them may be armed.
     * {@code first} is whether the town has no vehicle and the player has yet to learn of them, which the editor guides ({@link dev.primordia.core.civ.vehicle.FirstVehicle}).
     * {@code crew} is the body of the town's Workers, who take its other seats, or empty for a player with none.
     * {@code purse} is the most money the player could pay for one, from the town's fund or their own purse.
     */
    public record Open(BlockPos pos, String design, List<Card> garage, List<Card> shelf, boolean leads, List<Lost> lost, String says, String building, int ticksLeft, String status, List<Mine> mine, Fleet fleet, int air, Pad pad, boolean own, boolean first, int purse, Optional<dev.primordia.core.genome.Genome> crew)
            implements CustomPacketPayload {
        public static final int AIR_OFF = 0, AIR_LATER = 1, AIR_OPEN = 2;
        public static final Type<Open> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "open_vehicle_workshop"));

        /** The money a new vehicle of this design takes here. */
        public int price(VehicleDesign d) {
            return FleetRules.price(d, own ? List.of() : fleet.purposes());
        }

        private static final StreamCodec<ByteBuf, Optional<dev.primordia.core.genome.Genome>> CREW = ByteBufCodecs.optional(ByteBufCodecs.fromCodec(dev.primordia.neoforge.data.GenomeCodecs.GENOME));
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
            buf.writeBoolean(m.own());
            buf.writeBoolean(m.first());
            ByteBufCodecs.VAR_INT.encode(buf, m.purse());
            CREW.encode(buf, m.crew());
        }, buf -> new Open(BlockPos.STREAM_CODEC.decode(buf), LINE.decode(buf), GARAGE.decode(buf), SHELF.decode(buf), buf.readBoolean(), Lost.LIST.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf), LINE.decode(buf),
                ByteBufCodecs.VAR_INT.decode(buf), LINE.decode(buf), Mine.LIST.decode(buf), Fleet.STREAM_CODEC.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), Pad.STREAM_CODEC.decode(buf), buf.readBoolean(), buf.readBoolean(), ByteBufCodecs.VAR_INT.decode(buf), CREW.decode(buf)));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * The pad: which vehicle of the town's stands on it, what is in its way in words ("" for nothing), what the chests that touch it hold, and
     * the materials in the town's stockpile that this player may spend. {@code worker} is another player who is changing a vehicle there now, or "".
     */
    public record Pad(Optional<UUID> on, String blocked, Map<String, Integer> chests, long stock, String worker) {
        public static final Pad NONE = new Pad(Optional.empty(), "", Map.of(), 0, "");
        private static final StreamCodec<ByteBuf, Pad> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.optional(net.minecraft.core.UUIDUtil.STREAM_CODEC), Pad::on, ByteBufCodecs.STRING_UTF8, Pad::blocked,
                ByteBufCodecs.map(java.util.HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT), Pad::chests, ByteBufCodecs.VAR_LONG, Pad::stock, ByteBufCodecs.STRING_UTF8, Pad::worker, Pad::new);
    }

    /** Whether a vehicle the town has can be changed at the Workshop now, or what keeps it from that. */
    public enum Can { CHANGE, ABOARD, IN_WORK, KNOCKED_OUT, FLYING, /** Not on the pad. */ AWAY, /** On its way home. */ TOWED }

    /** One of the town's vehicles: its design as a line, or "" for one too far off to look at, the day it was built, 0 where that isn't known, and what else is on its plate, or "". */
    public record Mine(UUID id, String name, String design, Can can, long built, String plate) {
        /** The most that are told of: more than any town may have by the rules. */
        static final int MOST = 128;
        private static final StreamCodec<ByteBuf, Mine> STREAM_CODEC = StreamCodec.composite(net.minecraft.core.UUIDUtil.STREAM_CODEC, Mine::id, ByteBufCodecs.STRING_UTF8, Mine::name,
                ByteBufCodecs.stringUtf8(VehicleDesign.MAX_CODE), Mine::design, ByteBufCodecs.idMapper(i -> Can.values()[Math.floorMod(i, Can.values().length)], Can::ordinal), Mine::can, ByteBufCodecs.VAR_LONG, Mine::built, ByteBufCodecs.STRING_UTF8, Mine::plate, Mine::new);
        static final StreamCodec<ByteBuf, List<Mine>> LIST = STREAM_CODEC.apply(ByteBufCodecs.list(MOST));
    }

    /**
     * What the town has: vehicles that go on land, on water and in the air, and apart from them those that harvest. {@code each} is the
     * most it may have of each kind, {@code most} of the three together, and {@code mostHarvesters} of those that harvest, each -1 for no
     * limit. {@code best} is what its cities are best at, as {@code Purpose} ordinals. A player's {@code own} vehicles have the one limit, {@code most}.
     */
    public record Fleet(int land, int sea, int air, int each, int most, int harvesters, int mostHarvesters, List<Integer> best) {
        private static final StreamCodec<ByteBuf, List<Integer>> BEST = ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(16));
        public static final Fleet NONE = new Fleet(0, 0, 0, -1, -1, 0, -1, List.of());
        public static final StreamCodec<ByteBuf, Fleet> STREAM_CODEC = StreamCodec.of((buf, f) -> {
            for (int n : new int[]{f.land(), f.sea(), f.air(), f.each(), f.most(), f.harvesters(), f.mostHarvesters()}) ByteBufCodecs.VAR_INT.encode(buf, n);
            BEST.encode(buf, f.best());
        }, buf -> new Fleet(ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
                ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), BEST.decode(buf)));

        /** All of them but those that harvest. */
        public int vehicles() {
            return land + sea + air;
        }

        /** How many of a kind there are, and may be. */
        public FleetRules.Limit limit(VehiclePart.Domain kind) {
            return new FleetRules.Limit(switch (kind) {
                case SEA -> sea;
                case AIR -> air;
                default -> land;
            }, each);
        }

        /** Whether there is room for one more of any kind, as far as the limit on all of them goes. */
        public boolean room() {
            return new FleetRules.Limit(vehicles(), most).room();
        }

        /** Why the town can't have one more vehicle like this, if it can't. */
        public Optional<MutableComponent> full(VehicleDesign d) {
            if (FleetRules.purpose(d) == FrameStats.Purpose.HARVESTER)
                return new FleetRules.Limit(harvesters, mostHarvesters).room() ? Optional.empty() : Optional.of(Notify.text("civ.vehicles.limit_harvesters", harvesters, mostHarvesters));
            if (!room()) return Optional.of(Notify.text("civ.vehicles.limit", vehicles(), most));
            FleetRules.Limit l = limit(FleetRules.domain(d));
            return l.room() ? Optional.empty() : Optional.of(Notify.text(switch (FleetRules.domain(d)) {
                case SEA -> "civ.vehicles.limit_sea";
                case AIR -> "civ.vehicles.limit_air";
                default -> "civ.vehicles.limit_land";
            }, l.have(), l.most()));
        }

        public java.util.Set<dev.primordia.core.civ.vehicle.FrameStats.Purpose> purposes() {
            var all = dev.primordia.core.civ.vehicle.FrameStats.Purpose.values();
            var out = java.util.EnumSet.noneOf(dev.primordia.core.civ.vehicle.FrameStats.Purpose.class);
            for (int i : best) if (i >= 0 && i < all.length) out.add(all[i]);
            return out;
        }
    }

    /**
     * Server → client: who is working at the pad of the Workshop here and the design they have on it now, for the others by it;
     * both "" once they stop. The one who works there is never sent their own.
     */
    public record Bench(BlockPos pos, String worker, String design) implements CustomPacketPayload {
        public static final Type<Bench> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "vehicle_workshop_bench"));
        public static final StreamCodec<ByteBuf, Bench> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Bench::pos, ByteBufCodecs.STRING_UTF8, Bench::worker,
                ByteBufCodecs.stringUtf8(VehicleDesign.MAX_CODE), Bench::design, Bench::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Client → server: build this design ({@code which} is then the lost vehicle it is to be again, if it is one), save it to
     * the garage, share it on the town's shelf, or put it in place of the saved design {@code which} (REPLACE) or let that one
     * go to make room for it (SWAP); refit the town's vehicle {@code which} to it, or take that one apart (SELL); delete the saved design
     * {@code which}, or lock or unlock it; have the town's vehicle {@code which} towed home (TOW), or drive a copy of the design for a minute (TRY); forget the lost vehicle
     * {@code which} (FORGET). While the editor is open it says so now and then (EDIT, with the design when that changed, or ""), and once when it closes (LEAVE).
     * The server checks everything again.
     */
    public record Action(BlockPos pos, int action, String design, Optional<UUID> which) implements CustomPacketPayload {
        public static final int BUILD = 0, SAVE = 1, REFIT = 2, SELL = 3, SHARE = 4, REPLACE = 5, SWAP = 6, DELETE = 7, LOCK = 8, TOW = 9, TRY = 10, FORGET = 11, EDIT = 12, LEAVE = 13;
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
