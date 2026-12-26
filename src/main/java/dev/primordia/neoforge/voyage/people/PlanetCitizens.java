package dev.primordia.neoforge.voyage.people;

import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.galaxy.people.Cities;
import dev.primordia.core.galaxy.people.City;
import dev.primordia.core.galaxy.people.CityLook;
import dev.primordia.core.galaxy.people.CityRules;
import dev.primordia.core.galaxy.people.PlanetPeople;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.ownership.Owner;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.worldgen.PlanetDays;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The citizens of a planet's cities (docs/planet-peoples.md, "Cities"), shown only near a player: the townsfolk's day of
 * the home world's cities ({@link RivalCityWorld#townsfolk}), until a ship comes. Then they stare at it, or run in.
 */
public final class PlanetCitizens {
    private PlanetCitizens() {}

    static final String TAG = "PrimordiaPlanetCity", T_PLANET = "Planet", T_CITY = "City";
    /** Close enough to a door to have gone in. */
    private static final double AT_DOOR = 2.5;

    /** city key → its citizens out now, by index. */
    private static final ServerScoped<Map<String, Map<Integer, UUID>>> shown = ServerScoped.of(HashMap::new); // memory-only: entities shown now
    private static final ServerScoped<Set<UUID>> ours = ServerScoped.of(HashSet::new); // memory-only: entities spawned this session
    /** city key|index → the day a citizen was killed: nobody comes out in their place until the next. */
    private static final ServerScoped<Map<String, Long>> fallen = ServerScoped.of(HashMap::new); // memory-only: a day long

    static void register() {
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (!e.getLevel().isClientSide() && isCitizen(e.getEntity()) && !ours.get().contains(e.getEntity().getUUID())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> {
            if (e.getEntity().level() instanceof ServerLevel && isCitizen(e.getEntity()) && e.getSource().getEntity() instanceof ServerPlayer by
                    && home(e.getEntity()).filter(p -> Monoliths.guarded(by, p.planet(), -1, cityOf(e.getEntity()).map(City::index).orElse(-1))).isPresent()) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post e) -> {
            if (e.getEntity().level() instanceof ServerLevel level && isCitizen(e.getEntity()) && e.getSource().getEntity() instanceof ServerPlayer by)
                home(e.getEntity()).ifPresent(p -> PlanetCities.harmed(level, p, cityOf(e.getEntity()).orElseThrow(), by));
        });
        NeoForge.EVENT_BUS.addListener((LivingDeathEvent e) -> {
            if (!(e.getEntity().level() instanceof ServerLevel level) || !isCitizen(e.getEntity())) return;
            ours.get().remove(e.getEntity().getUUID());
            shown.get().forEach((key, out) -> out.entrySet().removeIf(x -> {
                if (!x.getValue().equals(e.getEntity().getUUID())) return false;
                fallen.get().put(key + "|" + x.getKey(), WorldClock.day(level.getServer()));
                return true;
            }));
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> {
            shown.get().clear();
            ours.get().clear();
            fallen.get().clear();
        });
    }

    public static boolean isCitizen(Entity e) {
        return e.getPersistentData().contains(TAG);
    }

    private static Optional<PlanetPeople> home(Entity e) {
        return e.getServer() == null ? Optional.empty() : PlanetPeoples.of(e.getServer(), e.getPersistentData().getCompound(TAG).getString(T_PLANET))
                .filter(p -> p.cities().isPresent() && e.getPersistentData().getCompound(TAG).getInt(T_CITY) < p.cities().get().cities().size());
    }

    public static Optional<City> cityOf(Entity e) {
        return home(e).map(p -> p.cities().orElseThrow().cities().get(e.getPersistentData().getCompound(TAG).getInt(T_CITY)));
    }

    // ---- each second, for one city ----------------------------------------------------------------------------

    static void tick(PlanetLevel level, PlanetPeople p, City c, double near, @Nullable PlanetCities.Mood mood) {
        String key = PlanetCities.key(p, c);
        boolean active = shown.get().containsKey(key);
        // From the edge of the city, not its middle: a citizen's own street is as far out as its wall.
        double reach = near - dev.primordia.core.civ.rival.RivalCityLayout.footprint(c.size());
        if (reach > (active ? CityRules.HIDE : CityRules.SHOW)) {
            if (active) hide(level, key);
            return;
        }
        Map<Integer, UUID> out = shown.get().computeIfAbsent(key, k -> new HashMap<>());
        out.values().removeIf(id -> !(level.getEntity(id) instanceof CreatureEntity e) || !e.isAlive());
        Folk folk = new Folk(level, p, c, out);
        if (mood == null || level.getGameTime() > mood.until()) {
            RivalCityWorld.townsfolk(level, folk, time(level));
            return;
        }
        if (mood.how() == CityRules.Welcome.CROWD && mood.ship() != null && level.getEntity(mood.ship()) instanceof ShipEntity ship) {
            stare(level, folk, ship);
            if (mood.at() != null) worship(folk, mood.at());
        }
        else indoors(level, folk);
    }

    /** The planet's own time of day, by which its citizens live; the world's where the sun never moves. */
    static long time(PlanetLevel level) {
        return level.recipe().character().day().locked() ? level.getDayTime()
                : PlanetDays.character(level).map(ch -> PlanetDays.dayTime(level, ch)).orElseGet(level::getDayTime);
    }

    /** Everyone comes out and looks up; now and then somebody cheers. */
    private static void stare(ServerLevel level, Folk f, ShipEntity ship) {
        List<int[]> doors = f.doors();
        for (int i = 0; i < CityRules.CITIZENS / 2 && !doors.isEmpty(); i++)
            if (!f.ids.containsKey(i)) f.comeOut(i, f.door(doors.get(i % doors.size())));
        for (CreatureEntity e : f.out().values()) {
            e.getNavigation().stop();
            e.getLookControl().setLookAt(ship);
            if (level.getRandom().nextInt(6) != 0 || !e.onGround()) continue;
            e.getJumpControl().jump();
            level.sendParticles(ParticleTypes.NOTE, e.getX(), e.getY() + e.getBbHeight() + 0.4, e.getZ(), 1, 0, 0, 0, 1);
        }
    }

    /** Everyone who came out goes to stand round a place, a few steps from its middle. */
    private static void worship(Folk f, Vec3 at) {
        for (CreatureEntity e : f.out().values()) {
            double far = Math.hypot(e.getX() - at.x, e.getZ() - at.z);
            e.getLookControl().setLookAt(at);
            if (far <= dev.primordia.core.voyage.FriendlyTools.RADIUS) continue;
            e.restrictTo(BlockPos.containing(at), dev.primordia.core.voyage.FriendlyTools.RADIUS);
            e.getNavigation().moveTo(at.x, at.y, at.z, 1.1);
        }
    }

    /** Everyone out runs for a door and goes in. */
    private static void indoors(ServerLevel level, Folk f) {
        List<int[]> doors = f.doors();
        for (CreatureEntity e : f.out().values()) {
            BlockPos to = null;
            double best = Double.MAX_VALUE;
            for (int[] d : doors) {
                BlockPos at = f.door(d);
                double far = e.distanceToSqr(Vec3.atBottomCenterOf(at));
                if (far < best) { best = far; to = at; }
            }
            if (to == null || best <= AT_DOOR * AT_DOOR) {
                f.goIn(e);
                continue;
            }
            e.restrictTo(to, 2);
            e.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 1.4);
        }
    }

    /** A city's citizens as the townsfolk's day asks for them. */
    private record Folk(PlanetLevel level, PlanetPeople p, City c, Map<Integer, UUID> ids) implements RivalCityWorld.Streets {
        @Override
        public int x() { return c.x(); }

        @Override
        public int y() { return c.y(); }

        @Override
        public int z() { return c.z(); }

        /** More are about in a richer city, {@link CityRules#CITIZENS} at most with the staff ({@link CityVisits}). */
        @Override
        public int citizens() {
            return CityRules.CITIZENS - CityRules.STAFF - 6 + 6 * c.wealth() / CityRules.MOST_WEALTH;
        }

        @Override
        public int shown() { return citizens(); }

        @Override
        public CityKit.Look look() { return CityLook.look(p.cities().orElseThrow(), c); }

        @Override
        public CitySize built() { return c.size(); }

        List<int[]> doors() { return CityBuilder.doors(look(), c.size()); }

        BlockPos door(int[] d) { return new BlockPos(c.x() + d[0], c.y() + 1, c.z() + d[1]); }

        /** The citizens out now. */
        @Override
        public Map<Integer, CreatureEntity> out() {
            Map<Integer, CreatureEntity> now = new HashMap<>();
            ids.forEach((i, id) -> { if (level.getEntity(id) instanceof CreatureEntity e) now.put(i, e); });
            return now;
        }

        @Override
        public CreatureEntity comeOut(int index, BlockPos at) {
            Long day = fallen.get().get(PlanetCities.key(p, c) + "|" + index);
            if (day != null && day >= WorldClock.day(level.getServer())) return null;
            CreatureEntity e = spawn(level, p, c, at);
            if (e != null) ids.put(index, e.getUUID());
            return e;
        }

        @Override
        public void goIn(CreatureEntity e) {
            ids.values().remove(e.getUUID());
            PlanetCitizens.discard(e);
        }
    }

    /** One of a city's people in the world, in the body and one piece of the colours of whoever holds the city. */
    @Nullable
    static CreatureEntity spawn(PlanetLevel level, PlanetPeople p, City c, BlockPos at) {
        Optional<Genome> body = PeopleMembers.body(level);
        if (body.isEmpty() || !level.isLoaded(at)) return null;
        CreatureEntity e = Primordia.CREATURE.get().create(level);
        if (e == null) return null;
        e.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360f, 0);
        e.finalizeSpawn(level, level.getCurrentDifficultyAt(e.blockPosition()), MobSpawnType.EVENT, null);
        e.setGenome(body.get());
        e.setGroupOwner(Owner.settlement(PeopleMembers.settlement(p.planet(), c.index())));
        e.setPersistenceRequired();
        CompoundTag t = new CompoundTag();
        t.putString(T_PLANET, p.planet());
        t.putInt(T_CITY, c.index());
        e.getPersistentData().put(TAG, t);
        e.refreshBelonging();
        ours.get().add(e.getUUID());
        if (level.addFreshEntity(e)) return e;
        ours.get().remove(e.getUUID());
        return null;
    }

    /** One no longer a citizen (a citizen who joined a team): it stays, and is no longer one this session spawned. */
    static void discardTracking(Entity e) {
        ours.get().remove(e.getUUID());
    }

    static void discard(Entity e) {
        ours.get().remove(e.getUUID());
        e.discard();
    }

    static void hide(ServerLevel level, String key) {
        Map<Integer, UUID> out = shown.get().remove(key);
        if (out == null) return;
        for (UUID id : out.values()) {
            ours.get().remove(id);
            Entity e = level.getEntity(id);
            if (e != null) e.discard();
        }
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static List<CreatureEntity> forTestsShown(ServerLevel level, String planet, int city) {
        return shown.get().getOrDefault(PeopleMembers.key(planet, city), Map.of()).values().stream()
                .map(level::getEntity).filter(CreatureEntity.class::isInstance).map(CreatureEntity.class::cast).toList();
    }
}
