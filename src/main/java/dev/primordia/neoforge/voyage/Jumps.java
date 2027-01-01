package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.PlanetRules;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The galaxy map and the jump (space-stage-plan.md section 6): climb to the clouds, the map opens, pick a planet or
 * home, and the ship and everyone aboard arrive above a landing zone there. The record is saved, the riders move, and
 * a new body is made at the other end. Landing on a planet sets your Landing Beacon below.
 */
public final class Jumps {
    private Jumps() {}

    /** Riders waiting to sit back down after a jump, a few ticks once both have arrived. */
    record Remount(UUID ship, UUID rider, ResourceKey<net.minecraft.world.level.Level> dim, int seat, long at) {}

    private static final dev.primordia.neoforge.util.ServerScoped<List<Remount>> remounts = dev.primordia.neoforge.util.ServerScoped.of(ArrayList::new); // memory-only: riders being seated again, a few ticks
    /** Pilots who have seen the chart this climb, so it doesn't open again until they dip below the clouds. */
    private static final dev.primordia.neoforge.util.ServerScoped<Set<UUID>> shown = dev.primordia.neoforge.util.ServerScoped.perPlayer(HashSet::new); // memory-only: the chart opened once this climb

    static void register() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppingEvent e) -> {
            remounts.get().clear();
            shown.get().clear();
        });
    }

    /** How long a rider is waited for, in ticks. The first landing on a planet makes its ground, which can take a few seconds. */
    private static final int SEAT_WITHIN = 200;

    /** Holds an arrival loaded until the riders have caught up with their ship. */
    static final net.minecraft.server.level.TicketType<net.minecraft.world.level.ChunkPos> ARRIVAL =
            net.minecraft.server.level.TicketType.create("primordia_arrival", java.util.Comparator.comparingLong(net.minecraft.world.level.ChunkPos::toLong), SEAT_WITHIN + 20);

    /** The ship this player pilots, if they are at its helm. */
    public static Optional<ShipEntity> piloting(ServerPlayer p) {
        return p.getVehicle() instanceof ShipEntity s && s.getControllingPassenger() == p ? Optional.of(s) : Optional.empty();
    }

    /**
     * Once a second for a ship: its pilot reaching the clouds opens the chart, once a climb. Where ships fly on up into
     * the Deep it tells them instead how much higher that is.
     */
    static void shipSecond(ShipEntity ship) {
        if (!(ship.getControllingPassenger() instanceof ServerPlayer p) || Deep.on() && !Deep.leaves(ship.level())) return;
        if (ship.getY() >= PlanetRules.CHART_ALTITUDE) {
            if (!shown.get().add(p.getUUID())) return;
            if (Deep.on()) Notify.bar(p, Notify.Tone.NEWS, "voyage.ship.keep_climbing", dev.primordia.core.galaxy.DeepRules.LEAVE,
                    net.minecraft.network.chat.Component.keybind("key.primordia.galaxy_map"));
            else openChart(p);
        } else if (ship.getY() < PlanetRules.CHART_ALTITUDE - 20) {
            shown.get().remove(p.getUUID());
            Galaxies.leaveOrbit(p);
        }
    }

    /**
     * Sends the chart to a pilot, wherever they are if ships fly in space, else only above the clouds: their fuel, 
     * drive, where they are, and how each planet's hazards meet their body.
     */
    public static void openChart(ServerPlayer p) {
        Optional<ShipEntity> ship = piloting(p);
        if (ship.isEmpty() && p.getVehicle() instanceof ShipEntity) Notify.bar(p, Notify.Tone.NOTE, "voyage.ship.not_at_helm");
        if (ship.isEmpty() || !Deep.on() && ship.get().getY() < PlanetRules.CHART_ALTITUDE - 16) return;
        Net.send(p, new VoyagePayloads.Chart(chart(p, ship.get())));
        Landings.scanFor(p);
    }

    /** Whether a pilot has had this climb's chart, or been told to keep climbing. */
    public static boolean forTestsShown(ServerPlayer p) {
        return shown.get().contains(p.getUUID());
    }

    public static CompoundTag chart(ServerPlayer p, ShipEntity ship) {
        CompoundTag t = new CompoundTag();
        ShipRecord r = Voyage.flown(p).orElseGet(() -> ShipRecord.fresh(p.getUUID(), ship.design()));
        t.putInt("Fuel", r.fuel());
        t.putInt("Tank", r.stats().tank());
        t.putInt("Drive", drive(p));
        t.putInt("Reach", reach(p));
        t.putString("Design", r.design().encode()); // the map shows your own ship
        t.putString("Here", Deep.is(ship.level()) ? "deep" : Planets.entryAt(ship.level()).map(Map.Entry::getKey).orElse(PlanetRules.HOME));
        t.putBoolean("KilnLit", PlanetLife.kilnLit(p)); // for the pilot's town: the Gloam's stars are free to it
        t.putBoolean("KilnBurns", PlanetLife.kilnBurns(p.server));
        t.putString("KilnLitBy", Kiln.litBy(p.server).orElse(""));
        CompoundTag cover = new CompoundTag();
        for (var e : Planets.all().entrySet()) cover.putDouble(e.getKey(), Planets.cover(p, e.getValue()));
        t.put("Cover", cover);
        CompoundTag lacks = new CompoundTag();
        for (var e : Planets.all().entrySet()) Planets.lacks(p, e.getValue()).ifPresent(h -> lacks.putString(e.getKey(), h.id));
        t.put("Lacks", lacks);
        t.put("Empires", Empires.chart(p));
        t.put("Galaxy", Galaxies.chart(p));
        t.put("Scan", Landings.scan(p));
        t.put("Waters", Climates.waters(p.server));
        t.put("Hunts", Hunts.chart(p));
        t.put("Pins", Pins.all(p));
        t.put("Grounds", dev.primordia.neoforge.voyage.space.Globes.grounds(p, Galaxies.at(p)));
        t.put("Crew", Crews.chart(p));
        t.put("Alarms", ColonyThreats.chart(p));
        t.put("Nation", NationMap.chart(p));
        t.put("Crossing", CrossingBoard.chart(p, ship, r, t.getBoolean("KilnLit")));
        return t;
    }

    /** What the star map says of those a player knows: their teammates, and colonies under threat. */
    public static CompoundTag forTestsChart(ServerPlayer p) {
        CompoundTag t = new CompoundTag();
        t.put("Crew", Crews.chart(p));
        t.put("Alarms", ColonyThreats.chart(p));
        return t;
    }

    /** The outermost ring this pilot's ship reaches: its fitted drive's. Far and Deep drives are found on planets, then fitted at the pad. */
    public static int drive(ServerPlayer p) {
        return Voyage.flown(p).map(r -> r.stats().ring()).orElse(1);
    }

    /** How far this pilot's ship hops: its drive's range, less if it is heavy. */
    public static int reach(ServerPlayer p) {
        return Voyage.flown(p).map(r -> r.stats().reach()).orElse((int) dev.primordia.core.galaxy.DriveRange.of(1));
    }

    /** The jump, server side: checks everything again, then moves the ship and its riders. */
    public static boolean jump(ServerPlayer p, String target) {
        Optional<Integer> star = Galaxies.starTarget(target);
        return star.isPresent() ? Galaxies.hop(p, star.get()) : jump(p, target, false);
    }

    /**
     * A jump. Through a Fold ({@code viaFold}) the drive's reach, the height and the fuel don't matter: the fold throws
     * the ship, free, wherever it leads.
     */
    public static boolean jump(ServerPlayer p, String target, boolean viaFold) {
        return jump(p, target, viaFold, null);
    }

    /** As above, arriving over a place of the planet's instead of its landing zone, unless that is null. */
    static boolean jump(ServerPlayer p, String target, boolean viaFold, @javax.annotation.Nullable BlockPos over) {
        Optional<ShipEntity> found = piloting(p);
        // From the Deep home is always open: there is no altitude there to ask for.
        if (PlanetRules.HOME.equals(target) && found.isPresent() && Deep.is(p.level())) return Deep.homeward(p, found.get());
        Voyage.Data d = Voyage.Data.get(p.server);
        Optional<ShipRecord> rec = Voyage.flown(p);
        Planet planet = PlanetRules.HOME.equals(target) ? null : Planets.get(target).or(() -> Landings.planet(p.server, target)).orElse(null);
        String homeDim = homeDim(p);
        // The Kiln is never one jump away: the ship must be at a star the last hop starts from. Said before what the hop would cost.
        boolean kilnFar = planet != null && planet.ring() == 0 && !viaFold && !Galaxies.reaches(p, Galaxies.at(p), planet);
        int cost = planet == null ? 0 : kilnFar ? (drive(p) < dev.primordia.core.galaxy.CoreSpace.HEART_DRIVE ? 1 : 0) : Galaxies.planetCost(p, target, planet);
        Optional<PlanetRules.JumpRefusal> refusal = PlanetRules.jumpRefusal(found.isPresent() && rec.isPresent(), found.map(Entity::getY).orElse(0.0), target, planet,
                found.map(s -> Planets.dim(s.level())).orElse(""), homeDim, drive(p), reach(p), rec.map(ShipRecord::fuel).orElse(0), cost);
        if (viaFold && found.isPresent() && rec.isPresent() && planet != null && planet.reachable()) refusal = Optional.empty();
        // The sky the ship is really in, picked from orbit of another star: back down, for nothing.
        if (refusal.filter(PlanetRules.JumpRefusal.ALREADY_THERE::equals).isPresent() && Galaxies.leaveOrbit(p)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.hop.back");
            return true;
        }
        if (refusal.isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.jump." + refusal.get().name().toLowerCase(java.util.Locale.ROOT));
            return false;
        }
        // A generated planet: its star must be in reach, and the server must have room for it. The pilot stays on the map if not.
        Optional<dev.primordia.core.galaxy.PlanetId> made = planet == null ? Optional.empty() : dev.primordia.core.galaxy.PlanetId.ofDimension(planet.dimension());
        Optional<String> not = made.isEmpty() || viaFold ? Optional.empty() : Landings.refusal(p, target);
        if (kilnFar) not = Optional.of("voyage.jump.kiln_far");
        if (not.isEmpty() && made.isPresent()) not = Optional.of(Landings.open(p.server, made.get()).refusal()).filter(s -> !s.isEmpty());
        if (not.isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, not.get());
            openChart(p);
            return false;
        }
        ShipEntity ship = found.get();
        ServerLevel to = level(p.server, planet == null ? homeDim : planet.dimension());
        if (to == null) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.jump.closed");
            return false;
        }
        // Where: over the home pad, or over the planet's first landing zone.
        BlockPos ground;
        boolean atOutpost = false;
        if (planet == null) {
            BlockPos pad = homePad(p).map(Voyage.Site::pos).orElse(to.getSharedSpawnPos());
            ground = pad;
        } else {
            // A town with an outpost here arrives over it (the colony is its fast travel point); others over the landing zone.
            Optional<BlockPos> outpost = over != null ? Optional.empty() : Outposts.padOf(p, to);
            if (outpost.isPresent()) {
                ground = outpost.get();
                atOutpost = true;
            } else {
                List<Integer> zone = over != null ? List.of(over.getX(), over.getZ()) : planet.zones().isEmpty() ? List.of(0, 0) : planet.zones().get(0);
                to.getChunk(zone.get(0) >> 4, zone.get(1) >> 4); // generate it now
                ground = to.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(zone.get(0), 0, zone.get(1)));
                if (ground.getY() <= to.getMinBuildHeight() + 1) ground = new BlockPos(zone.get(0), 64, zone.get(1));
            }
        }
        double y = Math.min(ground.getY() + PlanetRules.ARRIVE_ABOVE, to.getMaxBuildHeight() - 16);
        Vec3 at = new Vec3(ground.getX() + 0.5, y, ground.getZ() + 0.5);

        List<Entity> riders = new ArrayList<>(ship.getPassengers());
        if (carry(p, ship, to, at, ship.getYRot(), Float.NaN, viaFold ? 0 : cost).isEmpty()) return false;
        if (planet != null) landed(p, riders, to, target, planet, ground, atOutpost);
        Galaxies.leaveOrbit(p);
        shown.get().remove(p.getUUID());
        arrived(p, to, at, planet);
        if (planet != null) Voids.landed(p, to, target, planet, ground);
        return true;
    }

    /**
     * Moves a ship to another place or world with everyone and everything aboard: pays, saves the record, makes a new
     * body there, moves the riders, and seats them again in a moment.
     *
     * @param pilot who is told if it can't be done, or null
     * @param pitch where the riders look when they arrive, or NaN to leave that as it is
     * @param cost  fuel to take
     * @return the new body, or empty if none could be made or the ship is docked (then nothing has changed)
     */
    public static Optional<ShipEntity> carry(@javax.annotation.Nullable ServerPlayer pilot, ShipEntity ship, ServerLevel to, Vec3 at, float yaw, float pitch, int cost) {
        if (ship.docked() != 0) {
            if (pilot != null) Notify.bar(pilot, Notify.Tone.NOTE, "voyage.dock.undock_first");
            return Optional.empty();
        }
        Voyage.Data d = Voyage.Data.get(ship.getServer());
        Optional<ShipRecord> rec = ShipTools.record(ship); // the owner's, whoever flies it
        ShipEntity fresh = rec.isEmpty() ? null : Voyage.SHIP.get().create(to);
        if (fresh == null) return Optional.empty();
        List<Entity> riders = new ArrayList<>(ship.getPassengers());
        List<Integer> seats = new ArrayList<>();
        for (Entity e : riders) seats.add(ship.seatOf(e));
        ShipRecord r = rec.get().withFuel(rec.get().fuel() - cost).withBody(fresh.getUUID());
        fresh.setUp(r.design(), r.owner(), r.generation());
        fresh.hurtLike(ship);
        fresh.sharePower(ship.power());
        for (int i = 0; i < ship.bay().getContainerSize(); i++) fresh.bay().setItem(i, ship.bay().removeItemNoUpdate(i));
        fresh.moveTo(at.x, at.y, at.z, yaw, 0);
        ship.ejectPassengers();
        ship.discard();
        d.putShip(r);
        // Keep the arrival loaded while everyone catches up, so the new body is there to sit in.
        hold(to, BlockPos.containing(at));
        to.addFreshEntity(fresh);
        for (int i = 0; i < riders.size(); i++) {
            Entity e = riders.get(i);
            Entity moved;
            if (e instanceof ServerPlayer sp) {
                sp.teleportTo(to, at.x, at.y + 0.5, at.z, yaw, Float.isNaN(pitch) ? sp.getXRot() : pitch);
                sp.resetFallDistance();
                moved = sp;
            } else {
                moved = e.changeDimension(new DimensionTransition(to, at.add(0, 0.5, 0), Vec3.ZERO, yaw, 0, DimensionTransition.DO_NOTHING));
            }
            if (moved != null) seatSoon(moved, fresh.getUUID(), to, seats.get(i));
        }
        return Optional.of(fresh);
    }

    /** Keeps a place loaded long enough for a rider to be seated there. */
    public static void hold(ServerLevel to, BlockPos at) {
        net.minecraft.world.level.ChunkPos c = new net.minecraft.world.level.ChunkPos(at);
        to.getChunkSource().addRegionTicket(ARRIVAL, c, 2, c);
    }

    /** Seats someone in a ship as soon as both are there. Whoever can't be seated in time in the Deep is sent home. */
    public static void seatSoon(Entity rider, UUID ship, ServerLevel in, int seat) {
        remounts.get().removeIf(m -> m.rider().equals(rider.getUUID()));
        remounts.get().add(new Remount(ship, rider.getUUID(), in.dimension(), seat, in.getServer().getTickCount() + 3));
    }

    /** Someone changed their mind about a seat. */
    static void forget(Entity rider) {
        remounts.get().removeIf(m -> m.rider().equals(rider.getUUID()));
    }

    /** Whether anyone is still on their way to a seat of this ship, which may not have loaded yet itself. */
    static boolean awaited(UUID ship) {
        return remounts.get().stream().anyMatch(m -> m.ship().equals(ship));
    }

    /** How many are on their way to a seat of this ship. */
    static int expected(ShipEntity ship) {
        return (int) remounts.get().stream().filter(m -> m.ship().equals(ship.getUUID()) && ship.getPassengers().stream().noneMatch(e -> e.getUUID().equals(m.rider()))).count();
    }

    /** Whether a rider is still waiting to be seated. */
    public static boolean seating(ServerPlayer p) {
        return remounts.get().stream().anyMatch(m -> m.rider().equals(p.getUUID()));
    }

    /**
     * What a landing on a planet does for everyone aboard, however the ship came down: the beacon, the recipe it
     * teaches, the first landing's pay and the star on the map.
     *
     * @param id     the planet's id
     * @param ground where the beacon goes, or the outpost if {@code atOutpost}
     */
    public static void landed(ServerPlayer p, List<Entity> riders, ServerLevel to, String id, Planet planet, BlockPos ground, boolean atOutpost) {
        if (atOutpost) Outposts.homeIn(p, to, ground);
        else Planets.setBeacon(p, to, ground);
        p.awardRecipesByKey(List.of(Outposts.KIT_RECIPE)); // a first landing teaches the Outpost Kit
        for (Entity e : riders) if (e instanceof ServerPlayer sp) Planets.advise(sp, planet);
        // Only the planets of the old chart pay for a landing and count toward a drive. A generated one is a first in
        // the journal (PlanetLife), which badges count, and its star was charted by going there.
        if (Planets.all().containsKey(id)) {
            for (Entity e : riders) if (e instanceof ServerPlayer sp) firstLanding(sp, id, planet);
            Galaxies.chartStar(p, riders, Galaxies.galaxy(p.server).role(planet.starRole()));
        }
    }

    /** A first landing pays DNA once, and two landings on a ring tune the drive for the next ring. */
    static void firstLanding(ServerPlayer p, String id, Planet planet) {
        Voyage.Data d = Voyage.Data.get(p.server);
        if (d.drives(p.getUUID()).contains(PlanetRules.landedMark(id))) return;
        boolean first = d.drives(p.getUUID()).stream().noneMatch(PlanetRules::isLanding);
        d.addDrive(p.getUUID(), PlanetRules.landedMark(id));
        if (first) VoyageMoments.landed(p, id, planet);
        dev.primordia.neoforge.progress.Progression.giveDna(p, PlanetRules.firstLandingDna(planet), "first landing");
        PlanetRules.earnedDrive(d.drives(p.getUUID()), Planets.all()).ifPresent(drive -> {
            d.addDrive(p.getUUID(), drive);
            Notify.toast(p, "voyage.toast.drive", drive.substring(4));
            Notify.chat(p, Notify.Tone.NEWS, "voyage.drive.tuned", drive.substring(4));
        });
    }

    public static void arrived(ServerPlayer p, ServerLevel to, Vec3 at, Planet planet) {
        to.sendParticles(ParticleTypes.END_ROD, at.x, at.y + 0.5, at.z, 60, 1.5, 1, 1.5, 0.15);
        to.playSound(null, BlockPos.containing(at), dev.primordia.neoforge.sound.PrimordiaSounds.STAGE_ADVANCE.get(), SoundSource.PLAYERS, 0.8f, 1.4f);
        if (planet == null) Notify.title(p, Notify.text("voyage.jump.home_title"), Notify.text("voyage.jump.home_sub"));
        else Notify.title(p, net.minecraft.network.chat.Component.literal(planet.name()), net.minecraft.network.chat.Component.literal(planet.blurb()));
    }

    /** The Launch Pad a player flies home to, if there is one: their town's, or at the helm of another's ship the owner's town's. */
    public static Optional<Voyage.Site> homePad(ServerPlayer p) {
        return dev.primordia.neoforge.civ.rival.RivalCities.townOf(p.server, piloting(p).map(ShipEntity::owner).orElse(p.getUUID())).flatMap(t -> Voyage.Data.get(p.server).pad(t.id()));
    }

    /** The outpost of a player's town on a planet. */
    public static Optional<BlockPos> outpost(ServerPlayer p, ServerLevel on) {
        return Outposts.padOf(p, on);
    }

    /** Why this pilot can't fly down to a planet they are beside: the rules of a jump that costs nothing. */
    public static Optional<PlanetRules.JumpRefusal> diveRefusal(ServerPlayer p, String id, Planet planet) {
        return PlanetRules.jumpRefusal(true, PlanetRules.CHART_ALTITUDE, id, planet, "", homeDim(p), drive(p), reach(p), 0, 0);
    }

    /** Whether this pilot can go to a planet of another star, and what it would cost: the rules of a jump, from wherever they are. */
    public static Optional<PlanetRules.JumpRefusal> tripRefusal(ServerPlayer p, String id, Planet planet, int fuel) {
        return PlanetRules.jumpRefusal(true, PlanetRules.CHART_ALTITUDE, id, planet, "", homeDim(p), drive(p), reach(p), fuel, Galaxies.planetCost(p, id, planet));
    }

    /** What may happen in a planet's sky when a ship comes down ({@link Voids}). */
    public static void skyRolls(ServerPlayer p, ServerLevel to, String id, Planet planet, BlockPos ground) {
        Voids.landed(p, to, id, planet, ground);
    }

    /** A player's own ship, if its body is loaded. */
    public static Optional<ShipEntity> body(ServerPlayer p) {
        return Voyage.Data.get(p.server).ship(p.getUUID()).flatMap(r -> Voyage.findBody(p.server, r));
    }

    public static boolean mayBoard(ServerPlayer p, ShipEntity ship) {
        return Voyage.boardRefusal(p, ship).isEmpty();
    }

    /** Whether a ship is the player's own team's or an ally's. */
    public static boolean friends(ServerPlayer p, ShipEntity ship) {
        UUID owner = ship.owner();
        return owner != null && (owner.equals(p.getUUID()) || dev.primordia.neoforge.team.Teams.allied(p.server, owner, p.getUUID())
                || Voyage.town(p).map(t -> dev.primordia.neoforge.civ.rival.RivalCities.members(p.server, t).contains(owner)).orElse(false));
    }

    /** A ship's body by its id, if it is loaded in any level. */
    public static Optional<ShipEntity> find(MinecraftServer server, UUID ship) {
        for (ServerLevel l : server.getAllLevels()) if (l.getEntity(ship) instanceof ShipEntity s && s.isAlive()) return Optional.of(s);
        return Optional.empty();
    }

    public static String homeDim(ServerPlayer p) {
        return homePad(p).map(Voyage.Site::dim).orElse("minecraft:overworld");
    }

    /** A level by its dimension's id. A planet made while the server runs is opened if it is closed. */
    public static ServerLevel level(MinecraftServer server, String dim) {
        ResourceLocation id = ResourceLocation.tryParse(dim);
        return id == null ? null : dev.primordia.neoforge.worldgen.RuntimePlanets.level(server, ResourceKey.create(Registries.DIMENSION, id));
    }

    /**
     * Seats riders again once they and the new body have arrived, trying each tick until then. Riders whose ship is
     * gone stay where they are.
     */
    static void tick(MinecraftServer server) {
        if (remounts.get().isEmpty()) return;
        long now = server.getTickCount();
        List<Entity> late = new ArrayList<>();
        remounts.get().removeIf(m -> {
            if (now < m.at()) return false;
            ServerLevel l = server.getLevel(m.dim());
            if (l == null) return true;
            if (l.getEntity(m.ship()) instanceof ShipEntity s && l.getEntity(m.rider()) instanceof Entity e && e.level() == l) {
                e.startRiding(s, true);
                s.putBack(e, m.seat());
                e.resetFallDistance();
                return true;
            }
            if (now < m.at() + SEAT_WITHIN) return false;
            // The ship is gone: nobody is left floating in the Deep.
            if (Deep.is(l) && l.getEntity(m.rider()) instanceof Entity e) late.add(e);
            return true;
        });
        for (Entity e : late) {
            if (e instanceof ServerPlayer sp) Planets.sendHome(sp);
            else { // a creature aboard: to the world's spawn, where it can be found
                ServerLevel to = server.overworld();
                e.changeDimension(new DimensionTransition(to, Vec3.atBottomCenterOf(to.getSharedSpawnPos()), Vec3.ZERO, e.getYRot(), 0, DimensionTransition.DO_NOTHING));
            }
        }
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static void forTestsRemountNow(MinecraftServer server) {
        remounts.get().replaceAll(m -> new Remount(m.ship(), m.rider(), m.dim(), m.seat(), 0));
        tick(server);
    }
}
