package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownDraft;
import dev.primordia.core.civ.TownEffects;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.TownRules;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.CityPlanning;
import dev.primordia.neoforge.civ.rival.Governors;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.vehicle.VehicleWorkshopBlockEntity;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.network.Net;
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
            case "change" -> {
                if (city != null) return;
                say = change(p, t, arg.split(" "));
                if (say == null) return;
            }
            case "ward" -> {
                if (city != null) return;
                try {
                    say = TownWards.change(p, t, arg.split(" "));
                } catch (IllegalArgumentException | IndexOutOfBoundsException e) {
                    return;
                }
            }
            case "draft" -> {
                if (city != null) return;
                try {
                    say = TownDrafts.change(p, t, arg.split(" "));
                } catch (IllegalArgumentException | IndexOutOfBoundsException e) {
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
        Optional<BlockPos> ground = TownChanges.ground(level, t, plot);
        if (ground.isEmpty()) return Notify.text("civ.planner.blocked");
        BlockPos at = ground.get();
        Optional<Component> no = TownBuildings.whyNot(p, level, kind, at);
        if (no.isPresent()) return no.get();
        return TownBuildings.place(p, level, kind, at).isPresent() ? Notify.text("civ.town_buildings.planned_builders_raise_from", kind.displayName) : Notify.text("civ.planner.blocked");
    }

    /** Changes a building that stands: {@code raise}, {@code turn} or {@code down} and its plot, or {@code move}, its plot and the new one. Null for nonsense. */
    private static Component change(ServerPlayer p, Town t, String[] a) {
        if (!p.level().dimension().location().toString().equals(t.hall().dim())) return null;
        try {
            if (a.length < 4) return null;
            CityPlan.Plot plot = plot(a, 1);
            return switch (a[0]) {
                case "raise" -> TownChanges.raise(p, t, plot);
                case "turn" -> TownChanges.turn(p, t, plot);
                case "down" -> TownChanges.takeDown(p, t, plot);
                case "move" -> a.length < 7 ? null : TownChanges.move(p, t, plot, plot(a, 4));
                default -> null;
            };
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    static CityPlan.Plot plot(String[] a, int from) {
        return new CityPlan.Plot(CityPlan.Quarter.valueOf(a[from]), Integer.parseInt(a[from + 1]), Integer.parseInt(a[from + 2]));
    }

    // ---- the vehicles --------------------------------------------------------------------------------------------------

    /** The Vehicle Workshop nearest the town's Hall, in the chunks its streets cover. */
    static Optional<BlockPos> workshop(ServerPlayer p, Town t) {
        if (!(p.level() instanceof ServerLevel level) || !level.dimension().location().toString().equals(t.hall().dim())) return Optional.empty();
        BlockPos hall = new BlockPos(t.hall().x(), t.hall().y(), t.hall().z()), best = null;
        int reach = CityPlan.edge(CitySize.GREAT_CITY.rings);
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
        for (TownBuilding.Placed b : data.buildings(t.id())) {
            CompoundTag c = building(b, -1, false, b.done() ? 0 : -1);
            TownRefits.nextRaise(p.server, t, b).ifPresent(r -> {
                c.putString("Raise", r.price());
                c.putString("Gives", r.gives());
                r.no().ifPresent(no -> c.putString("RaiseNo", no.getString()));
            });
            c.putBoolean("Refit", b.refitting());
            c.putIntArray("Back", TownChanges.back(p, b));
            stand.add(c);
        }
        own.put("Buildings", stand);
        own.put("Needs", needs(p.server, t));
        TownDraft draft = TownDrafts.of(p.server, t.id()).fitting(data.buildings(t.id()));
        ListTag pencilled = new ListTag();
        for (TownDraft.Entry e : draft.entries()) pencilled.add(building(e.built(), -1, false, 0));
        own.put("Draft", pencilled);
        own.putBoolean("Drafting", draft.building());
        if (draft.building()) TownDrafts.waits(p.server, t).ifPresent(w -> own.putString("Waits", w.getString()));
        dev.primordia.core.civ.WardPlan wards = TownWards.of(p.server, t.id());
        ListTag painted = new ListTag();
        wards.wards().forEach((plot, w) -> {
            CompoundTag c = new CompoundTag();
            c.putString("For", w.purpose().id);
            c.putBoolean("Fill", w.fill());
            c.putString("Q", plot.quarter().name());
            c.putInt("X", plot.ex());
            c.putInt("Z", plot.ez());
            if (w.fill()) TownWards.blocked(t.id(), plot).ifPresent(why -> c.putString("Waits", why.getString()));
            painted.add(c);
        });
        own.put("Wards", painted);
        own.putInt("Reserve", wards.reserve());
        own.putInt("Citizens", TownWards.citizens(p.server, t.id()));
        own.putInt("Fund", dev.primordia.neoforge.money.Money.fund(p.server, t.id()));
        places.add(own);
        places.addAll(CityPlanning.places(p.server, t));
        out.put("Places", places);
        return out;
    }

    /** What the town's people want, as the Mood page counts it, and its guards: a key, what it has and what it needs. Empty with moods switched off. */
    private static ListTag needs(net.minecraft.server.MinecraftServer server, Town t) {
        ListTag out = new ListTag();
        if (!Moods.enabled()) return out;
        for (TownMood.Row r : Moods.rows(server, t)) switch (r.source()) {
            case HOMES -> out.add(need("homes", r.have(), r.need()));
            case WORK -> {
                int jobs = TownEffects.jobs(TownSavedData.get(server).buildings(t.id()), TownWards.of(server, t.id()));
                out.add(need("jobs", jobs, jobs + r.have()));
            }
            case LEISURE -> out.add(need("fun", r.have(), r.need()));
            case CIVIC -> out.add(need("decorations", r.have(), r.need()));
            case FOOD -> out.add(need("food", r.have(), r.need()));
            default -> {}
        }
        int guards = dev.primordia.neoforge.tribe.TribeSavedData.get(server).get(t.id())
                .map(tr -> (int) tr.members().stream().filter(m -> m.role().equals(dev.primordia.core.sim.Roles.GUARD)).count()).orElse(0);
        out.add(need("guards", guards, dev.primordia.neoforge.civ.war.GuardPosts.cap(server, t)));
        return out;
    }

    private static CompoundTag need(String key, int have, int need) {
        CompoundTag c = new CompoundTag();
        c.putString("Key", key);
        c.putInt("Have", have);
        c.putInt("Need", need);
        return c;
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
