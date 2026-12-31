package dev.primordia.neoforge.voyage.people;

import dev.primordia.core.faction.Side;
import dev.primordia.core.galaxy.PlanetCharacter;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.deep.CityLight;
import dev.primordia.core.galaxy.people.Cities;
import dev.primordia.core.galaxy.people.City;
import dev.primordia.core.galaxy.people.CityDeals;
import dev.primordia.core.galaxy.people.CityRules;
import dev.primordia.core.galaxy.people.PlanetPeople;
import dev.primordia.core.voyage.fight.StarWar;
import dev.primordia.core.voyage.headquarters.CapitalSites;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.HqFights;
import dev.primordia.neoforge.voyage.StarWars;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * An empire's cities on the world of each star it lives on, and the war for them, after Spore ({@link StarWar}). They are
 * cities like a planet's own people's ({@link PlanetCities}), with the empire's people in them. Their engines fire on
 * the ships of any town the empire is hostile to. A town at war with it bombs a city until its white flag goes up, then
 * takes it or destroys it; with none left the star is the town's ({@link StarWars#won}).
 */
public final class EmpireCities {
    private EmpireCities() {}

    private static final ServerScoped<Map<String, StarWar.Siege>> sieges = ServerScoped.of(HashMap::new); // memory-only: a city left alone for a minute has mended
    /** Planets with no room for a city, so it is looked for once. */
    private static final ServerScoped<Set<String>> full = ServerScoped.of(HashSet::new); // memory-only: worked out from the recipe

    /** In blocks: how near one of a headquarters' great guns a bomb falls to hurt it. */
    private static final double GUN_REACH = 14;

    static void clear() {
        sieges.get().clear();
        full.get().clear();
        foreseen.get().clear();
    }

    private static long now(MinecraftServer server) {
        return server.getTickCount() / 20;
    }

    /** An empire's cities, founded when the world it lives on is first open to anyone. */
    static Optional<PlanetPeople> found(PlanetLevel level) {
        MinecraftServer server = level.getServer();
        String planet = level.dimension().location().toString();
        if (!PlanetPeoples.on() || full.get().contains(planet)) return Optional.empty();
        StarWars.Plan plan = StarWars.plan(server, planet).orElse(null);
        if (plan == null) return Optional.empty();
        long seed = seed(level.recipe()), today = WorldClock.day(server);
        // What was foreseen from space is the same, and may have taken a while.
        Foreseen f = foreseen.get().get(planet);
        Cities made = (f != null && f.plan.equals(plan) && f.cities.isDone() ? f.cities.getNow(Optional.empty()) : settled(level.recipe(), plan, capital(server, planet, plan))).orElse(null);
        if (made == null) {
            full.get().add(planet);
            return Optional.empty();
        }
        if (!plan.team().isEmpty()) for (City c : made.cities()) made = made.city(c.index(), x -> CityDeals.keeps(x, plan.team(), today));
        StarWars.settled(server, planet, plan.empire());
        return Optional.of(new PlanetPeople(planet, seed, today, List.of(), List.of()).withCities(made));
    }

    private static long seed(PlanetRecipe r) {
        return r.seed() ^ 0xC17135L;
    }

    /** Whether the first of the cities an empire has on a world is its headquarters, which takes more ground. */
    private static boolean capital(MinecraftServer server, String planet, StarWars.Plan plan) {
        return plan.grown() && plan.team().isEmpty() && Capitals.due(server, planet).filter(d -> d.getKey().equals(plan.empire())).isPresent();
    }

    private static Optional<Cities> settled(PlanetRecipe r, StarWars.Plan plan, boolean capital) {
        List<PlanetCharacter.Place> first = !capital ? List.of() : CapitalSites.best(r, seed(r))
                .map(s -> List.of(new PlanetCharacter.Place(s.x(), s.z(), s.turn(), dev.primordia.core.galaxy.PeoplePlaces.city(), 0))).orElse(List.of());
        return CityRules.settled(r, seed(r), plan.empire().hashCode() * 0x9E3779B97F4A7C15L, plan.cities(), plan.grown(), first);
    }

    // ---- as seen from space -----------------------------------------------------------------------------------

    private record Foreseen(StarWars.Plan plan, CompletableFuture<Optional<Cities>> cities) {}

    /** Cities an empire has on worlds nobody has landed on yet, so their lights are where the cities will be found. */
    private static final ServerScoped<Map<String, Foreseen>> foreseen = ServerScoped.of(HashMap::new); // memory-only: worked out from the recipe

    /** Works out where an empire's cities stand on a world nobody has landed on, away from the server's own thread. Done at once for any other. */
    public static CompletableFuture<?> foresee(MinecraftServer server, PlanetRecipe r) {
        String planet = r.id().dimension();
        StarWars.Plan plan = !PlanetPeoples.on() || PlanetPeoples.of(server, planet).isPresent() || CityRules.found(r).isPresent() ? null : StarWars.plan(server, planet).orElse(null);
        if (plan == null) {
            foreseen.get().remove(planet);
            return CompletableFuture.completedFuture(null);
        }
        boolean capital = capital(server, planet, plan);
        return foreseen.get().compute(planet, (k, was) -> was != null && was.plan.equals(plan) ? was
                : new Foreseen(plan, CompletableFuture.supplyAsync(() -> settled(r, plan, capital), Util.backgroundExecutor()).exceptionally(e -> Optional.empty()))).cities;
    }

    /** The standing cities of a made planet as lights on its globe, whoever built them, as seen by {@code team}. */
    public static List<CityLight> seen(MinecraftServer server, PlanetRecipe r, String team) {
        if (!PlanetPeoples.on()) return List.of();
        String planet = r.id().dimension();
        PlanetPeople p = PlanetPeoples.of(server, planet).orElse(null);
        if (p != null) return p.cities().map(all -> all.cities().stream().filter(c -> !c.book().ruin()).map(c -> CityLight.of(c, PlanetRecipe.EDGE,
                c.book().owner().map(o -> o.equals(team) ? CityLight.Who.YOURS : CityLight.Who.OTHERS)
                        .orElseGet(() -> holder(server, p, c).isPresent() ? CityLight.Who.EMPIRE : CityLight.Who.PEOPLE))).toList()).orElse(List.of());
        Optional<Cities> own = CityRules.found(r);
        if (own.isPresent()) return own.get().cities().stream().map(c -> CityLight.of(c, PlanetRecipe.EDGE, CityLight.Who.PEOPLE)).toList();
        Foreseen f = foreseen.get().get(planet);
        if (f == null) return List.of();
        CityLight.Who who = f.plan.team().isEmpty() ? CityLight.Who.EMPIRE : f.plan.team().equals(team) ? CityLight.Who.YOURS : CityLight.Who.OTHERS;
        return f.cities.getNow(Optional.empty()).map(all -> all.cities().stream().map(c -> CityLight.of(c, PlanetRecipe.EDGE, who)).toList()).orElse(List.of());
    }

    /** The empire that lives in this city now: it holds the star, its people built the city, and no town has it. */
    static Optional<String> holder(MinecraftServer server, PlanetPeople p, City c) {
        if (c.book().ruin() || c.book().owner().isPresent() || StarWars.builder(server, p.planet()).isEmpty()) return Optional.empty();
        return StarWars.holder(server, p.planet());
    }

    /** The empire that lives in a city feels a deed of a team's there, if one does and the team is a town. */
    static void felt(MinecraftServer server, PlanetPeople p, City c, String team, String deed) {
        UUID town = town(team);
        if (town != null) holder(server, p, c).ifPresent(e -> dev.primordia.neoforge.voyage.Standing.feel(server, town, e, deed));
    }

    /** How a city that is an empire's, or a town's for good, takes a team's ship; empty for any other. */
    static Optional<CityRules.Welcome> welcome(MinecraftServer server, PlanetPeople p, City c, String team) {
        if (c.book().owner().isPresent()) return Optional.of(CityRules.Welcome.CROWD);
        String empire = holder(server, p, c).orElse(null);
        if (empire == null) return Optional.empty();
        UUID town = town(team);
        if (town == null || !StarWars.hostile(server, town, empire)) return Optional.of(CityRules.Welcome.CROWD);
        return Optional.of(flagged(p, c) ? CityRules.Welcome.INDOORS : CityRules.Welcome.GUNS); // nobody shoots from under a white flag
    }

    @Nullable
    private static UUID town(String team) {
        return Side.parse(team).filter(s -> s.is(Side.TOWN)).map(s -> UUID.fromString(s.id())).orElse(null);
    }

    /** Whether a white flag is up over a city. */
    static boolean flagged(PlanetPeople p, City c) {
        var capital = Capitals.of(p.planet(), c);
        if (capital != null) return HqFights.flagged(capital.empire());
        StarWar.Siege s = sieges.get().get(PlanetCities.key(p, c));
        return s != null && !s.flag().isEmpty();
    }

    /** Whether the engine on a corner stands now. */
    static boolean stands(PlanetLevel level, PlanetPeople p, City c, int corner) {
        var capital = Capitals.of(p.planet(), c);
        if (capital != null) return HqFights.stands(capital.empire(), corner);
        StarWar.Siege s = sieges.get().get(PlanetCities.key(p, c));
        return s == null || s.stands(corner, now(level.getServer()));
    }

    // ---- the war ----------------------------------------------------------------------------------------------

    /** A ship's bomb came down in a city. Whether it is an empire's or a town's own, so nothing else is made of it. */
    static boolean bombed(PlanetLevel level, PlanetPeople p, City c, Vec3 at, ServerPlayer by) {
        MinecraftServer server = level.getServer();
        if (c.book().owner().isPresent()) return true; // a town's: nobody's bombs hurt it
        String empire = holder(server, p, c).orElse(null);
        if (empire == null) return false;
        var town = RivalCities.townOf(server, by.getUUID()).orElse(null);
        if (town == null || !StarWars.atWar(server, town.id(), empire)) {
            Notify.bar(by, Notify.Tone.NOTE, "voyage.star_war.no_war", StarWars.name(empire));
            return true;
        }
        Optional<String> barred = StarWars.barred(server, p.planet(), town.id(), empire);
        if (barred.isPresent()) {
            Notify.bar(by, Notify.Tone.NOTE, barred.get());
            return true;
        }
        if (Capitals.of(p.planet(), c) != null) {
            capital(level, p, c, at, by, town.id());
            return true;
        }
        String team = Side.town(town.id()).key(), key = PlanetCities.key(p, c);
        long now = now(server);
        int rank = StarWars.rank(by);
        StarWar.Siege s = sieges.get().computeIfAbsent(key, k -> new StarWar.Siege());
        for (int i = 0; i < c.engines(); i++) {
            Vec3 corner = PlanetCities.corner(p, c, i);
            if (Math.hypot(corner.x - at.x, corner.z - at.z) > StarWar.ENGINE_REACH || !s.stands(i, now)) continue;
            s.knock(i, now);
            level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, corner.x, corner.y + 1, corner.z, 1, 0, 0, 0, 0);
        }
        switch (s.bomb(team, c.size(), rank, now)) {
            case HURT -> {
                PlanetCities.alarm(level, p, c, team);
                Notify.bar(by, Notify.Tone.NOTE, "voyage.star_war.hurt", c.name(), (int) Math.round(100 * (1 - s.worn(team, c.size(), rank))));
            }
            case FLAG -> {
                flag(level, p, c, true);
                StarWars.flagged(server, town.id(), p.planet(), empire);
                for (ServerPlayer o : near(level, p, c, town.id())) {
                    Notify.title(o, Notify.text("voyage.star_war.flag_title"), Notify.text("voyage.star_war.flag", c.name()));
                    Notify.chat(o, Notify.Tone.NEWS, "voyage.star_war.flag_how", c.name(), StarWar.HOLD_SECONDS);
                }
            }
            case UNDER_FLAG -> Notify.bar(by, Notify.Tone.DANGER, "voyage.star_war.under_flag", c.name());
            case ANOTHERS -> Notify.bar(by, Notify.Tone.NOTE, "voyage.star_war.anothers", c.name());
            case DESTROYED -> {
                sieges.get().remove(key);
                PlanetCities.edit(server, p.planet(), c.index(), CityDeals::ruined);
                PlanetCities.relaid(level, p, c);
                StarWars.razed(by, town.id(), empire);
                tell(level, p, c, town.id(), "voyage.star_war.destroyed", c.name());
                over(server, p.planet(), town.id());
            }
        }
        return true;
    }

    /** A bomb on an empire's headquarters: only once the other towns at the star are taken or gone, and then by its own rules ({@link HqFights}). */
    private static void capital(PlanetLevel level, PlanetPeople p, City c, Vec3 at, ServerPlayer by, UUID town) {
        MinecraftServer server = level.getServer();
        for (PlanetPeople o : at(server, StarWars.star(server, p.planet()))) for (City x : o.cities().orElseThrow().cities()) {
            if (o.planet().equals(p.planet()) && x.index() == c.index() || holder(server, o, x).isEmpty()) continue;
            Notify.bar(by, Notify.Tone.NOTE, "voyage.home_war.towns_first", x.name());
            return;
        }
        var field = Capitals.field(server, p.planet()).orElse(null);
        if (field == null) return;
        Optional<String> barred = HqFights.barred(server, town, field);
        if (barred.isPresent()) {
            Notify.bar(by, Notify.Tone.NOTE, barred.get());
            return;
        }
        int gun = -1;
        double best = GUN_REACH;
        for (int i = 0; i < c.engines(); i++) {
            Vec3 g = PlanetCities.corner(p, c, i);
            double far = Math.hypot(g.x - at.x, g.z - at.z);
            if (far > best || !HqFights.stands(field.empire(), i)) continue;
            gun = i;
            best = far;
        }
        var hit = HqFights.bomb(by, town, field, gun);
        if (hit == dev.primordia.core.voyage.headquarters.HqFight.Hit.GUN_OUT) {
            Vec3 g = PlanetCities.corner(p, c, gun);
            level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, g.x, g.y + 1, g.z, 1, 0, 0, 0, 0);
        }
        PlanetCities.alarm(level, p, c, Side.town(town).key());
    }

    /** An empire's headquarters was destroyed under its white flag. */
    public static void razed(net.minecraft.server.level.ServerLevel in, String planet) {
        PlanetPeople p = PlanetPeoples.of(in.getServer(), planet).orElse(null);
        var capital = Capitals.on(planet);
        if (!(in instanceof PlanetLevel level) || p == null || capital == null) return;
        PlanetCities.edit(in.getServer(), planet, capital.city(), CityDeals::ruined);
        PlanetCities.relaid(level, p, PlanetCities.now(in.getServer(), p, capital.city()));
    }

    /** Puts up or takes down the white flag over an empire's headquarters. */
    public static void flag(net.minecraft.server.level.ServerLevel in, String planet, boolean up) {
        PlanetPeople p = PlanetPeoples.of(in.getServer(), planet).orElse(null);
        var capital = Capitals.on(planet);
        if (in instanceof PlanetLevel level && p != null && capital != null) flag(level, p, PlanetCities.now(in.getServer(), p, capital.city()), up);
    }

    private static List<ServerPlayer> near(PlanetLevel level, PlanetPeople p, City c, UUID town) {
        return level.players().stream().filter(o -> !o.isSpectator() && o.isAlive() && PlanetCities.out(p, c, o.getX(), o.getZ()) <= StarWar.NEAR
                && RivalCities.townOf(level.getServer(), o.getUUID()).filter(t -> t.id().equals(town)).isPresent()).toList();
    }

    private static void tell(PlanetLevel level, PlanetPeople p, City c, UUID town, String key, Object... args) {
        near(level, p, c, town).forEach(o -> Notify.chat(o, Notify.Tone.NEWS, key, args));
    }

    /** Once a second for a city near somebody: it smokes as it wears, mends, and is handed over. */
    static void second(PlanetLevel level, PlanetPeople p, City c) {
        String key = PlanetCities.key(p, c);
        StarWar.Siege s = sieges.get().get(key);
        if (s == null) return;
        MinecraftServer server = level.getServer();
        long now = now(server);
        UUID town = s.flag().isEmpty() ? null : town(s.flag());
        if (town != null && s.won(now) && !near(level, p, c, town).isEmpty()) {
            sieges.get().remove(key);
            flag(level, p, c, false);
            String empire = holder(server, p, c).orElse(null);
            // Peace, or the star gone to somebody else, while the flag was up: nothing is handed over.
            if (empire == null || !StarWars.atWar(server, town, empire) || StarWars.barred(server, p.planet(), town, empire).isPresent()) return;
            String team = Side.town(town).key();
            PlanetCities.edit(server, p.planet(), c.index(), x -> CityDeals.keeps(x, team, WorldClock.day(server)));
            tell(level, p, c, town, "voyage.star_war.taken", c.name(), dev.primordia.neoforge.money.Money.text(CityDeals.tribute(c)));
            over(server, p.planet(), town);
            return;
        }
        if (s.quiet(now)) {
            sieges.get().remove(key);
            if (town != null) flag(level, p, c, false);
            return;
        }
        if (town != null) level.sendParticles(ParticleTypes.CLOUD, c.x() + 0.5, c.y() + 8, c.z() + 0.5, 12, 0.3, 3, 0.3, 0.01);
        else level.sendParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, c.x() + 0.5, c.y() + 6, c.z() + 0.5, 6, 12, 2, 12, 0.02);
    }

    /** The white flag over the square's bell, or where a headquarters has its own place for it. It never takes the place of another block. */
    private static void flag(PlanetLevel level, PlanetPeople p, City c, boolean up) {
        var capital = Capitals.of(p.planet(), c);
        BlockPos at = capital == null ? new BlockPos(c.x(), c.y() + 3, c.z()) : Capitals.flag(level.getServer(), p.planet(), capital);
        if (level.isLoaded(at) && (up ? level.isEmptyBlock(at) : level.getBlockState(at).is(Blocks.WHITE_BANNER))) level.setBlock(at, up ? Blocks.WHITE_BANNER.defaultBlockState() : Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    /** With no city of the empire's left standing at the star, it is won. */
    private static void over(MinecraftServer server, String planet, UUID town) {
        int star = StarWars.star(server, planet);
        for (PlanetPeople p : at(server, star))
            for (City c : p.cities().orElseThrow().cities()) if (holder(server, p, c).isPresent()) return;
        // Their station still holds the star: only taking that wins it.
        String empire = StarWars.holder(server, planet).orElse(null);
        if (empire != null && HqFights.holdsStar(server, star, empire)) {
            HqFights.stationHolds(server, town, empire);
            return;
        }
        StarWars.won(server, town, planet);
    }

    /** The worlds of a star that empires' people live on in cities. */
    private static List<PlanetPeople> at(MinecraftServer server, int star) {
        return PlanetPeoplesData.get(server).get().values().stream().filter(p -> p.cities().isPresent() && StarWars.star(server, p.planet()) == star && StarWars.builder(server, p.planet()).isPresent()).toList();
    }

    /**
     * A star passed from an empire to a town: the cities still standing there are the town's. Of a bought star's some
     * stay and the rest leave with their empire, the last founded first.
     */
    public static void passed(MinecraftServer server, int star, UUID town, boolean bought) {
        String team = Side.town(town).key();
        long today = WorldClock.day(server);
        for (PlanetPeople p : at(server, star)) {
            Cities all = p.cities().orElseThrow();
            int standing = (int) all.cities().stream().filter(c -> !c.book().ruin() && c.book().owner().isEmpty()).count(), stay = bought ? StarWar.kept(standing) : standing;
            for (City c : all.cities()) {
                if (c.book().ruin() || c.book().owner().isPresent()) continue;
                sieges.get().remove(PlanetCities.key(p, c));
                all = all.city(c.index(), stay-- > 0 ? x -> CityDeals.keeps(x, team, today) : CityDeals::ruined);
            }
            PlanetPeoples.put(server, p.withCities(all));
        }
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** As if a city under its white flag had been left alone for long enough. */
    public static void forTestsHold(PlanetLevel level, int city) {
        PlanetPeople p = PlanetPeoples.ensure(level).orElseThrow();
        City c = PlanetCities.now(level.getServer(), p, city);
        StarWar.Siege s = sieges.get().get(PlanetCities.key(p, c));
        if (s != null) s.waited(StarWar.HOLD_SECONDS);
        second(level, p, c);
    }

    /** As if a town had taken a city. */
    public static void forTestsTake(PlanetLevel level, int city, UUID town) {
        PlanetCities.edit(level.getServer(), level.dimension().location().toString(), city, x -> CityDeals.keeps(x, Side.town(town).key(), 0));
    }

    public static void forTestsClear() {
        clear();
    }
}
