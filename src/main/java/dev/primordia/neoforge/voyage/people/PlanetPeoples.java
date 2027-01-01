package dev.primordia.neoforge.voyage.people;

import dev.primordia.api.event.SpecimenEvent;
import dev.primordia.core.faction.Side;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.people.Camp;
import dev.primordia.core.galaxy.people.CampKit;
import dev.primordia.core.galaxy.people.City;
import dev.primordia.core.galaxy.people.CityRules;
import dev.primordia.core.galaxy.people.PeopleMemory;
import dev.primordia.core.galaxy.people.PeopleMood;
import dev.primordia.core.galaxy.people.PeopleRules;
import dev.primordia.core.galaxy.people.PeopleSim;
import dev.primordia.core.galaxy.people.PlanetPeople;
import dev.primordia.core.galaxy.people.UpliftRules;
import dev.primordia.core.voyage.SurveyRules;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.team.Teams;
import dev.primordia.neoforge.tribe.RivalCampBuilder;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.Voyage;
import dev.primordia.neoforge.voyage.TerraChunks;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.worldgen.PlanetChanges;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The camps of a planet's people (docs/planet-peoples.md, brief P5-a): the record in {@link PlanetPeoplesData} is the
 * truth, the camp's blocks and its members ({@link PeopleMembers}) are views of it.
 *
 * <ul>
 *   <li>A people's record is made the first time its planet is open, from what P1 dealt it.</li>
 *   <li>A camp is built the first time a player comes within {@link PeopleRules#BUILD_RANGE}, in the planet's own
 *       blocks, and its chunks are marked as somebody's so a prune keeps them.</li>
 *   <li>Its ground ({@link PeopleRules#GROUND} round the fire) is held: no player breaks or places there outside
 *       creative, a ship's sculpting and a colony's turning ground leave it be, and no colony is founded near.</li>
 *   <li>Its dawns pass only while a player is in its star system, with at most {@link PeopleRules#CATCH_UP} caught up.</li>
 *   <li>A team's first ship down near a camp is met with awe, fear or spears, by the camp's temper.</li>
 * </ul>
 */
public final class PlanetPeoples {
    private PlanetPeoples() {}

    static final int PERIOD = 20;

    /** Ships standing on the ground near a camp now, so a landing is noticed once: ship id. */
    private static final ServerScoped<Set<UUID>> landed = ServerScoped.of(HashSet::new); // memory-only: what stands where now
    /** Camps not built because claimed land lies under them, so each is logged once: planet#camp. */
    private static final ServerScoped<Set<String>> skipped = ServerScoped.of(HashSet::new); // memory-only: a log line each
    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
    /** The tag on a city's citizen lifted away: which city it came from, so setting it down there takes it home. */
    static final String LIFTED_FROM = "PrimordiaLiftedFromCity";

    public static void register() {
        // Weather lays no snow and strikes no real lightning on a camp's ground.
        dev.primordia.neoforge.worldgen.PlanetWeathers.addHeldGround((l, at) -> held(l, at));
        WorldClock.every(PERIOD, PlanetPeoples::tick);
        NeoForge.EVENT_BUS.addListener(PlanetPeoples::onBreak);
        NeoForge.EVENT_BUS.addListener(PlanetPeoples::onPlace);
        NeoForge.EVENT_BUS.addListener(PlanetPeoples::onUse);
        NeoForge.EVENT_BUS.addListener(PlanetPeoples::onExplode);
        NeoForge.EVENT_BUS.addListener(PlanetPeoples::onPiston);
        NeoForge.EVENT_BUS.addListener(PlanetPeoples::onClaim);
        NeoForge.EVENT_BUS.addListener((SpecimenEvent.Lifted e) -> lifted(e));
        NeoForge.EVENT_BUS.addListener((SpecimenEvent.Released e) -> released(e));
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> {
            landed.get().clear();
            skipped.get().clear();
        });
        PeopleMembers.register();
        PlanetCities.register();
        PlanetCitizens.register();
        PlanetRoads.register();
        CityVisits.register();
        Monoliths.register();
        PeopleDeals.register();
    }

    static boolean on() {
        return PrimordiaConfig.get(PrimordiaConfig.PLANET_PEOPLES);
    }

    // ---- the record -------------------------------------------------------------------------------------------

    public static Optional<PlanetPeople> of(MinecraftServer server, String planet) {
        return PlanetPeoplesData.get(server).of(planet);
    }

    static void put(MinecraftServer server, PlanetPeople p) {
        PlanetPeoplesData.get(server).put(p);
    }

    /** Changes one camp of a planet's people, if there is such a camp. */
    static void edit(MinecraftServer server, String planet, int camp, java.util.function.UnaryOperator<Camp> change) {
        of(server, planet).filter(p -> camp >= 0 && camp < p.camps().size()).ifPresent(p -> put(server, p.camp(camp, change)));
    }

    /** A planet's people, made from what its recipe dealt it the first time it is asked for. */
    static Optional<PlanetPeople> ensure(PlanetLevel level) {
        String planet = level.dimension().location().toString();
        Optional<PlanetPeople> have = of(level.getServer(), planet);
        if (have.isPresent()) return have;
        Optional<PlanetPeople> made = PeopleRules.found(level.recipe()).or(() -> EmpireCities.found(level));
        made.ifPresent(p -> put(level.getServer(), p));
        return made;
    }

    /** Whose a meeting, a memory or a stolen member is: a player's town, else their team, else their own. */
    public static String team(MinecraftServer server, UUID player) {
        var town = RivalCities.townOf(server, player);
        if (town.isPresent()) return Side.town(town.get().id()).key();
        var team = Teams.roster(server).teamOf(player);
        return team.map(t -> Side.team(t).key()).orElseGet(() -> Side.player(player).key());
    }

    /**
     * A player who joined a team or a town since a camp met them: what the camps remember of their own key is folded
     * into their new one, so neither their deeds nor their grudges are lost or counted twice. Only the player's own key
     * moves: a team key is left alone, since one member may be in a town while their teammates are not.
     */
    static void rekey(MinecraftServer server, ServerPlayer pl) {
        if (!(pl.level() instanceof PlanetLevel level)) return;
        String now = team(server, pl.getUUID());
        Optional<PlanetPeople> p = of(server, level.dimension().location().toString());
        if (p.isEmpty()) return;
        PlanetPeople out = p.get();
        out = PeopleMood.rekey(out, Side.player(pl.getUUID()).key(), now);
        if (out != p.get()) put(server, out);
    }

    /** Camps of a planet at Friendly with a town: each is one free House's worth of hands to its colony there. */
    public static int friends(MinecraftServer server, String planet, UUID town) {
        String team = Side.town(town).key();
        return of(server, planet).map(p -> (int) p.camps().stream().filter(c -> PeopleMood.band(c, team).atLeast(PeopleMood.Band.FRIENDLY)).count()
                + p.cities().map(all -> (int) all.cities().stream().filter(c -> dev.primordia.core.galaxy.people.CityDeals.band(c, team)
                        .atLeast(PeopleMood.Band.FRIENDLY)).count()).orElse(0)).orElse(0);
    }

    // ---- once a second ----------------------------------------------------------------------------------------

    static void tick(MinecraftServer server) {
        long today = WorldClock.day(server);
        Set<String> starsWithPlayers = new HashSet<>(), online = new HashSet<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            starsWithPlayers.add(Integer.toString(Galaxies.at(p).address()));
            online.add(team(server, p.getUUID()));
            rekey(server, p);
        }
        for (ServerLevel l : server.getAllLevels()) {
            if (!(l instanceof PlanetLevel level)) continue;
            Optional<PlanetPeople> found = ensure(level);
            if (found.isEmpty()) continue;
            PlanetPeople p = found.get();
            // Its dawns pass only while someone is in its star system.
            boolean here = PlanetId.ofDimension(p.planet()).map(id -> starsWithPlayers.contains(id.star())).orElse(false);
            List<PeopleSim.Event> events = List.of();
            if (here && p.day() < today) {
                UpliftRules.Lived r = live(level, p, today, online);
                p = r.people();
                events = r.camps();
                put(server, p);
                if (p.cities().isPresent()) PlanetCities.tell(level, p, r.cities());
                Monoliths.tell(level, p, r.raised());
            }
            for (Camp c : p.camps()) {
                if (p.grown(c.index())) PeopleMembers.hide(server, PeopleMembers.key(p.planet(), c.index()));
                else camp(level, p, c, events);
            }
            if (p.cities().isPresent()) PlanetCities.tick(level, of(server, p.planet()).orElse(p));
        }
        // Tribute is paid each day a member of the team is on, wherever the city's planet is.
        for (PlanetPeople p : List.copyOf(PlanetPeoplesData.get(server).get().values())) CityVisits.tribute(server, p, online, today);
    }

    /** A planet's dawns up to today, somebody being in its star system. */
    private static UpliftRules.Lived live(PlanetLevel level, PlanetPeople p, long today, Set<String> online) {
        MinecraftServer server = level.getServer();
        var world = new PeopleSim.World(p.camps().isEmpty() ? List.of() : PeopleRules.lands(level.recipe(), p), online,
                p.camps().isEmpty() ? List.of() : PeopleDeals.options(level, p));
        boolean[] vents = new boolean[0];
        if (p.cities().isPresent()) {
            int[] works = CityRules.vents(p.cities().get(), dev.primordia.neoforge.voyage.Climates.vents(server, p.planet()));
            vents = new boolean[works.length];
            for (int i = 0; i < works.length; i++) vents[i] = works[i] >= 0;
        }
        String star = PlanetId.ofDimension(p.planet()).map(PlanetId::star).orElse(""), raising = p.uplift().team();
        boolean teamHere = p.uplift().rising() && server.getPlayerList().getPlayers().stream()
                .anyMatch(pl -> Integer.toString(Galaxies.at(pl).address()).equals(star) && team(server, pl.getUUID()).equals(raising));
        return UpliftRules.live(p, today, world, vents, PrimordiaConfig.get(PrimordiaConfig.PEOPLES_REACH_SPACE), teamHere);
    }

    private static void camp(PlanetLevel level, PlanetPeople p, Camp c, List<PeopleSim.Event> events) {
        MinecraftServer server = level.getServer();
        double near = nearestPlayer(level, c);
        if (!c.built() && on() && near <= PeopleRules.BUILD_RANGE && loaded(level, c)) {
            build(level, p, c);
            int i = c.index();
            c = of(server, p.planet()).map(x -> x.camps().get(i)).orElse(c);
        }
        if (!c.built()) return;
        for (ServerPlayer pl : level.players())
            if (horizontal(pl.getX(), pl.getZ(), c) <= PeopleRules.SEEN && !c.seen().contains(team(server, pl.getUUID()))) {
                String team = team(server, pl.getUUID());
                edit(server, p.planet(), c.index(), x -> x.seenBy(team));
                Notify.bar(pl, Notify.Tone.NEWS, "voyage.people.camp_seen", c.name());
            }
        ships(level, p, c);
        CampAsks.tick(level, p, c);
        PeopleMembers.tick(level, p, c, near, events);
    }

    static boolean loaded(ServerLevel level, Camp c) {
        int r = PeopleRules.GROUND + 4;
        for (int dx = -r; dx <= r; dx += 8) for (int dz = -r; dz <= r; dz += 8)
            if (!level.isLoaded(new BlockPos(c.x() + dx, 0, c.z() + dz))) return false;
        return true;
    }

    static double horizontal(double x, double z, Camp c) {
        return Math.hypot(x - (c.x() + 0.5), z - (c.z() + 0.5));
    }

    static double nearestPlayer(ServerLevel level, Camp c) {
        double best = Double.MAX_VALUE;
        for (ServerPlayer pl : level.players()) if (!pl.isSpectator()) best = Math.min(best, horizontal(pl.getX(), pl.getZ(), c));
        return best;
    }

    // ---- building ---------------------------------------------------------------------------------------------

    /** The camp's fire, on the ground: where its plan's origin is. */
    static BlockPos fire(ServerLevel level, Camp c) {
        return new BlockPos(c.x(), level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c.x(), c.z()) - 1, c.z());
    }

    /**
     * Builds a camp in the planet's own blocks and records it built. Its chunks become somebody's for prune, and every
     * column of its ground is marked as used, so neither a ship's sculpting nor a colony's turning ground touches it.
     */
    static void build(PlanetLevel level, PlanetPeople p, Camp c) {
        PlanetRecipe recipe = level.recipe();
        // Never over claimed land: a claim made before camps were held (or by a command) keeps its blocks.
        int reach = PeopleRules.GROUND + 8;
        for (int cx = (c.x() - reach) >> 4; cx <= (c.x() + reach) >> 4; cx++)
            for (int cz = (c.z() - reach) >> 4; cz <= (c.z() + reach) >> 4; cz++)
                if (dev.primordia.neoforge.claim.Claims.map(level.getServer()).ownerAt(new dev.primordia.core.claim.ChunkRef(p.planet(), cx, cz)).isPresent()) {
                    if (skipped.get().add(p.planet() + "#" + c.index()))
                        LOG.warn("Primordia: camp {} of {} is not built: claimed land lies under it (chunk {}, {})", c.index(), p.planet(), cx, cz);
                    return;
                }
        BlockPos fire = new BlockPos(c.x(), Rivals.padY(level, c.x(), c.z()) - 1, c.z());
        BlockState ground = Building.stateOf(withNamespace(CampKit.ground(recipe, c.x(), c.z()))).orElse(null);
        BlockState under = Building.stateOf(withNamespace(recipe.palette().under())).orElse(net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState());
        RivalCampBuilder.buildPlan(level, fire, CampKit.plan(recipe, c, p.seed()), ground, under);
        int r = PeopleRules.GROUND;
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            if (dx * dx + dz * dz > r * r) continue;
            BlockPos at = new BlockPos(c.x() + dx, fire.getY(), c.z() + dz);
            TerraChunks.used(level, at);
            PlanetChanges.changed(level, level.getChunkAt(at));
        }
        edit(level.getServer(), p.planet(), c.index(), Camp::asBuilt);
    }

    private static String withNamespace(String id) {
        return id.contains(":") ? id : "minecraft:" + id;
    }

    /** The name of the camp a member belongs to, or "" for anything else. */
    public static String campName(Entity e) {
        if (e.getServer() == null) return "";
        if (PlanetCitizens.isCitizen(e)) return PlanetCitizens.cityOf(e).map(dev.primordia.core.galaxy.people.City::name).orElse("");
        return PeopleMembers.tagOf(e).flatMap(t -> of(e.getServer(), t.planet()).filter(p -> t.camp() < p.camps().size()).map(p -> p.camps().get(t.camp()).name())).orElse("");
    }

    // ---- held ground ------------------------------------------------------------------------------------------

    /** The camp whose held ground this is, if any. */
    public static Optional<Camp> campAt(Level level, double x, double z) {
        if (!(level instanceof PlanetLevel) || level.getServer() == null) return Optional.empty();
        return of(level.getServer(), level.dimension().location().toString())
                .flatMap(p -> p.camps().stream().filter(c -> c.built() && PeopleRules.held(c, x, z)).findFirst());
    }

    /** Whether a camp of a planet's people stands within {@code range} blocks of this spot. */
    public static boolean near(Level level, BlockPos pos, int range) {
        if (!(level instanceof PlanetLevel) || level.getServer() == null) return false;
        return of(level.getServer(), level.dimension().location().toString())
                .map(p -> p.camps().stream().anyMatch(c -> horizontal(pos.getX() + 0.5, pos.getZ() + 0.5, c) <= range) || PlanetCities.near(p, pos.getX(), pos.getZ(), pos.getX(), pos.getZ(), range)).orElse(false);
    }

    /** Whether a spot is in any camp's held ground; lean, as fluids ask it each time they spread on a planet. */
    public static boolean held(Level level, BlockPos pos) {
        if (!(level instanceof PlanetLevel) || level.getServer() == null) return false;
        PlanetPeople p = PlanetPeoplesData.get(level.getServer()).get().get(level.dimension().location().toString());
        if (p == null) return false;
        for (Camp c : p.camps()) if (c.built() && PeopleRules.held(c, pos.getX() + 0.5, pos.getZ() + 0.5)) return true;
        return PlanetCities.at(p, pos.getX() + 0.5, pos.getZ() + 0.5) != null;
    }

    /** Fluid never flows into held ground from outside it: lava or water poured by the ring stays out. */
    public static boolean fluidRefused(Level level, BlockPos from, BlockPos to) {
        if (!held(level, to) || held(level, from)) return false;
        // Stopped at a city's ring, it still counts as a flood, of whoever let it loose (Spore's "city flooded").
        if (level instanceof ServerLevel sl) {
            PlanetPeople p = PlanetPeoplesData.get(sl.getServer()).get().get(level.dimension().location().toString());
            dev.primordia.core.galaxy.people.City c = p == null ? null : PlanetCities.at(p, to.getX() + 0.5, to.getZ() + 0.5);
            if (c != null) CityVisits.floodReached(sl, c);
        }
        return true;
    }

    /** An explosion (TNT, a creeper, a ship's cannon) leaves held ground standing. */
    private static void onExplode(net.neoforged.neoforge.event.level.ExplosionEvent.Detonate e) {
        if (e.getLevel() instanceof PlanetLevel) e.getAffectedBlocks().removeIf(pos -> held(e.getLevel(), pos));
    }

    /** A piston never moves a block across the edge of held ground, either way. */
    private static void onPiston(net.neoforged.neoforge.event.level.PistonEvent.Pre e) {
        if (!(e.getLevel() instanceof Level level) || !(level instanceof PlanetLevel)) return;
        boolean inside = held(level, e.getPos());
        if (held(level, e.getFaceOffsetPos()) != inside) {
            e.setCanceled(true);
            return;
        }
        var helper = e.getStructureHelper();
        if (helper == null || !helper.resolve()) return;
        net.minecraft.core.Direction push = helper.getPushDirection();
        for (BlockPos at : helper.getToPush())
            if (held(level, at) != inside || held(level, at.relative(push)) != inside) {
                e.setCanceled(true);
                return;
            }
        for (BlockPos at : helper.getToDestroy())
            if (held(level, at) != inside) {
                e.setCanceled(true);
                return;
            }
    }

    /** No chunk within {@link PeopleRules#NO_COLONY} blocks of a camp's place, built or not, is claimed: a Claim Post, a totem or a command alike. */
    private static void onClaim(dev.primordia.api.event.ClaimEvent.Claim e) {
        if (nearClaim(e.getServer(), e.getChunk())) e.setCanceled(true);
    }

    static boolean nearClaim(MinecraftServer server, dev.primordia.core.claim.ChunkRef ch) {
        if (PlanetId.ofDimension(ch.dim()).isEmpty()) return false;
        Optional<PlanetPeople> p = of(server, ch.dim());
        if (p.isEmpty()) {
            // A planet open but not yet looked at this second: its people from its recipe.
            var key = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, net.minecraft.resources.ResourceLocation.parse(ch.dim()));
            if (server.getLevel(key) instanceof PlanetLevel level) p = ensure(level);
        }
        if (p.isEmpty()) return false;
        int minX = ch.x() << 4, minZ = ch.z() << 4;
        for (Camp c : p.get().camps()) {
            int dx = Math.max(0, Math.max(minX - c.x(), c.x() - (minX + 15))), dz = Math.max(0, Math.max(minZ - c.z(), c.z() - (minZ + 15)));
            if (dx * dx + dz * dz <= PeopleRules.NO_COLONY * PeopleRules.NO_COLONY) return true;
        }
        return PlanetCities.near(p.get(), minX, minZ, minX + 15, minZ + 15, CityRules.NO_COLONY);
    }

    private static boolean refused(Entity who, Level level, BlockPos pos) {
        if (!(who instanceof ServerPlayer p) || p.gameMode.isCreative()) return false;
        if (level instanceof ServerLevel sl && level.getBlockState(pos).is(Voyage.MONOLITH.get())) {
            if (!Monoliths.kept(p, sl, pos)) return false;
            Notify.bar(p, Notify.Tone.DANGER, "voyage.monolith.kept");
            return true;
        }
        Optional<Camp> c = campAt(level, pos.getX() + 0.5, pos.getZ() + 0.5);
        if (c.isPresent()) {
            Notify.bar(p, Notify.Tone.DANGER, "voyage.people.ground_held", c.get().name());
            return true;
        }
        Optional<City> city = PlanetCities.cityAt(level, pos.getX() + 0.5, pos.getZ() + 0.5);
        city.ifPresent(x -> Notify.bar(p, Notify.Tone.DANGER, "voyage.people.city_held", x.name()));
        return city.isPresent();
    }

    private static void onBreak(BlockEvent.BreakEvent e) {
        if (!(e.getLevel() instanceof Level level)) return;
        boolean monolith = e.getState().is(Voyage.MONOLITH.get());
        if (!refused(e.getPlayer(), level, e.getPos())) {
            if (monolith && level instanceof ServerLevel sl && e.getPlayer() instanceof ServerPlayer p) Monoliths.broken(p, sl, e.getPos());
            return;
        }
        e.setCanceled(true);
        if (monolith) return;
        // Nothing breaks, but trying is harm to the camp's huts and tools, and they remember it.
        if (e.getPlayer() instanceof ServerPlayer p)
            of(level.getServer(), level.dimension().location().toString()).ifPresent(pp -> campAt(level, e.getPos().getX() + 0.5, e.getPos().getZ() + 0.5)
                    .filter(Camp::built).ifPresent(c -> PeopleDeals.harmed(p, pp, c)));
    }

    private static void onPlace(BlockEvent.EntityPlaceEvent e) {
        if (e.getLevel() instanceof Level level && refused(e.getEntity(), level, e.getPos())) e.setCanceled(true);
    }

    /** Buckets, fire and bone meal change the land as placing does. */
    private static void onUse(PlayerInteractEvent.RightClickBlock e) {
        var item = e.getItemStack().getItem();
        if (!(item instanceof BucketItem || item instanceof FlintAndSteelItem || item instanceof BoneMealItem)) return;
        if (refused(e.getEntity(), e.getLevel(), e.getPos())) e.setCanceled(true);
    }

    // ---- a ship comes down ------------------------------------------------------------------------------------

    /**
     * A ship standing on the ground within {@link PeopleRules#SHIP_RANGE} of a camp: the first time for its team, the
     * camp meets it by its temper and remembers that. Each landing after is answered the same way.
     */
    static void ships(PlanetLevel level, PlanetPeople p, Camp c) {
        MinecraftServer server = level.getServer();
        double r = PeopleRules.SHIP_RANGE;
        AABB box = new AABB(c.x() - r, level.getMinBuildHeight(), c.z() - r, c.x() + r, level.getMaxBuildHeight(), c.z() + r);
        for (ShipEntity ship : level.getEntitiesOfClass(ShipEntity.class, box, s -> s.isAlive() && horizontal(s.getX(), s.getZ(), c) <= r)) {
            if (!ship.onGround()) {
                landed.get().remove(ship.getUUID());
                continue;
            }
            if (!landed.get().add(ship.getUUID())) continue;
            land(level, p, c, ship);
        }
    }

    /** A ship has come down by a camp. Only a team's ship is met: one with no owner (an empire's, a Corsair, a hulk) is not. Whether it was. */
    static boolean land(PlanetLevel level, PlanetPeople p, Camp c, ShipEntity ship) {
        MinecraftServer server = level.getServer();
        if (ship.owner() == null) return false;
        String team = team(server, ship.owner());
        Camp.Meeting how = c.met().get(team);
        if (how == null) {
            how = PeopleRules.meeting(c.trait(), p.seed(), c.index(), team);
            Camp.Meeting first = how;
            long day = WorldClock.day(server);
            edit(server, p.planet(), c.index(), x -> x.meeting(team, first));
            PeopleRules.memoryOf(first).ifPresent(kind -> PeopleDeals.remember(server, p.planet(), c.index(), team, kind, 1));
        }
        // The people cheer an allied team's ships for good.
        if (of(server, p.planet()).map(x -> x.allies().contains(team)).orElse(false)) how = Camp.Meeting.AWE;
        for (ServerPlayer pl : level.players())
            if (pl.distanceTo(ship) < 48 && team(server, pl.getUUID()).equals(team))
                Notify.bar(pl, how == Camp.Meeting.SPEARS ? Notify.Tone.DANGER : Notify.Tone.NEWS, switch (how) {
                    case AWE -> "voyage.people.meet_awe";
                    case FEAR -> "voyage.people.meet_fear";
                    case SPEARS -> "voyage.people.meet_spears";
                }, c.name());
        PeopleMembers.landed(level, c, ship, how);
        return true;
    }

    // ---- the beam ---------------------------------------------------------------------------------------------

    /**
     * Whether the Lift beam may take this member: never a chief or a raider, never one of a camp at its floor, and never
     * a camp's last young one by a team while another team, not at war with it, is Liked there (the floor between teams).
     */
    public static boolean liftable(CreatureEntity c, ServerPlayer by) {
        if (PlanetCitizens.isCitizen(c)) return citizenLiftable(c, by);
        Optional<PeopleMembers.Tag> t = PeopleMembers.tagOf(c);
        if (t.isEmpty() || t.get().chief() || t.get().raider() || c.getServer() == null) return false;
        MinecraftServer server = c.getServer();
        Optional<Camp> camp = of(server, t.get().planet()).filter(p -> t.get().camp() < p.camps().size()).map(p -> p.camps().get(t.get().camp()));
        if (camp.isEmpty() || camp.get().population() <= PeopleRules.FLOOR || Monoliths.guarded(by, t.get().planet(), t.get().camp(), -1)) return false;
        if ((t.get().young() || t.get().lost()) && camp.get().young() <= 1
                && PeopleMood.shielded(camp.get(), team(server, by.getUUID()), (a, b) -> PeopleDeals.atWar(server, a, b))) return false;
        return true;
    }

    /**
     * Whether the Lift beam may take one of a city's people: never its chief, keeper or guards, and never from a city the
     * floor between teams shields from this team (Liked by another team not at war with it).
     */
    static boolean citizenLiftable(CreatureEntity c, ServerPlayer by) {
        if (!CityVisits.roleOf(c).isEmpty() || c.getServer() == null) return false;
        MinecraftServer server = c.getServer();
        Optional<dev.primordia.core.galaxy.people.City> city = PlanetCitizens.cityOf(c);
        String planet = c.getPersistentData().getCompound(PlanetCitizens.TAG).getString(PlanetCitizens.T_PLANET);
        return city.isPresent() && !Monoliths.guarded(by, planet, -1, city.get().index())
                && !dev.primordia.core.galaxy.people.CityDeals.shielded(city.get(), team(server, by.getUUID()), (a, b) -> PeopleDeals.atWar(server, a, b));
    }

    /** One of a camp is lifted away: the camp is one fewer and remembers who did it. A city's citizen lifted is Spore's "citizen abducted". */
    static void lifted(SpecimenEvent.Lifted e) {
        if (!(e.getCreature() instanceof CreatureEntity c) || c.getServer() == null) return;
        if (PlanetCitizens.isCitizen(c)) {
            Optional<dev.primordia.core.galaxy.people.City> city = PlanetCitizens.cityOf(c);
            String planet = c.getPersistentData().getCompound(PlanetCitizens.TAG).getString(PlanetCitizens.T_PLANET);
            net.minecraft.nbt.CompoundTag was = c.getPersistentData().getCompound(PlanetCitizens.TAG).copy();
            c.getPersistentData().remove(PlanetCitizens.TAG);
            c.getPersistentData().put(LIFTED_FROM, was);
            PlanetCitizens.discardTracking(c);
            if (city.isPresent() && e.getPlayer().isPresent()) {
                String tm = team(c.getServer(), e.getPlayer().get().getUUID());
                CityVisits.remember(c.getServer(), planet, city.get().index(), tm, PeopleMemory.ABDUCTED, 1);
                of(c.getServer(), planet).ifPresent(p -> EmpireCities.felt(c.getServer(), p, city.get(), tm, dev.primordia.core.voyage.EmpireDeeds.CITIZEN_TAKEN));
                if (c.level() instanceof ServerLevel l) of(c.getServer(), planet).ifPresent(p -> PlanetCities.alarm(l, p, city.get(), tm));
            }
            return;
        }
        Optional<PeopleMembers.Tag> t = PeopleMembers.tagOf(c);
        if (t.isEmpty()) return;
        PeopleMembers.forget(c);
        MinecraftServer server = c.getServer();
        long day = WorldClock.day(server);
        Optional<String> team = e.getPlayer().map(pl -> team(server, pl.getUUID()));
        boolean young = t.get().young() || t.get().lost();
        edit(server, t.get().planet(), t.get().camp(), x -> x.with(y -> {
            y.lifted.add(c.getUUID());
            y.population = x.population() - 1;
            if (young) y.young = x.young() - 1;
        }));
        team.ifPresent(tm -> PeopleDeals.remember(server, t.get().planet(), t.get().camp(), tm, young ? PeopleMemory.STEAL_BABY : PeopleMemory.STOLE_ONE, 1));
    }

    /**
     * One lifted is let out. Near its own camp it goes home, the camp is one more again and takes half the grudge back
     * from whoever set it down; anywhere else it lives where it stands, no longer one of them.
     */
    static void released(SpecimenEvent.Released e) {
        if (!(e.getCreature() instanceof CreatureEntity c) || c.getServer() == null) return;
        if (c.getPersistentData().contains(LIFTED_FROM)) {
            // A citizen set down by its own city goes back in, and the city takes it kindly.
            net.minecraft.nbt.CompoundTag was = c.getPersistentData().getCompound(LIFTED_FROM);
            String planet = was.getString(PlanetCitizens.T_PLANET);
            int ci = was.getInt(PlanetCitizens.T_CITY);
            c.getPersistentData().remove(LIFTED_FROM);
            Optional<dev.primordia.core.galaxy.people.City> home = of(c.getServer(), planet).flatMap(PlanetPeople::cities)
                    .filter(all -> ci < all.cities().size()).map(all -> all.cities().get(ci));
            if (home.isPresent() && c.level().dimension().location().toString().equals(planet)
                    && PlanetCities.out(home.get(), c.getX(), c.getZ()) <= dev.primordia.core.galaxy.people.CityRules.RING) {
                e.getPlayer().ifPresent(pl -> {
                    CityVisits.remember(c.getServer(), planet, ci, team(c.getServer(), pl.getUUID()), PeopleMemory.RETURNED, 1);
                    Notify.bar(pl, Notify.Tone.NEWS, "voyage.people.returned", home.get().name());
                });
                c.discard();
            }
            return;
        }
        Optional<PeopleMembers.Tag> t = PeopleMembers.tagOf(c);
        if (t.isEmpty()) return;
        MinecraftServer server = c.getServer();
        Optional<Camp> home = of(server, t.get().planet()).filter(p -> t.get().camp() < p.camps().size()).map(p -> p.camps().get(t.get().camp()));
        boolean back = home.isPresent() && c.level().dimension().location().toString().equals(t.get().planet())
                && horizontal(c.getX(), c.getZ(), home.get()) <= PeopleRules.GROUND * 2;
        if (!back) {
            PeopleMembers.untag(c);
            edit(server, t.get().planet(), t.get().camp(), x -> x.withLifted(x.lifted().stream().filter(u -> !u.equals(c.getUUID())).toList()));
            return;
        }
        long day = WorldClock.day(server);
        Optional<String> team = e.getPlayer().map(pl -> team(server, pl.getUUID()));
        boolean wasLifted = home.get().lifted().contains(c.getUUID());
        edit(server, t.get().planet(), t.get().camp(), x -> x.withPopulation(x.population() + 1).withLifted(x.lifted().stream().filter(u -> !u.equals(c.getUUID())).toList()));
        if (wasLifted) team.ifPresent(tm -> PeopleDeals.remember(server, t.get().planet(), t.get().camp(), tm, PeopleMemory.RETURNED, 1));
        e.getPlayer().ifPresent(pl -> Notify.bar(pl, Notify.Tone.NEWS, "voyage.people.returned", home.get().name()));
        c.discard(); // it walks back in among the rest: the camp shows it again as one of its members
    }

    /** Whether this entity was lifted from a camp and is on its way back into the world. */
    static boolean liftedAway(MinecraftServer server, String planet, UUID id) {
        return of(server, planet).map(p -> p.camps().stream().anyMatch(c -> c.lifted().contains(id))).orElse(false);
    }

    // ---- the Survey Lens --------------------------------------------------------------------------------------

    /** The Survey Lens used on nothing points to the nearest camp this player's team hasn't seen. Whether it did. */
    public static boolean point(ServerPlayer pl) {
        if (!(pl.level() instanceof PlanetLevel level)) return false;
        String team = team(pl.server, pl.getUUID());
        Optional<Camp> next = ensure(level).flatMap(p -> p.camps().stream().filter(c -> !c.seen().contains(team))
                .min(java.util.Comparator.comparingDouble(c -> horizontal(pl.getX(), pl.getZ(), c))));
        if (next.isEmpty()) return of(pl.server, level.dimension().location().toString()).map(p -> CampAsks.point(pl, level, p, team)).orElse(false) || PlanetCities.point(pl, level, team);
        double dx = next.get().x() + 0.5 - pl.getX(), dz = next.get().z() + 0.5 - pl.getZ();
        Notify.bar(pl, Notify.Tone.HINT, "voyage.people.lens_camp", (int) Math.round(Math.hypot(dx, dz)),
                Notify.text("voyage.life.compass." + SurveyRules.compass(dx, dz)));
        return true;
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static boolean forTestsLand(PlanetLevel level, int camp, ShipEntity ship) {
        PlanetPeople p = ensure(level).orElseThrow();
        return land(level, p, p.camps().get(camp), ship);
    }

    public static void forTestsTick(MinecraftServer server) {
        tick(server);
    }

    /** A world's people as whoever lands there finds them, before anybody has. */
    public static Optional<PlanetPeople> forTestsOf(PlanetLevel level) {
        return ensure(level);
    }

    public static void forTestsPut(MinecraftServer server, PlanetPeople p) {
        put(server, p);
    }

    /** The planet is gone, and its people with it. */
    public static void forget(MinecraftServer server, String planet) {
        PlanetPeoplesData.get(server).remove(planet);
    }

    public static void forTestsForget(MinecraftServer server, String planet) {
        PlanetPeoplesData.get(server).remove(planet);
        landed.get().clear();
    }

    public static Map<String, PlanetPeople> forTestsAll(MinecraftServer server) {
        return PlanetPeoplesData.get(server).get();
    }
}
