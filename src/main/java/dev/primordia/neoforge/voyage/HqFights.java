package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.StarMemory;
import dev.primordia.core.voyage.headquarters.HqFight;
import dev.primordia.core.voyage.headquarters.HqPlace;
import dev.primordia.core.voyage.headquarters.HqPlan;
import dev.primordia.core.voyage.ship.Combat;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.war.TownWars;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.tribe.ThrownSpear;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.headquarters.HeadquartersData;
import dev.primordia.neoforge.voyage.headquarters.HqVisits;
import dev.primordia.neoforge.voyage.headquarters.Stations;
import dev.primordia.neoforge.voyage.people.Capitals;
import dev.primordia.neoforge.voyage.people.EmpireCities;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Taking an empire's headquarters by force ({@link HqFight}), at a city and at a station alike: the guard outside, the four
 * great guns, and the leader's hall on foot. A city's bombs come from {@link EmpireCities}, a station's guns are
 * {@link HqGun}. Won, the home star is the town's through {@link StarWars#won}, the empire's other stars go free and the
 * empire ends.
 */
public final class HqFights {
    private HqFights() {}

    public static final DeferredHolder<EntityType<?>, EntityType<HqGun>> GUN = Voyage.ENTITIES.register("headquarters_gun",
            // Wider than any model's gun, so that a shot meets it before the gun's own blocks; it sees over the top of them.
            () -> EntityType.Builder.<HqGun>of(HqGun::new, MobCategory.MISC).sized(9, 8).eyeHeight(7.8f).clientTrackingRange(16).updateInterval(20).fireImmune().build("headquarters_gun"));

    /** In blocks: how near a station's middle a ship is before its guns are out, and how far a guard throws. */
    private static final double GUNS_OUT = 260, THROWS = 18;
    private static final int THROW_EVERY = 2;
    private static final double SPEAR = 4;

    /**
     * Where a headquarters stands, whichever form it has.
     *
     * @param planet the world it is on, or whose sky it is in
     * @param at     the middle of its plan
     */
    public record Field(ServerLevel level, String empire, int star, String planet, HqPlan plan, BlockPos at, HqPlan.Box room, boolean city) {
        Vec3 in(HqPlan.Spot s) {
            return new Vec3(at.getX() + s.x(), at.getY() + s.y(), at.getZ() + s.z());
        }

        double out(Vec3 p) {
            HqPlan.Box b = room.moved(at.getX(), at.getY(), at.getZ());
            double dx = Math.max(0, Math.max(b.x0() - p.x, p.x - b.x1() - 1)), dz = Math.max(0, Math.max(b.z0() - p.z, p.z - b.z1() - 1));
            double dy = city ? 0 : Math.max(0, Math.max(b.y0() - p.y, p.y - b.y1() - 1));
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }

        /** Whether a guard keeps the leader's hall: in it, or one of the two by the leader, who in a city stand before its door. */
        boolean keepsHall(CreatureEntity guard) {
            return in(HqPlace.SEAT, guard.position()) || plan.all(HqPlan.Use.GUARD).limit(2).anyMatch(s -> in(s).distanceTo(guard.position()) < 12);
        }

        boolean in(HqPlace place, Vec3 p) {
            return plan.placeAt(p.x - at.getX(), p.y - at.getY(), p.z - at.getZ()).filter(place::equals).isPresent();
        }
    }

    private record Fight(HqFight now, int star, String planet, boolean city) {}

    private static final ServerScoped<Map<String, Fight>> fights = ServerScoped.of(HashMap::new); // memory-only: one left alone for a minute has mended
    private static final ServerScoped<Map<String, List<HqGun>>> guns = ServerScoped.of(HashMap::new); // memory-only: entities shown now, by empire

    public static void register(IEventBus modBus) {
        modBus.addListener((EntityAttributeCreationEvent e) -> e.put(GUN.get(), net.minecraft.world.entity.LivingEntity.createLivingAttributes().build()));
        WorldClock.every(20, HqFights::second);
    }

    // ---- asked by others --------------------------------------------------------------------------------------

    /** Whether the white flag is up at an empire's headquarters. */
    public static boolean flagged(String empire) {
        Fight f = fights.get().get(empire);
        return f != null && f.now.flag();
    }

    /** Whether it is up for this town, so that nothing there is shut to it. */
    public static boolean flagged(String empire, UUID town) {
        return flagged(empire) && fights.get().get(empire).now.town().equals(town.toString());
    }

    /** Whether a town fights for it now. */
    public static boolean fought(String empire) {
        return fights.get().containsKey(empire);
    }

    /** Which of its great guns are out. */
    public static int[] out(String empire) {
        Fight f = fights.get().get(empire);
        return f == null ? new int[0] : java.util.stream.IntStream.range(0, HqFight.GUNS).filter(i -> !f.now.stands(i)).toArray();
    }

    /** Everyone in a station's sky is told how it looks. */
    private static void show(MinecraftServer server, int star) {
        Galaxies.galaxy(server).star(star).ifPresent(s -> Deep.changed(server, s));
    }

    /** Whether one of its great guns stands. */
    public static boolean stands(String empire, int gun) {
        Fight f = fights.get().get(empire);
        return f == null || f.now.stands(gun);
    }

    /** Whether a star is where an empire has its headquarters, city or station. */
    static boolean home(MinecraftServer server, int star, String empire) {
        EmpireGen.Realm r = EmpireRealms.realms(server).get(empire);
        return r != null && r.home() == star && HqVisits.has(server, star, empire);
    }

    /** Whether a station still has to be taken on foot before its star can be won: bombs on the world below don't take it. */
    public static boolean holdsStar(MinecraftServer server, int star, String empire) {
        return Stations.comes(server, star, empire);
    }

    static void tell(MinecraftServer server, UUID town, String key, String empire) {
        Empires.tell(server, town, Notify.Tone.NEWS, key, name(empire));
    }

    /** The world below a station is taken or gone, and the station still stands. */
    public static void stationHolds(MinecraftServer server, UUID town, String empire) {
        tell(server, town, "voyage.home_war.station_holds", empire);
    }

    /** Why a town may not fight for a headquarters, as the message that says so: what bars it from the star, or another town's bond with the empire, unless the two are at war. */
    public static Optional<String> barred(MinecraftServer server, UUID town, Field at) {
        Optional<String> star = StarWars.barred(server, at.planet, town, at.empire);
        if (star.isPresent()) return star;
        return bound(server, town, at.empire) ? Optional.of("voyage.home_war.bond") : Optional.empty();
    }

    /** Whether another town, one this one isn't at war with, has a Partnership or a Union with an empire. */
    static boolean bound(MinecraftServer server, UUID town, String empire) {
        return HeadquartersData.get(server).bound(empire).stream().anyMatch(t -> !t.equals(town) && TownSavedData.get(server).get(t).isPresent() && TownWars.war(server, town, t).isEmpty());
    }

    private static String name(String empire) {
        return Empires.get(empire).map(Empire::name).orElse("?");
    }

    private static HqFight of(MinecraftServer server, String empire, int star, String planet, boolean city) {
        return fights.get().computeIfAbsent(empire, k -> {
            int step = Galaxies.galaxy(server).star(star).map(s -> Voids.strength(server, s)).orElse(0), stars = EmpireLand.of(EmpireRealms.land(server), empire).size();
            return new Fight(city ? HqFight.city(step, stars) : HqFight.station(step, stars), star, planet, city);
        }).now;
    }

    // ---- hitting it -------------------------------------------------------------------------------------------

    /**
     * A bomb of a town's, at war with the empire and free to fight here, fell on its capital.
     *
     * @param gun the gun it fell by, or -1
     */
    public static HqFight.Hit bomb(ServerPlayer by, UUID town, Field at, int gun) {
        HqFight f = of(by.server, at.empire, at.star, at.planet, true);
        HqFight.Hit hit = f.bomb(town.toString(), gun);
        said(by, town, at, f, hit);
        if (hit == HqFight.Hit.DESTROYED) {
            fights.get().remove(at.empire);
            razed(by, town, at);
        }
        return hit;
    }

    /** A ship's weapon hit one of a station's guns. Whether it did anything. */
    static boolean shot(HqGun gun, ShipShot shot, float amount) {
        if (!(shot.getEntity() instanceof ServerPlayer by) || !(gun.level() instanceof ServerLevel deep)) return false;
        Field at = Stations.field(deep.getServer(), gun.empire).orElse(null);
        Town town = Voyage.town(by).orElse(null);
        if (at == null || town == null) return false;
        if (!StarWars.atWar(by.server, town.id(), gun.empire)) {
            Notify.bar(by, Notify.Tone.NOTE, "voyage.star_war.no_war", name(gun.empire));
            return false;
        }
        Optional<String> barred = barred(by.server, town.id(), at);
        if (barred.isPresent()) {
            Notify.bar(by, Notify.Tone.NOTE, barred.get());
            return false;
        }
        HqFight f = of(by.server, gun.empire, at.star, at.planet, false);
        HqFight.Hit hit = f.shot(town.id().toString(), gun.number, amount, Combat.kind(shot.weapon));
        said(by, town.id(), at, f, hit);
        if (!f.stands(gun.number) || f.hits() == 1) show(by.server, at.star);
        if (!f.stands(gun.number)) {
            deep.sendParticles(ParticleTypes.EXPLOSION_EMITTER, gun.getX(), gun.getY() + 2, gun.getZ(), 1, 0, 0, 0, 0);
            gun.discard();
        }
        return hit != HqFight.Hit.ANOTHERS && hit != HqFight.Hit.UNDER_FLAG;
    }

    private static void said(ServerPlayer by, UUID town, Field at, HqFight f, HqFight.Hit hit) {
        String form = at.city ? "wall" : "shield";
        switch (hit) {
            case ANOTHERS -> Notify.bar(by, Notify.Tone.NOTE, "voyage.star_war.anothers", name(at.empire));
            case GUARD -> Notify.bar(by, Notify.Tone.NOTE, "voyage.home_war." + form, (int) Math.ceil(100 * f.guard()), f.gunsLeft());
            case GUARD_DOWN -> Notify.bar(by, Notify.Tone.NEWS, "voyage.home_war." + form + "_down", f.gunsLeft());
            case GUN -> Notify.bar(by, Notify.Tone.NOTE, "voyage.home_war.gun", f.gunsLeft());
            case GUN_OUT -> near(at, town).forEach(o -> Notify.bar(o, Notify.Tone.NEWS, "voyage.home_war.gun_out", f.gunsLeft()));
            case FLAG -> {
                StarWars.flagged(by.server, town, at.planet, at.empire);
                if (at.city) EmpireCities.flag(at.level, at.planet, true);
                for (ServerPlayer o : near(at, town)) {
                    Notify.title(o, Notify.text("voyage.star_war.flag_title"), Notify.text("voyage.home_war.flag", name(at.empire)));
                    Notify.chat(o, Notify.Tone.NEWS, at.city ? "voyage.home_war.flag_city" : "voyage.home_war.flag_station", HqFight.HALL_SECONDS);
                }
            }
            case UNDER_FLAG -> Notify.bar(by, Notify.Tone.DANGER, at.city ? "voyage.home_war.under_flag" : "voyage.home_war.go_in", name(at.empire));
            case DESTROYED -> {}
        }
    }

    private static List<ServerPlayer> near(Field at, UUID town) {
        return at.level.players().stream().filter(o -> !o.isSpectator() && o.isAlive() && at.out(o.position()) <= HqFight.NEAR
                && Voyage.town(o).filter(t -> t.id().equals(town)).isPresent()).toList();
    }

    // ---- the clock --------------------------------------------------------------------------------------------

    private static void second(MinecraftServer server) {
        station(server);
        for (var x : List.copyOf(fights.get().entrySet())) {
            String empire = x.getKey();
            Fight f = x.getValue();
            Field at = (f.city ? Capitals.field(server, f.planet) : Stations.field(server, empire)).filter(a -> a.empire.equals(empire)).orElse(null);
            UUID town = UUID.fromString(f.now.town());
            // Peace, or the star gone to somebody else, or another town's friend by now.
            boolean over = !EmpireRealms.empireAt(server, f.star, town).filter(empire::equals).isPresent() || !StarWars.atWar(server, town, empire) || at != null && barred(server, town, at).isPresent();
            List<ServerPlayer> near = at == null ? List.of() : near(at, town);
            boolean won = false;
            if (!over) {
                List<ServerPlayer> hall = at == null ? List.of() : near.stream().filter(p -> at.in(HqPlace.SEAT, p.position())).toList();
                List<CreatureEntity> guards = at == null || !f.now.flag() ? List.of() : guards(at);
                boolean guarded = guards.stream().anyMatch(at::keepsHall);
                won = f.now.second(!near.isEmpty(), !hall.isEmpty(), guarded);
                if (f.now.flag() && at != null) {
                    Vec3 flag = at.plan.all(HqPlan.Use.FLAG).findFirst().map(at::in).orElse(at.at.getCenter());
                    Strikes.far(at.level, ParticleTypes.CLOUD, flag.add(0, 3, 0), 12, 0.6);
                    at.plan.all(HqPlan.Use.GUN).limit(HqFight.GUNS).forEach(g -> Strikes.far(at.level, ParticleTypes.LARGE_SMOKE, at.in(g).add(0, 2, 0), 4, 1));
                    for (ServerPlayer p : hall) Notify.bar(p, guarded ? Notify.Tone.DANGER : Notify.Tone.NEWS, guarded ? "voyage.home_war.guarded" : "voyage.home_war.hall", f.now.hall(), HqFight.HALL_SECONDS);
                    if (server.getTickCount() / 20 % THROW_EVERY == 0) defend(guards, near);
                }
            }
            if (won) {
                end(server, empire, at);
                won(server, town, at, near.stream().filter(p -> at.in(HqPlace.SEAT, p.position())).findFirst().orElse(near.get(0)));
            } else if (over || f.now.mended()) {
                if (f.now.flag() || f.now.gunsLeft() < HqFight.GUNS) Empires.tell(server, town, Notify.Tone.NOTE, "voyage.home_war.mended", name(empire));
                end(server, empire, at);
            }
        }
    }

    private static void end(MinecraftServer server, String empire, @Nullable Field at) {
        Fight f = fights.get().remove(empire);
        if (f != null && f.city && f.now.flag() && at != null) EmpireCities.flag(at.level, at.planet, false);
        if (f != null && !f.city) show(server, f.star);
    }

    /** The guards of a headquarters who still stand. */
    private static List<CreatureEntity> guards(Field at) {
        HqPlan.Box b = at.room.moved(at.at.getX(), at.at.getY(), at.at.getZ());
        return at.level.getEntitiesOfClass(CreatureEntity.class, new AABB(b.x0(), b.y0(), b.z0(), b.x1() + 1, b.y1() + 1, b.z1() + 1), m -> m.isAlive() && !m.isDowned() && HqVisits.guard(m));
    }

    private static void defend(List<CreatureEntity> guards, List<ServerPlayer> near) {
        for (CreatureEntity g : guards)
            near.stream().filter(p -> !p.gameMode.isCreative() && !(p.getVehicle() instanceof ShipEntity) && g.distanceTo(p) <= THROWS && g.hasLineOfSight(p))
                    .min(java.util.Comparator.comparingDouble(g::distanceToSqr)).ifPresent(p -> ThrownSpear.launch(g, p, SPEAR));
    }

    // ---- a station's guns -------------------------------------------------------------------------------------

    /** Has the guns of each station out while a ship of a town its empire fights is near, and in again after. */
    private static void station(MinecraftServer server) {
        Map<String, Field> want = new HashMap<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!Deep.is(p.level()) || p.isSpectator() || !p.isAlive()) continue;
            Field at = Deep.systemOf(p).flatMap(s -> Stations.field(server, s.address())).orElse(null);
            if (at == null || at.at.getCenter().distanceTo(p.position()) > GUNS_OUT || flagged(at.empire) || EmpireRealms.empireAt(server, at.star, null).filter(at.empire::equals).isEmpty()) continue;
            if (Voyage.town(p).filter(t -> EmpireFleets.hostile(server, t.id(), at.empire)).isEmpty()) continue;
            want.put(at.empire, at);
            if (!guns.get().containsKey(at.empire)) Notify.bar(p, Notify.Tone.DANGER, "voyage.home_war.warned", name(at.empire));
        }
        for (String empire : List.copyOf(guns.get().keySet())) if (!want.containsKey(empire)) guns.get().remove(empire).forEach(HqGun::discard);
        want.forEach((empire, at) -> {
            List<HqGun> out = guns.get().computeIfAbsent(empire, k -> new ArrayList<>());
            out.removeIf(g -> g.isRemoved() || !stands(empire, g.number));
            List<HqPlan.Spot> spots = at.plan.all(HqPlan.Use.GUN).limit(HqFight.GUNS).toList();
            for (int i = 0; i < spots.size(); i++) {
                int number = i;
                Vec3 to = at.in(spots.get(i));
                if (!stands(empire, i) || out.stream().anyMatch(g -> g.number == number) || !at.level.isLoaded(BlockPos.containing(to))) continue;
                HqGun g = GUN.get().create(at.level);
                if (g == null) continue;
                g.empire = empire;
                g.number = i;
                g.setCustomName(Notify.text("voyage.home_war.gun_name"));
                g.moveTo(to.x, to.y - 1, to.z, spots.get(i).yaw(), 0);
                if (at.level.addFreshEntity(g)) out.add(g);
            }
        });
    }

    /** The nearest ship a gun fires on: one flown by somebody of a town its empire fights, in reach and in sight. */
    @Nullable
    static ShipEntity foe(HqGun gun, ServerLevel level) {
        if (flagged(gun.empire)) return null;
        return level.getEntitiesOfClass(ShipEntity.class, gun.getBoundingBox().inflate(HqFight.GUN_RANGE), s -> s.isAlive() && !s.crippled() && s.docked() == 0 && s.distanceTo(gun) <= HqFight.GUN_RANGE
                        && s.getPassengers().stream().anyMatch(e -> e instanceof ServerPlayer p && !p.gameMode.isCreative() && Voyage.town(p).filter(t -> EmpireFleets.hostile(p.server, t.id(), gun.empire)).isPresent())
                        && gun.hasLineOfSight(s))
                .stream().min(java.util.Comparator.comparingDouble(gun::distanceToSqr)).orElse(null);
    }

    // ---- won, or destroyed ------------------------------------------------------------------------------------

    /** The town holds the leader's hall: the home star is its own, the others go free, and the empire is no more. */
    private static void won(MinecraftServer server, UUID town, Field at, ServerPlayer by) {
        free(server, town, at.empire, at.star);
        // Every empire that knows the town remembers it as two stars taken: once here, and once with the star itself.
        remembered(server, town, at.empire, 1);
        Empires.tell(server, town, Notify.Tone.NEWS, "voyage.home_war.won", name(at.empire));
        winning = at.empire;
        try {
            StarWars.won(server, town, at.planet);
        } finally {
            winning = null;
        }
        VoyageMoments.homeWon(server, town, at, dev.primordia.core.moment.LightRing.Light.FORCE, by);
    }

    /** The empire whose home star changes hands right now, on the server's thread only: it has a scene of its own, and not a star's too. */
    @Nullable private static String winning;

    static boolean winning(String empire) { return empire.equals(winning); }

    /** The headquarters at a star as a place, while its plan is ready and its world open. */
    static Optional<Field> field(MinecraftServer server, int star) {
        return Stations.field(server, star).or(() -> EmpireRealms.raisedPlanet(server, star).flatMap(world -> Capitals.field(server, world)));
    }

    /** A headquarters was bombed on under its white flag: the empire is no more, and nobody has anything of it. */
    private static void razed(ServerPlayer by, UUID town, Field at) {
        MinecraftServer server = by.server;
        EmpireCities.razed(at.level, at.planet);
        StarWars.razed(by, town, at.empire);
        free(server, town, at.empire, -1); // its world and the towns' own cities on it stay as they are
        remembered(server, town, at.empire, 3);
        Empires.tell(server, town, Notify.Tone.NEWS, "voyage.home_war.razed", name(at.empire));
    }

    /** All an empire's stars but one are nobody's from now on, and it is ended for good. The people in their cities stay. */
    private static void free(MinecraftServer server, UUID town, String empire, int but) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        for (int star : EmpireLand.of(EmpireRealms.land(server), empire)) {
            if (star == but) continue;
            EmpireRealms.land(server).remove(star);
            d.raw.remove(star);
            Jobs.withdraw(server, town, star);
        }
        Optional.ofNullable(EmpireRealms.realms(server).get(empire)).ifPresent(r -> d.ended.add(r.home()));
        d.setDirty();
    }

    private static void remembered(MinecraftServer server, UUID town, String loser, int times) {
        for (var x : EmpireRealms.realms(server).entrySet()) {
            String other = x.getKey();
            if (other.equals(loser) || !Relations.ledger(server).known(Side.town(town), Empire.side(other))) continue;
            Standing.feel(server, town, other, EmpireDeeds.TOOK_THEIR_STAR,
                    times * StarMemory.heard(Standing.row(EmpireDeeds.TOOK_THEIR_STAR, x.getValue().empire()), Empires.between(server, other, loser) == Stance.ALLIED, false), null);
        }
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static void forTestsSecond(MinecraftServer server) {
        second(server);
    }

    public static List<HqGun> forTestsGuns(String empire) {
        return guns.get().getOrDefault(empire, List.of());
    }

    @Nullable
    public static HqFight forTestsFight(String empire) {
        Fight f = fights.get().get(empire);
        return f == null ? null : f.now;
    }

    public static void forTestsClear() {
        fights.get().clear();
        guns.get().values().forEach(l -> l.forEach(HqGun::discard));
        guns.get().clear();
    }
}
