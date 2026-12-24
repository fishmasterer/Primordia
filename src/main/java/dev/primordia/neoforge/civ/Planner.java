package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.TownRules;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.CityPlanning;
import dev.primordia.neoforge.civ.rival.Governors;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.vehicle.VehicleWorkshopBlockEntity;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.tribe.TribeHuts;
import dev.primordia.neoforge.util.Notify;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.Optional;
import java.util.UUID;

/**
 * The planner, opened at the Hall: one screen, as Spore has, for the town and every city it holds. It shows what stands where
 * and how buildings link, places new ones, and leads on to the vehicles, the anthem and the town's look. The Town Blueprint
 * and the blocks do all they did.
 */
public final class Planner {
    private Planner() {}

    /** Server to client: open (or refresh) the planner. */
    public record Show(CompoundTag screen) implements CustomPacketPayload {
        public static final Type<Show> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "planner"));
        public static final StreamCodec<ByteBuf, Show> STREAM_CODEC = ByteBufCodecs.COMPOUND_TAG.map(Show::new, Show::screen);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client to server: do this from the Hall here, in {@code place} (a city's id, or "" for the town). Everything is checked again. */
    public record Act(BlockPos pos, String place, String act, String arg) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "planner_act"));
        public static final StreamCodec<ByteBuf, Act> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Act::pos, ByteBufCodecs.stringUtf8(36), Act::place,
                ByteBufCodecs.stringUtf8(16), Act::act, ByteBufCodecs.stringUtf8(64), Act::arg, Act::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void payloads(PayloadRegistrar r) {
        r.playToClient(Show.TYPE, Show.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.PlannerScreen.open(msg.screen())));
        r.playToServer(Act.TYPE, Act.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) act(p, msg.pos(), msg.place(), msg.act(), msg.arg());
        }));
    }

    /** The player's town, if {@code pos} is its Hall and they stand by it. */
    private static Optional<Town> at(ServerPlayer p, BlockPos pos) {
        if (p.distanceToSqr(pos.getCenter()) > (double) TownRules.USE_RANGE * TownRules.USE_RANGE) return Optional.empty();
        if (!(p.level().getBlockEntity(pos) instanceof TownHallBlockEntity hall)) return Optional.empty();
        return RivalCities.townOf(p.server, p.getUUID()).filter(t -> hall.town().filter(t.id()::equals).isPresent());
    }

    public static void open(ServerPlayer p, BlockPos pos) {
        at(p, pos).ifPresent(t -> Net.send(p, new Show(screen(p, t, pos, "", null))));
    }

    public static void act(ServerPlayer p, BlockPos pos, String place, String act, String arg) {
        Optional<Town> town = at(p, pos);
        if (town.isEmpty()) return;
        Town t = town.get();
        UUID city = null;
        if (!place.isEmpty())
            try {
                city = UUID.fromString(place);
            } catch (IllegalArgumentException e) {
                return;
            }
        Component say = null;
        switch (act) {
            case "place" -> {
                String[] a = arg.split(" ");
                Optional<TownBuilding> kind = TownBuilding.byId(a[0]);
                if (kind.isEmpty() || a.length < 2) return;
                try {
                    if (city != null) say = CityPlanning.place(p, city, Integer.parseInt(a[1]), kind.get());
                    else if (a.length == 4) say = build(p, t, kind.get(), new CityPlan.Plot(CityPlan.Quarter.valueOf(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3])));
                    else return;
                } catch (IllegalArgumentException e) {
                    return;
                }
            }
            case "clear" -> {
                if (city == null) return;
                try {
                    say = CityPlanning.clear(p, city, Integer.parseInt(arg));
                } catch (NumberFormatException e) {
                    return;
                }
            }
            case "governor" -> { if (city == null || !CityPlanning.toggleGovernor(p, city)) say = Notify.text("civ.planner.no.not_you"); }
            case "focus" -> { if (city != null) Governors.cycleFocus(p.server, city, t); }
            case "vehicles" -> {
                Optional<BlockPos> shop = workshop(p, t);
                if (shop.isPresent()) {
                    Vehicles.openWorkshop(p, shop.get());
                    return;
                }
                say = Notify.text("civ.planner.no_workshop");
            }
            default -> { return; }
        }
        Net.send(p, new Show(screen(p, t, pos, place, say)));
    }

    // ---- the town's own plots -------------------------------------------------------------------------------------

    /** Places a building of the town's own on a plot, as the Town Blueprint would where it is pointed. */
    private static Component build(ServerPlayer p, Town t, TownBuilding kind, CityPlan.Plot plot) {
        if (!plot.real() || !(p.level() instanceof ServerLevel level)) return Notify.text("civ.planner.nothing");
        int x = t.hall().x() + plot.minX() + CityPlan.PLOT / 2, z = t.hall().z() + plot.minZ() + CityPlan.PLOT / 2;
        if (!level.hasChunkAt(new BlockPos(x, t.hall().y(), z))) return Notify.text("civ.planner.far");
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
        while (at.getY() > t.hall().y() - 16 && TribeHuts.clearable(level.getBlockState(at.below())) && level.getFluidState(at.below()).isEmpty()) at.move(0, -1, 0);
        Optional<Component> no = TownBuildings.whyNot(p, level, kind, at.immutable());
        if (no.isPresent()) return no.get();
        return TownBuildings.place(p, level, kind, at.immutable()).isPresent() ? Notify.text("civ.town_buildings.planned_builders_raise_from", kind.displayName) : Notify.text("civ.planner.blocked");
    }

    // ---- the vehicles --------------------------------------------------------------------------------------------------

    /** The Vehicle Workshop nearest the town's Hall, in the chunks its streets cover. */
    static Optional<BlockPos> workshop(ServerPlayer p, Town t) {
        if (!(p.level() instanceof ServerLevel level) || !level.dimension().location().toString().equals(t.hall().dim())) return Optional.empty();
        BlockPos hall = new BlockPos(t.hall().x(), t.hall().y(), t.hall().z()), best = null;
        int reach = CityPlan.edge(CitySize.CITY.rings);
        for (int cx = hall.getX() - reach >> 4; cx <= hall.getX() + reach >> 4; cx++)
            for (int cz = hall.getZ() - reach >> 4; cz <= hall.getZ() + reach >> 4; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values())
                    if (be instanceof VehicleWorkshopBlockEntity && (best == null || be.getBlockPos().distSqr(hall) < best.distSqr(hall))) best = be.getBlockPos();
            }
        return Optional.ofNullable(best);
    }

    /** Whether a player at their Hall may give orders to this Workshop: the one the planner opens. */
    public static boolean reaches(ServerPlayer p, BlockPos workshop) {
        return RivalCities.townOf(p.server, p.getUUID())
                .filter(t -> p.level().dimension().location().toString().equals(t.hall().dim()))
                .filter(t -> at(p, new BlockPos(t.hall().x(), t.hall().y(), t.hall().z())).isPresent())
                .flatMap(t -> workshop(p, t)).filter(workshop::equals).isPresent();
    }

    // ---- what it shows --------------------------------------------------------------------------------------------------

    /** Everything the screen draws. {@code place} is the one it opens on and {@code say} what came of the last act. */
    public static CompoundTag screen(ServerPlayer p, Town t, BlockPos pos, String place, Component say) {
        TownSavedData data = TownSavedData.get(p.server);
        CompoundTag out = new CompoundTag();
        out.putLong("Pos", pos.asLong());
        out.putString("Place", place);
        if (say != null) out.putString("Say", Component.Serializer.toJson(say, p.registryAccess()));
        out.putBoolean("May", Roles.may(p.server, t, p.getUUID(), TownRoles.Act.BUILD));
        out.putLong("Materials", data.ledger(t.id()).amount(Resource.MATERIALS));
        out.putLong("Money", dev.primordia.neoforge.money.Money.reach(p, t.id()));
        out.putBoolean("Anthem", Anthems.on());
        ListTag places = new ListTag();
        CompoundTag own = new CompoundTag();
        own.putString("Id", "");
        own.putString("Name", t.name());
        own.putInt("Rings", Towns.size(p.server, t).rings);
        ListTag stand = new ListTag();
        for (TownBuilding.Placed b : data.buildings(t.id())) stand.add(building(b, -1, false, b.done() ? 0 : -1));
        own.put("Buildings", stand);
        places.add(own);
        places.addAll(CityPlanning.places(p.server, t));
        out.put("Places", places);
        return out;
    }

    /** One building for the screen. {@code ward} is a city's ward or -1; {@code days} until it stands, 0 when it does, -1 when its builders decide. */
    public static CompoundTag building(TownBuilding.Placed b, int ward, boolean placed, int days) {
        CompoundTag c = new CompoundTag();
        c.putString("Kind", b.kind().id);
        c.putString("Q", b.plot().quarter().name());
        c.putInt("X", b.plot().ex());
        c.putInt("Z", b.plot().ez());
        c.putBoolean("Wide", b.ward());
        c.putInt("Level", b.level());
        c.putInt("Ward", ward);
        c.putBoolean("Placed", placed);
        c.putInt("Days", days);
        return c;
    }
}
