package dev.primordia.neoforge.voyage.people;

import dev.primordia.core.civ.CityGrid;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.vehicle.CrewOrders;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleLooks;
import dev.primordia.core.civ.vehicle.VehiclePart;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.galaxy.people.Cities;
import dev.primordia.core.galaxy.people.City;
import dev.primordia.core.galaxy.people.CityRoads;
import dev.primordia.core.galaxy.people.CityRules;
import dev.primordia.core.galaxy.people.CitySim;
import dev.primordia.core.galaxy.people.PlanetPeople;
import dev.primordia.neoforge.civ.vehicle.RoadDriver;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.tribe.ThrownSpear;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import javax.annotation.Nullable;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * What is on the roads between a planet's cities (docs/planet-peoples.md, "Cities"): the day's carts, and war parties.
 * Where each is comes from the time of day ({@link CityRoads}); near a player it is a real vehicle that drives there,
 * with a citizen or two aboard. A war party a player is near assaults the gate for real, and how that ends is what
 * the record keeps; one nobody saw is settled by the next dawn.
 */
public final class PlanetRoads {
    private PlanetRoads() {}

    /** In blocks: a player this near a war party or the gate it is at sees the assault fought. */
    private static final int SEES = 128;
    /** In blocks: a wall engine's reach along the ground, and how near the gate a ram works it. */
    private static final int REACH = 56;
    private static final double AT_GATE = 7;
    private static final double SPEAR = 2;

    /** One group on a road: its vehicles, and how an assault it is making goes. */
    private static final class Group {
        final List<UUID> vehicles = new ArrayList<>();
        final Set<UUID> crew = new HashSet<>();
        final Map<UUID, RoadDriver> drivers = new HashMap<>();
        int owner;
        double gate;
        boolean fought;
    }

    private static final ServerScoped<Map<String, Group>> groups = ServerScoped.of(HashMap::new); // memory-only: vehicles shown now, by planet/road
    private static final ServerScoped<Map<String, Long>> stopped = ServerScoped.of(HashMap::new); // memory-only: the day a road's cart was knocked out

    static void register() {
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post e) -> {
            if (!(e.getEntity() instanceof VehicleEntity v) || !(v.level() instanceof PlanetLevel level) || !owns(v)
                    || !(e.getSource().getEntity() instanceof ServerPlayer by) || by.gameMode.isCreative()) return;
            // They defend themselves, and their city hears of it.
            for (Entity r : v.getPassengers()) if (r instanceof CreatureEntity c) { ThrownSpear.launch(c, by, SPEAR); break; }
            PlanetPeople p = PlanetPeoples.of(level.getServer(), level.dimension().location().toString()).orElse(null);
            if (p == null || p.cities().isEmpty()) return;
            groups.get().values().stream().filter(g -> g.vehicles.contains(v.getUUID())).findFirst()
                    .ifPresent(g -> PlanetCities.harmed(level, p, p.cities().get().cities().get(g.owner), by));
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> {
            groups.get().clear();
            stopped.get().clear();
        });
    }

    /** Whether a vehicle is one of these, out now: any other a closing world left behind goes. */
    public static boolean owns(VehicleEntity v) {
        return groups.get().values().stream().anyMatch(g -> g.vehicles.contains(v.getUUID()));
    }

    static void tick(PlanetLevel level, PlanetPeople p) {
        Cities all = p.cities().orElseThrow();
        long time = level.getDayTime(), today = WorldClock.day(level.getServer());
        Set<String> live = new HashSet<>();
        if (p.day() == today) {
            for (int[] pair : CitySim.carts(all))
                for (int way = 0; way < 2; way++) {
                    City from = all.cities().get(pair[way]), to = all.cities().get(pair[1 - way]);
                    String key = p.planet() + "/cart/" + from.index() + "/" + to.index();
                    CityRoads.Spot at = CityRoads.cart(from, to, time);
                    if (at == null || stopped.get().getOrDefault(key, -1L) == today) continue;
                    Group g = show(level, p, from, key, at, 1, false);
                    if (g == null) continue;
                    live.add(key);
                    if (drive(level, g, at) == 0) stopped.get().put(key, today);
                }
            for (Cities.March m : all.marches()) {
                String key = marchKey(p, m);
                if (march(level, p, all, m, key, time)) live.add(key);
            }
        }
        String mine = p.planet() + "/";
        for (String k : List.copyOf(groups.get().keySet())) if (k.startsWith(mine) && !live.contains(k)) drop(level, k);
    }

    private static String marchKey(PlanetPeople p, Cities.March m) {
        return p.planet() + "/war/" + m.from() + "/" + m.to() + "/" + m.day();
    }

    static void hide(PlanetLevel level) {
        String mine = level.dimension().location() + "/";
        for (String k : List.copyOf(groups.get().keySet())) if (k.startsWith(mine)) drop(level, k);
    }

    private static void drop(ServerLevel level, String key) {
        Group g = groups.get().remove(key);
        if (g == null) return;
        for (UUID id : g.crew) if (level.getEntity(id) instanceof CreatureEntity e) PlanetCitizens.discard(e);
        for (UUID id : g.vehicles) if (level.getEntity(id) instanceof VehicleEntity v) v.discard();
    }

    // ---- vehicles ---------------------------------------------------------------------------------------------

    /** What this planet's people build round their own bodies. */
    private static VehicleDesign design(dev.primordia.core.genome.Genome body, boolean war, String colour) {
        int paint = net.minecraft.world.item.DyeColor.byName(colour, net.minecraft.world.item.DyeColor.WHITE).getTextureDiffuseColor() & 0xFFFFFF;
        return dev.primordia.neoforge.civ.rival.CityCraft.cart(body, war ? dev.primordia.core.civ.rival.RoadParties.Kind.RAID : dev.primordia.core.civ.rival.RoadParties.Kind.TRADE, paint);
    }

    private static VehicleDesign design(boolean war, boolean ram, String colour) {
        int paint = net.minecraft.world.item.DyeColor.byName(colour, net.minecraft.world.item.DyeColor.WHITE).getTextureDiffuseColor() & 0xFFFFFF;
        VehicleLooks looks = new VehicleLooks(0x9C6B3C, paint, false, List.of());
        if (!war) return VehicleDesign.of("Cart", VehiclePart.CART, List.of(VehiclePart.LEGS, VehiclePart.CARGO_CRATE), looks);
        return VehicleDesign.of("War wagon", VehiclePart.WAGON, ram ? List.of(VehiclePart.LEGS, VehiclePart.SPRING_ENGINE, VehiclePart.RAM)
                : List.of(VehiclePart.LEGS, VehiclePart.SPRING_ENGINE, VehiclePart.IRON_PLATING), looks);
    }

    /** The group on a road as real vehicles, if a player is near enough to its place there and it is dry, loaded ground. */
    @Nullable
    private static Group show(PlanetLevel level, PlanetPeople p, City from, String key, CityRoads.Spot at, int vehicles, boolean war) {
        Group g = groups.get().get(key);
        int range = war ? SEES : g == null ? CityRules.SHOW : CityRules.HIDE;
        boolean near = level.players().stream().anyMatch(pl -> !pl.isSpectator() && Math.hypot(pl.getX() - at.x(), pl.getZ() - at.z()) <= range);
        if (!near || !level.isPositionEntityTicking(BlockPos.containing(at.x(), 64, at.z())) ) return null;
        var capital = Capitals.on(p.planet());
        if (capital != null && capital.holds(at.x(), at.z())) return null; // the road ends at its wall
        if (g != null) return g; // at water it looks for a way round, until it can be over there unseen
        if (wet(level, at.x(), at.z())) return null;
        g = new Group();
        g.owner = from.index();
        groups.get().put(key, g);
        UUID sent = UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
        String colour = p.cities().orElseThrow().nationOf(from).colour();
        for (int i = 0; i < vehicles; i++) {
            Vec3 stand = place(level, at, i);
            VehicleEntity v = Vehicles.VEHICLE.get().create(level);
            if (v == null) continue;
            float yaw = CrewOrders.yawTowards(at.dx(), at.dz());
            int nth = i;
            v.setDesign(PeopleMembers.body(level).filter(b -> !war || nth % 2 == 1).map(b -> design(b, war, colour)).orElseGet(() -> design(war, nth % 2 == 0, colour)), null, true);
            v.moveTo(stand.x, stand.y, stand.z, yaw, 0);
            v.setYBodyRot(yaw);
            v.setYHeadRot(yaw);
            v.sendOut(sent);
            g.vehicles.add(v.getUUID()); // before it joins, so it is known as ours from its first tick
            if (!level.addFreshEntity(v)) {
                g.vehicles.remove(v.getUUID());
                continue;
            }
            CreatureEntity driver = PlanetCitizens.spawn(level, p, from, BlockPos.containing(stand));
            if (driver == null) continue;
            g.crew.add(driver.getUUID());
            driver.startRiding(v, true);
            v.sendOut(sent); // the order is dropped by a vehicle with nobody aboard
        }
        return g;
    }

    private static boolean wet(ServerLevel level, double x, double z) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)) - 1;
        return !level.getFluidState(BlockPos.containing(x, y, z)).isEmpty();
    }

    /** Where the {@code i}th vehicle of a group goes, two abreast behind the first. */
    private static Vec3 place(ServerLevel level, CityRoads.Spot at, int i) {
        double back = (i + 1) / 2 * 6, side = i == 0 ? 0 : i % 2 == 0 ? 3.5 : -3.5;
        double x = at.x() - at.dx() * back - at.dz() * side, z = at.z() - at.dz() * back + at.dx() * side;
        return new Vec3(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)), z);
    }

    /** Drives each vehicle that still works to its place on the road. Returns how many work. */
    private static int drive(ServerLevel level, Group g, CityRoads.Spot at) {
        int work = 0;
        for (int i = 0; i < g.vehicles.size(); i++) {
            VehicleEntity v = working(level, g.vehicles.get(i));
            if (v == null) continue;
            work++;
            Vec3 to = place(level, at, i);
            g.drivers.computeIfAbsent(v.getUUID(), k -> new RoadDriver()).drive(level, v, to, at.dx(), at.dz());
        }
        return work;
    }

    @Nullable
    private static VehicleEntity working(ServerLevel level, UUID id) {
        return level.getEntity(id) instanceof VehicleEntity v && v.isAlive() && !v.knockedOut()
                && v.getPassengers().stream().anyMatch(e -> e instanceof CreatureEntity c && c.isAlive() && !c.isDowned()) ? v : null;
    }

    // ---- war --------------------------------------------------------------------------------------------------

    /** One second of a war party. Whether it is still shown. */
    private static boolean march(PlanetLevel level, PlanetPeople p, Cities all, Cities.March m, String key, long time) {
        City from = all.cities().get(m.from()), to = all.cities().get(m.to());
        CityRoads.Spot at = CityRoads.march(from, to, time);
        if (at == null || to.nation() == m.nation()) return false;
        Group g = show(level, p, from, key, at, m.vehicles(), true);
        if (g == null) return false;
        if (!CityRoads.assaults(time)) {
            // Beaten on the road: it never gets there.
            if (drive(level, g, at) == 0) return end(level, p, m, false);
            return true;
        }
        return !to.built() || assault(level, p, to, m, g, CityRoads.gate(from, to));
    }

    /**
     * The assault: its vehicles drive at the gate and work it as a siege does ({@link SiegeRules#gateTick}, a ram
     * quicker than people on foot), while the city's wall engines shoot at them. The gate given way, the city is
     * taken; every vehicle knocked out, it has held.
     */
    private static boolean assault(PlanetLevel level, PlanetPeople p, City to, Cities.March m, Group g, int[] gate) {
        if (!g.fought) {
            g.fought = true;
            level.playSound(null, new BlockPos(to.x(), to.y() + 4, to.z()), PrimordiaSounds.SIEGE_ALARM.get(), SoundSource.HOSTILE, 6, 1);
        }
        PlanetCities.alarm(level, p, to);
        double gx = to.x() + 0.5 + gate[0] * (CityGrid.WALL + 2), gz = to.z() + 0.5 + gate[1] * (CityGrid.WALL + 2);
        boolean foot = false, ram = false;
        List<VehicleEntity> work = new ArrayList<>();
        for (int i = 0; i < g.vehicles.size(); i++) {
            VehicleEntity v = working(level, g.vehicles.get(i));
            if (v == null) continue;
            work.add(v);
            double side = (i - (g.vehicles.size() - 1) / 2.0) * 3;
            Vec3 spot = new Vec3(gx + (gate[0] == 0 ? side : 0), v.getY(), gz + (gate[1] == 0 ? side : 0));
            boolean there = Math.hypot(v.getX() - spot.x, v.getZ() - spot.z) <= AT_GATE;
            v.driveAt(there ? null : spot);
            foot |= there;
            ram |= there && v.stats().ram();
        }
        if (work.isEmpty()) return end(level, p, m, false);
        double before = g.gate;
        g.gate = SiegeRules.gateTick(g.gate, to.size() == CitySize.CITY, foot, ram, PlanetPeoples.PERIOD);
        if (ram && g.gate > before && level.getGameTime() / PlanetPeoples.PERIOD % 3 == 0)
            level.playSound(null, BlockPos.containing(gx, to.y() + 1, gz), PrimordiaSounds.RAM_HIT.get(), SoundSource.HOSTILE, 1.5f, 1);
        if (g.gate >= 1) return end(level, p, m, true);
        VehicleEntity near = work.get(0);
        for (VehicleEntity v : work) if (v.distanceToSqr(to.x(), to.y(), to.z()) < near.distanceToSqr(to.x(), to.y(), to.z())) near = v;
        PlanetCities.shoot(level, p, to, near, REACH);
        return true;
    }

    /** A war party a player saw is over: what it leaves is the record's now. */
    private static boolean end(PlanetLevel level, PlanetPeople p, Cities.March m, boolean won) {
        PlanetPeople now = PlanetPeoples.of(level.getServer(), p.planet()).orElse(p);
        CitySim.Result r = CitySim.settle(now.cities().orElseThrow(), m, won);
        PlanetPeople after = now.withCities(r.cities());
        PlanetPeoples.put(level.getServer(), after);
        PlanetCities.tell(level, after, r.events());
        CityVisits.warOver(level, now, m, won);
        return false;
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** The vehicles on a planet's roads now. */
    public static List<VehicleEntity> forTestsVehicles(ServerLevel level) {
        String mine = level.dimension().location() + "/";
        List<VehicleEntity> out = new ArrayList<>();
        groups.get().forEach((k, g) -> { if (k.startsWith(mine)) for (UUID id : g.vehicles) if (level.getEntity(id) instanceof VehicleEntity v) out.add(v); });
        return out;
    }

    /** How far through the gate the war party on a planet is, or -1 when none is at one. */
    public static double forTestsGate(ServerLevel level) {
        String mine = level.dimension().location() + "/war/";
        return groups.get().entrySet().stream().filter(e -> e.getKey().startsWith(mine) && e.getValue().fought).mapToDouble(e -> e.getValue().gate).findFirst().orElse(-1);
    }
}
