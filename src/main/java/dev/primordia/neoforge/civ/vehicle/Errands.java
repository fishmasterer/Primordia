package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.CivLesson;
import dev.primordia.core.civ.ClaimNodes;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.WellspringRules;
import dev.primordia.core.civ.WellspringRules.Deal;
import dev.primordia.core.civ.Wellsprings.Site;
import dev.primordia.core.civ.Wellsprings.State;
import dev.primordia.core.civ.rival.CityDealings;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.CoastRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.TradeRoute;
import dev.primordia.core.civ.vehicle.CrewOrders;
import dev.primordia.core.civ.vehicle.Errand;
import dev.primordia.core.civ.vehicle.Detour;
import dev.primordia.core.civ.vehicle.ErrandRules;
import dev.primordia.core.civ.vehicle.FleetRules;
import dev.primordia.core.civ.vehicle.FrameStats;
import dev.primordia.core.civ.vehicle.PostRules;
import dev.primordia.core.civ.vehicle.VehiclePart;
import dev.primordia.core.civ.vehicle.VehicleRules;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.voyage.HaulRules;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.CivLessons;
import dev.primordia.neoforge.civ.ClaimPosts;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.Dealings;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.rival.TradeRoutes;
import dev.primordia.neoforge.civ.rival.WellspringDeals;
import dev.primordia.neoforge.civ.rival.WellspringWorld;
import dev.primordia.neoforge.civ.road.Roads;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Crews sent somewhere with their vehicle ({@link Errand}; {@link ErrandRules}). The whistle on a crewed vehicle asks its crew
 * what to do. It drives there while someone is near to see it. Out of sight it waits where it was last seen for as long as the
 * road takes, and is then there. Nothing goes on while no member of the town is on.
 */
public final class Errands {
    private Errands() {}

    /** Where a crew is sent, how far it has got, and, in memory only, how the driving goes. */
    static final class Trip {
        final Errand what;
        @Nullable final UUID city;
        /** Where it is to park; where it set out from, which a boat goes back to. */
        double x, z;
        final double fromX, fromZ;
        /** Seconds of the way left. */
        double left;
        /** It has got there. */
        boolean there;
        /** The gift it carries, by size, or -1. */
        int gift = -1;
        /** The wellspring it is sent to, and what is left of the money it carries for it. */
        @Nullable UUID site;
        int paid;
        /** It goes down to the cave under that wellspring. */
        boolean deep;

        /** The two posts it runs between, and whether it is on its way to the one that empties it, or there. */
        @Nullable BlockPos fills, empties;
        boolean laden;
        /** Seconds it was seen driving between them, and how many of those on a road: out of sight it is as fast. */
        int driven, paved;

        /** Memory only. */
        @Nullable UUID foe;
        private boolean told;
        /** Back for another load, which is no news. */
        private boolean again;
        private boolean halted;
        private int stuck, held;
        private final Detour round = new Detour();
        private final WayFinder way = new WayFinder();
        private double wasX, wasZ;

        Trip(Errand what, @Nullable UUID city, double x, double z, double fromX, double fromZ) {
            this.what = what;
            this.city = city;
            this.x = x;
            this.z = z;
            this.fromX = fromX;
            this.fromZ = fromZ;
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putString("What", what.id);
            if (city != null) t.putUUID("City", city);
            t.putDouble("X", x);
            t.putDouble("Z", z);
            t.putDouble("FromX", fromX);
            t.putDouble("FromZ", fromZ);
            t.putDouble("Left", left);
            t.putBoolean("There", there);
            t.putInt("Gift", gift);
            if (site != null) t.putUUID("Site", site);
            if (paid > 0) t.putInt("Paid", paid);
            if (deep) t.putBoolean("Deep", true);
            if (fills != null && empties != null) {
                t.putLong("Fills", fills.asLong());
                t.putLong("Empties", empties.asLong());
                t.putBoolean("Laden", laden);
                t.putInt("Driven", driven);
                t.putInt("Paved", paved);
            }
            return t;
        }

        /** The post it goes to or stands by. */
        BlockPos post() {
            return laden ? empties : fills;
        }

        /** How near it has to come to where it was sent. */
        double near() {
            return what == Errand.LOOP && !there ? PostRules.NEAR : ErrandRules.THERE;
        }

        /** An order this version doesn't know becomes one to stay where it is. */
        static Trip load(CompoundTag t) {
            Trip e = new Trip(Errand.byId(t.getString("What")).orElse(Errand.MOVE), t.hasUUID("City") ? t.getUUID("City") : null,
                    t.getDouble("X"), t.getDouble("Z"), t.getDouble("FromX"), t.getDouble("FromZ"));
            e.left = t.getDouble("Left");
            e.there = t.getBoolean("There");
            e.gift = t.getInt("Gift");
            e.site = t.hasUUID("Site") ? t.getUUID("Site") : null;
            e.paid = t.getInt("Paid");
            e.deep = t.getBoolean("Deep");
            if (t.contains("Fills")) {
                e.fills = BlockPos.of(t.getLong("Fills"));
                e.empties = BlockPos.of(t.getLong("Empties"));
                e.laden = t.getBoolean("Laden");
                e.driven = t.getInt("Driven");
                e.paved = t.getInt("Paved");
            }
            return e;
        }
    }

    /** Keeps the chunk of a vehicle that is out loaded a little longer than it takes to ask again. */
    private static final TicketType<ChunkPos> OUT = TicketType.create("primordia_errand", Comparator.comparingLong(ChunkPos::toLong), 100);
    /** Whose crew waits to be shown where to go, by the player who will show it. */
    private static final ServerScoped<Map<UUID, UUID>> pointing = ServerScoped.perPlayer(HashMap::new); // memory-only: the next use of a whistle
    /** How often a vehicle that is out was looked for in vain. */
    private static final ServerScoped<Map<UUID, Integer>> missed = ServerScoped.of(HashMap::new); // memory-only: a restart looks again
    private static final int LOOK_EVERY = 60, LOOKS = 40;
    /** How far a crew can be shown a place or a foe. */
    private static final double POINT = 64;

    public static boolean enabled() {
        return PrimordiaConfig.get(PrimordiaConfig.VEHICLE_ORDERS);
    }

    static FrameStats.Purpose purpose(VehicleEntity v) {
        return FleetRules.purpose(v.design());
    }

    /** How far ahead a driver looks, in blocks. */
    private static final double AHEAD = 3;
    /** How near a drop it stops, in blocks; the faster it goes the sooner it begins to. */
    private static final double BRAKES = 1.2;

    private static boolean sea(VehicleEntity v) {
        return v.design().chassis().domain == VehiclePart.Domain.SEA;
    }

    // ---- driving, each tick -----------------------------------------------------------------------------------

    static CrewOrders.Steer steer(VehicleEntity v) {
        CrewOrders.Steer stop = new CrewOrders.Steer(v.getYRot(), 0);
        Trip t = v.trip();
        if (t == null || t.halted) return stop;
        double x = t.x, z = t.z, near = t.near();
        if (t.foe != null && ((ServerLevel) v.level()).getEntity(t.foe) instanceof LivingEntity foe) {
            x = foe.getX();
            z = foe.getZ();
            near = ErrandRules.STAND_OFF;
        } else if (t.there && t.what == Errand.ATTACK_CITY && v.stats().ram()) {
            return CrewOrders.work(true, v.horizontalCollision, v.getYRot());
        }
        double dx = x - v.getX(), dz = z - v.getZ();
        boolean close = dx * dx + dz * dz <= near * near;
        if (v.railed() && (!close || t.deep)) {
            Site s = t.deep ? site(v.getServer(), t) : null;
            CrewOrders.Steer on = v.along(x, s == null ? Double.NaN : s.root().parkY(), z);
            if (on != null) return on;
        }
        if (close) return stop;
        double[] next = t.way.next((ServerLevel) v.level(), v, x, z);
        return aside(v, next[0] - v.getX(), next[1] - v.getZ(), t.round);
    }

    /**
     * Where a crew that can fly is to go now, or null for nowhere: on an errand where it is sent, or after its foe, and after its leader.
     * A y above 0 says to stay in the air there, and not to land.
     */
    @Nullable static Vec3 flight(VehicleEntity v) {
        ServerLevel level = (ServerLevel) v.level();
        if (v.crewMode() == CrewOrders.Mode.FOLLOW) return v.crewLeader() == null || !(level.getPlayerByUUID(v.crewLeader()) instanceof ServerPlayer p) || p.isSpectator() ? null : Flier.after(v, p);
        Trip t = v.crewMode() == CrewOrders.Mode.ERRAND ? v.trip() : null;
        if (t == null || t.halted || t.deep) return null;
        if (t.foe != null && level.getEntity(t.foe) instanceof LivingEntity foe) return new Vec3(foe.getX(), 0, foe.getZ());
        return new Vec3(t.x, 0, t.z);
    }

    /** After its leader, round what is between them, and stopping short of them. */
    static CrewOrders.Steer follow(VehicleEntity v, LivingEntity leader, WayFinder way, Detour round) {
        double dx = leader.getX() - v.getX(), dz = leader.getZ() - v.getZ();
        CrewOrders.Steer on = CrewOrders.follow(dx, dz, v.getYRot());
        if (on.throttle() == 0) {
            round.reset();
            return on;
        }
        double[] next = way.next((ServerLevel) v.level(), v, leader.getX(), leader.getZ());
        return aside(v, next[0] - v.getX(), next[1] - v.getZ(), round);
    }

    /** Towards (dx, dz), and round what it runs into on the way. */
    private static CrewOrders.Steer aside(VehicleEntity v, double dx, double dz, Detour round) {
        double a = Math.toRadians(round.turn(blocked(v), 1 / 20.0));
        CrewOrders.Steer on = CrewOrders.charge(dx * Math.cos(a) - dz * Math.sin(a), dx * Math.sin(a) + dz * Math.cos(a), v.getYRot());
        // Before a drop it stops, and turns where it stands until it faces firm ground.
        Vec3 ahead = v.position().add(Vec3.directionFromRotation(0, on.yaw()).scale(BRAKES + 6 * v.getDeltaMovement().horizontalDistance()));
        return !sea(v) && WayFinder.drops((ServerLevel) v.level(), v, ahead.x, ahead.z) ? new CrewOrders.Steer(on.yaw(), 0) : on;
    }

    /** Whether something is in its way: a wall, water for wheels, or land for a boat. */
    static boolean blocked(VehicleEntity v) {
        if (v.horizontalCollision) return true;
        Vec3 ahead = v.position().add(Vec3.directionFromRotation(0, v.getYRot()).scale(AHEAD));
        BlockPos at = BlockPos.containing(ahead.x, v.getY(), ahead.z);
        if (!v.level().isLoaded(at)) return false;
        boolean water = v.level().getFluidState(at).is(FluidTags.WATER) || v.level().getFluidState(at.below()).is(FluidTags.WATER);
        return sea(v) ? v.isInWater() && !water : !v.isInWater() && water;
    }

    // ---- getting on with it, each second ----------------------------------------------------------------------

    static void step(ServerLevel level, VehicleEntity v) {
        Trip t = v.trip();
        if (t == null) return;
        MinecraftServer server = level.getServer();
        Town town = v.town() == null ? null : TownSavedData.get(server).get(v.town()).orElse(null);
        if (town == null || !enabled()) {
            v.setCrew(CrewOrders.Mode.WORK, null);
            return;
        }
        t.halted = !Preaching.anyoneOn(server, town);
        if (t.what == Errand.COLONY) {
            colony(level, v, t);
            return;
        }
        boolean out = !t.there || t.what.worksAlone();
        VehicleSavedData.get(server).setOut(v.getUUID(), out ? GlobalPos.of(level.dimension(), v.blockPosition()) : null);
        if (t.halted) return;
        if (out) hold(level, v.blockPosition());
        if (out && v.aloft()) hold(level, BlockPos.containing(v.position().add(v.getDeltaMovement().multiply(30, 0, 30)))); // it is over the next chunk before it is asked again
        if (t.there) {
            if (!v.aloft()) stay(level, v, t, town);
        }
        else travel(level, v, t, town);
    }

    /**
     * A second of a colony's vehicle about its work ({@link ColonyVehicles} says where it goes next). It is only for show: it drives while
     * somebody is near enough to see, keeps nothing loaded and is never moved on. Where the way is shut, or leaves what is loaded, that is as
     * far as it goes.
     */
    private static void colony(ServerLevel level, VehicleEntity v, Trip t) {
        t.halted |= !ColonyVehicles.watched(level, v.getX(), v.getZ()) && !ColonyVehicles.watched(level, t.fromX, t.fromZ);
        if (t.halted) return;
        if (t.there) {
            t.left--;
            return;
        }
        if (t.foe != null && level.getEntity(t.foe) instanceof LivingEntity e && e.isAlive()) return;
        t.foe = null;
        t.stuck = Math.hypot(v.getX() - t.wasX, v.getZ() - t.wasZ) < 0.5 ? t.stuck + 1 : Math.max(0, t.stuck - 1);
        t.wasX = v.getX();
        t.wasZ = v.getZ();
        double dx = t.x - v.getX(), dz = t.z - v.getZ(), far = Math.hypot(dx, dz);
        if (far > t.near() && t.stuck < HaulRules.WAITS_SHUT
                && level.isPositionEntityTicking(BlockPos.containing(v.getX() + dx / far * HaulRules.LOOKS_AHEAD, v.getY(), v.getZ() + dz / far * HaulRules.LOOKS_AHEAD))) return;
        t.there = true;
        t.stuck = 0;
        t.left = HaulRules.LOADS;
    }

    static void hold(ServerLevel level, BlockPos at) {
        ChunkPos c = new ChunkPos(at);
        level.getChunkSource().addRegionTicket(OUT, c, 2, c);
    }

    /** Vehicles that are out where nothing is loaded, as after a restart or when the last member left: loads them, so that they go on. */
    static void tick(MinecraftServer server) {
        if (!enabled() || server.overworld().getGameTime() % LOOK_EVERY != 0) return;
        VehicleSavedData data = VehicleSavedData.get(server);
        Map<UUID, GlobalPos> out = data.out();
        if (out.isEmpty()) return;
        for (Town t : TownSavedData.get(server).all()) {
            var fleet = data.fleet(t.id()).keySet();
            if (fleet.stream().noneMatch(out::containsKey) || !Preaching.anyoneOn(server, t)) continue;
            for (UUID id : fleet) {
                GlobalPos at = out.get(id);
                ServerLevel level = at == null ? null : server.getLevel(at.dimension());
                if (level == null) continue;
                if (level.getEntity(id) != null) missed.get().remove(id);
                else if (missed.get().merge(id, 1, Integer::sum) <= LOOKS) hold(level, at.pos());
                else {
                    missed.get().remove(id);
                    data.setOut(id, null);
                }
            }
        }
    }

    private static void travel(ServerLevel level, VehicleEntity v, Trip t, Town town) {
        double far = Math.hypot(t.x - v.getX(), t.z - v.getZ());
        if (far <= t.near() && !v.aloft() && (t.what != Errand.WELL || t.deep == down(level.getServer(), v, t))) {
            arrive(level, v, t, town);
            return;
        }
        t.stuck = Math.hypot(v.getX() - t.wasX, v.getZ() - t.wasZ) < 0.5 && !(v.aloft() && Math.abs(v.getDeltaMovement().y) > 0.02) ? t.stuck + 1 : Math.max(0, t.stuck - 1);
        t.wasX = v.getX();
        t.wasZ = v.getZ();
        boolean rider = v.getPassengers().stream().anyMatch(e -> e instanceof ServerPlayer);
        boolean seen = rider || level.players().stream().anyMatch(p -> !p.isSpectator() && Math.hypot(p.getX() - v.getX(), p.getZ() - v.getZ()) < ErrandRules.SEEN)
                || RoadDriver.inSight(level, v.position());
        t.halted = !seen;
        if (seen && t.stuck == 0 && t.what == Errand.LOOP) {
            t.driven++;
            if (v.sampleGround() == VehicleRules.Ground.ROAD) t.paved++;
        }
        if (seen && t.stuck < ErrandRules.STUCK) t.left = Math.min(t.left, seconds(level.getServer(), v, t, far));
        else t.left--;
        if (t.left > 0 || rider) return;
        // Out of time where somebody is looking at it: it keeps trying the way it drives, and is moved on once they look away.
        if (t.held++ < RoadDriver.SEEN_AFTER && RoadDriver.inSight(level, v.position())) return;
        t.held = 0;
        t.halted = false;
        if (land(level, v, t)) arrive(level, v, t, town);
        else {
            tell(level.getServer(), town, "civ.errands.no_way", v.design().name());
            v.setCrew(CrewOrders.Mode.WORK, null);
        }
    }

    /** Whether a vehicle bound for a wellspring's cave is in it, and not on the ground above. */
    private static boolean down(MinecraftServer server, VehicleEntity v, Trip t) {
        Site s = site(server, t);
        return s != null && WellspringHaul.inCave(v, s);
    }

    /** Sets it down in the cave, where a member of the town has parked before. False if that place is no longer free. */
    private static boolean landDeep(ServerLevel level, VehicleEntity v, Site s) {
        var r = s.root();
        if (!r.open() || !r.parked()) return false;
        BlockPos at = BlockPos.containing(r.parkX(), r.parkY(), r.parkZ());
        level.getChunk(at);
        if (!level.noCollision(v, v.getBoundingBox().move(r.parkX() - v.getX(), r.parkY() + 0.01 - v.getY(), r.parkZ() - v.getZ()))
                || level.noCollision(v, v.getBoundingBox().move(r.parkX() - v.getX(), r.parkY() - 1 - v.getY(), r.parkZ() - v.getZ()))) return false;
        hold(level, at);
        v.setDeltaMovement(Vec3.ZERO);
        v.teleportTo(r.parkX(), r.parkY(), r.parkZ());
        VehicleSavedData.get(level.getServer()).setOut(v.getUUID(), GlobalPos.of(level.dimension(), v.blockPosition()));
        return true;
    }

    private static double seconds(MinecraftServer server, VehicleEntity v, Trip t, double far) {
        if (v.flies() != null) return ErrandRules.seconds(far, VehicleRules.speedOn(v.design(), VehicleRules.Ground.AIR));
        if (t.driven > 0 && !sea(v)) {
            double road = (double) t.paved / t.driven;
            return ErrandRules.seconds(far, VehicleRules.speedOn(v.design(), VehicleRules.Ground.ROAD)) * road + ErrandRules.seconds(far, VehicleRules.speedOn(v.design(), VehicleRules.Ground.ROUGH)) * (1 - road);
        }
        VehicleRules.Ground g = sea(v) ? VehicleRules.Ground.OPEN_SEA
                : v.railCar() && WellspringHaul.railway(server, TownSavedData.get(server).get(v.town()).orElse(null), site(server, t)) ? VehicleRules.Ground.RAIL : t.city != null && Roads.paved(server, v.town(), t.city) ? VehicleRules.Ground.ROAD : VehicleRules.Ground.ROUGH;
        return ErrandRules.seconds(far, VehicleRules.speedOn(v.design(), g));
    }

    /** Sets it down where it was going, or as near as there is ground (or water) for it. */
    private static boolean land(ServerLevel level, VehicleEntity v, Trip t) {
        if (t.deep) {
            Site s = site(level.getServer(), t);
            if (s != null && landDeep(level, v, s)) return true;
            // The place is blocked or gone: up to the post, until somebody parks down there again.
            t.deep = false;
            ClaimNodes.Post post = s == null ? null : post(level.getServer(), v.town(), s);
            if (post != null) {
                WellspringWorld.Data.get(level.getServer()).put(s.withRoot(s.root().unparked()));
                t.x = post.x() + 6;
                t.z = post.z();
            } // else it is lost: over the place, the crew sees that and turns for home
        }
        if (t.what == Errand.LOOP) {
            Vec3 at = LoadingPosts.berth(level, v, t.post(), sea(v));
            if (at == null) return false;
            hold(level, BlockPos.containing(at));
            t.x = at.x;
            t.z = at.z;
            v.setDeltaMovement(Vec3.ZERO);
            v.teleportTo(at.x, at.y, at.z);
            VehicleSavedData.get(level.getServer()).setOut(v.getUUID(), GlobalPos.of(level.dimension(), v.blockPosition()));
            return true;
        }
        for (int r = 0; r <= 24; r += 4)
            for (int i = 0; i < (r == 0 ? 1 : 8); i++) {
                int x = (int) Math.floor(t.x + r * Math.cos(i * Math.PI / 4)), z = (int) Math.floor(t.z + r * Math.sin(i * Math.PI / 4));
                level.getChunk(x >> 4, z >> 4);
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                if (level.getFluidState(new BlockPos(x, y - 1, z)).is(FluidTags.WATER) != sea(v) || y <= level.getMinBuildHeight()) continue;
                hold(level, new BlockPos(x, y, z));
                t.x = x + 0.5;
                t.z = z + 0.5;
                v.setDeltaMovement(Vec3.ZERO);
                v.teleportTo(t.x, y, t.z);
                // Until it is loaded there and ticks, tick() keeps the place loaded.
                VehicleSavedData.get(level.getServer()).setOut(v.getUUID(), GlobalPos.of(level.dimension(), v.blockPosition()));
                return true;
            }
        return false;
    }

    // ---- what it does there -----------------------------------------------------------------------------------

    private static void arrive(ServerLevel level, VehicleEntity v, Trip t, Town town) {
        MinecraftServer server = level.getServer();
        t.there = true;
        t.stuck = 0;
        RivalCity c = t.city == null ? null : RivalCityData.get(server).get(t.city).orElse(null);
        if (t.city != null && c == null) {
            goHome(level, v, t);
            return;
        }
        if (c != null) turn(v, c.x() - v.getX(), c.z() - v.getZ());
        if (t.what != Errand.HOME && t.what != Errand.LOOP) level.broadcastEntityEvent(v, VehicleEntity.EVENT_ARRIVED); // those aboard cheer
        String name = v.design().name();
        switch (t.what) {
            case HOME -> {
                VehicleSavedData.get(server).setOut(v.getUUID(), null);
                v.setCrew(CrewOrders.Mode.NONE, null);
                List<net.minecraft.world.entity.Entity> crew = List.copyOf(v.getPassengers());
                v.ejectPassengers();
                crew.forEach(Drivers::recheck);
                tell(server, town, "civ.errands.is_home", name);
            }
            case TRADE -> {
                int n = 0;
                List<Container> hold = List.of(v.hold());
                while (!Dealings.paused(server, c.id(), town.id())) {
                    Optional<String> item = TradeRoutes.pick(server, hold, c.id(), town);
                    if (item.isEmpty() || TradeRoutes.deliver(server, c.id(), town, item.get(), Caravans.extra(v)).isEmpty()) break;
                    TradeRoutes.take(hold, item.get(), TradeRoute.CRATE);
                    n++;
                }
                if (n > 0) CivLessons.carried(server, town.id(), c.name(), n);
                tell(server, town, n == 0 ? "civ.errands.sold_none" : "civ.errands.sold", name, c.name(), n);
                goHome(level, v, t);
            }
            case ROUTE -> {
                Optional<String> no = TradeRoutes.open(server, c, town);
                if (no.isPresent()) tell(server, town, "civ.errands.no_route", name, no.get());
                else tell(server, town, "civ.errands.route_open", name, c.name());
                goHome(level, v, t);
            }
            case GIFT -> {
                if (Dealings.takesGifts(server, c, town) && t.gift >= 0) {
                    int by = Dealings.giftGiven(server, c, town, t.gift);
                    t.gift = -1;
                    tell(server, town, "civ.errands.gift_given", name, c.name(), by);
                }
                goHome(level, v, t);
            }
            case ATTACK -> {}
            case LOOP -> LoadingPosts.came(level, v);
            case HAUL -> {
                WellspringHaul.unload(level, v, town);
                Site s = site(server, t);
                if (s == null || !toWell(level, v, town, s)) {
                    tell(server, town, "civ.errands.well_gone", name);
                    VehicleSavedData.get(server).setOut(v.getUUID(), null);
                    v.setCrew(CrewOrders.Mode.WORK, null);
                }
            }
            default -> {
                if (!t.again) tell(server, town, "civ.errands.there." + t.what.id, name, c == null ? "" : c.name());
            }
        }
    }

    private static void turn(VehicleEntity v, double dx, double dz) {
        float yaw = CrewOrders.yawTowards(dx, dz);
        v.setYRot(yaw);
        v.yBodyRot = yaw;
        v.yHeadRot = yaw;
    }

    /** One second at its post: whether there is still something to do there, and foes to go for. */
    private static void stay(ServerLevel level, VehicleEntity v, Trip t, Town town) {
        MinecraftServer server = level.getServer();
        if (t.what == Errand.LOOP) {
            load(level, v, t, town);
            return;
        }
        String over = switch (t.what) {
            case SWAY -> {
                RivalCity c = RivalCityData.get(server).get(t.city).orElse(null);
                yield c == null || held(server, c, town) || !Preaching.enabled() || Preaching.refusal(server, c, town) != null ? "civ.errands.done_preaching" : null;
            }
            case ATTACK_CITY -> besieged(server, t.city, town) ? null : "civ.errands.siege_over";
            case WELL -> t.site != null && WellspringWorld.stores() ? (WellspringHaul.at(level, v).filter(s -> s.site().id().equals(t.site)).isPresent() ? null : "civ.errands.well_gone")
                    : TownSavedData.get(server).posts(town.id()).stream().anyMatch(p -> p.dim().equals(dim(level))
                    && v.distanceToSqr(p.x() + 0.5, p.y(), p.z() + 0.5) <= ClaimNodes.RIG_RANGE * ClaimNodes.RIG_RANGE) ? null : "civ.errands.well_gone";
            case SWAY_WELL -> {
                Site s = site(server, t);
                yield s == null || WellspringSermons.refusal(server, s, town).isPresent() ? "civ.errands.done_preaching" : null;
            }
            case BUY_WELL, BRIBE_WELL -> pay(level, t, town);
            default -> null;
        };
        if (over != null) {
            tell(server, town, over, v.design().name());
            goHome(level, v, t);
            return;
        }
        WellspringHaul.Spot well = t.what == Errand.WELL && t.site != null ? WellspringHaul.at(level, v).orElse(null) : null;
        if (well != null && WellspringHaul.swaps(server, v, well) && toWell(level, v, town, well.site())) return;
        if (well != null && WellspringHaul.leaves(server, v, well)) {
            double[] at = homeOf(level, v, t);
            if (at != null) {
                Trip home = new Trip(Errand.HAUL, null, at[0], at[1], t.fromX, t.fromZ);
                home.site = t.site;
                start(level, v, home);
                return;
            }
        }
        fight(level, v, t);
    }

    // ---- loading posts ----------------------------------------------------------------------------------------

    /** One second by a loading post: it waits until it is loaded or has nothing more to give, and goes to the other. */
    private static void load(ServerLevel level, VehicleEntity v, Trip t, Town town) {
        MinecraftServer server = level.getServer();
        String name = v.design().name();
        if (!runs(level, town.id(), t.fills, true) || !runs(level, town.id(), t.empties, false)) {
            tell(server, town, "civ.errands.post_gone", name);
            goHome(level, v, t);
            return;
        }
        t.stuck++; // here it counts the seconds it has waited
        if (!LoadingPosts.reaches(level, v, t.post())) {
            if (t.stuck < ErrandRules.STUCK || t.stuck < 3 * ErrandRules.STUCK && RoadDriver.inSight(level, v.position())) return;
            t.stuck = 0;
            if (land(level, v, t)) return;
            tell(server, town, "civ.errands.no_way", name);
            v.setCrew(CrewOrders.Mode.WORK, null);
            return;
        }
        switch (LoadingPosts.waits(level, v)) {
            case NOTHING -> {
                if (t.laden && t.fills != null && Math.sqrt(t.fills.distSqr(t.empties)) >= CivLesson.ROUTE_LONG) CivLessons.carried(server, town, t.empties);
                if (!t.told || t.stuck % ErrandRules.STUCK == 0) loop(level, v, t, !t.laden); // no room by the other: it asks again now and then
            }
            case ROOM -> {
                if (t.told || t.stuck < PostRules.TELLS) return;
                t.told = true;
                tell(server, town, "civ.errands.post_full", name);
            }
            case LOAD -> {}
        }
    }

    private static boolean runs(ServerLevel level, UUID town, @Nullable BlockPos at, boolean fills) {
        return at != null && LoadingPosts.of(level, town, fills).containsKey(at);
    }

    /** Sets out for one of the two posts. Returns false if there is no room for the vehicle by it. */
    private static boolean loop(ServerLevel level, VehicleEntity v, Trip was, boolean laden) {
        Trip t = new Trip(Errand.LOOP, null, 0, 0, was.fromX, was.fromZ);
        t.fills = was.fills;
        t.empties = was.empties;
        t.laden = laden;
        t.driven = was.driven;
        t.paved = was.paved;
        Vec3 at = LoadingPosts.berth(level, v, t.post(), sea(v));
        if (at == null) {
            if (was.told) return false;
            was.told = true;
            Town town = TownSavedData.get(level.getServer()).get(v.town()).orElse(null);
            if (town != null && v.trip() == was) tell(level.getServer(), town, "civ.errands.post_room", v.design().name());
            return false;
        }
        t.x = at.x;
        t.z = at.z;
        start(level, v, t);
        return true;
    }

    /** Has a crew run between two loading posts, first to the one that fills its hold, or, with something aboard, to the other. */
    static Optional<Component> sendBetween(ServerPlayer p, VehicleEntity v, BlockPos fills, BlockPos empties) {
        Optional<Component> no = unfit(p, v);
        if (no.isPresent()) return no;
        ServerLevel level = p.serverLevel();
        if (v.holdSlots() == 0 || !runs(level, v.town(), fills, true) || !runs(level, v.town(), empties, false)) return Optional.of(Notify.text("civ.errands.not_now"));
        if (fills.distSqr(empties) < PostRules.APART * PostRules.APART) return Optional.of(Notify.text("civ.errands.posts_near", (int) PostRules.APART));
        for (BlockPos at : List.of(fills, empties)) {
            no = way(level, v, at);
            if (no.isPresent()) return no;
            if (LoadingPosts.berth(level, v, at, sea(v)) == null) return Optional.of(Notify.text("civ.errands.no_berth"));
        }
        Trip t = new Trip(Errand.LOOP, null, 0, 0, v.getX(), v.getZ());
        t.fills = fills;
        t.empties = empties;
        return loop(level, v, t, !v.hold().isEmpty()) ? Optional.empty() : Optional.of(Notify.text("civ.errands.no_berth"));
    }

    private static Optional<Component> way(ServerLevel level, VehicleEntity v, BlockPos post) {
        if (sea(v)) return Optional.empty(); // whether there is water by it is seen there
        CoastRules.Land land = RivalCities.land(level.getChunkSource().getGenerator(), level.getChunkSource().randomState(), level);
        return v.flies() == null && ErrandRules.seaBetween(land, v.getX(), v.getZ(), post.getX(), post.getZ()) ? Optional.of(Notify.text("civ.errands.sea_between", Notify.text("civ.errands.the_post"))) : Optional.empty();
    }

    private static String key(BlockPos at) {
        return Integer.toString(at.hashCode() & Integer.MAX_VALUE, 36);
    }

    /** The posts a crew can be sent to, the nearest few; {@code before} is what was chosen so far. */
    private static List<CityTalkPayload.Action> posts(ServerPlayer p, VehicleEntity v, String before, boolean fills) {
        List<CityTalkPayload.Action> out = new ArrayList<>();
        LoadingPosts.of(p.serverLevel(), v.town(), fills).entrySet().stream().sorted(Comparator.comparingDouble(e -> e.getKey().distToCenterSqr(v.position())))
                .limit(CityTalkPayload.MAX_ACTIONS - 1).forEach(e -> {
                    double dx = e.getKey().getX() + 0.5 - v.getX(), dz = e.getKey().getZ() + 0.5 - v.getZ();
                    Optional<Component> no = way(p.serverLevel(), v, e.getKey());
                    String side = Notify.text("civ.bore.side." + net.minecraft.core.Direction.getNearest(dx, 0, dz).getSerializedName()).getString();
                    String title = e.getValue().title().getString();
                    out.add(new CityTalkPayload.Action(before + ":" + key(e.getKey()), title.substring(0, Math.min(title.length(), 100)),
                            no.map(Component::getString).orElseGet(() -> words("post_hint", (int) Math.hypot(dx, dz), side)), no.isEmpty()));
                });
        out.add(choice(BACK, "back", Optional.empty()));
        return out;
    }

    @Nullable
    private static BlockPos picked(ServerPlayer p, VehicleEntity v, String key, boolean fills) {
        return LoadingPosts.of(p.serverLevel(), v.town(), fills).keySet().stream().filter(at -> key(at).equals(key)).findFirst().orElse(null);
    }

    /** Asks which post to load at, then which to unload at, then goes. */
    private static void askPosts(ServerPlayer p, VehicleEntity v, LivingEntity speaker, String action, String[] at) {
        if (v.holdSlots() == 0) return;
        if (at.length < 4) {
            boolean fills = at.length == 2;
            List<CityTalkPayload.Action> all = posts(p, v, action, fills);
            talk(p, v, speaker, Notify.text(all.size() == 1 ? fills ? "civ.errands.nowhere.fills" : "civ.errands.nowhere.empties" : fills ? "civ.errands.which_fills" : "civ.errands.which_empties"), List.of(), all);
            return;
        }
        BlockPos from = picked(p, v, at[2], true), to = picked(p, v, at[3], false);
        done(p, v, (from == null || to == null ? Optional.<Component>of(Notify.text("civ.errands.not_now")) : sendBetween(p, v, from, to)).orElseGet(() -> status(p.server, v)));
    }

    // ---- wellsprings ------------------------------------------------------------------------------------------

    @Nullable
    private static Site site(MinecraftServer server, Trip t) {
        return t.site == null ? null : WellspringWorld.Data.get(server).get(t.site).orElse(null);
    }

    private static Deal deal(Errand what) {
        return what == Errand.BUY_WELL ? Deal.BUY : Deal.BRIBE;
    }

    /** One second of handing the money over. Returns what to say when that is over, one way or the other; what is still carried then goes back. */
    @Nullable
    private static String pay(ServerLevel level, Trip t, Town town) {
        MinecraftServer server = level.getServer();
        WellspringWorld.Data d = WellspringWorld.Data.get(server);
        Site s = site(server, t);
        Deal deal = deal(t.what);
        if (s == null || WellspringDeals.refusal(server, s, town, deal).isPresent() || ClaimPosts.plantSpot(level, town, s).isEmpty()) return "civ.errands.no_deal";
        WellspringRules.Claim c = d.claim(s.id(), town.id());
        int sum = c.hands(t.paid);
        c = c.paidOn();
        if (c.paid() >= 100 && !WellspringDeals.take(level, s, town, deal.id)) return "civ.errands.no_deal";
        t.paid -= sum;
        WellspringDeals.paid(server, s, deal, sum);
        if (c.paid() >= 100) return "civ.errands.deal_done";
        d.putClaim(s.id(), town.id(), c);
        return null;
    }

    /** The town's Claim Post on a wellspring, if it holds it. */
    @Nullable
    private static ClaimNodes.Post post(MinecraftServer server, UUID town, Site s) {
        return s.state() != State.TOWN || !s.who().equals(town) ? null
                : TownSavedData.get(server).posts(town).stream().filter(p -> p.id().equals(s.post())).findFirst().orElse(null);
    }

    /** Sends a harvester to one of the town's own wellsprings, to go back and forth from there. */
    private static boolean toWell(ServerLevel level, VehicleEntity v, Town town, Site s) {
        ClaimNodes.Post post = post(level.getServer(), town.id(), s);
        if (post == null) return false;
        toPost(level, v, post, s, true);
        return true;
    }

    private static void toPost(ServerLevel level, VehicleEntity v, ClaimNodes.Post post, @Nullable Site s, boolean again) {
        double dx = v.getX() - post.x(), dz = v.getZ() - post.z(), far = Math.max(1, Math.hypot(dx, dz));
        boolean deep = s != null && WellspringHaul.deep(s);
        Trip t = new Trip(Errand.WELL, null, deep ? s.root().parkX() : post.x() + dx / far * 6, deep ? s.root().parkZ() : post.z() + dz / far * 6, v.getX(), v.getZ());
        t.deep = deep;
        if (s != null) t.site = s.id();
        t.again = again;
        start(level, v, t);
    }

    /** Whether another of the town's vehicles goes back and forth from this wellspring. */
    private static boolean taken(ServerLevel level, VehicleEntity but, UUID site) {
        return !level.getEntities(Vehicles.VEHICLE.get(), v -> v != but && v.trip() != null && site.equals(v.trip().site)
                && (v.trip().what == Errand.WELL || v.trip().what == Errand.HAUL)).isEmpty();
    }

    /** Why this can't be done about a city's wellspring now, apart from the way there. */
    private static Optional<Component> refusal(MinecraftServer server, Errand what, Site s, Town t) {
        return what == Errand.SWAY_WELL ? WellspringSermons.refusal(server, s, t) : WellspringDeals.refusal(server, s, t, deal(what));
    }

    private static Optional<Component> way(ServerLevel level, VehicleEntity v, Site s) {
        if (sea(v)) return Optional.of(Notify.text("civ.errands.well_by_land"));
        CoastRules.Land land = RivalCities.land(level.getChunkSource().getGenerator(), level.getChunkSource().randomState(), level);
        return v.flies() == null && ErrandRules.seaBetween(land, v.getX(), v.getZ(), s.x(), s.z()) ? Optional.of(Notify.text("civ.errands.sea_between", s.kind().displayName)) : Optional.empty();
    }

    /** The price of what a trader is sent for, and that this player can pay it for the town. */
    private static Optional<Component> poor(ServerPlayer p, Errand what, Site s, Town t) {
        if (what == Errand.SWAY_WELL) return Optional.empty();
        if (!Money.spends(p, t.id())) return Optional.of(Notify.text("civ.dealings.rank", t.name()));
        int price = WellspringDeals.price(p.server, s, t, deal(what), false);
        return Money.payer(p, t.id(), price).isEmpty() ? Optional.of(Notify.text("civ.dealings.no_money", Money.text(price))) : Optional.empty();
    }

    /** Sends a crew to a city's wellspring, to preach there, buy it or bribe its guards. The money for it is taken now. */
    public static Optional<Component> sendToWell(ServerPlayer p, VehicleEntity v, Errand what, UUID site) {
        Optional<Component> no = unfit(p, v);
        if (no.isPresent()) return no;
        ServerLevel level = p.serverLevel();
        Town t = TownSavedData.get(p.server).get(v.town()).orElse(null);
        Site s = WellspringWorld.Data.get(p.server).get(site).filter(x -> x.dim().equals(dim(level))).orElse(null);
        if (t == null || s == null || !what.atCityWell() || !what.suits(purpose(v))) return Optional.of(Notify.text("civ.errands.not_now"));
        no = refusal(p.server, what, s, t);
        if (no.isEmpty()) no = way(level, v, s);
        if (no.isEmpty()) no = poor(p, what, s, t);
        if (no.isPresent()) return no;
        int price = what == Errand.SWAY_WELL ? 0 : WellspringDeals.price(p.server, s, t, deal(what), false);
        if (price > 0 && !Money.payForTown(p, t.id(), price, MoneyRules.WELLSPRING)) return Optional.of(Notify.text("civ.dealings.no_money", Money.text(price)));
        double dx = v.getX() - s.x(), dz = v.getZ() - s.z(), far = Math.max(1, Math.hypot(dx, dz));
        double a = Math.atan2(dz, dx) + (Math.floorMod(v.getUUID().hashCode(), 5) - 2) * 0.5;
        Trip trip = new Trip(what, null, s.x() + Math.cos(a) * Math.min(far, 9), s.z() + Math.sin(a) * Math.min(far, 9), v.getX(), v.getZ());
        trip.site = s.id();
        trip.paid = price;
        start(level, v, trip);
        return Optional.empty();
    }

    /** The cities' wellsprings a crew can be sent to for this, the nearest few; those it can't are greyed and say why. */
    private static List<CityTalkPayload.Action> wells(ServerPlayer p, VehicleEntity v, Errand what, Town t) {
        var atlas = RivalCityData.get(p.server).atlas(t.id());
        List<CityTalkPayload.Action> open = new ArrayList<>(), shut = new ArrayList<>();
        WellspringWorld.Data.get(p.server).all().stream().filter(s -> s.state() == State.CITY && s.dim().equals(dim(p.serverLevel())) && atlas.contains(s.who()))
                .sorted(Comparator.comparingDouble(s -> s.distanceTo(v.getBlockX(), v.getBlockZ()))).limit(16).forEach(s -> {
                    RivalCity c = RivalCityData.get(p.server).get(s.who()).orElse(null);
                    if (c == null) return;
                    Optional<Component> no = refusal(p.server, what, s, t);
                    if (no.isEmpty()) no = way(p.serverLevel(), v, s);
                    if (no.isEmpty()) no = poor(p, what, s, t);
                    String label = c.name() + "'s " + s.kind().displayName;
                    if (no.isEmpty() && what != Errand.SWAY_WELL) label += " (" + Money.number(WellspringDeals.price(p.server, s, t, deal(what), false)) + " [money])";
                    Trip there = new Trip(what, null, s.x(), s.z(), 0, 0);
                    String hint = no.map(Component::getString).orElseGet(() -> words("minutes",
                            Math.max(1, (int) Math.ceil(seconds(p.server, v, there, s.distanceTo(v.getBlockX(), v.getBlockZ())) / 60))));
                    (no.isEmpty() ? open : shut).add(new CityTalkPayload.Action(CREW + what.id + ":" + key(s.id()), label, hint, no.isEmpty()));
                });
        open.addAll(shut);
        List<CityTalkPayload.Action> out = new ArrayList<>(open.subList(0, Math.min(open.size(), CityTalkPayload.MAX_ACTIONS - 1)));
        out.add(choice(BACK, "back", Optional.empty()));
        return out;
    }

    /** An aggressive crew with a bolt thrower goes for the nearest foe round its post, and one told to attack for the foe it was shown. */
    private static void fight(ServerLevel level, VehicleEntity v, Trip t) {
        boolean told = t.what == Errand.ATTACK && t.foe != null;
        if (!v.stats().boltThrower() || !v.aggressive() && !told) {
            t.foe = null;
            return;
        }
        LivingEntity by = v.crew().findFirst().orElse(null);
        if (by == null) return;
        Vec3 post = new Vec3(t.x, v.getY(), t.z);
        if (t.foe != null && level.getEntity(t.foe) instanceof LivingEntity e && Sieges.boltFoe(level, v.town(), by, e) && e.distanceToSqr(post) < sq(ErrandRules.LEASH)) return;
        t.foe = null;
        if (!v.aggressive()) return;
        double sees = ErrandRules.CHASE * (1 + v.skill().sight());
        level.getEntitiesOfClass(LivingEntity.class, new AABB(post, post).inflate(sees, 24, sees),
                        e -> e != v && e.distanceToSqr(post) < sq(sees) && Sieges.boltFoe(level, v.town(), by, e))
                .stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(v))).ifPresent(e -> t.foe = e.getUUID());
    }

    private static double sq(double d) {
        return d * d;
    }

    private static String dim(ServerLevel level) {
        return level.dimension().location().toString();
    }

    private static boolean held(MinecraftServer server, RivalCity c, Town t) {
        return RivalCityData.get(server).existing(c.id(), t.id()).map(CityStanding::holds).orElse(false);
    }

    private static boolean besieged(MinecraftServer server, UUID city, Town t) {
        return Sieges.on(server, city).filter(s -> s.town.equals(t.id())).isPresent();
    }

    private static void tell(MinecraftServer server, Town t, String key, Object... args) {
        Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, key, args);
    }

    /** Sets out for home: its Workshop's pad, or for a boat the water it left from. */
    private static boolean goHome(ServerLevel level, VehicleEntity v, @Nullable Trip from) {
        double[] at = homeOf(level, v, from);
        if (at == null) {
            v.setCrew(CrewOrders.Mode.WORK, null);
            return false;
        }
        start(level, v, new Trip(Errand.HOME, null, at[0], at[1], at[0], at[1]));
        return true;
    }

    @Nullable
    private static double[] homeOf(ServerLevel level, VehicleEntity v, @Nullable Trip from) {
        if (sea(v)) return from == null ? null : new double[]{from.fromX, from.fromZ};
        return KnockOuts.home(level.getServer(), v).filter(h -> h.dimension().equals(level.dimension())).map(h -> {
            if (level.getBlockState(h.pos()).is(Vehicles.WORKSHOP.get())) { // on to its pad, or beside that where it is taken
                var pad = Pads.of(level, h.pos());
                var c = Pads.blocked(level, h.pos(), v).isEmpty() ? pad.middle() : Pads.beside(pad, v);
                return new double[]{c.x() + 0.5, c.z() + 0.5};
            }
            double a = Math.floorMod(v.getUUID().hashCode(), 8) * Math.PI / 4;
            return new double[]{h.pos().getX() + 0.5 + Math.cos(a) * 5, h.pos().getZ() + 0.5 + Math.sin(a) * 5};
        }).orElse(null);
    }

    private static void start(ServerLevel level, VehicleEntity v, Trip t) {
        v.setTrip(t);
        t.left = seconds(level.getServer(), v, t, Math.hypot(t.x - v.getX(), t.z - v.getZ()));
        step(level, v);
    }

    /** An errand ends before its time: a gift that never got there, or money for a wellspring, goes to the town's fund. */
    static void dropped(VehicleEntity v, Trip t) {
        if (!(v.level() instanceof ServerLevel level)) return;
        MinecraftServer server = level.getServer();
        VehicleSavedData.get(server).setOut(v.getUUID(), null);
        if (t.paid > 0 && v.town() != null) {
            int back = t.paid;
            t.paid = 0;
            Money.earnFund(server, v.town(), back, MoneyRules.WELLSPRING);
            TownSavedData.get(server).get(v.town()).ifPresent(town -> tell(server, town, "civ.errands.money_back", v.design().name(), Money.text(back)));
        }
        if (t.gift < 0 || t.gift >= CityDealings.gifts().size() || v.town() == null) return;
        int sum = CityDealings.gifts().get(t.gift);
        t.gift = -1;
        Money.earnFund(server, v.town(), sum, MoneyRules.CITY_GIFT);
        TownSavedData.get(server).get(v.town()).ifPresent(town -> tell(server, town, "civ.errands.gift_back", v.design().name(), Money.text(sum)));
    }

    // ---- giving the order -------------------------------------------------------------------------------------

    /** Where a vehicle parks for an errand to a city, or why it can't get there. */
    private static Optional<Component> way(ServerLevel level, VehicleEntity v, Errand what, RivalCity c, double[] to) {
        if (!c.placed() || !c.dim().equals(dim(level))) return Optional.of(Notify.text("civ.errands.other_world", c.name()));
        CoastRules.Land land = RivalCities.land(level.getChunkSource().getGenerator(), level.getChunkSource().randomState(), level);
        int half = c.reach();
        double[] at;
        if (sea(v)) {
            at = ErrandRules.lieBy(land, c.x(), c.z(), half, v.getX(), v.getZ());
            if (at == null) return Optional.of(Notify.text("civ.errands.not_by_sea", c.name()));
        } else {
            at = ErrandRules.parkBy(c.x(), c.z(), half, v.getX(), v.getZ(), v.getUUID().hashCode());
            var line = dev.primordia.core.civ.war.Walls.of(c.ground(), c.size());
            if (what == Errand.ATTACK_CITY && line.keep()) { // stormed at its great gate, whatever comes
                int[] face = line.face(line.gates().getFirst(), ErrandRules.GAP);
                at = new double[]{c.x() + face[0] + 0.5, c.z() + face[1] + 0.5};
            } else if (what == Errand.ATTACK_CITY && v.stats().ram()) {
                SiegeRules.Gate gate = nearestGate(c, half, v);
                at = new double[]{c.x() + gate.dx * (half + ErrandRules.GAP) + 0.5, c.z() + gate.dz * (half + ErrandRules.GAP) + 0.5};
            }
            if (v.flies() == null && ErrandRules.seaBetween(land, v.getX(), v.getZ(), at[0], at[1])) return Optional.of(Notify.text("civ.errands.sea_between", c.name()));
        }
        to[0] = at[0];
        to[1] = at[1];
        return Optional.empty();
    }

    private static SiegeRules.Gate nearestGate(RivalCity c, int half, VehicleEntity v) {
        SiegeRules.Gate best = SiegeRules.Gate.of(c.size()).get(0);
        for (SiegeRules.Gate g : SiegeRules.Gate.of(c.size()))
            if (v.distanceToSqr(c.x() + g.dx * half, v.getY(), c.z() + g.dz * half) < v.distanceToSqr(c.x() + best.dx * half, v.getY(), c.z() + best.dz * half)) best = g;
        return best;
    }

    /** Why a town's vehicle can't be sent to this city for this now, apart from the way there. */
    private static Optional<Component> refusal(MinecraftServer server, VehicleEntity v, Errand what, RivalCity c, Town t) {
        return switch (what) {
            case ATTACK_CITY -> besieged(server, c.id(), t) ? Optional.empty() : Optional.of(Notify.text("civ.errands.no_siege", c.name()));
            case DEFEND -> held(server, c, t) ? Optional.empty() : Optional.of(Notify.text("civ.errands.not_yours", c.name()));
            case SWAY -> {
                if (!Preaching.enabled()) yield Optional.of(Notify.text("civ.errands.no_preaching"));
                String no = held(server, c, t) ? "civ.errands.yours" : Preaching.refusal(server, c, t);
                yield no == null ? Optional.empty() : Optional.of(Notify.text(no, c.name()));
            }
            case TRADE -> !TradeRoutes.isOpen(server, c.id(), t.id()) ? Optional.of(Notify.text("civ.errands.route_first", c.name()))
                    : Dealings.paused(server, c.id(), t.id()) ? Optional.of(Notify.text("civ.dealings.is_stopped", c.name()))
                    : TradeRoutes.pick(server, List.of(v.hold()), c.id(), t).isEmpty() ? Optional.of(Notify.text("civ.errands.no_crate", TradeRoute.CRATE)) : Optional.empty();
            case ROUTE -> TradeRoutes.refusal(server, c, t).map(Component::literal);
            case GIFT -> !Dealings.takesGifts(server, c, t) ? Optional.of(Notify.text("civ.errands.no_gifts", c.name()))
                    : Dealings.hadGift(server, c, t) ? Optional.of(Notify.text("civ.dealings.gave_today", c.name())) : Optional.empty();
            default -> Optional.empty();
        };
    }

    /** Why this crew can't be sent anywhere now. */
    private static Optional<Component> unfit(ServerPlayer p, VehicleEntity v) {
        if (!enabled() || !Vehicles.mayUse(p, v) || v.town() == null || v.knockedOut() || v.refitting()) return Optional.of(Notify.text("civ.errands.not_now"));
        if (v.aloft() && !Flier.crewed(v)) return Optional.of(Notify.text("civ.vehicles.land_first"));
        if (v.driver() == null || v.driver() instanceof ServerPlayer) return Optional.of(Notify.text("civ.errands.no_crew"));
        if (!VehicleRules.canDrive(v.design(), dev.primordia.neoforge.form.Movement.drawnHeight(v.driver()))) return Optional.of(Notify.text("civ.errands.too_heavy"));
        return Optional.empty();
    }

    /**
     * Sends a crew to a city. {@code gift} is the size of the gift to take, for {@link Errand#GIFT}: it comes from the player's
     * purse now. Returns why not, if it can't go.
     */
    public static Optional<Component> send(ServerPlayer p, VehicleEntity v, Errand what, UUID city, int gift) {
        Optional<Component> no = unfit(p, v);
        if (no.isPresent()) return no;
        ServerLevel level = p.serverLevel();
        Town t = TownSavedData.get(p.server).get(v.town()).orElse(null);
        RivalCity c = RivalCityData.get(p.server).get(city).orElse(null);
        if (t == null || c == null || !what.toCity || !what.suits(purpose(v)) || !RivalCityData.get(p.server).atlas(t.id()).contains(city)) return Optional.of(Notify.text("civ.errands.not_now"));
        no = refusal(p.server, v, what, c, t);
        double[] to = new double[2];
        if (no.isEmpty()) no = way(level, v, what, c, to);
        if (no.isPresent()) return no;
        if (what == Errand.GIFT && !Dealings.payGift(p, c, t, gift)) return Optional.of(Notify.text("civ.errands.no_gift"));
        Trip trip = new Trip(what, city, to[0], to[1], v.getX(), v.getZ());
        if (what == Errand.GIFT) trip.gift = gift;
        start(level, v, trip);
        return Optional.empty();
    }

    /** Sends a crew home. */
    public static Optional<Component> sendHome(ServerPlayer p, VehicleEntity v) {
        Optional<Component> no = unfit(p, v);
        if (no.isPresent()) return no;
        if (homeOf(p.serverLevel(), v, v.trip()) == null) return Optional.of(Notify.text("civ.errands.no_home"));
        goHome(p.serverLevel(), v, v.trip());
        return Optional.empty();
    }

    /** Sends a tap rig to the nearest of the town's Claim Posts that has none. */
    public static Optional<Component> sendToWell(ServerPlayer p, VehicleEntity v) {
        Optional<Component> no = unfit(p, v);
        if (no.isPresent()) return no;
        ServerLevel level = p.serverLevel();
        List<ClaimNodes.Post> posts = TownSavedData.get(p.server).posts(v.town());
        var tapped = Vehicles.tapped(p.server, v.town(), posts);
        java.util.function.Function<ClaimNodes.Post, Site> well = x -> WellspringWorld.stores() ? WellspringWorld.at(p.server, x.dim(), x.x(), x.z()).filter(s -> x.id().equals(s.post())).orElse(null) : null;
        // A crew can't work a cave that no member of the town has parked in yet.
        java.util.function.Predicate<ClaimNodes.Post> shut = x -> well.apply(x) != null && well.apply(x).fromCave() && !well.apply(x).root().parked();
        // A wellspring gives nothing until someone fetches it, so those come first.
        Optional<ClaimNodes.Post> post = posts.stream().filter(x -> x.dim().equals(dim(level)) && !shut.test(x) && (well.apply(x) == null ? !tapped.test(x) : !sea(v) && !taken(level, v, well.apply(x).id())))
                .min(Comparator.<ClaimNodes.Post>comparingInt(x -> well.apply(x) == null ? 1 : 0).thenComparingDouble(x -> v.distanceToSqr(x.x(), x.y(), x.z())));
        if (post.isEmpty()) return Optional.of(Notify.text(posts.stream().anyMatch(shut) ? "civ.errands.no_cave_way" : "civ.errands.no_well"));
        toPost(level, v, post.get(), well.apply(post.get()), false);
        return Optional.empty();
    }

    /** Sends a crew to a place, or at a foe there, in sight of whoever shows it. */
    static Optional<Component> sendTo(ServerPlayer p, VehicleEntity v, double x, double z, @Nullable LivingEntity foe) {
        Optional<Component> no = unfit(p, v);
        if (no.isPresent()) return no;
        if (foe != null) {
            if (!v.stats().boltThrower()) return Optional.of(Notify.text("civ.errands.no_bolts"));
            if (!Sieges.boltFoe(p.serverLevel(), v.town(), v.driver(), foe)) return Optional.of(Notify.text("civ.errands.no_foe"));
        }
        Trip t = new Trip(foe == null ? Errand.MOVE : Errand.ATTACK, null, foe == null ? x : v.getX(), foe == null ? z : v.getZ(), v.getX(), v.getZ());
        start(p.serverLevel(), v, t);
        if (foe != null && v.trip() == t) t.foe = foe.getUUID();
        return Optional.empty();
    }

    /** A whistle used while a crew waits to be shown where to go: at a foe, or at the ground. Returns whether one was waiting. */
    public static boolean pointed(ServerPlayer p, @Nullable LivingEntity at) {
        UUID id = pointing.get().remove(p.getUUID());
        if (id == null || !(p.serverLevel().getEntity(id) instanceof VehicleEntity v)) return false;
        if (at == v) return false; // its own crew again: ask it anew
        Vec3 eye = p.getEyePosition(), look = p.getViewVector(1).scale(POINT);
        var ground = p.level().clip(new ClipContext(eye, eye.add(look), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, p));
        LivingEntity foe = at != null && v.stats().boltThrower() && v.driver() != null && Sieges.boltFoe(p.serverLevel(), v.town(), v.driver(), at) ? at : null;
        if (foe == null) {
            double reach = ground.getType() == HitResult.Type.MISS ? POINT : ground.getLocation().distanceTo(eye);
            var hit = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(p, eye, eye.add(p.getViewVector(1).scale(reach)),
                    p.getBoundingBox().expandTowards(look).inflate(1), e -> e instanceof LivingEntity l && l.isAlive() && e != v && !e.isSpectator()
                            && v.stats().boltThrower() && v.driver() != null && Sieges.boltFoe(p.serverLevel(), v.town(), v.driver(), l), reach * reach);
            if (hit != null) foe = (LivingEntity) hit.getEntity();
            else if (ground.getType() == HitResult.Type.MISS) {
                Notify.bar(p, Notify.Tone.NOTE, "civ.errands.too_far", (int) POINT);
                return true;
            }
        }
        Optional<Component> no = sendTo(p, v, ground.getLocation().x, ground.getLocation().z, foe);
        if (no.isPresent()) Notify.bar(p, no.get());
        else said(p, v, Notify.text(foe == null ? "civ.errands.out.move" : "civ.errands.out.attack", v.design().name(), ""));
        return true;
    }

    private static void said(ServerPlayer p, VehicleEntity v, Component line) {
        Notify.bar(p, line);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.CREW_ORDER.get(), SoundSource.PLAYERS, 0.8f, 1.2f);
    }

    // ---- asking the crew --------------------------------------------------------------------------------------

    private static final String CREW = "crew:", BACK = CREW + "back", FOLLOW = CREW + "follow", PARK = CREW + "park", DOWN = CREW + "down", SEATS = CREW + "seats", MORE = CREW + "more", SHOW = CREW + "show", STANCE = CREW + "stance";

    private static String words(String key, Object... args) {
        return Notify.text("civ.errands." + key, args).getString();
    }

    static CityTalkPayload.Action choice(String id, String key, Optional<Component> no) {
        return new CityTalkPayload.Action(id, words("ask." + key), no.map(Component::getString).orElseGet(() -> words("ask." + key + ".hint")), no.isEmpty());
    }

    /** Asks the crew aboard what they should do. */
    static void open(ServerPlayer p, VehicleEntity v) {
        open(p, v, false);
    }

    /** @param more the orders that had no room on the first page */
    private static void open(ServerPlayer p, VehicleEntity v, boolean more) {
        LivingEntity speaker = v.crew().filter(e -> e instanceof CreatureEntity).findFirst().orElse(null);
        if (speaker == null) return;
        pointing.get().remove(p.getUUID());
        FrameStats.Purpose is = purpose(v);
        Optional<Component> no = unfit(p, v);
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        acts.add(choice(FOLLOW, "follow", Optional.empty()));
        acts.add(choice(PARK, "park", Optional.empty()));
        acts.add(choice(SHOW, "show", no));
        for (Errand e : Errand.values())
            if (e.suits(is) && (e.toCity || e == Errand.WELL || e == Errand.LOOP && v.holdSlots() > 0 || e.atCityWell() && WellspringWorld.stores())) acts.add(choice(CREW + e.id, e.id, no));
        if (v.stats().boltThrower()) acts.add(choice(STANCE, v.aggressive() ? "hold" : "chase", Optional.empty()));
        acts.add(choice(CREW + Errand.HOME.id, Errand.HOME.id, no));
        acts.add(choice(SEATS, "seats", Optional.empty()));
        List<Component> notes = new ArrayList<>();
        Drivers.now(v).ifPresent(notes::add);
        notes.add(status(p.server, v));
        if (v.stats().boltThrower()) notes.add(Notify.text(v.aggressive() ? "civ.errands.is_aggressive" : "civ.errands.is_defensive"));
        int room = CityTalkPayload.MAX_ACTIONS - 1;
        if (acts.size() > room + 1) {
            acts = new ArrayList<>(more ? acts.subList(room, acts.size()) : acts.subList(0, room));
            acts.add(more ? choice(BACK, "back", Optional.empty()) : choice(MORE, "more", Optional.empty()));
        }
        talk(p, v, speaker, Notify.text("civ.errands.where_to"), notes, acts);
    }

    private static void talk(ServerPlayer p, VehicleEntity v, LivingEntity speaker, Component said, List<Component> notes, List<CityTalkPayload.Action> acts) {
        dev.primordia.neoforge.network.Net.send(p, new CityTalkPayload(speaker.getId(), "", Notify.text("civ.errands.title", v.design().name()), said, notes, acts));
    }

    /** What a crew is doing now, and how long it still has to go. */
    static Component status(MinecraftServer server, VehicleEntity v) {
        Trip t = v.trip();
        if (t == null) return Notify.text(v.crewMode() == CrewOrders.Mode.FOLLOW ? "civ.errands.now.follow" : "civ.errands.now.park");
        String city = t.city == null ? "" : RivalCityData.get(server).get(t.city).map(RivalCity::name).orElse("");
        return t.there ? Notify.text("civ.errands.there." + t.what.id, v.design().name(), city)
                : Notify.text("civ.errands.now.out", Notify.text("civ.errands.out." + t.what.id, v.design().name(), city), Math.max(1, (int) Math.ceil(t.left / 60)));
    }

    /** The cities a crew can be sent to for this, the nearest few; those it can't are greyed and say why. */
    private static List<CityTalkPayload.Action> cities(ServerPlayer p, VehicleEntity v, Errand what, Town t) {
        RivalCityData data = RivalCityData.get(p.server);
        List<CityTalkPayload.Action> open = new ArrayList<>(), shut = new ArrayList<>();
        data.atlas(t.id()).stream().map(id -> data.get(id).orElse(null)).filter(c -> c != null && c.placed() && c.dim().equals(dim(p.serverLevel())))
                .filter(c -> switch (what) {
                    case DEFEND -> held(p.server, c, t);
                    case ATTACK_CITY -> besieged(p.server, c.id(), t);
                    case SWAY, GIFT -> !held(p.server, c, t);
                    default -> true;
                })
                .sorted(Comparator.comparingDouble(c -> v.distanceToSqr(c.x(), v.getY(), c.z()))).limit(16)
                .forEach(c -> {
                    Optional<Component> no = refusal(p.server, v, what, c, t);
                    double[] to = new double[2];
                    if (no.isEmpty() && open.size() < CityTalkPayload.MAX_ACTIONS) no = way(p.serverLevel(), v, what, c, to);
                    Trip there = new Trip(what, c.id(), to[0], to[1], 0, 0);
                    String hint = no.map(Component::getString).orElseGet(() -> words("minutes",
                            Math.max(1, (int) Math.ceil(seconds(p.server, v, there, Math.hypot(to[0] - v.getX(), to[1] - v.getZ())) / 60))));
                    (no.isEmpty() ? open : shut).add(new CityTalkPayload.Action(CREW + what.id + ":" + key(c), c.name(), hint, no.isEmpty()));
                });
        open.addAll(shut);
        List<CityTalkPayload.Action> out = new ArrayList<>(open.subList(0, Math.min(open.size(), CityTalkPayload.MAX_ACTIONS - 1)));
        out.add(choice(BACK, "back", Optional.empty()));
        return out;
    }

    /** Enough of a city's id to tell it from the others in the short id of a button. */
    private static String key(RivalCity c) {
        return key(c.id());
    }

    private static String key(UUID id) {
        return id.toString().substring(0, 13);
    }

    /** A button on the crew's screen. Returns whether it was one. */
    public static boolean act(ServerPlayer p, net.minecraft.world.entity.Entity speaker, String action) {
        if (!action.startsWith(CREW)) return false;
        if (Drivers.act(p, speaker, action)) return true;
        if (!(speaker.getVehicle() instanceof VehicleEntity v) || !enabled() || !Vehicles.mayUse(p, v) || v.driver() instanceof ServerPlayer) return true;
        Town t = v.town() == null ? null : TownSavedData.get(p.server).get(v.town()).orElse(null);
        switch (action) {
            case BACK -> open(p, v);
            case MORE -> open(p, v, true);
            case SEATS -> talk(p, v, (LivingEntity) speaker, Notify.text("civ.drivers.crew"), Drivers.now(v).stream().toList(), List.of(choice(CREW + "who", "who", Optional.empty()),
                    choice(CREW + "guards", "guards", v.getPassengers().size() < v.stats().seats() ? Optional.empty() : Optional.of(Notify.text("civ.vehicle_entity.no_free_seat"))),
                    choice(DOWN, "down", Optional.empty()), choice(BACK, "back", Optional.empty())));
            case FOLLOW -> { v.setCrew(CrewOrders.Mode.FOLLOW, p.getUUID()); done(p, v, Notify.text("civ.errands.now.follow")); }
            case PARK -> { park(p.serverLevel(), v); done(p, v, Notify.text("civ.errands.now.park")); }
            case DOWN -> Vehicles.order(p, v, CrewOrders.Mode.NONE);
            case STANCE -> {
                v.setAggressive(!v.aggressive());
                if (v.crewMode() == CrewOrders.Mode.WORK) park(p.serverLevel(), v); // where it stands is its post
                open(p, v);
            }
            case SHOW -> {
                if (unfit(p, v).isPresent()) return true;
                pointing.get().put(p.getUUID(), v.getUUID());
                done(p, v, Notify.text("civ.errands.show_me", (int) POINT));
            }
            default -> {
                String[] at = action.split(":");
                Errand what = Errand.byId(at[1]).orElse(null);
                if (what == null || t == null || !what.ordered() || !what.suits(purpose(v))) return true;
                if (what.atCityWell()) {
                    if (at.length == 2) {
                        List<CityTalkPayload.Action> all = wells(p, v, what, t);
                        talk(p, v, (LivingEntity) speaker, Notify.text(all.size() == 1 ? "civ.errands.nowhere.wells" : "civ.errands.which_well"), List.of(), all);
                        return true;
                    }
                    WellspringWorld.Data.get(p.server).all().stream().filter(s -> key(s.id()).equals(at[2])).findFirst()
                            .ifPresent(s -> done(p, v, sendToWell(p, v, what, s.id()).orElseGet(() -> status(p.server, v))));
                    return true;
                }
                if (what == Errand.LOOP) {
                    askPosts(p, v, (LivingEntity) speaker, action, at);
                    return true;
                }
                if (!what.toCity) {
                    Optional<Component> no = what == Errand.HOME ? sendHome(p, v) : what == Errand.WELL ? sendToWell(p, v) : Optional.of(Notify.text("civ.errands.not_now"));
                    done(p, v, no.orElseGet(() -> status(p.server, v)));
                    return true;
                }
                if (at.length == 2) {
                    List<CityTalkPayload.Action> all = cities(p, v, what, t);
                    talk(p, v, (LivingEntity) speaker, Notify.text(all.size() == 1 ? "civ.errands.nowhere." + what.id : "civ.errands.which_city"), List.of(), all);
                    return true;
                }
                RivalCity c = RivalCityData.get(p.server).atlas(t.id()).stream().map(id -> RivalCityData.get(p.server).get(id).orElse(null))
                        .filter(x -> x != null && key(x).equals(at[2])).findFirst().orElse(null);
                if (c == null) return true;
                if (what == Errand.GIFT && at.length == 3) {
                    List<CityTalkPayload.Action> sizes = new ArrayList<>();
                    for (int i = 0; i < CityDealings.gifts().size(); i++) {
                        int sum = CityDealings.gifts().get(i);
                        boolean can = Money.balance(p) >= sum;
                        sizes.add(new CityTalkPayload.Action(action + ":" + i, Money.number(sum) + " [money]", words(can ? "gift_hint" : "gift_poor"), can));
                    }
                    sizes.add(choice(BACK, "back", Optional.empty()));
                    talk(p, v, (LivingEntity) speaker, Notify.text("civ.errands.which_gift", c.name()), List.of(Notify.text("civ.errands.gift_note")), sizes);
                    return true;
                }
                int gift = at.length == 4 && at[3].length() == 1 ? at[3].charAt(0) - '0' : -1;
                done(p, v, send(p, v, what, c.id(), gift).orElseGet(() -> status(p.server, v)));
            }
        }
        return true;
    }

    /** Parks to work the vehicle: an aggressive crew with a bolt thrower keeps this as its post. */
    private static void park(ServerLevel level, VehicleEntity v) {
        if (v.stats().boltThrower() && v.aggressive() && v.town() != null) {
            Trip t = new Trip(Errand.MOVE, null, v.getX(), v.getZ(), v.getX(), v.getZ());
            t.there = true;
            v.setTrip(t);
        } else v.setCrew(CrewOrders.Mode.WORK, null);
    }

    /** The crew answers, with nothing more to choose but going back. */
    private static void done(ServerPlayer p, VehicleEntity v, Component said) {
        LivingEntity speaker = v.crew().filter(e -> e instanceof CreatureEntity).findFirst().orElse(null);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.CREW_ORDER.get(), SoundSource.PLAYERS, 0.8f, 1.2f);
        if (speaker == null) Notify.bar(p, said);
        else talk(p, v, speaker, said, List.of(), List.of(choice(BACK, "back", Optional.empty())));
    }

    // ---- for tests ---------------------------------------------------------------------------------------------

    /** Has a vehicle's next second go by; {@code hurry} takes the rest of its way out of sight. */
    public static void forTestsStep(ServerLevel level, VehicleEntity v, boolean hurry) {
        if (hurry && v.trip() != null && !v.trip().there) {
            v.trip().left = 0;
            v.trip().held = RoadDriver.SEEN_AFTER; // in the test's own sight or not
            v.trip().stuck = ErrandRules.STUCK + 1;
        }
        step(level, v);
    }

    /** Sends a crew to a place, as the whistle does. */
    public static Optional<Component> forTestsTo(ServerPlayer p, VehicleEntity v, double x, double z) {
        return sendTo(p, v, x, z, null);
    }

    /** Has a crew run between two loading posts, as the whistle's screen does. */
    public static Optional<Component> forTestsBetween(ServerPlayer p, VehicleEntity v, BlockPos fills, BlockPos empties) {
        return sendBetween(p, v, fills, empties);
    }

    /** What a crew is sent for and whether it is there, as "sway there" or "home"; empty if it isn't sent anywhere. */
    public static String forTestsAt(VehicleEntity v) {
        return v.trip() == null ? "" : v.trip().what.id + (v.trip().there ? " there" : "");
    }

    public static boolean forTestsChasing(VehicleEntity v) {
        return v.trip() != null && v.trip().foe != null;
    }
}
