package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.vehicle.FrameStats;
import dev.primordia.core.civ.vehicle.FleetRules;
import dev.primordia.core.civ.war.CityDefence;
import dev.primordia.core.civ.war.ForceDoor;
import dev.primordia.core.civ.war.MachineRules;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.sim.Roles;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.TownWallLayer;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.vehicle.VehicleSavedData;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** The Defenders of every town and city ({@link CityDefence}), counted from what stands there. */
public final class Defences {
    private Defences() {}

    /** How far from a Hall or a bell a golem still guards it, and how long what was seen there is good for, in ticks. */
    private static final int GOLEMS = 48, LOOK = 200;

    /** What only a look at the place tells: engines on Guard Posts, golems, whether the wall is up, and war vehicles with a crew. */
    private record Seen(long at, int engines, int iron, int snow, boolean wall, int machines) {}

    private static final ServerScoped<Map<UUID, Seen>> SEEN = ServerScoped.of(HashMap::new); // memory-only: looked at again when somebody is near

    /** A player town's Defenders, 0 if there is no such town. */
    public static int of(MinecraftServer server, UUID town) {
        return town(server, town).map(CityDefence::sum).orElse(0);
    }

    /** A city's Defenders, whoever holds it. */
    public static int ofCity(MinecraftServer server, UUID city) {
        return city(server, city).map(d -> dev.primordia.neoforge.civ.rival.Shoring.defenders(server, city, d.sum())).orElse(0);
    }

    /** What makes a town's Defenders. */
    public static Optional<CityDefence> town(MinecraftServer server, UUID id) {
        return TownSavedData.get(server).get(id).map(t -> {
            int guards = Garrisons.guards(server, id);
            int people = TribeSavedData.get(server).get(id).map(x -> (int) x.members().stream().filter(m -> !m.role().equals(Roles.GUARD)).count()).orElse(0);
            int towers = (int) TownSavedData.get(server).buildings(id).stream().filter(b -> b.kind() == TownBuilding.WATCHTOWER && b.done()).count();
            Seen s = seen(server, id, id, new Claimant(Claimant.SETTLEMENT, id), t.hall().dim(), Towns.hallOf(t), () -> TownWallLayer.stands(server, t, true));
            return CityDefence.of(guards, people, towers, s.engines, s.iron, s.snow, s.wall ? RivalCityLayout.Wall.of(Towns.size(server, t)) : RivalCityLayout.Wall.NONE, s.machines);
        });
    }

    /** What makes a city's Defenders. Its troops on the road don't count. */
    public static Optional<CityDefence> city(MinecraftServer server, UUID id) {
        return RivalCityData.get(server).get(id).map(c -> {
            Optional<UUID> holder = RivalCities.holder(server, id);
            Seen s = holder.isEmpty() ? new Seen(0, 0, 0, 0, true, 0) : seen(server, id, holder.get(), new Claimant(Claimant.CITY, id), c.dim(), new BlockPos(c.x(), c.y(), c.z()), () -> true);
            return CityDefence.of(c.guards(WorldClock.day(server)), c.citizens(), c.count(TownBuilding.WATCHTOWER), s.engines, s.iron, s.snow, RivalCityWorld.wall(server, c)).with(holder.map(t -> dev.primordia.neoforge.civ.hero.Heroes.guarding(server, t, id)).orElse(0));
        });
    }

    /** Whether the town would hold against the raid it has been told of; empty while none is announced. */
    public static Optional<Boolean> holds(MinecraftServer server, UUID town) {
        return TownSavedData.get(server).get(town).filter(t -> TownRaids.due(server, t).isPresent())
                .map(t -> SquadRules.holdsUnseen(Garrisons.defence(server, t).strength(), TownRaids.count(server, t)));
    }

    /** How a town's army stands against a city, for whether Force is open: its soldiers wherever they are, and what its war vehicles add there. */
    public static ForceDoor against(MinecraftServer server, Town t, UUID city) {
        long day = Garrisons.day(server, t.id());
        int soldiers = Garrisons.guards(server, t.id()) + Armies.all(server).stream().filter(p -> p.town().equals(t.id())).mapToInt(p -> p.roster().fit(day)).sum();
        return new ForceDoor(soldiers, count(server, t, MachineRules::machine), ofCity(server, city), RivalCityData.get(server).get(city).map(c -> RivalCityWorld.wall(server, c)).orElse(RivalCityLayout.Wall.NONE));
    }

    /** How many vehicles a town has that are made for this. */
    public static int vehicles(MinecraftServer server, Town t, FrameStats.Purpose purpose) { return count(server, t, d -> FleetRules.purpose(d) == purpose); }

    private static int count(MinecraftServer server, Town t, java.util.function.Predicate<dev.primordia.core.civ.vehicle.VehicleDesign> which) {
        VehicleSavedData fleet = VehicleSavedData.get(server);
        List<UUID> members = RivalCities.members(server, t);
        return fleet.built(t.id()).entrySet().stream().filter(e -> members.stream().map(m -> fleet.design(m, t.id(), e.getKey())).flatMap(Optional::stream).findFirst()
                .flatMap(f -> f.entry().design()).filter(which).isPresent()).mapToInt(Map.Entry::getValue).sum();
    }

    /** What stands at a place that is {@code town}'s, as it was last seen: nothing is loaded for it. */
    private static Seen seen(MinecraftServer server, UUID place, UUID town, Claimant land, String dim, BlockPos middle, BooleanSupplier wall) {
        Seen was = SEEN.get().get(place);
        long now = server.getTickCount();
        if (was != null && now - was.at < LOOK && now >= was.at) return was;
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(dim)));
        if (level == null || !level.isLoaded(middle)) return was != null ? was : new Seen(now, 0, 0, 0, true, 0);
        int engines = 0;
        for (GuardPosts.Post p : GuardPosts.Data.get(server).of(town))
            if (p.dim().equals(dim) && level.isLoaded(p.pos()) && Claims.ownerAt(server, level.dimension(), p.pos()).filter(land::equals).isPresent()
                    && level.getBlockState(p.pos()).getOptionalValue(GuardPostBlock.HUNG).flatMap(GuardPostBlock.Hung::engine).isPresent()) engines++;
        AABB box = new AABB(middle).inflate(GOLEMS);
        Seen s = new Seen(now, engines, level.getEntitiesOfClass(IronGolem.class, box, g -> g.isAlive() && g.isPlayerCreated()).size(),
                level.getEntitiesOfClass(SnowGolem.class, box, LivingEntity::isAlive).size(), wall.getAsBoolean(),
                level.getEntitiesOfClass(VehicleEntity.class, box, v -> town.equals(v.town()) && !v.knockedOut() && MachineRules.machine(v.design()) && v.getPassengers().stream().anyMatch(CreatureEntity.class::isInstance)).size());
        SEEN.get().put(place, s);
        return s;
    }

    /** Looks again the next time it is asked (tests). */
    public static void forTestsLook() { SEEN.get().clear(); }
}
