package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RoadParties;
import dev.primordia.core.civ.rival.RoadParties.Kind;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.civ.vehicle.CrewOrders;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.road.Grounds;
import dev.primordia.neoforge.civ.vehicle.RoadDriver;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.civ.war.Roamers;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.civ.war.TribeCarts;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.tribe.ThrownSpear;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Rival cities' vehicles on the road, as Spore's cross the map (docs/rivals-act.md, "On the road"): traders all day, preachers and
 * raiders when their city sends them. Where each is comes from the time ({@link RoadParties}); near a player it is a real vehicle
 * with a crew aboard. What preachers and raiders were sent to do happens when they arrive, and never if someone stops them.
 */
public final class RivalRoads {
    private RivalRoads() {}

    /** In blocks: how near a player must be for a party to be shown, and how far away it is taken off again. */
    private static final int SHOW = 80, HIDE = 104;
    /** In blocks: how far out from a city's walls a way begins and ends. */
    private static final int OUT = 8;
    private static final int CREW = 2;
    private static final double SPEAR = 2;
    /** Before the id of a tribe's cart, among the keys of those on the road. */
    private static final String CART = "CART/";

    private static final class Party {
        final Kind kind;
        final UUID from;
        /** A caravan changes this at every city. */
        UUID to;
        /** The caravan whose cart this is; null for one that goes to and fro. */
        @Nullable UUID caravan;
        /** Its cart is behind where it should be, and it waits for it. */
        boolean late;
        /** The town that held the city it goes to when it was sent. */
        @Nullable final UUID town;
        /** Later by every second it is held up, seen: it gets there when it gets there. */
        long leaves;
        @Nullable VehicleEntity vehicle;
        /** What its cart was last drawn with, for a caravan. */
        @Nullable dev.primordia.core.civ.vehicle.PeopleCraft.Load load;
        /** A caravan's guards who walk beside its cart. */
        @Nullable dev.primordia.neoforge.civ.war.CartGuards guards;
        RoadDriver driver = new RoadDriver();
        final List<CreatureEntity> crew = new ArrayList<>();
        /** The towns whose people have struck it. */
        final Set<UUID> struckBy = new HashSet<>();
        /** Players at the Creature stage who have struck it ({@link EarlyCarts}). */
        final Set<UUID> robbers = new HashSet<>();

        /** What it is to do there, for one sent by {@link RivalMoves}. */
        @Nullable RivalMoves.Move move;

        Party(Kind kind, UUID from, UUID to, @Nullable UUID town, long leaves) {
            this.kind = kind;
            this.from = from;
            this.to = to;
            this.town = town;
            this.leaves = leaves;
        }
    }

    private static final ServerScoped<Map<String, Party>> parties = ServerScoped.of(HashMap::new); // memory-only: a restart calls off those on their way, and traders set out anew
    private static final ServerScoped<Map<String, Long>> stopped = ServerScoped.of(HashMap::new); // memory-only: the day a trader was stopped

    public static void register() {
        dev.primordia.neoforge.civ.war.CartGuards.register();
        WorldClock.every(20, RivalRoads::tick);
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post e) -> {
            if (parties.get().isEmpty()) return;
            Entity who = e.getSource().getEntity();
            if (who instanceof net.minecraft.world.entity.TamableAnimal pet && pet.getOwner() instanceof ServerPlayer owner) who = owner; // companions strike for their owner
            ServerPlayer by = who instanceof ServerPlayer p && !p.gameMode.isCreative() ? p : null;
            UUID charmed = who == null ? null : dev.primordia.neoforge.civ.vehicle.GiantSongs.town(who); // a town's giant strikes for it
            if (by == null && charmed == null) return;
            for (Party p : parties.get().values()) {
                if (p.vehicle != e.getEntity() && !p.crew.contains(e.getEntity())) continue;
                if (charmed != null) p.struckBy.add(charmed);
                if (by == null) return;
                if (p.kind == Kind.TRADE && dev.primordia.neoforge.tribe.EarlyDeeds.creature(by)) p.robbers.add(by.getUUID());
                RivalCities.townOf(by.server, by.getUUID()).ifPresent(t -> p.struckBy.add(t.id()));
                // They defend themselves from where they sit.
                p.crew.stream().filter(c -> c.isAlive() && !c.isDowned()).findFirst().ifPresent(c -> ThrownSpear.launch(c, by, SPEAR));
                return;
            }
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> {
            for (Party p : parties.get().values()) hide(p);
            parties.get().clear();
            stopped.get().clear();
        });
    }

    public static boolean enabled() {
        return PrimordiaConfig.get(PrimordiaConfig.RIVAL_ROADS);
    }

    /** Whether a vehicle is one of these, out now: any other a closing world left behind goes. */
    public static boolean owns(VehicleEntity v) {
        return parties.get().values().stream().anyMatch(p -> p.vehicle == v);
    }

    /** Whether this is one of these and the town's people have struck it. */
    public static boolean struckBy(VehicleEntity v, UUID town) {
        return parties.get().values().stream().anyMatch(p -> p.vehicle == v && p.struckBy.contains(town));
    }

    /** A city sends preachers or raiders to another. Returns false if none can go by road, and then what they were to do is done at once. */
    static boolean send(MinecraftServer server, Kind kind, RivalCity c, RivalCity o) {
        if (!enabled() || !c.dim().equals(o.dim()) || !RivalCityData.get(server).onMap(c) || !RivalCityData.get(server).onMap(o)) return false;
        Optional<Town> holder = RivalActs.holder(server, o.id());
        long leaves = RoadParties.leaves(c.id(), WorldClock.day(server), WorldClock.now(server));
        String key = kind + "/" + c.id();
        if (parties.get().containsKey(key)) return true; // the last ones are still on a long way
        parties.get().put(key, new Party(kind, c.id(), o.id(), holder.map(Town::id).orElse(null), leaves));
        if (kind == Kind.RAID) holder.ifPresent(t -> RivalActs.tell(server, t, Notify.text("civ.rival_roads.raid_comes", c.name(), o.name(),
                Math.max(1, Math.round((leaves - WorldClock.now(server) + way(c, o).ticks()) / 1200.0))).withStyle(ChatFormatting.RED)));
        return true;
    }

    /** How sending a move went: it is on its way, the last one of its kind is still out, or none can go by road. */
    enum Sent { SENT, BUSY, NO_ROAD }

    /** Sends a move on a city a town holds. */
    static Sent send(MinecraftServer server, RivalCity c, RivalCity o, RivalMoves.Move m) {
        Kind kind = switch (m.bar()) { case FORCE -> Kind.RAID; case SWAY -> Kind.PREACH; case TRADE -> Kind.GOODS; };
        String key = kind + "/" + c.id();
        if (parties.get().containsKey(key)) return Sent.BUSY;
        if (!send(server, kind, c, o)) return Sent.NO_ROAD;
        parties.get().get(key).move = m;
        return Sent.SENT;
    }

    private static RoadParties.Way way(RivalCity c, RivalCity o) {
        return RoadParties.Way.of(c.x() + 0.5, c.z() + 0.5, c.ground().wayOut(o.x() - c.x(), o.z() - c.z(), c.size()) + OUT, o.x() + 0.5, o.z() + 0.5, o.ground().wayOut(c.x() - o.x(), c.z() - o.z(), o.size()) + OUT);
    }

    private static void tick(MinecraftServer server) {
        if (!enabled() || !RivalCities.enabled()) {
            for (Party p : parties.get().values()) hide(p);
            parties.get().clear();
            return;
        }
        traders(server);
        long now = WorldClock.now(server);
        for (String key : List.copyOf(parties.get().keySet())) {
            Party p = parties.get().get(key);
            RivalCity c = RivalCityData.get(server).get(p.from).orElse(null), o = RivalCityData.get(server).get(p.to).orElse(null);
            // The carts of the villages a world starts with roll while both sleep, built or not.
            boolean asleep = c != null && o != null && EarlyCities.asleep(server, c.id()) && EarlyCities.asleep(server, o.id());
            if (c == null || o == null || !asleep && (!RivalCityData.get(server).onMap(c) || !RivalCityData.get(server).onMap(o) || p.caravan == null && !RivalActs.free(server, c.id()))
                    || p.caravan == null && (Sieges.shut(server, c.id()) || Sieges.shut(server, o.id()))) {
                end(key);
                stopped(server, p);
                continue;
            }
            RoadParties.Way way = way(c, o);
            if (p.kind != Kind.TRADE && now >= p.leaves + way.ticks()) {
                end(key);
                arrive(server, p, c, o);
                continue;
            }
            RoadParties.Spot at = p.caravan != null ? Roamers.cart(server, p.caravan).orElse(null) : p.kind == Kind.TRADE ? way.shuttle(now - p.leaves) : now < p.leaves ? null : way.at((now - p.leaves) / 20.0 * RoadParties.SPEED);
            ServerLevel level = RivalCities.level(server, c.dim()).orElse(null);
            if (at == null || level == null || !show(level, p, c, at)) hide(p);
            else if (!drive(level, p, at)) {
                if (p.kind == Kind.TRADE) {
                    stopped.get().put(key, WorldClock.day(server));
                    Safety.robbed(server, c.dim(), p.vehicle.getX(), p.vehicle.getZ()); // whoever did it, its people hear of a cart that was stopped
                }
                beaten(server, p, c, o);
                stopped(server, p);
                if (p.kind == Kind.TRADE) EarlyCarts.robbed(server, level, p.robbers, c, o, p.vehicle.position());
                if (p.caravan != null) Roamers.stopped(level, p.vehicle.blockPosition(), p.caravan);
                parties.get().remove(key); // no longer ours, so the wreck goes at its next second
                leave(p);
            } else if (p.kind == Kind.TRADE) {
                EarlyCarts.defend(level, p.crew, p.robbers);
                EarlyCarts.hunted(server, level, p.crew, p.robbers, c, p.vehicle.position());
            }
        }
    }

    /** Every trade route between two cities has a trader on it, but not on the day one was stopped there. */
    private static void traders(MinecraftServer server) {
        Map<UUID, UUID> routes = new HashMap<>(RivalActs.Data.get(server).routes());
        EarlyCities.route(server).ifPresent(r -> routes.put(r.get(0), r.get(1)));
        long today = WorldClock.day(server);
        routes.forEach((from, to) -> {
            String key = Kind.TRADE + "/" + from;
            Party was = parties.get().get(key);
            if (dev.primordia.neoforge.civ.act.GrandActs.staysIn(server, from)) return;
            if (was != null && was.caravan != null || served(server, from) && served(server, to)) return;
            if (was != null && was.to.equals(to) || stopped.get().getOrDefault(key, -1L) == today) return;
            if (was != null) hide(was);
            parties.get().put(key, new Party(Kind.TRADE, from, to, null, from.getLeastSignificantBits() % 24000));
        });
        for (String key : List.copyOf(parties.get().keySet())) {
            Party p = parties.get().get(key);
            if (p.kind == Kind.TRADE && p.caravan == null && (!p.to.equals(routes.get(p.from)) || served(server, p.from) && served(server, p.to))) end(key);
        }
        // Caravans that choose their road: their place is their own, and only their cart is ours.
        Map<String, Roamer> carts = new HashMap<>();
        for (Roamer r : Roamers.all(server)) if (r.caravan()) carts.put(Kind.TRADE + "/" + (Caravans.trade(server, r.id()).owner().isPresent() ? r.id() : r.city()), r);
            else if (r.cart()) carts.put(CART + r.id(), r);
        for (String key : List.copyOf(parties.get().keySet())) {
            Party p = parties.get().get(key);
            if (p.caravan != null && (!carts.containsKey(key) || !p.caravan.equals(carts.get(key).id()))) end(key);
        }
        carts.forEach((key, r) -> {
            Party p = parties.get().get(key);
            if (p != null && p.caravan == null) end(key);
            if (p == null || p.caravan == null) {
                p = new Party(Kind.TRADE, r.city(), r.purpose().target(), null, 0);
                p.caravan = r.id();
                parties.get().put(key, p);
            }
            p.to = r.purpose().target();
        });
    }

    /** Whether a city's goods go by caravans that choose their road. On the test server only where a test sends them. */
    private static boolean served(MinecraftServer server, UUID city) {
        return !dev.primordia.neoforge.util.SharedTestWorld.is(server) && RivalCityData.get(server).get(city).filter(c -> Caravans.serves(server, c)).isPresent();
    }

    /** Whether a caravan's cart has fallen behind, so that it waits. */
    public static boolean late(UUID caravan) {
        return parties.get().values().stream().anyMatch(p -> caravan.equals(p.caravan) && p.vehicle != null && p.late);
    }

    /** A move that never got there. */
    private static void stopped(MinecraftServer server, Party p) {
        if (p.move != null && p.town != null) RivalMoves.decided(server, p.to, p.town, p.from, p.move.bar(), false);
    }

    /** What they were sent to do. Nothing, if the city has changed hands since, or its town has nobody on. */
    private static void arrive(MinecraftServer server, Party p, RivalCity c, RivalCity o) {
        if (p.move != null) {
            RivalMoves.arrived(server, c, o, p.town, p.move);
            return;
        }
        Town holder = RivalActs.holder(server, o.id()).orElse(null);
        if (!java.util.Objects.equals(holder == null ? null : holder.id(), p.town) || holder != null && !RivalMinds.on(server, holder)) return;
        if (p.kind == Kind.RAID && dev.primordia.neoforge.civ.war.Roamers.beatsOff(server, c, o)) return; // a lord of its ruler's was waiting for them
        if (p.kind == Kind.RAID) RivalActs.raidCity(server, c, o);
        else RivalMinds.preached(server, c, o, holder);
    }

    /** Someone stopped them. Their city holds it against the towns that struck them, as in Spore, and so does a trader's partner. */
    private static void beaten(MinecraftServer server, Party p, RivalCity c, RivalCity o) {
        if (p.caravan != null && Caravans.trade(server, p.caravan).owner().isPresent()) return; // a player's: no city holds it against anybody
        Roamer cart = p.caravan == null ? null : Roamers.get(server, p.caravan).filter(Roamer::cart).orElse(null);
        if (cart != null) {
            for (UUID id : p.struckBy) {
                Town t = TownSavedData.get(server).get(id).orElse(null);
                if (t == null || !RivalMinds.on(server, t)) continue;
                int blame = RivalCityData.get(server).atlas(id).contains(c.id()) ? TribeCarts.blame(server, c.id(), id) : 0;
                if (blame != 0) RivalCities.addRelation(server, c.id(), id, blame, "you stopped its tribes' carts");
                RivalActs.tell(server, t, Notify.text("civ.tribe_cart.stopped", cart.name(), c.name(), -blame).withStyle(ChatFormatting.GREEN));
            }
            return;
        }
        String kind = p.kind.name().toLowerCase(java.util.Locale.ROOT);
        for (UUID id : p.struckBy) {
            Town t = TownSavedData.get(server).get(id).orElse(null);
            if (t == null || !RivalMinds.on(server, t)) continue; // nothing happens to a town with nobody on
            Set<UUID> met = Set.copyOf(RivalCityData.get(server).atlas(id));
            if (met.contains(c.id())) RivalCities.addRelation(server, c.id(), id, RoadParties.ATTACKED, "you stopped its " + switch (p.kind) {
                case TRADE, GOODS -> "traders";
                case PREACH -> "preachers";
                case RAID -> "raiders";
            });
            if (met.contains(c.id())) Offers.fought(server, c.id(), t);
            if (p.kind == Kind.TRADE && met.contains(o.id()) && RivalActs.free(server, o.id()) && !Opinions.same(server, c.id(), o.id())) RivalCities.addRelation(server, o.id(), id, RoadParties.PARTNER_ATTACKED, "you attacked a city it trades with");
            RivalActs.tell(server, t, Notify.text("civ.rival_roads.stopped." + kind, c.name(), o.name()).withStyle(ChatFormatting.GREEN));
        }
        if (p.town != null && !p.struckBy.contains(p.town)) TownSavedData.get(server).get(p.town)
                .ifPresent(t -> RivalActs.tell(server, t, Notify.text("civ.rival_roads.never_came." + kind, c.name(), o.name()).withStyle(ChatFormatting.GREEN)));
    }

    // ---- what others on the road know of them (docs/roaming-parties.md) ------------------------------------------

    /**
     * One that is out, for those who guard or rob the roads.
     *
     * @param at      where it is, or null while it is within a city's walls or hasn't left yet
     * @param arrives the tick raiders or preachers get there; 0 for a trader, who goes to and fro
     */
    public record Out(Kind kind, UUID from, UUID to, @Nullable RoadParties.Spot at, long arrives) {}

    /** Every party that is out, on its way or waiting to leave. */
    public static List<Out> out(MinecraftServer server) {
        List<Out> all = new ArrayList<>();
        long now = WorldClock.now(server);
        for (Party p : parties.get().values()) {
            RivalCity c = RivalCityData.get(server).get(p.from).orElse(null), o = RivalCityData.get(server).get(p.to).orElse(null);
            if (c == null || o == null || !RivalCityData.get(server).onMap(c) || !RivalCityData.get(server).onMap(o)) continue;
            if (p.caravan != null) continue; // Roamers knows where they are
            RoadParties.Way way = way(c, o);
            all.add(new Out(p.kind, p.from, p.to, p.kind == Kind.TRADE ? way.shuttle(now - p.leaves) : now < p.leaves ? null : way.at((now - p.leaves) / 20.0 * RoadParties.SPEED),
                    p.kind == Kind.TRADE ? 0 : p.leaves + way.ticks()));
        }
        return all;
    }

    /** Robbers stopped a city's trader: it is off the road until tomorrow, as when a player stops one, and nobody is blamed. */
    public static void robbed(MinecraftServer server, UUID from) {
        String key = Kind.TRADE + "/" + from;
        if (!parties.get().containsKey(key)) return;
        stopped.get().put(key, WorldClock.day(server));
        end(key);
    }

    // ---- as real vehicles --------------------------------------------------------------------------------------

    /** Whether a party is there to be seen: a player is near its place, which is dry, loaded ground. */
    private static boolean show(ServerLevel level, Party p, RivalCity c, RoadParties.Spot at) {
        int range = p.vehicle == null ? SHOW : HIDE;
        if (level.players().stream().noneMatch(pl -> !pl.isSpectator() && Math.hypot(pl.getX() - at.x(), pl.getZ() - at.z()) <= range)) return false;
        if (!level.isPositionEntityTicking(BlockPos.containing(at.x(), 64, at.z()))) return false;
        Roamer trader = p.caravan == null ? null : Roamers.get(level.getServer(), p.caravan).filter(Roamer::caravan).orElse(null);
        if (p.vehicle != null) { // at water it looks for a way round, until it can be over there unseen
            if (p.guards != null && p.caravan != null) Roamers.get(level.getServer(), p.caravan).ifPresent(r -> p.guards.count(level.getServer(), r));
            if (trader != null && p.load != null && p.load != CityCraft.load(level.getServer(), trader)) { // it traded where it can be seen
                p.load = CityCraft.load(level.getServer(), trader);
                p.vehicle.setDesign(CityCraft.caravan(level.getServer(), c, trader), null, false);
            }
            return true;
        }
        // Over a ravine, a cliff or water it goes on unseen: it is put down on firm ground only, there or a little further on.
        Vec3 stand = RoadDriver.firm(level, Grounds.of(level), ground(level, at), at.dx(), at.dz());
        if (stand == null) return false;
        VehicleEntity v = Vehicles.VEHICLE.get().create(level);
        if (v == null) return false;
        float yaw = CrewOrders.yawTowards(at.dx(), at.dz());
        p.load = trader == null ? null : CityCraft.load(level.getServer(), trader);
        v.setDesign(trader == null ? CityCraft.cart(level.getServer(), c, p.kind) : CityCraft.caravan(level.getServer(), c, trader), null, true);
        v.moveTo(stand.x, stand.y, stand.z, yaw, 0);
        v.setYBodyRot(yaw);
        v.setYHeadRot(yaw);
        p.driver = new RoadDriver();
        p.vehicle = v; // before it joins, so it is known as ours from its first tick
        v.sendOut(c.id());
        if (!level.addFreshEntity(v)) {
            p.vehicle = null;
            return false;
        }
        for (int i = 0; i < CREW; i++) WellspringWorld.guard(level, c, stand, yaw, i == 0 ? master(level.getServer(), p, c) : crew(level.getServer(), p, c)).ifPresent(e -> {
            p.crew.add(e);
            e.startRiding(v, true);
        });
        if (p.crew.isEmpty()) {
            hide(p);
            return false;
        }
        v.sendOut(c.id()); // the order is dropped by a vehicle with nobody aboard
        // A caravan is a party: its leader rides under a flag with their count, and guards walk beside the cart.
        Roamer caravan = p.caravan == null ? null : Roamers.get(level.getServer(), p.caravan).orElse(null);
        if (caravan != null) Caravans.workers(level.getServer(), caravan.id()).ifPresent(g -> p.crew.forEach(e -> e.setGenome(dev.primordia.core.tribe.JobBodies.unspent(g))));
        if (caravan != null) p.guards = dev.primordia.neoforge.civ.war.CartGuards.make(level, caravan, v, p.crew.get(0), p.crew.size(), Civilizations.colour(level.getServer(), c));
        return true;
    }

    /** What stands over its crew: whose they are, and for a caravan where it is going. */
    private static net.minecraft.network.chat.MutableComponent crew(MinecraftServer server, Party p, RivalCity c) {
        Optional<Roamer> cart = p.caravan == null ? Optional.empty() : Roamers.get(server, p.caravan).filter(Roamer::cart);
        if (cart.isPresent()) return Notify.text("civ.rival_roads.crew.cart", cart.get().name(), c.name());
        String to = p.caravan == null ? null : RivalCityData.get(server).get(p.to).map(RivalCity::name).orElse(null);
        if (to != null && Caravans.trade(server, p.caravan).owner().isPresent())
            return Notify.text("civ.rival_roads.crew.own", Roamers.get(server, p.caravan).map(r -> Roamers.who(server, r)).orElse(net.minecraft.network.chat.Component.empty()), to);
        return to == null ? Notify.text("civ.rival_roads.crew." + p.kind.name().toLowerCase(java.util.Locale.ROOT), c.name()) : Notify.text("civ.rival_roads.crew.caravan", c.name(), to);
    }

    /** The same for whoever leads a city's caravan, who rides first. */
    private static net.minecraft.network.chat.MutableComponent master(MinecraftServer server, Party p, RivalCity c) {
        String to = p.caravan == null ? null : RivalCityData.get(server).get(p.to).map(RivalCity::name).orElse(null);
        boolean cities = to != null && Roamers.get(server, p.caravan).filter(Roamer::caravan).isPresent() && Caravans.trade(server, p.caravan).owner().isEmpty();
        return cities ? Notify.text("civ.rival_roads.crew.master", c.name(), to) : crew(server, p, c);
    }

    private static Vec3 ground(ServerLevel level, RoadParties.Spot at) {
        int x = (int) Math.floor(at.x()), z = (int) Math.floor(at.z());
        BlockPos on = Grounds.ground(level, x, z);
        if (on.getX() != x || on.getZ() != z) return Vec3.atBottomCenterOf(on); // beside a house in its way
        return new Vec3(at.x(), level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(at.x()), (int) Math.floor(at.z())), at.z());
    }

    /** Drives it to its place on the way. Returns false once it is beaten: knocked out, or its crew down. */
    private static boolean drive(ServerLevel level, Party p, RoadParties.Spot at) {
        VehicleEntity v = p.vehicle;
        for (Entity e : List.copyOf(v.getPassengers())) if (e instanceof CreatureEntity c && c.isDowned()) c.stopRiding();
        if (v.isRemoved() && !v.getRemovalReason().shouldDestroy()) { // its chunk was unloaded under it
            hide(p);
            return true;
        }
        if (!v.isAlive() || v.knockedOut() || p.crew.stream().noneMatch(c -> c.isAlive() && !c.isDowned())) return false;
        Vec3 to = ground(level, at);
        // Its place waits for it on dry land that is in no ravine, so it never has to jump to keep up.
        if (p.driver.drive(level, v, to, at.dx(), at.dz()) && level.getFluidState(BlockPos.containing(to.x, to.y - 1, to.z)).isEmpty() && !Grounds.hole(level, to.x, to.z)) {
            p.leaves += 20;
            p.late = true;
        } else p.late = false;
        return true;
    }

    /**
     * A town took a caravan on the road by word or by fight ({@code LordMeetings}): it is as if they had stopped its cart. Its goods lie there,
     * and its city and the one it was going to hold it against them.
     */
    public static void take(MinecraftServer server, UUID caravan, @Nullable UUID town) {
        for (String key : List.copyOf(parties.get().keySet())) {
            Party p = parties.get().get(key);
            RivalCity c = RivalCityData.get(server).get(p.from).orElse(null), o = RivalCityData.get(server).get(p.to).orElse(null);
            ServerLevel level = c == null ? null : RivalCities.level(server, c.dim()).orElse(null);
            Roamer r = Roamers.get(server, caravan).orElse(null);
            if (!caravan.equals(p.caravan) || c == null || o == null || level == null || r == null) continue;
            if (town != null) p.struckBy.add(town);
            if (p.kind == Kind.TRADE) stopped.get().put(key, WorldClock.day(server));
            beaten(server, p, c, o);
            BlockPos at = p.vehicle != null ? p.vehicle.blockPosition() : level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(r.x(), 0, r.z()));
            Roamers.stopped(level, at, caravan);
            parties.get().remove(key);
            hide(p);
            return;
        }
    }

    private static void end(String key) {
        Party p = parties.get().remove(key);
        if (p != null) hide(p);
    }

    /** A city calls back whoever it has on the road. A trader it had out goes again tomorrow. */
    public static void recall(MinecraftServer server, UUID city) {
        for (String key : List.copyOf(parties.get().keySet())) {
            Party p = parties.get().get(key);
            if (p == null || !p.from.equals(city)) continue;
            end(key);
            stopped(server, p);
        }
    }

    /** Takes it off the road, still on its way. */
    private static void hide(Party p) {
        leave(p);
        if (p.vehicle != null && !p.vehicle.isRemoved()) p.vehicle.discard();
        p.late = false;
        p.vehicle = null;
    }

    /** Its crew goes. */
    private static void leave(Party p) {
        for (CreatureEntity e : p.crew) WellspringWorld.dismiss(e);
        p.crew.clear();
        if (p.guards != null) p.guards.leave();
        p.guards = null;
    }

    /** Test command: hunters come for the cart this city has out. */
    public static boolean huntersFor(MinecraftServer server, UUID from, ServerPlayer by) {
        Party p = parties.get().get(Kind.TRADE + "/" + from);
        RivalCity c = RivalCityData.get(server).get(from).orElse(null);
        return p != null && c != null && p.vehicle != null && EarlyCarts.come(server, by.serverLevel(), p.crew, c, p.vehicle.position(), by);
    }

    /**
     * A trade cart, for a tribe that walks with it.
     *
     * @param leg     which of its journeys back and forth this is
     * @param length  blocks of one journey
     * @param vehicle null while nobody is near enough to see it, or it is in a city
     * @param at      where it is, or null while it is in a city
     */
    record Cart(UUID from, UUID to, long leg, double length, @Nullable VehicleEntity vehicle, List<CreatureEntity> crew, @Nullable RoadParties.Spot at) {}

    /** The trade cart that goes to and fro between a city and another, if one is on the road today. */
    static Optional<Cart> cart(MinecraftServer server, UUID city) {
        for (Party p : parties.get().values()) {
            if (p.kind != Kind.TRADE || p.caravan != null || !p.from.equals(city) && !p.to.equals(city)) continue; // a caravan chooses its own road
            RivalCity c = RivalCityData.get(server).get(p.from).orElse(null), o = RivalCityData.get(server).get(p.to).orElse(null);
            if (c == null || o == null) continue;
            RoadParties.Way way = way(c, o);
            long gone = WorldClock.now(server) - p.leaves;
            return Optional.of(new Cart(p.from, p.to, Math.floorDiv(gone, way.ticks() + RoadParties.WAIT), way.length(), p.vehicle, List.copyOf(p.crew), way.shuttle(gone)));
        }
        return Optional.empty();
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** The vehicle of the party this city has out, if a player is near enough to see it. */
    public static Optional<VehicleEntity> forTestsVehicle(Kind kind, UUID from) {
        return Optional.ofNullable(parties.get().get(kind + "/" + from)).map(p -> p.vehicle);
    }

    /** The vehicle of a tribe's cart, if a player is near enough to see it. */
    public static Optional<VehicleEntity> forTestsCart(UUID id) {
        return Optional.ofNullable(parties.get().get(CART + id)).map(p -> p.vehicle);
    }

    public static boolean forTestsOut(Kind kind, UUID from) {
        return parties.get().containsKey(kind + "/" + from);
    }

    /** Sends one that is {@code gone} blocks on its way already. */
    public static void forTestsSend(MinecraftServer server, Kind kind, RivalCity c, RivalCity o, double gone) {
        parties.get().put(kind + "/" + c.id(), new Party(kind, c.id(), o.id(), RivalActs.holder(server, o.id()).map(Town::id).orElse(null),
                WorldClock.now(server) - Math.round(gone / RoadParties.SPEED * 20)));
    }

    /** Whoever a city sent on this move is there at the next tick. */
    public static void forTestsHurry(UUID from) {
        for (Party p : parties.get().values()) if (p.from.equals(from) && p.move != null) p.leaves = Long.MIN_VALUE / 2;
    }

    public static double forTestsWay(RivalCity c, RivalCity o) {
        return way(c, o).length();
    }

    public static void forTestsTick(MinecraftServer server) {
        tick(server);
    }
}
