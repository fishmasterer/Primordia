package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.PlanetRules;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.neoforge.util.Notify;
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
import net.neoforged.neoforge.network.PacketDistributor;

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

    /** The ship this player pilots, if they are at its helm. */
    /** How long a rider is waited for, in ticks. The first landing on a planet makes its ground, which can take a few seconds. */
    private static final int SEAT_WITHIN = 200;

    /** Holds an arrival loaded until the riders have caught up with their ship. */
    static final net.minecraft.server.level.TicketType<net.minecraft.world.level.ChunkPos> ARRIVAL =
            net.minecraft.server.level.TicketType.create("primordia_arrival", java.util.Comparator.comparingLong(net.minecraft.world.level.ChunkPos::toLong), SEAT_WITHIN + 20);

    static Optional<ShipEntity> piloting(ServerPlayer p) {
        return p.getVehicle() instanceof ShipEntity s && s.getControllingPassenger() == p ? Optional.of(s) : Optional.empty();
    }

    /** Once a second for a ship: its pilot reaching the clouds opens the chart, once a climb. */
    static void shipSecond(ShipEntity ship) {
        if (!(ship.getControllingPassenger() instanceof ServerPlayer p)) return;
        if (ship.getY() >= PlanetRules.CHART_ALTITUDE) {
            if (shown.get().add(p.getUUID())) openChart(p);
        } else if (ship.getY() < PlanetRules.CHART_ALTITUDE - 20) {
            shown.get().remove(p.getUUID());
            Galaxies.leaveOrbit(p);
        }
    }

    /** Sends the chart to a pilot: their fuel, drive, where they are, and how each planet's hazards meet their body. */
    public static void openChart(ServerPlayer p) {
        Optional<ShipEntity> ship = piloting(p);
        if (ship.isEmpty() || ship.get().getY() < PlanetRules.CHART_ALTITUDE - 16) return;
        PacketDistributor.sendToPlayer(p, new VoyagePayloads.Chart(chart(p, ship.get())));
        Landings.scanFor(p);
    }

    static CompoundTag chart(ServerPlayer p, ShipEntity ship) {
        CompoundTag t = new CompoundTag();
        ShipRecord r = Voyage.Data.get(p.server).ship(p.getUUID()).orElse(ShipRecord.fresh(p.getUUID(), ship.hull()));
        t.putInt("Fuel", r.fuel());
        t.putInt("Tank", r.stats().tank());
        t.putInt("Drive", drive(p));
        t.putString("Design", r.design().encode()); // the map shows your own ship
        t.putString("Here", Planets.entryAt(ship.level()).map(Map.Entry::getKey).orElse(PlanetRules.HOME));
        t.putInt("Waymarks", PlanetLife.waymarks(p));
        t.putInt("WaymarksNeeded", PlanetLife.kilnNeeds());
        t.putBoolean("KilnLit", PlanetLife.kilnLit(p.server));
        CompoundTag cover = new CompoundTag();
        for (var e : Planets.all().entrySet()) cover.putDouble(e.getKey(), Planets.cover(p, e.getValue()));
        t.put("Cover", cover);
        t.put("Empires", Empires.chart(p));
        t.put("Galaxy", Galaxies.chart(p));
        t.put("Scan", Landings.scan(p));
        return t;
    }

    /** The outermost ring this pilot's ship reaches: its fitted drive's. Far and Deep drives are found on planets, then fitted at the pad. */
    static int drive(ServerPlayer p) {
        return Voyage.Data.get(p.server).ship(p.getUUID()).map(r -> r.stats().ring()).orElse(1);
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
        Optional<ShipEntity> found = piloting(p);
        Voyage.Data d = Voyage.Data.get(p.server);
        Optional<ShipRecord> rec = d.ship(p.getUUID());
        Planet planet = PlanetRules.HOME.equals(target) ? null : Planets.get(target).or(() -> Landings.planet(p.server, target)).orElse(null);
        String homeDim = homeDim(p);
        int cost = planet == null ? 0 : Galaxies.planetCost(p, target, planet);
        Optional<PlanetRules.JumpRefusal> refusal = PlanetRules.jumpRefusal(found.isPresent() && rec.isPresent(), found.map(Entity::getY).orElse(0.0), target, planet,
                found.map(s -> Planets.dim(s.level())).orElse(""), homeDim, drive(p), rec.map(ShipRecord::fuel).orElse(0), PlanetLife.kilnOpen(p), cost);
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
        if (not.isEmpty() && made.isPresent()) not = Optional.of(Landings.open(p.server, made.get()).refusal()).filter(s -> !s.isEmpty());
        if (not.isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, not.get());
            openChart(p);
            return false;
        }
        ShipEntity ship = found.get();
        MinecraftServer server = p.server;
        ServerLevel to = level(server, planet == null ? homeDim : planet.dimension());
        if (to == null) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.jump.closed");
            return false;
        }
        // Where: over the home pad, or over the planet's first landing zone.
        BlockPos ground;
        boolean atOutpost = false;
        if (planet == null) {
            BlockPos pad = Voyage.town(p).flatMap(t -> d.pad(t.id())).map(Voyage.Site::pos).orElse(to.getSharedSpawnPos());
            ground = pad;
        } else {
            // A town with an outpost here arrives over it (the colony is its fast travel point); others over the landing zone.
            Optional<BlockPos> outpost = Outposts.padOf(p, to);
            if (outpost.isPresent()) {
                ground = outpost.get();
                atOutpost = true;
            } else {
                List<Integer> zone = planet.zones().isEmpty() ? List.of(0, 0) : planet.zones().get(0);
                to.getChunk(zone.get(0) >> 4, zone.get(1) >> 4); // generate it now
                ground = to.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(zone.get(0), 0, zone.get(1)));
                if (ground.getY() <= to.getMinBuildHeight() + 1) ground = new BlockPos(zone.get(0), 64, zone.get(1));
            }
        }
        double y = Math.min(ground.getY() + PlanetRules.ARRIVE_ABOVE, to.getMaxBuildHeight() - 16);
        Vec3 at = new Vec3(ground.getX() + 0.5, y, ground.getZ() + 0.5);

        // Pay, save the record, make the new body, move everyone, and seat them again in a moment.
        ShipRecord r = rec.get().withFuel(rec.get().fuel() - (viaFold ? 0 : cost));
        List<Entity> riders = new ArrayList<>(ship.getPassengers());
        List<Integer> seats = new ArrayList<>();
        for (Entity e : riders) seats.add(ship.seatOf(e));
        ShipEntity fresh = Voyage.SHIP.get().create(to);
        if (fresh == null) return false;
        r = r.withBody(fresh.getUUID());
        fresh.setUp(r.design(), p.getUUID(), r.generation());
        fresh.setHealth(ship.getHealth());
        for (int i = 0; i < ship.bay().getContainerSize(); i++) fresh.bay().setItem(i, ship.bay().removeItemNoUpdate(i));
        fresh.moveTo(at.x, at.y, at.z, ship.getYRot(), 0);
        ship.ejectPassengers();
        ship.discard();
        d.putShip(r);
        // Keep the arrival loaded while everyone catches up, so the new body is there to sit in.
        to.getChunkSource().addRegionTicket(ARRIVAL, new net.minecraft.world.level.ChunkPos(BlockPos.containing(at)), 2,
                new net.minecraft.world.level.ChunkPos(BlockPos.containing(at)));
        to.addFreshEntity(fresh);
        long now = server.getTickCount();
        for (int i = 0; i < riders.size(); i++) {
            Entity e = riders.get(i);
            Entity moved;
            if (e instanceof ServerPlayer sp) {
                sp.teleportTo(to, at.x, at.y + 0.5, at.z, ship.getYRot(), sp.getXRot());
                sp.resetFallDistance();
                moved = sp;
            } else {
                moved = e.changeDimension(new DimensionTransition(to, at.add(0, 0.5, 0), Vec3.ZERO, ship.getYRot(), 0, DimensionTransition.DO_NOTHING));
            }
            if (moved != null) remounts.get().add(new Remount(fresh.getUUID(), moved.getUUID(), to.dimension(), seats.get(i), now + 3));
        }
        if (planet != null) {
            if (atOutpost) Outposts.homeIn(p, to, ground);
            else Planets.setBeacon(p, to, ground);
            p.awardRecipesByKey(List.of(Outposts.KIT_RECIPE)); // a first landing teaches the Outpost Kit
            // Only the planets of the old chart pay for a landing and count toward a drive. A generated one is a first in
            // the journal (PlanetLife), which badges count, and its star was charted by going there.
            if (Planets.all().containsKey(target)) {
                for (Entity e : riders) if (e instanceof ServerPlayer sp) firstLanding(sp, target, planet);
                Galaxies.chartStar(p, riders, Galaxies.galaxy(server).role(planet.starRole()));
            }
        }
        Galaxies.leaveOrbit(p);
        shown.get().remove(p.getUUID());
        arrived(p, to, at, planet);
        if (planet != null) Voids.landed(p, to, target, planet, ground);
        return true;
    }

    /** A first landing pays DNA once, and two landings on a ring tune the drive for the next ring. */
    static void firstLanding(ServerPlayer p, String id, Planet planet) {
        Voyage.Data d = Voyage.Data.get(p.server);
        if (d.drives(p.getUUID()).contains(PlanetRules.landedMark(id))) return;
        d.addDrive(p.getUUID(), PlanetRules.landedMark(id));
        dev.primordia.neoforge.progress.Progression.giveDna(p, PlanetRules.firstLandingDna(planet), "first landing");
        PlanetRules.earnedDrive(d.drives(p.getUUID()), Planets.all()).ifPresent(drive -> {
            d.addDrive(p.getUUID(), drive);
            Notify.toast(p, "voyage.toast.drive", drive.substring(4));
            Notify.chat(p, Notify.Tone.NEWS, "voyage.drive.tuned", drive.substring(4));
        });
    }

    static void arrived(ServerPlayer p, ServerLevel to, Vec3 at, Planet planet) {
        to.sendParticles(ParticleTypes.END_ROD, at.x, at.y + 0.5, at.z, 60, 1.5, 1, 1.5, 0.15);
        to.playSound(null, BlockPos.containing(at), dev.primordia.neoforge.sound.PrimordiaSounds.STAGE_ADVANCE.get(), SoundSource.PLAYERS, 0.8f, 1.4f);
        if (planet == null) Notify.title(p, Notify.text("voyage.jump.home_title"), Notify.text("voyage.jump.home_sub"));
        else Notify.title(p, net.minecraft.network.chat.Component.literal(planet.name()), net.minecraft.network.chat.Component.literal(planet.blurb()));
    }

    static String homeDim(ServerPlayer p) {
        return Voyage.town(p).flatMap(t -> Voyage.Data.get(p.server).pad(t.id())).map(Voyage.Site::dim).orElse("minecraft:overworld");
    }

    /** A level by its dimension's id. A planet made while the server runs is opened if it is closed. */
    static ServerLevel level(MinecraftServer server, String dim) {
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
        remounts.get().removeIf(m -> {
            if (now < m.at()) return false;
            ServerLevel l = server.getLevel(m.dim());
            if (l == null) return true;
            if (l.getEntity(m.ship()) instanceof ShipEntity s && l.getEntity(m.rider()) instanceof Entity e && e.level() == l) {
                e.startRiding(s, true);
                e.resetFallDistance();
                return true;
            }
            return now >= m.at() + SEAT_WITHIN;
        });
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static void forTestsRemountNow(MinecraftServer server) {
        remounts.get().replaceAll(m -> new Remount(m.ship(), m.rider(), m.dim(), m.seat(), 0));
        tick(server);
    }
}
