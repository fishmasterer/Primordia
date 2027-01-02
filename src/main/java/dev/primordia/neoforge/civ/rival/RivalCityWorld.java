package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.look.Dress;
import dev.primordia.neoforge.util.Notify;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.Extent;
import dev.primordia.core.civ.rival.Outline;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.ClaimPolicy;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.ownership.Owner;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownBuildings;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.work.Blueprints;
import dev.primordia.neoforge.work.Building;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BellAttachType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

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
 * Rival cities in the world (rival cities foundation design, "Built in the world lazily"). A city's record exists
 * from its town's founding; its blocks go down once its ground is loaded and checks out (dry, not steep, nobody's
 * claim or blocks in the way), the way rival camps are built. Then its chunks are claimed for good under the
 * {@code city} kind, nobody may break or build there, and the whole city for its size (city-design spec: the square,
 * the Hall, the streets, houses, wards and wall in its trait's look) is stamped while its ground is loaded,
 * {@link RivalCityLayout#rowsPerPass} rows every {@link RivalCityLayout#PASS_TICKS} ticks (faster while nobody is close enough to watch), and again each time it grows. Near a player
 * its chief, its market keeper and its citizens are shown, using the rival-camp display approach.
 */
public final class RivalCityWorld {
    private RivalCityWorld() {}

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);

    public static final DeferredBlock<RivalHallBlock> RIVAL_HALL = BLOCKS.register("rival_hall",
            () -> new RivalHallBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_YELLOW).strength(-1, 3_600_000)
                    .sound(SoundType.WOOD).noLootTable()));

    public static final String TAG_CITY = "PrimordiaCity", TAG_ROLE = "PrimordiaCityRole", TAG_INDEX = "PrimordiaCityIndex";
    public static final String KEEPER = "keeper";
    static final String CHIEF = "chief", CITIZEN = "citizen", WORKER = "worker:", PERFORMER = "performer";
    /** Working citizens shown at most, one per ward building with a trade (living-won-cities-design.md part 2). */
    public static final int WORKERS = 12;
    /** A city's folk are shown while a player is this near its bell stone, and hidden past the second. */
    public static final int SHOW_RANGE = 80, HIDE_RANGE = 104;
    /** Ticks before a city whose ground didn't fit tries another spot nearby: soon, while the player is still there. */
    static final int RESITE_WAIT = 100;

    /** city id → entity uuids shown now. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, List<UUID>>> shown = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: entities shown now, re-shown when the city loads
    private static final dev.primordia.neoforge.util.ServerScoped<Set<UUID>> ours = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashSet<>()); // memory-only: entities spawned this session, so stray saved copies are dropped
    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
    /** city id → game time it may next look for a better site. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Long>> resiteAfter = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a retry timer, a restart just retries sooner
    /** Where each unplaced city found no ground to stand on: it never looks there again. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, List<int[]>>> failed = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a restart may look at a failed spot once more
    /** Sites being read before anything is laid on them. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, SiteSurvey>> surveys = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a restart reads the site afresh
    /** Unplaced cities whose spot was found dry by the land's noise. */
    private static final dev.primordia.neoforge.util.ServerScoped<Set<UUID>> vetted = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashSet<>()); // memory-only: each is looked at once a session

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        // The town that holds a city works its land as its own, however it won it (playtest 28 Dec); nobody else may.
        Claims.addKind(Claimant.CITY, (player, owner) -> {
            MinecraftServer server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
            if (server == null) return null;
            return RivalCities.townOf(server, player)
                    .flatMap(t -> RivalCityData.get(server).existing(owner.id(), t.id()))
                    .flatMap(CityStanding::held)
                    .map(h -> dev.primordia.core.claim.Relation.MEMBER).orElse(null);
        },
                (server, id) -> RivalCityData.get(server).get(id).map(RivalCity::name).orElse("a rival city"));
        WorldClock.every(RivalCityLayout.PASS_TICKS, RivalCityWorld::tick);
        WorldClock.every(WIDE_TICKS, RivalCityWorld::buildWide);
        CityLooks.register();
        CityMoments.register();
        CityFronts.register();
        RivalShows.register();
        RulerVisits.register();
        Shoring.register();
        RivalPlans.register();
        CityHands.register();
        Doors.register();
        HomeMarkets.register();
        Colosseums.register();
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (!e.getLevel().isClientSide() && cityOf(e.getEntity()).isPresent() && !ours.get().contains(e.getEntity().getUUID())) e.setCanceled(true);
        });
        // City folk can't be fought, except a besieged city's defenders by its besiegers at night (Force).
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> {
            if (cityOf(e.getEntity()).isPresent() && e.getSource().getEntity() != null
                    && !dev.primordia.neoforge.civ.war.Sieges.fightable(e.getEntity().getServer(), e.getEntity(), e.getSource().getEntity()))
                e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.EntityInteract e) -> {
            if (e.getEntity() instanceof ServerPlayer p && works(e.getTarget().getPersistentData().getString(TAG_ROLE))) {
                if (e.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND) CityFolk.use(p, e.getTarget());
                e.setCanceled(true);
                e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
                return;
            }
            if (e.getEntity() instanceof ServerPlayer p && e.getTarget().getPersistentData().getString(TAG_ROLE).startsWith(HallLords.LORD)) {
                if (e.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND) HallLords.use(p, e.getTarget());
                e.setCanceled(true);
                e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
                return;
            }
            if (e.getEntity() instanceof ServerPlayer p && e.getTarget().getPersistentData().getString(TAG_ROLE).startsWith(LordCells.CELL)) {
                if (e.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND) LordCells.use(p, e.getTarget());
                e.setCanceled(true);
                e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
                return;
            }
            if (e.getEntity() instanceof ServerPlayer p && HallCourt.who(e.getTarget()).isPresent()) {
                if (e.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND) HallCourt.use(p, e.getTarget());
                e.setCanceled(true);
                e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
                return;
            }
            if (e.getEntity() instanceof ServerPlayer p && CHIEF.equals(e.getTarget().getPersistentData().getString(TAG_ROLE))
                    && e.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND) {
                cityOf(e.getTarget()).ifPresent(id -> chiefMet(p, id, e.getTarget()));
                e.setCanceled(true);
                e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
                return;
            }
            if (e.getEntity() instanceof ServerPlayer p && keeps(e.getTarget().getPersistentData().getString(TAG_ROLE))) {
                if (e.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND)
                    cityOf(e.getTarget()).ifPresent(id -> keeperUsed(p, id, p.getItemInHand(e.getHand()), e.getTarget()));
                e.setCanceled(true);
                e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
            }
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> {
            shown.get().clear();
            ours.get().clear();
            resiteAfter.get().clear();
            failed.get().clear();
            vetted.get().clear();
            surveys.get().clear();
            plans.get().clear();
            planned.get().clear();
            outlines.get().clear();
        });
    }

    /**
     * What a look card says about a city's folk (playtest 19 Dec: they read "Wild"): the city's name, the folk's
     * role (chief, keeper, guard, citizen or worker) and how the city feels about the looker's town ("held",
     * "friendly", "wary" or "hostile").
     */
    public static Optional<String[]> lookAt(ServerPlayer p, Entity e) {
        Optional<RivalCity> c = cityOf(e).flatMap(id -> RivalCityData.get(p.server).get(id));
        if (c.isEmpty()) return Optional.empty();
        String role = e.getPersistentData().getString(TAG_ROLE);
        role = role.startsWith(WORKER) ? "worker" : role.startsWith(HallLords.LORD) || role.startsWith(LordCells.CELL) ? "lord" : role.startsWith(HallCourt.COURT) ? HallCourt.looks(role) : role.equals("militia") || role.equals("honour") || role.equals(Doors.GUARD) ? "guard" : role.equals(Doors.KEEPER) ? KEEPER : dev.primordia.core.civ.rival.CityFolkLook.known(role);
        Optional<Town> town = RivalCities.townOf(p.server, p.getUUID());
        String mood = "wary";
        if (town.isPresent()) {
            long online = TownSavedData.get(p.server).onlineDays(town.get().id());
            int relation = RivalCities.relation(p.server, c.get(), town.get());
            boolean held = RivalCityData.get(p.server).standing(c.get().id(), town.get().id(), online).holds();
            mood = held ? "held" : relation <= dev.primordia.core.civ.rival.ChiefTalk.HOSTILE
                    || dev.primordia.neoforge.civ.war.Sieges.on(p.server, c.get().id()).map(s -> s.town.equals(town.get().id())).orElse(false)
                    ? "hostile" : relation >= 0 ? "friendly" : "wary";
        }
        return Optional.of(new String[] {c.get().name(), role, mood});
    }

    /** Whether folk in this role talk whatever you hold: those at work, and the guards at its door. */
    private static boolean works(String role) {
        return role.startsWith(WORKER) || role.equals(Doors.GUARD);
    }

    /** Whether folk in this role trade for their city: its market keeper, or the keeper of its door. */
    static boolean keeps(String role) {
        return KEEPER.equals(role) || Doors.KEEPER.equals(role);
    }

    public static Optional<UUID> cityOf(Entity e) {
        var t = e.getPersistentData();
        return t.hasUUID(TAG_CITY) ? Optional.of(t.getUUID(TAG_CITY)) : Optional.empty();
    }

    public static Claimant claimant(UUID city) {
        return new Claimant(Claimant.CITY, city);
    }

    // ---- the pass ---------------------------------------------------------------------------------------------

    static void tick(MinecraftServer server) {
        if (!RivalCities.enabled()) return;
        RivalCityData data = RivalCityData.get(server);
        long now = server.overworld().getGameTime();
        boolean looked = false;
        for (RivalCity it : data.places()) { // one without land may leave the list
            RivalCity c = it;
            Optional<ServerLevel> lvl = RivalCities.level(server, c.dim());
            if (lvl.isEmpty()) continue;
            ServerLevel level = lvl.get();
            if (!c.placed() && LowCities.is(c)) { // never judged by dry land
                if (approached(level, c, data.extent(c))) LowCities.lay(level, c);
                continue;
            }
            if (!c.placed() && !c.dwelling().buildable()) continue; // no land city that strayed: it waits for a builder of its own
            if (!looked && !c.placed() && !data.isCharter(c.id()) && vetted.get().add(c.id())) {
                looked = true; // one a pass: reading ground from noise is slow
                if (!c.ground().planned() && wet(RivalCities.land(level), c)) { // a plan was chosen by its land
                    resite(level, c);
                    continue;
                }
            }
            if (!looked && BigCities.on() && !c.placed() && !data.settled(c.id())) {
                RivalCity big = BigCities.settle(level, c);
                looked = big != c;
                c = big;
            }
            boolean here = level.hasChunkAt(new BlockPos(c.x(), 0, c.z()));
            if (!here && !(unfinished(data, c) && approached(level, c, data.extent(c)))) {
                if (shown.get().containsKey(c.id())) hide(server, c.id());
                continue;
            }
            if (!c.placed()) {
                if (now < resiteAfter.get().getOrDefault(c.id(), 0L)) continue;
                int tried = failed.get().getOrDefault(c.id(), List.of()).size();
                RivalCityLayout.Site site = lay(level, c, tried);
                if (site == null) continue;
                if (RivalCityLayout.accepts(site, tried)) { failed.get().remove(c.id()); continue; }
                LOG.info("Rival city {} at {}, {}: try {} found the site {}", c.name(), c.x(), c.z(), tried + 1, site);
                resiteAfter.get().put(c.id(), now + RESITE_WAIT);
                if (!data.isCharter(c.id()) && RivalCityLayout.movesOn(site, tried)) resite(level, c);
                continue;
            }
            if (!RivalCityLayout.wide(data.half(c))) grow(level, c); // a wide one is built by itself, a little at a time
            if (here) display(level, data.get(c.id()).orElse(c));
        }
    }

    /**
     * A city can't stand where it was put: it moves to the nearest land that takes it, by the land's noise, and is built
     * once that ground loads and checks out. It never comes back to a spot that failed, and it stays in the band of every
     * town whose Atlas shows it, so distance keeps meaning difficulty. With no such land in reach there is no city: it
     * leaves the record, and with it the Atlas. Returns where it went.
     */
    static Optional<RivalCity> resite(ServerLevel level, RivalCity c) {
        MinecraftServer server = level.getServer();
        List<int[]> spots = failed.get().computeIfAbsent(c.id(), k -> new ArrayList<>());
        spots.add(new int[] {c.x(), c.z()});
        dev.primordia.core.civ.rival.DryLand.Spot may = mayStand(level, c);
        if (c.ground().planned()) {
            Optional<RivalCity> big = BigCities.move(level, c, spots, may);
            if (big.isPresent()) {
                LOG.info("Rival city {} moves from {}, {} to {}, {}, laid as {}", c.name(), c.x(), c.z(), big.get().x(), big.get().z(), big.get().ground());
                RivalCityData.get(server).put(big.get());
                vetted.get().add(c.id());
                return big;
            }
            RivalCityData.get(server).settle(c.id()); // no land in reach has room for a plan
            c = c.on(dev.primordia.core.civ.rival.CityGround.SQUARE);
            RivalCityData.get(server).put(c);
        }
        RivalCity from = c;
        int half = RivalCityData.get(server).half(c);
        Optional<int[]> to = Optional.empty();
        if (!RivalCityLayout.wide(half)) to = dev.primordia.core.civ.rival.DryLand.search(c.x(), c.z(), spots,
                (x, z) -> may.at(x, z) && RivalCities.fits(server, level, from.dim(), x, z, from.id()));
        else to = RivalCities.wideSite(server, level, c.dim(), c.x(), c.z(), c.id(), half, spots, may);
        if (to.isEmpty()) {
            LOG.info("Rival city {} at {}, {}: no land in reach takes it, so it is given up", c.name(), c.x(), c.z());
            forget(server, c.id());
            return Optional.empty();
        }
        RivalCity moved = c.at(to.get()[0], RivalCity.UNPLACED, to.get()[1]);
        LOG.info("Rival city {} moves from {}, {} to {}, {}", c.name(), c.x(), c.z(), moved.x(), moved.z());
        RivalCityData.get(server).put(moved);
        vetted.get().add(c.id());
        return Optional.of(moved);
    }

    /** Where a city may move to without changing what it is to anyone: the same band of every ring it is in; an early village on no Atlas keeps to its own rules. */
    private static dev.primordia.core.civ.rival.DryLand.Spot mayStand(ServerLevel level, RivalCity c) {
        MinecraftServer server = level.getServer();
        if (EarlyCities.asleep(server, c.id())) return (x, z) -> EarlyCities.mayMove(level, c.id(), x, z);
        RivalCityData data = RivalCityData.get(server);
        if (data.conquest(c.id())) return (x, z) -> Conquest.mayStand(server, x, z) && (!c.castle() || Castles.mayStand(server, c).at(x, z));
        if (c.castle()) return Castles.mayStand(server, c);
        List<dev.primordia.core.civ.rival.DryLand.Spot> all = new ArrayList<>();
        for (Town t : TownSavedData.get(server).all()) {
            if (!t.hall().dim().equals(c.dim()) || !data.atlas(t.id()).contains(c.id())) continue;
            if (data.far(t.id()).contains(c.id())) {
                all.add((x, z) -> data.rings().far().has(Math.hypot(x - t.hall().x(), z - t.hall().z())));
                continue;
            }
            EarlyCities.band(server, c, t.hall().x(), t.hall().z()).ifPresent(band -> all.add((x, z) ->
                    EarlyCities.band(server, c.at(x, RivalCity.UNPLACED, z), t.hall().x(), t.hall().z()).filter(band::equals).isPresent()));
        }
        return (x, z) -> all.stream().allMatch(s -> s.at(x, z));
    }

    /** Whether a city's ground is here to see and the city isn't on it: it is still looking for land that takes it. */
    static boolean missing(ServerLevel level, RivalCity c) {
        return !c.placed() && level.hasChunkAt(new BlockPos(c.x(), 0, c.z()))
                && dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.RIVAL_CITY_BUILDS);
    }

    /** Ticks between the rows of a wide place, and the most of a tick they may take, in nanoseconds: a row at a time while somebody watches, else as many as fit. */
    static final int WIDE_TICKS = 4, WIDE_ROWS = 4;
    /** The most rows a go of a place that isn't there at all yet: whoever rides up to it should find it standing. The time they may take is the same. */
    private static final int FIRST_ROWS = 16;
    static final long WIDE_BUDGET = 4_000_000;

    /** Builds what is laid and wide: often and little, so that the server never stops for it. */
    static void buildWide(MinecraftServer server) {
        if (!RivalCities.enabled()) return;
        RivalCityData data = RivalCityData.get(server);
        long from = System.nanoTime();
        for (RivalCity c : data.places()) {
            if (!c.placed() || !RivalCityLayout.wide(data.half(c)) || !unfinished(data, c)) continue;
            Optional<ServerLevel> level = RivalCities.level(server, c.dim());
            if (level.isEmpty() || !level.get().hasChunkAt(new BlockPos(c.x(), 0, c.z())) && !approached(level.get(), c, data.extent(c))) continue;
            int rows = builtSize(data.shown(c.id())).isEmpty() ? FIRST_ROWS : watched(level.get(), c, data.half(c)) ? 1 : WIDE_ROWS;
            for (int i = 0; i < rows && System.nanoTime() - from < WIDE_BUDGET; i++) grow(level.get(), c, 1);
        }
    }

    /** A wide place's rows of one go, nobody watching (tests). */
    public static void forTestsWide(ServerLevel level, RivalCity c) {
        long from = System.nanoTime();
        for (int i = 0; i < WIDE_ROWS && System.nanoTime() - from < WIDE_BUDGET; i++) grow(level, c, 1);
    }

    /** Whether somebody stands close enough to watch a place being built. */
    private static boolean watched(ServerLevel level, RivalCity c, int half) {
        int near = Math.max(0, half - RivalCityLayout.USUAL_HALF) + RivalCityLayout.WATCHED;
        for (ServerPlayer p : level.players()) if (!p.isSpectator() && Math.max(Math.abs(p.getX() - c.x()), Math.abs(p.getZ() - c.z())) <= near) return true;
        return false;
    }

    /** Whether a place still has to be laid, built up to its size or mended. */
    public static boolean unfinished(RivalCityData data, RivalCity c) {
        return !c.placed() || data.work(c.id()).from().isPresent() || c.ground().planned() && BigCityWorld.old(data.shown(c.id()))
                || c.castle() && data.shown(c.id())[2] < RivalCityLayout.CASTLE_PLAN_VERSION || builtSize(data.shown(c.id())).filter(b -> b.ordinal() >= c.size().ordinal()).isEmpty();
    }

    /** How near its edge a player comes before a wide place is built. Its middle loads too late: they would see the near wall rise. */
    static final int APPROACH = 224;
    /** The same for a city on a plan: it is some hundreds of chunks, which take a minute to be made and looked over. */
    private static final int BIG_APPROACH = 400;

    private static boolean approached(ServerLevel level, RivalCity c, Extent of) {
        if (!RivalCityLayout.wide(of.most())) return false;
        for (ServerPlayer p : level.players())
            if (!p.isSpectator() && of.out(p.getX() - c.x(), p.getZ() - c.z()) <= (c.ground().planned() ? BIG_APPROACH : APPROACH)) return true;
        return false;
    }

    // ---- laying a city ----------------------------------------------------------------------------------------

    /**
     * Checks the ground over the city's footprint and, if it fits, lays the city: claims its full-grown ground,
     * levels the plaza and avenues, and puts down the Rival Hall and its bell. Returns null while the ground isn't
     * all loaded yet, else the verdict.
     */
    @Nullable
    public static RivalCityLayout.Site lay(ServerLevel level, RivalCity c) {
        return lay(level, c, 0);
    }

    /** As {@link #lay(ServerLevel, RivalCity)}, after {@code tried} failed tries: steep ground is taken in the end. */
    @Nullable
    public static RivalCityLayout.Site lay(ServerLevel level, RivalCity c, int tried) {
        MinecraftServer server = level.getServer();
        if (!dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.RIVAL_CITY_BUILDS) || !c.dwelling().buildable()) return null;
        RivalCityData data = RivalCityData.get(server);
        // All the ground it can ever grow into: it claims that much now, so later plots never meet a player's build.
        Extent max = data.extent(c);
        Claimant me = claimant(c.id());
        for (ChunkRef ch : outline(c, max)) {
            Optional<Claimant> owner = Claims.map(server).ownerAt(ch);
            if (owner.isPresent() && !owner.get().equals(me)) return RivalCityLayout.Site.CLAIMED;
        }
        SiteSurvey survey = surveys.get().get(c.id());
        if (survey == null || !survey.at(c.x(), c.z(), max)) surveys.get().put(c.id(), survey = new SiteSurvey(c, RivalCityLayout.wide(max.most()) ? max : Extent.square(RivalCityLayout.footprint(c.size())), max));
        // Its ground is still loading; and the middle of it may have gone again by the time the last of it was read.
        if (!survey.read(level) || !ask(level, c.x() >> 4, c.z() >> 4)) return null;
        surveys.get().remove(c.id());
        RivalCityLayout.Site site = RivalCityLayout.judge(survey.samples());
        if (!RivalCityLayout.accepts(site, tried)) return site;
        int y = survey.y();
        int deck = CityLooks.deck(level, new BlockPos(c.x(), y, c.z()));
        if (c.ground().planned()) {
            // The quay or the drop is looked at once, and what it was is saved with the city as it is laid.
            BigCityWorld.Edge edge = BigCityWorld.edge(c, survey.edge(), y, deck);
            c = c.seenOpen(edge.open());
            y = edge.y();
        } else y += deck;
        if (survey.built() != null) {
            LOG.info("Rival city {} not laid at {}, {}: {}", c.name(), c.x(), c.z(), survey.built());
            return RivalCityLayout.Site.BUILT;
        }

        for (ChunkRef ch : claimed(c, max)) if (Claims.map(server).ownerAt(ch).isEmpty()) Claims.claim(server, ch, me, 0, null);
        Claims.setPolicy(server, me, new ClaimPolicy(Set.of(), Set.of())); // allies too: no doors, no chests
        levelColumn(level, c.x(), y, c.z(), Blocks.STONE_BRICKS.defaultBlockState());
        placeHall(level, c.x(), y, c.z());
        data.put(c.at(c.x(), y, c.z()));
        data.setExtent(c.id(), max);
        data.setShown(c.id(), 0, 0);
        CityLooks.founded(level, data.get(c.id()).orElseThrow(), deck > 0);
        return site;
    }

    /** The bell stone at the centre of the square: the Rival Hall block and its bell. */
    static void placeHall(ServerLevel level, int x, int y, int z) {
        BlockPos hall = new BlockPos(x, y + 1, z);
        level.setBlockAndUpdate(hall, RIVAL_HALL.get().defaultBlockState());
        level.setBlockAndUpdate(hall.above(), Blocks.BELL.defaultBlockState().setValue(BellBlock.ATTACHMENT, BellAttachType.FLOOR));
    }

    /**
     * Where a city's blocks go: any city's on any level, a rival city's or that of a people on another planet. The
     * builder passes know nothing else about whose city it is.
     *
     * @param x     the middle of the square, whose ground is at {@code y}
     * @param mine  whether a column is the city's to build on
     * @param top   what covers bare ground, and {@code under} what lies below it
     */
    public record Ground(int x, int y, int z, java.util.function.BiPredicate<Integer, Integer> mine, BlockState top, BlockState under) {}

    static Ground ground(ServerLevel level, RivalCity c) {
        return new Ground(c.x(), c.y(), c.z(), (x, z) -> ours(level, c, x, z), Blocks.GRASS_BLOCK.defaultBlockState(), Blocks.DIRT.defaultBlockState());
    }

    /** The same without the columns its holders have changed ({@link CityHands}): for whatever levels ground or builds on it afresh. */
    static Ground untouched(ServerLevel level, RivalCity c) {
        Ground g = ground(level, c);
        return new Ground(g.x(), g.y(), g.z(), (x, z) -> g.mine().test(x, z) && !CityHands.column(level.getServer(), c.id(), x, z), g.top(), g.under());
    }

    // ---- building a city whole (city-design spec) ----------------------------------------------------------------

    /**
     * What a city has built, from its shown record: the second number is the size it finished building, plus one
     * (0 for nothing yet); the first, how many rows of the next size are down.
     */
    public static Optional<CitySize> builtSize(int[] shown) {
        return shown[1] <= 0 ? Optional.empty() : Optional.of(CitySize.values()[Math.min(CitySize.values().length, shown[1]) - 1]);
    }

    /** The wall a city has standing now. */
    public static RivalCityLayout.Wall builtWall(int[] shown) {
        return builtSize(shown).map(RivalCityLayout.Wall::of).orElse(RivalCityLayout.Wall.NONE);
    }

    /** The same as a siege meets it: a town whose kit has a stone wall (a Hermit's, or one in the desert) counts as stone. */
    public static RivalCityLayout.Wall wall(net.minecraft.server.MinecraftServer server, RivalCity c) {
        RivalCityData data = RivalCityData.get(server);
        // A place on the map that nobody has come near yet has the walls it will be built with.
        int[] shown = !c.placed() && data.onMap(c) ? new int[]{0, c.size().ordinal() + 1} : data.shown(c.id());
        RivalCityLayout.Wall built = builtWall(shown);
        if (built != RivalCityLayout.Wall.PALISADE) return built;
        if (!c.placed()) return ahead.get().computeIfAbsent(new Ahead(c.id(), shown[1]), k -> palisade(server, c, shown, built)); // asked for at every look of every lord
        return palisade(server, c, shown, built);
    }

    /** A place not built yet, at one size. */
    private record Ahead(UUID city, int size) {}

    private static final dev.primordia.neoforge.util.ServerScoped<Map<Ahead, RivalCityLayout.Wall>> ahead = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: worked out from the land of a place not built yet

    private static RivalCityLayout.Wall palisade(net.minecraft.server.MinecraftServer server, RivalCity c, int[] shown, RivalCityLayout.Wall built) {
        ServerLevel level = server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, net.minecraft.resources.ResourceLocation.parse(c.dim())));
        return level != null && dev.primordia.core.civ.CityBuilder.stoneWall(kit(level, c), builtSize(shown).orElseThrow()) ? RivalCityLayout.Wall.STONE : built;
    }

    /** Plans by city and size, so a city being stamped over several passes isn't planned again each pass. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, dev.primordia.core.civ.CityBuilder.Plan>> plans = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a cache of plans being stamped
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, CitySize>> planned = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a cache of plans being stamped

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Outline>> outlines = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: worked out from a plan while the land round it is graded

    /** How much of its present row a wide place has done, in {@link #PART}s. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Integer>> parts = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: after a restart the row is begun again
    /** The most of a row that is done in one go, in blocks: the rows of the widest cities are over 400 long. */
    static final int PART = 96;

    /** Goes on to the next part of a row, and says whether that was the last. */
    private static boolean rowDone(UUID city, int part, int of) {
        if (part + 1 >= of) {
            parts.get().remove(city);
            return true;
        }
        parts.get().put(city, part + 1);
        return false;
    }

    /** The kit a city's wall and the posts on it stand in: its own, or the look of the town that holds it ({@link CityLooks}). */
    public static dev.primordia.core.civ.CityKit kit(ServerLevel level, RivalCity c) {
        return dev.primordia.core.civ.TownForms.kit(CityLooks.pieces(level, c).get(dev.primordia.core.civ.CityDress.WALL));
    }

    static dev.primordia.core.civ.CityBuilder.Plan plan(ServerLevel level, RivalCity c, CitySize size) {
        if (planned.get().get(c.id()) != size || !plans.get().containsKey(c.id())) {
            plans.get().put(c.id(), CityLooks.plan(level, c, size));
            planned.get().put(c.id(), size);
        }
        return plans.get().get(c.id());
    }

    /**
     * The city in the world at its size: when it outgrows what stands, the plan for the new size is stamped a few rows
     * a pass, as far as its ground is loaded. A size's plan stands on the last one, so a town's houses rise out of a
     * village's.
     */
    public static void grow(ServerLevel level, RivalCity c) {
        int half = RivalCityData.get(level.getServer()).half(c);
        grow(level, c, RivalCityLayout.rowsPerPass(watched(level, c, half), half));
    }

    /** As above, {@code per} rows of it. */
    static void grow(ServerLevel level, RivalCity c, int per) {
        if (c.ground().planned()) {
            for (int i = 0; i < per; i++) BigCityWorld.grow(level, c);
            return;
        }
        RivalCityData data = RivalCityData.get(level.getServer());
        int[] s = data.shown(c.id());
        CitySize size = c.size();
        int version = RivalCityLayout.version(c.castle());
        boolean current = s[2] >= version;
        boolean stands = builtSize(s).filter(b -> b.ordinal() >= size.ordinal()).isPresent();
        if (current && stands) return;
        if (stands && s[0] == 0 && s[2] >= RivalCityLayout.MENDABLE) {
            if (CityLooks.mend(level, c, false)) {
                int out = RivalCityLayout.footprint(size) + RivalCityLayout.TAPER;
                Ground g = untouched(level, c);
                for (int dx = -out; dx <= out; dx++) for (int dz = -out; dz <= out; dz++) strays(level, g, c.x() + dx, c.z() + dz);
                data.setShown(c.id(), 0, s[1], version);
                plans.get().remove(c.id());
                planned.get().remove(c.id());
            }
            return;
        }
        var plan = plan(level, c, size);
        int rows = 2 * plan.half + 1, done = s[0], bank = RivalCityLayout.bank(plan.half), all = rows + rows + 2 * bank;
        if (done < rows) {
            int stop = Math.min(rows, done + per);
            // Only the ground these rows stand on: asking for more left a city a few rows short until someone walked round it.
            int deep = Math.min(plan.half, data.extent(c).z());
            int west = c.x() - plan.half, of = RivalCityLayout.wide(plan.half) ? (2 * deep + PART) / PART : 1, part = Math.min(of - 1, parts.get().getOrDefault(c.id(), 0));
            int north = -deep + part * PART, south = part == of - 1 ? deep : north + PART - 1;
            if (RivalCityLayout.wide(plan.half) && done % 16 == 0 && part == 0) ask(level, west + stop, west + stop + 2 * 16, c.z() - deep, c.z() + deep); // what comes next, ahead of time
            if (!ask(level, west + done, west + stop - 1, c.z() + north, c.z() + south)) return;
            if (done == 0) claimRest(level, c); // a city laid on the old, smaller plan takes the rest of its ground now
            stampRows(level, untouched(level, c), plan, done, stop, part == 0 ? -plan.half : north, part == of - 1 ? plan.half : south);
            if (!rowDone(c.id(), part, of)) return;
            if (done <= plan.half && plan.half < stop) placeHall(level, c.x(), c.y(), c.z());
            data.setShown(c.id(), stop, s[1]);
            if (stop < rows) return;
            done = rows;
        }
        // The ground round the city slopes into the land instead of a sheer cliff (0.24.10 playtest), once that ring of ground is loaded.
        if (CityLooks.onDeck(level.getServer(), c.id())) {
            if (!loaded(level, c.x(), c.z(), plan.half + RivalCityLayout.TAPER)) return;
            Marsh.lay(level, untouched(level, c), plan.half);
        } else {
            int from = done - rows, stop = Math.min(all - rows, from + 2 * per);
            int west = c.x() - plan.half - bank, reach = Math.min(plan.half, data.extent(c).z()) + bank;
            int of = RivalCityLayout.wide(plan.half) ? (2 * reach + PART) / PART : 1, part = Math.min(of - 1, parts.get().getOrDefault(c.id(), 0)), north = -reach + part * PART, south = part == of - 1 ? reach : north + PART - 1;
            if (!ask(level, west + from, west + stop - 1, c.z() + north, c.z() + south)) return;
            Outline o = outlines.get().computeIfAbsent(c.id(), k -> new Outline(plan, bank));
            // A colosseum stands nearer than the bank reaches, with a bank of its own.
            var arena = Colosseums.of(level.getServer(), c.id());
            Out out = (dx, dz) -> arena.isPresent() && arena.get().spot().outside(c.x() + dx, c.z() + dz) <= dev.primordia.core.civ.rival.ColosseumSite.TAPER ? 0 : o.far(dx, dz);
            taper(level, untouched(level, c), out, bank, from - plan.half - bank, stop - plan.half - bank, north, south);
            if (!rowDone(c.id(), part, of)) return;
            if (rows + stop < all) { data.setShown(c.id(), rows + stop, s[1]); return; }
        }
        data.setShown(c.id(), 0, Math.max(s[1], size.ordinal() + 1), version);
        plans.get().remove(c.id());
        planned.get().remove(c.id());
        outlines.get().remove(c.id());
    }

    /** Ground asked for by name, for as long as a pass or two needs it. */
    private static final net.minecraft.server.level.TicketType<ChunkPos> SITE =
            net.minecraft.server.level.TicketType.create("primordia_site", java.util.Comparator.comparingLong(ChunkPos::toLong), 3 * RivalCityLayout.PASS_TICKS);

    /** Whether a chunk is loaded, and it is asked for: it stays, or comes, for the next passes without anyone waiting for it. */
    static boolean ask(ServerLevel level, int cx, int cz) {
        ChunkPos at = new ChunkPos(cx, cz);
        level.getChunkSource().addRegionTicket(SITE, at, 0, at);
        return ready(level, cx, cz);
    }

    /** Whether a chunk's blocks are there to read now. {@code hasChunk} already says so of one that is only asked for, and whoever reads that one waits until it is made. */
    static boolean ready(ServerLevel level, int cx, int cz) {
        return level.getChunkSource().getChunkNow(cx, cz) != null;
    }

    /** Whether all the ground from {@code x0, z0} to {@code x1, z1} is loaded; what isn't is asked for. A block more each way, as fences there look at their neighbours. */
    static boolean ask(ServerLevel level, int x0, int x1, int z0, int z1) {
        boolean all = true;
        for (int x = x0 - 1 >> 4; x <= x1 + 1 >> 4; x++) for (int z = z0 - 1 >> 4; z <= z1 + 1 >> 4; z++) all &= ask(level, x, z);
        return all;
    }

    /**
     * Grades the ring of land {@link RivalCityLayout#TAPER} wide round a city from the city's ground level out to the
     * land's own: a raised city gets a grassy bank, a city cut into a hill a slope down to it. Never on someone else's
     * claim, and never into water.
     */
    public static void taper(ServerLevel level, Ground c, int half) {
        int far = half + RivalCityLayout.TAPER;
        taper(level, c, (dx, dz) -> Math.hypot(Math.max(0, Math.abs(dx) - half), Math.max(0, Math.abs(dz) - half)), RivalCityLayout.TAPER, -far, far + 1, -far, far);
    }

    /** How many blocks outside a place's ground a spot is. */
    interface Out {
        double at(int dx, int dz);
    }

    /** As above over a ring {@code bank} wide round ground of any shape: what lies {@code from} to {@code to} east of its middle and {@code north} to {@code south} of it. */
    static void taper(ServerLevel level, Ground c, Out out, int bank, int from, int to, int north, int south) {
        for (int dx = from; dx < to; dx++)
            for (int dz = north; dz <= south; dz++) {
                double d = out.at(dx, dz);
                if (d > 0 && d <= bank) taper(level, c, c.y(), c.x() + dx, c.z() + dz, d, bank, (x, z) -> out.at(x - c.x(), z - c.z()) > CLEAR);
            }
    }

    /** A tree isn't followed nearer to a city's ground than this: what is there may be the city's own timber. */
    static final int CLEAR = 3;

    /**
     * Grades one column, {@code d} blocks out from ground at height {@code y}, in a ring {@code width} wide.
     *
     * @param trees where a tree that stood on it may be followed and felled
     */
    public static void taper(ServerLevel level, Ground c, int y, int x, int z, double d, int width, java.util.function.BiPredicate<Integer, Integer> trees) {
        if (!c.mine().test(x, z)) return;
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
        BlockState s = level.getBlockState(new BlockPos(x, top, z));
        for (int k = 0; k < 40 && top > level.getMinBuildHeight() && overGround(s); k++) s = level.getBlockState(new BlockPos(x, --top, z));
        if (made(s)) return; // no one's build dug out
        boolean water = !s.getFluidState().isEmpty();
        if (water) {
            // A city's edge over water gets a bank down into it instead of a sheer cliff (playtest 19 Dec):
            // the bank is built up from the bed where it stands above the water; open water stays open.
            if (!s.getFluidState().is(FluidTags.WATER)) return;
            int surface = top, bed = top;
            while (bed > level.getMinBuildHeight() && surface - bed < 24
                    && !level.getBlockState(new BlockPos(x, bed, z)).getFluidState().isEmpty()) bed--;
            if (!level.getBlockState(new BlockPos(x, bed, z)).getFluidState().isEmpty()) return; // too deep
            int target = RivalCityLayout.bankHeight(y, bed, d, width, x, z);
            // A lake higher than the city is held back where they meet.
            if (d < 2 && surface > y && surface - y <= 24) target = surface + 1;
            if (target <= surface) return; // under water: leave the lake as it is
            for (int yy = bed + 1; yy < target; yy++) level.setBlock(new BlockPos(x, yy, z), c.under(), Block.UPDATE_CLIENTS);
            level.setBlock(new BlockPos(x, target, z), c.top(), Block.UPDATE_CLIENTS);
            clearAbove(level, x, target, z);
            return;
        }
        int target = Math.max(RivalCityLayout.bankHeight(y, top, d, width, x, z), shore(level, x, z, top));
        if (target == top) return;
        for (int k = 1; k <= 24; k++) {
            BlockState over = level.getBlockState(new BlockPos(x, top + k, z));
            if (over.is(net.minecraft.tags.BlockTags.LOGS)) fell(level, x, top + k, z, trees.and(c.mine()));
            else if (over.isAir() ? k > 2 : !overGround(over)) break;
        }
        boolean snowy = level.getBlockState(new BlockPos(x, top + 1, z)).is(Blocks.SNOW);
        BlockState surface = s.is(net.minecraft.tags.BlockTags.SAND) || s.is(Blocks.GRAVEL) || s.is(Blocks.SNOW_BLOCK) || s.is(net.minecraft.tags.BlockTags.TERRACOTTA)
                || s.is(Blocks.PODZOL) || s.is(Blocks.MYCELIUM) || s.is(Blocks.MUD) ? s : c.top();
        BlockState fill = s.is(net.minecraft.tags.BlockTags.SAND) ? s : c.under();
        if (target > top) {
            for (int yy = top; yy < target; yy++) level.setBlock(new BlockPos(x, yy, z), fill, Block.UPDATE_CLIENTS);
            clearAbove(level, x, target, z);
        } else {
            clearAbove(level, x, top, z);
            for (int yy = top; yy > target; yy--) level.setBlock(new BlockPos(x, yy, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            clearAbove(level, x, target, z);
        }
        level.setBlock(new BlockPos(x, target, z), surface, Block.UPDATE_CLIENTS);
        if (snowy) {
            if (surface.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.SNOWY))
                level.setBlock(new BlockPos(x, target, z), surface.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.SNOWY, true), Block.UPDATE_CLIENTS);
            level.setBlock(new BlockPos(x, target + 1, z), Blocks.SNOW.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /** The highest water beside a column that its own ground holds back; the lowest number there is if none does. */
    private static int shore(ServerLevel level, int x, int z, int top) {
        int high = Integer.MIN_VALUE;
        for (net.minecraft.core.Direction side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            BlockPos at = new BlockPos(x + side.getStepX(), top, z + side.getStepZ());
            if (!level.hasChunk(at.getX() >> 4, at.getZ() >> 4)) continue;
            for (int y = top; y > Math.max(high, top - 24); y--) if (!level.getFluidState(at.atY(y)).isEmpty()) high = y;
        }
        return high;
    }

    /** Fells the tree that stands at a spot whole, its boughs too, wherever {@code may} allows: cut off at the ground it would hang in the air. */
    static void fell(ServerLevel level, int x, int y, int z, java.util.function.BiPredicate<Integer, Integer> may) {
        BlockPos foot = new BlockPos(x, y, z);
        BlockState trunk = level.getBlockState(foot);
        if (!trunk.is(net.minecraft.tags.BlockTags.LOGS)) return;
        Set<BlockPos> tree = new java.util.LinkedHashSet<>(Set.of(foot));
        java.util.ArrayDeque<BlockPos> next = new java.util.ArrayDeque<>(tree);
        boolean leaves = false;
        while (!next.isEmpty() && tree.size() < 400) {
            BlockPos b = next.poll();
            for (BlockPos n : BlockPos.betweenClosed(b.offset(-1, -1, -1), b.offset(1, 1, 1))) {
                if (Math.max(Math.abs(n.getX() - x), Math.abs(n.getZ() - z)) > 8 || !level.hasChunk(n.getX() >> 4, n.getZ() >> 4)) continue;
                BlockState s = level.getBlockState(n);
                if (made(s)) return; // somebody's house
                leaves |= s.is(net.minecraft.tags.BlockTags.LEAVES) && !(s.hasProperty(net.minecraft.world.level.block.LeavesBlock.PERSISTENT) && s.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT));
                if (s.is(trunk.getBlock()) && may.test(n.getX(), n.getZ()) && tree.add(n.immutable())) next.add(n.immutable());
            }
        }
        if (!leaves) return;
        List<BlockPos> down = new ArrayList<>(tree);
        down.sort(java.util.Comparator.comparingInt((BlockPos b) -> -b.getY()));
        for (BlockPos b : down) level.setBlock(b, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
    }

    /** Grades the ring round a city now (tests). */
    public static void forTestsTaper(ServerLevel level, RivalCity c, int half) {
        taper(level, untouched(level, c), half);
    }

    /** Clears plants, trunks and leaves standing over a graded column, so nothing is left buried or floating. */
    static void clearAbove(ServerLevel level, int x, int y, int z) {
        int top = 0;
        for (int dy = 1; dy <= 24; dy++) {
            BlockState st = level.getBlockState(new BlockPos(x, y + dy, z));
            if (st.isAir()) { if (dy > 2) break; continue; }
            if (!overGround(st)) break;
            top = dy;
        }
        for (int dy = top; dy > 0; dy--) clear(level, new BlockPos(x, y + dy, z));
    }

    /**
     * Clears what grew on a hill that was cut away from under it and hangs in the air over a column: a cactus, a flower, a vine. Nobody can
     * have put it there, for it could not stay where it is.
     */
    static void strays(ServerLevel level, Ground c, int x, int z) {
        if (!level.hasChunk(x >> 4, z >> 4) || !c.mine().test(x, z)) return;
        int top = Math.min(level.getMaxBuildHeight() - 1, Math.min(level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) + 1, c.y() + 10 + HILL_ABOVE + 16));
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int y = c.y() - TRUNK_ABOVE; y <= top; y++) { // from below: what stood on a stray is one too once that is gone
            BlockState st = level.getBlockState(at.set(x, y, z));
            boolean grows = st.is(Blocks.CACTUS) || st.is(Blocks.BAMBOO) || st.is(Blocks.SUGAR_CANE) || st.is(Blocks.VINE) || st.is(Blocks.COCOA) || st.getBlock() instanceof net.minecraft.world.level.block.BushBlock;
            if (grows && !level.getBlockState(at.set(x, y - 1, z)).isSolid() && !st.canSurvive(level, at.set(x, y, z))) clear(level, at.immutable());
        }
    }

    /** Takes a block away; whoever clears a column does it from the top, so that nothing on it falls and lies about as an item. */
    private static void clear(ServerLevel level, BlockPos at) {
        BlockState st = level.getBlockState(at);
        if (st.isAir()) return;
        // Water beside it has to hear of it, and so do leaves; a ladder of the city whose wall isn't up yet mustn't.
        boolean told = st.is(net.minecraft.tags.BlockTags.LOGS) || st.is(net.minecraft.tags.BlockTags.LEAVES);
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) told |= !level.getBlockState(at.relative(d)).getFluidState().isEmpty();
        level.setBlock(at, Blocks.AIR.defaultBlockState(), told ? Block.UPDATE_CLIENTS : Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    /** Claims the unclaimed chunks of a city's full ground; someone else's stay theirs (the stamp goes round them). */
    static void claimRest(ServerLevel level, RivalCity c) {
        Claimant me = claimant(c.id());
        for (ChunkRef ch : claimed(c, RivalCityData.get(level.getServer()).extent(c)))
            if (Claims.map(level.getServer()).ownerAt(ch).isEmpty()) Claims.claim(level.getServer(), ch, me, 0, null);
    }

    /** Whether a column is the city's own ground to build on: never a chunk someone else claims. */
    static boolean ours(ServerLevel level, RivalCity c, int x, int z) {
        Optional<Claimant> owner = Claims.map(level.getServer()).ownerAt(new ChunkRef(c.dim(), x >> 4, z >> 4));
        return owner.isEmpty() || owner.get().equals(claimant(c.id()));
    }

    /** Stamps rows {@code from} to {@code to} (west to east) of a plan: each column levelled to its ground, then what stands on it. */
    public static void stampRows(ServerLevel level, Ground c, dev.primordia.core.civ.CityBuilder.Plan plan, int from, int to) {
        stampRows(level, c, plan, from, to, -plan.half, plan.half);
    }

    /** As above, only what lies {@code north} to {@code south} of the middle. */
    public static void stampRows(ServerLevel level, Ground c, dev.primordia.core.civ.CityBuilder.Plan plan, int from, int to, int north, int south) {
        int h = plan.half;
        List<Object[]> up = new ArrayList<>();
        plan.forEach(from - h, to - h, (x, y, z, b) -> {
            if (z < north || z > south || !c.mine().test(c.x() + x, c.z() + z)) return;
            if (y == 0) {
                Optional<BlockState> st = Building.stateOf(b);
                if (st.isPresent()) {
                    fell(level, c.x() + x, c.z() + z, (tx, tz) -> tx >= c.x() + from - h && c.mine().test(tx, tz)); // what lies west of these rows stands already
                    levelColumn(level, c.x() + x, c.y(), c.z() + z, st.get(), c.under());
                }
            } else up.add(new Object[] {x, y, z, b});
        });
        for (Object[] o : up) {
            Optional<BlockState> st = Building.stateOf((String) o[3]);
            if (st.isEmpty()) continue;
            BlockPos at = new BlockPos(c.x() + (int) o[0], c.y() + (int) o[1], c.z() + (int) o[2]);
            level.setBlock(at, st.get(), Block.UPDATE_CLIENTS);
        }
    }

    /** The tree that stands on a column of land, if one does. */
    static void fell(ServerLevel level, int x, int z, java.util.function.BiPredicate<Integer, Integer> may) {
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, top, z);
        if (!level.getBlockState(at).is(net.minecraft.tags.BlockTags.LOGS)) return;
        while (top > level.getMinBuildHeight() && level.getBlockState(at.setY(top - 1)).is(net.minecraft.tags.BlockTags.LOGS)) top--;
        fell(level, x, top, z, may);
    }

    /**
     * Sets the top of a column to {@code top} at {@code y}: clears what stands above, fills a dip below with dirt.
     * A tree trunk is taken out whole, not cut at the clearing's height, and its leaves are told so they decay
     * instead of floating.
     */
    public static void levelColumn(ServerLevel level, int x, int y, int z, BlockState top) {
        levelColumn(level, x, y, z, top, Blocks.DIRT.defaultBlockState());
    }

    /** As above, a dip filled with {@code under}. */
    public static void levelColumn(ServerLevel level, int x, int y, int z, BlockState top, BlockState under) {
        boolean open = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) <= y;
        for (int dy = 11; dy <= 10 + TRUNK_ABOVE; dy++) {
            BlockPos at = new BlockPos(x, y + dy, z);
            if (!level.getBlockState(at).is(net.minecraft.tags.BlockTags.LOGS)) break;
            level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        // A hill taller than the clearing is cut away to the sky, so no shelf of land is left hanging over the
        // city (playtest 19 Dec). Only the land's own blocks: anything built is left alone.
        int sky = Math.min(level.getMaxBuildHeight() - 1, Math.min(y + 10 + HILL_ABOVE, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z)));
        for (int yy = sky; yy > y + 10; yy--) {
            BlockPos at = new BlockPos(x, yy, z);
            BlockState st = level.getBlockState(at);
            if (!st.isAir() && (natural(st) || overGround(st))) clear(level, at); // a cactus on the hill too, or it hangs there (28 Dec playtest)
        }
        for (int dy = 10; dy > 0; dy--) clear(level, new BlockPos(x, y + dy, z));
        level.setBlock(new BlockPos(x, y, z), top, Block.UPDATE_CLIENTS);
        // A cave under the ground is closed eight deep; a dip open to the sky is filled to its bottom, so no ground is left hanging.
        int deep = open ? OPEN_DEEP : 8;
        for (int dy = 1; dy <= deep; dy++) {
            BlockPos at = new BlockPos(x, y - dy, z);
            BlockState here = level.getBlockState(at);
            if (!here.canBeReplaced() && here.getFluidState().isEmpty()) break;
            level.setBlock(at, under, Block.UPDATE_CLIENTS);
        }
    }

    /** The street tier of a size, as a player's town lays them (TownStreets): path, gravel, stone. */
    static BlockState streetBlock(CitySize size) {
        return switch (size) {
            case VILLAGE -> Blocks.DIRT_PATH.defaultBlockState();
            case TOWN -> Blocks.GRAVEL.defaultBlockState();
            case CITY, GREAT_CITY, CAPITAL, CASTLE -> Blocks.STONE_BRICKS.defaultBlockState();
        };
    }

    static RivalCityLayout.Sample sample(ServerLevel level, int x, int z, int[] o) {
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
        BlockState s = level.getBlockState(new BlockPos(x, top, z));
        // Down through tree trunks to the ground: in a forest the trunks made every site look steep (0.24 playtest).
        for (int k = 0; k < 40 && top > level.getMinBuildHeight() && overGround(s); k++)
            s = level.getBlockState(new BlockPos(x, --top, z));
        boolean wet = s.getFluidState().is(FluidTags.WATER) || s.getFluidState().is(FluidTags.LAVA);
        return new RivalCityLayout.Sample(o[0], o[1], top, wet);
    }

    /** Trunks, leaves and plants stand on the ground; water doesn't (it is the ground's verdict). */
    static boolean overGround(BlockState s) {
        if (!s.getFluidState().isEmpty()) return false;
        return s.is(net.minecraft.tags.BlockTags.LOGS) || s.is(net.minecraft.tags.BlockTags.LEAVES) || s.canBeReplaced()
                || s.is(Blocks.MUSHROOM_STEM) || s.is(Blocks.BROWN_MUSHROOM_BLOCK) || s.is(Blocks.RED_MUSHROOM_BLOCK)
                || s.is(Blocks.BAMBOO) || s.is(Blocks.SUGAR_CANE) || s.is(Blocks.CACTUS) || s.is(Blocks.MELON) || s.is(Blocks.PUMPKIN) || s.is(Blocks.BEE_NEST)
                || s.is(Blocks.COCOA) || s.getBlock() instanceof net.minecraft.world.level.block.BushBlock; // flowers, saplings and the like
    }

    /** Whether every chunk under a square of half-width {@code half} is loaded. */
    public static boolean loaded(ServerLevel level, int cx, int cz, int half) {
        for (int x = (cx - half) >> 4; x <= (cx + half) >> 4; x++)
            for (int z = (cz - half) >> 4; z <= (cz + half) >> 4; z++)
                if (!ready(level, x, z)) return false;
        return true;
    }

    public static List<ChunkRef> chunks(String dim, int cx, int cz, int half) {
        return chunks(dim, cx, cz, Extent.square(half));
    }

    /** The chunks a plan covers in its turn, once grown. */
    static List<ChunkRef> outline(String dim, int cx, int cz, dev.primordia.core.civ.rival.CityGround g) {
        Set<ChunkRef> out = new java.util.LinkedHashSet<>();
        for (var r : g.most())
            for (int x = (cx + r.x0()) >> 4; x <= (cx + r.x1()) >> 4; x++)
                for (int z = (cz + r.z0()) >> 4; z <= (cz + r.z1()) >> 4; z++) out.add(new ChunkRef(dim, x, z));
        return List.copyOf(out);
    }

    /** The chunks a city will ever stand on: nobody else may have any of them. */
    static List<ChunkRef> outline(RivalCity c, Extent max) {
        return c.ground().planned() ? outline(c.dim(), c.x(), c.z(), c.ground()) : chunks(c.dim(), c.x(), c.z(), max);
    }

    /** The chunks a city claims: what it will stand on, and of a city on a plan one chunk round that for its bank, as far as it is free. */
    static List<ChunkRef> claimed(RivalCity c, Extent max) {
        List<ChunkRef> on = outline(c, max);
        if (!c.ground().planned()) return on;
        Set<ChunkRef> out = new java.util.LinkedHashSet<>(on);
        for (ChunkRef ch : on) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) out.add(new ChunkRef(ch.dim(), ch.x() + dx, ch.z() + dz));
        return List.copyOf(out);
    }

    public static List<ChunkRef> chunks(String dim, int cx, int cz, Extent of) {
        List<ChunkRef> out = new ArrayList<>();
        for (int x = (cx - of.x()) >> 4; x <= (cx + of.x()) >> 4; x++)
            for (int z = (cz - of.z()) >> 4; z <= (cz + of.z()) >> 4; z++) out.add(new ChunkRef(dim, x, z));
        return out;
    }

    /** The first built block entity on the footprint, or null: what turned a site away, for the log. */
    @Nullable
    static net.minecraft.world.level.block.entity.BlockEntity builtBy(ServerLevel level, int cx, int cz, int half, int y, int depth) {
        for (int x = (cx - half) >> 4; x <= (cx + half) >> 4; x++)
            for (int z = (cz - half) >> 4; z <= (cz + half) >> 4; z++)
                for (var e : level.getChunk(x, z).getBlockEntities().entrySet()) {
                    BlockPos p = e.getKey();
                    if (Math.abs(p.getX() - cx) > half || Math.abs(p.getZ() - cz) > half || Math.abs(p.getY() - y) > depth) continue;
                    if (!natural(e.getValue())) return e.getValue();
                }
        return null;
    }

    /** Block entities further under the surface than this are the caves', not on a city's ground. */
    static final int BUILT_DEPTH = 16;
    /** How far above the cleared ten blocks a trunk is still followed (giant spruce and jungle trees). */
    static final int TRUNK_ABOVE = 30;
    /** How deep a dip that is open to the sky is filled. */
    static final int OPEN_DEEP = 48;
    /** How far above a city's clearing a hill is cut away. */
    static final int HILL_ABOVE = 64;

    /** The land's own blocks: earth, stone, sand, snow, ice, trees and plants, ores and water. */
    public static boolean natural(BlockState s) {
        return s.is(net.minecraft.tags.BlockTags.DIRT) || s.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD)
                || s.is(net.minecraft.tags.BlockTags.SAND) || s.is(Blocks.GRAVEL) || s.is(net.minecraft.tags.BlockTags.LOGS)
                || s.is(net.minecraft.tags.BlockTags.LEAVES) || s.is(net.minecraft.tags.BlockTags.SNOW) || s.is(net.minecraft.tags.BlockTags.ICE)
                || s.is(net.neoforged.neoforge.common.Tags.Blocks.ORES) || s.is(net.minecraft.tags.BlockTags.TERRACOTTA)
                || s.is(Blocks.CLAY) || s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE) || s.is(Blocks.MOSSY_COBBLESTONE)
                || s.is(Blocks.CALCITE) || s.is(Blocks.MUSHROOM_STEM) || s.is(Blocks.BROWN_MUSHROOM_BLOCK) || s.is(Blocks.RED_MUSHROOM_BLOCK)
                || !s.getFluidState().isEmpty() || s.canBeReplaced() && !made(s);
    }
    /** This many player-made blocks on the surface and the site counts as built: a farm, a road, a bridge, a wall. */
    public static final int MADE_LIMIT = 8;

    /**
     * Counts player-made blocks on the surface of a square (the top block of each column and the two below it, near
     * height {@code y}): planks, cobblestone, bricks, glass, fences, walls, doors, rails, wool, paths and farmland.
     * Builds with no chest in them have no block entity for {@link #builtBy} to see. A vanilla village counts too,
     * which is right: a rival city shouldn't flatten one either.
     */
    static int madeBlocks(ServerLevel level, int cx, int cz, int half, int y, int depth) {
        int n = 0;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = cx - half; x <= cx + half; x++)
            for (int z = cz - half; z <= cz + half; z++) {
                int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
                if (Math.abs(top - y) > depth) continue;
                for (int dy = 0; dy < 3; dy++) {
                    if (made(level.getBlockState(at.set(x, top - dy, z)))) {
                        if (++n >= MADE_LIMIT) return n;
                        break;
                    }
                }
            }
        return n;
    }

    /**
     * What only a player (or a vanilla village, which a rival city shouldn't flatten either) puts on the surface: planks, cobblestone, bricks,
     * glass, fences, walls, doors, rails, wool, paths and farmland. {@link SiteSurvey} counts them, as a build with no chest in it has no
     * block entity to see.
     */
    public static boolean made(BlockState s) {
        return s.is(net.minecraft.tags.BlockTags.PLANKS) || s.is(net.minecraft.tags.BlockTags.WOODEN_SLABS)
                || s.is(net.minecraft.tags.BlockTags.WOODEN_STAIRS) || s.is(net.minecraft.tags.BlockTags.FENCES)
                || s.is(net.minecraft.tags.BlockTags.FENCE_GATES) || s.is(net.minecraft.tags.BlockTags.WALLS)
                || s.is(net.minecraft.tags.BlockTags.DOORS) || s.is(net.minecraft.tags.BlockTags.RAILS)
                || s.is(net.minecraft.tags.BlockTags.WOOL) || s.is(Blocks.FARMLAND) || s.is(Blocks.DIRT_PATH)
                || s.is(Blocks.COBBLESTONE) || s.is(Blocks.STONE_BRICKS) || s.is(Blocks.BRICKS)
                || s.is(Blocks.GLASS) || s.is(Blocks.GLASS_PANE) || s.is(Blocks.CRAFTING_TABLE);
        // Not hay: the world's herd nests are rimmed with it, and that alone kept cities from ever being laid.
    }

    static boolean natural(net.minecraft.world.level.block.entity.BlockEntity e) {
        // The world's own herd nests (one chunk in twenty) and wild eggs: counting them turned nearly every site away.
        if (e instanceof dev.primordia.neoforge.wild.HerdNestBlockEntity) return true;
        if (e instanceof dev.primordia.neoforge.breeding.EggBlockEntity egg && egg.keeper() == null) return true;
        return e instanceof net.minecraft.world.level.block.entity.BeehiveBlockEntity
                || e instanceof net.minecraft.world.level.block.entity.SpawnerBlockEntity
                || e instanceof net.minecraft.world.level.block.entity.TrialSpawnerBlockEntity
                || e instanceof net.minecraft.world.level.block.entity.BrushableBlockEntity
                || e instanceof net.minecraft.world.level.block.entity.vault.VaultBlockEntity
                || e instanceof net.minecraft.world.level.block.entity.DecoratedPotBlockEntity
                || e instanceof net.minecraft.world.level.block.entity.SculkSensorBlockEntity
                || e instanceof net.minecraft.world.level.block.entity.SculkShriekerBlockEntity
                || e instanceof net.minecraft.world.level.block.entity.SculkCatalystBlockEntity
                || e instanceof net.minecraft.world.level.block.entity.StructureBlockEntity // the test frame's, never a player's in survival
                || e instanceof net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity r && r.getLootTable() != null;
    }

    /**
     * Debug: a city laid and built whole at once, its ground made on the way, instead of over the first minute somebody is
     * near. Empty if no spot near its own takes it.
     */
    public static Optional<RivalCity> buildNow(ServerLevel level, UUID id) {
        RivalCityData data = RivalCityData.get(level.getServer());
        var land = RivalCities.land(level);
        for (int tried = 0; tried < 4; ) {
            RivalCity c = data.get(id).orElseThrow();
            if (!c.placed() && !c.dwelling().buildable()) return Optional.empty();
            if (!c.placed() && !c.ground().planned() && wet(land, c)) { // as the noise makes it, so no ground is made for a spot in a lake
                if (resite(level, c).isEmpty()) return Optional.empty();
                continue;
            }
            make(level, new BlockPos(c.x(), 0, c.z()), data.half(c) + RivalCityLayout.bank(data.half(c)) + 16);
            if (!c.placed()) {
                // Steep ground is taken from the start: this city is for looking at, not for the best view.
                RivalCityLayout.Site site = lay(level, c, 100);
                for (int pass = 0; pass < 20 && site == null; pass++) site = lay(level, c, 100); // a wide place's ground is read a part at a time
                if (site == null) return Optional.empty();
                if (!RivalCityLayout.accepts(site, 100)) {
                    if (resite(level, c).isEmpty()) return Optional.empty();
                    tried++;
                    continue;
                }
            }
            RivalCity laid = data.get(id).orElseThrow();
            // Until nothing is left to do: a city on a plan that is still being added to can't be besieged.
            for (int pass = 0; pass < 5_000 && (builtSize(data.shown(id)).filter(s -> s.atLeast(laid.size())).isEmpty() || BigCityWorld.building(level.getServer(), laid)); pass++) {
                BigCityWorld.hurry(level.getServer(), id);
                grow(level, laid);
            }
            return Optional.of(laid);
        }
        return Optional.empty();
    }

    private static final net.minecraft.server.level.TicketType<ChunkPos> MAKING =
            net.minecraft.server.level.TicketType.create("primordia_city", java.util.Comparator.comparingLong(ChunkPos::toLong), 100);

    /** Loads or makes the ground {@code reach} blocks round a place, all of it asked for before any is waited for, so it is made side by side. */
    static void make(ServerLevel level, BlockPos at, int reach) {
        ChunkPos middle = new ChunkPos(at);
        level.getChunkSource().addRegionTicket(MAKING, middle, reach / 16 + 1, middle);
        for (int x = at.getX() - reach >> 4; x <= at.getX() + reach >> 4; x++) for (int z = at.getZ() - reach >> 4; z <= at.getZ() + reach >> 4; z++) level.getChunk(x, z);
    }

    /** Whether an unplaced city's ground is too wet for it, by the land's noise. */
    private static boolean wet(dev.primordia.core.civ.rival.CoastRules.Land land, RivalCity c) {
        return !dev.primordia.core.civ.rival.DryLand.city(land, c.x(), c.z(), RivalCityLayout.footprint(c.size()), RivalCityLayout.WET_SHARE);
    }

    // ---- the city folk ----------------------------------------------------------------------------------------

    static void display(ServerLevel level, RivalCity city) {
        Vec3 hall = new Vec3(city.x() + 0.5, city.y() + 1, city.z() + 0.5);
        boolean active = shown.get().containsKey(city.id());
        boolean near = false;
        int range = active ? HIDE_RANGE : SHOW_RANGE;
        for (ServerPlayer p : level.players()) if (!p.isSpectator() && (city.ground().planned() ? city.within(p.getX(), p.getZ(), range) && Math.abs(p.getY() - hall.y) <= range : p.position().distanceToSqr(hall) <= (double) range * range)) { near = true; break; }
        if (!near) {
            if (active) hide(level.getServer(), city.id());
            return;
        }
        RivalCity c = active ? city : RivalCities.ownPeople(level, city).orElse(city);
        List<UUID> list = shown.get().computeIfAbsent(c.id(), k -> new ArrayList<>());
        list.removeIf(id -> !(find(level.getServer(), id) instanceof CreatureEntity e) || !e.isAlive());
        boolean standing = builtSize(RivalCityData.get(level.getServer()).shown(c.id())).isPresent();
        if (!standing && LowCities.is(c)) return; // there is no ground to stand on before its streets are laid
        if (c.castle()) {
            if (standing) {
                Castles.watch(level, c, list);
                hall(level, c, list);
            }
            return;
        }
        chief(level, c, list, standing);
        if (standing && c.buildings().contains(TownBuilding.MARKET)) keeper(level, c, list);
        townsfolk(level, c, list);
        if (standing) hall(level, c, list);
        builtSize(RivalCityData.get(level.getServer()).shown(c.id())).filter(s -> s != CitySize.VILLAGE)
                .ifPresent(size -> workers(level, c, size));
    }

    /** The lords in a place, their court in a great hall, and those in its jail. */
    private static void hall(ServerLevel level, RivalCity c, List<UUID> list) {
        HallLords.show(level, c, list);
        HallCourt.show(level, c, list);
        LordCells.show(level, c, list);
    }

    /** The first shown city folk in this role, or null. */
    @Nullable
    static CreatureEntity shownAs(MinecraftServer server, List<UUID> list, String role) {
        for (UUID id : list)
            if (find(server, id) instanceof CreatureEntity e && role.equals(e.getPersistentData().getString(TAG_ROLE))) return e;
        return null;
    }

    /** Whether somebody is walking to a spot now, and not on a stroll of their own to somewhere else. */
    private static boolean bound(CreatureEntity e, BlockPos to) {
        var way = e.getNavigation().getPath();
        return way != null && !way.isDone() && way.getTarget().closerThan(to, 2);
    }

    /** Walks a city folk toward a spot when it has wandered off and isn't already on its way. */
    static void walk(CreatureEntity e, BlockPos to, int roam) {
        e.restrictTo(to, roam);
        if (e.position().distanceTo(Vec3.atBottomCenterOf(to)) > roam + 2 && !bound(e, to))
            e.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 0.8);
    }

    /**
     * The chief keeps the townsfolk's hours: by the bell by day; at dusk, or when it rains, to the Hall's door, where
     * it stands watch all night (playtest 19 Dec: the chief used to vanish into the Hall, and couldn't be found during
     * a siege). A city without its Hall built yet keeps its chief out. On a siege night the chief's guard duty comes first.
     */
    static void chief(ServerLevel level, RivalCity c, List<UUID> list, boolean standing) {
        CreatureEntity e = shownAs(level.getServer(), list, CHIEF);
        if (e != null && (dev.primordia.neoforge.civ.war.Sieges.onDuty(e) || Listeners.listens(e))) return;
        BlockPos bell = new BlockPos(c.x() + 2, c.y() + 1, c.z());
        BlockPos hall = new BlockPos(c.x() + RivalCityLayout.CHIEF_HALL[0], c.y() + 1, c.z() + RivalCityLayout.CHIEF_HALL[1]);
        long time = level.getDayTime();
        var phase = standing ? dev.primordia.core.civ.rival.CityRoutine.phase(time, dev.primordia.core.civ.rival.CityRoutine.CHIEF)
                : dev.primordia.core.civ.rival.CityRoutine.Phase.OUT;
        if (standing && rained(level, c) && phase == dev.primordia.core.civ.rival.CityRoutine.Phase.OUT) phase = dev.primordia.core.civ.rival.CityRoutine.Phase.GOING_HOME;
        if (phase == dev.primordia.core.civ.rival.CityRoutine.Phase.OUT) {
            if (e == null) {
                boolean morning = standing && dev.primordia.core.civ.rival.CityRoutine.justLeft(time, dev.primordia.core.civ.rival.CityRoutine.CHIEF);
                e = spawn(level, c, CHIEF, morning ? hall : bell);
                if (e == null) return;
            }
            walk(e, new BlockPos(c.x(), c.y() + 1, c.z()), CityPlan.PLAZA + 2);
            return;
        }
        // Evening, night or rain: at the Hall's door.
        if (e == null) {
            e = spawn(level, c, CHIEF, hall);
            if (e == null) return;
        }
        if (phase == dev.primordia.core.civ.rival.CityRoutine.Phase.HOME && e.position().distanceTo(Vec3.atBottomCenterOf(hall)) > 6) {
            e.getNavigation().stop();
            e.teleportTo(hall.getX() + 0.5, hall.getY(), hall.getZ() + 0.5);
        }
        e.restrictTo(hall, 1);
        if (e.position().distanceTo(Vec3.atBottomCenterOf(hall)) > 1.5 && !bound(e, hall))
            e.getNavigation().moveTo(hall.getX() + 0.5, hall.getY(), hall.getZ() + 0.5, 0.7);
    }

    /**
     * The market keeper: at the stall by day; at dusk it shuts up shop and sits at the night desk inside the Hall,
     * where crates are still taken. Walks there and back; if the way is shut (a Keep's door), it is simply there.
     */
    static void keeper(ServerLevel level, RivalCity c, List<UUID> list) {
        CreatureEntity e = shownAs(level.getServer(), list, KEEPER);
        BlockPos stall = new BlockPos(c.x() + RivalCityLayout.KEEPER[0], c.y() + 1, c.z() + RivalCityLayout.KEEPER[1]);
        BlockPos desk = new BlockPos(c.x() + RivalCityLayout.NIGHT_DESK[0], c.y() + 1, c.z() + RivalCityLayout.NIGHT_DESK[1]);
        long time = level.getDayTime();
        var phase = dev.primordia.core.civ.rival.CityRoutine.phase(time, dev.primordia.core.civ.rival.CityRoutine.KEEPER);
        boolean open = phase == dev.primordia.core.civ.rival.CityRoutine.Phase.OUT;
        BlockPos at = open ? stall : desk;
        if (e == null) {
            e = spawn(level, c, KEEPER, at);
            if (e == null) return;
        }
        // Settled in for the night, or the stall opened a while ago: the walk is over, so be there.
        boolean settled = phase == dev.primordia.core.civ.rival.CityRoutine.Phase.HOME
                || open && !dev.primordia.core.civ.rival.CityRoutine.justLeft(time, dev.primordia.core.civ.rival.CityRoutine.KEEPER);
        if (settled && e.position().distanceTo(Vec3.atBottomCenterOf(at)) > 4) {
            e.getNavigation().stop();
            e.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        }
        walk(e, at, open ? 2 : 1);
    }

    /** Whether rain sends a city's people indoors: none falls in the caves, and nobody minds it in the sea. */
    private static boolean rained(ServerLevel level, RivalCity c) {
        return level.isRaining() && !LowCities.is(c);
    }

    /** The townsfolk's day ({@link Townsfolk}). */
    static void townsfolk(ServerLevel level, RivalCity c, List<UUID> list) {
        townsfolk(level, new Streets() {
            public int x() { return c.x(); }
            public int y() { return c.y(); }
            public int z() { return c.z(); }
            public int citizens() { return c.citizens(); }
            public dev.primordia.core.civ.CityKit.Look look() { return dev.primordia.core.civ.CityKit.Look.of(c.founded()); }
            public CitySize built() { return builtSize(RivalCityData.get(level.getServer()).shown(c.id())).orElse(null); }

            public List<int[]> doors(CitySize built) { return dev.primordia.core.civ.CityDress.doors(CityLooks.pieces(level, c), CityLooks.old(c, built)); }

            public List<dev.primordia.core.civ.CityLife.Place> places(CitySize built) {
                var placed = CityPlanning.shown(level.getServer(), c.id());
                return dev.primordia.core.civ.CityLife.places(ground(), built, w -> dev.primordia.core.civ.CityWards.kindOf(
                        CityLooks.look(level.getServer(), c, dev.primordia.core.civ.CityDress.pieceOf(w)), built, w, placed));
            }

            public dev.primordia.core.civ.rival.CityGround ground() { return c.ground(); }

            public boolean onlySeen() { return true; }

            public boolean rained() { return RivalCityWorld.rained(level, c); }

            public Map<Integer, CreatureEntity> out() {
                Map<Integer, CreatureEntity> by = new HashMap<>();
                for (UUID id : list)
                    if (find(level.getServer(), id) instanceof CreatureEntity e && CITIZEN.equals(e.getPersistentData().getString(TAG_ROLE)))
                        by.put(e.getPersistentData().getInt(TAG_INDEX), e);
                return by;
            }

            public CreatureEntity comeOut(int index, BlockPos at) {
                CreatureEntity e = spawn(level, c, CITIZEN, at);
                if (e != null) e.getPersistentData().putInt(TAG_INDEX, index);
                return e;
            }

            public void goIn(CreatureEntity e) { send(level.getServer(), c.id(), e); }
            public boolean sheltering() { return besieged(level.getServer(), c.id()); }
            public BlockPos called(int index, int shown) {
                // Just taken, a few come out at any hour to give themselves up.
                if (index < GIVING_UP && dev.primordia.neoforge.civ.TownScenes.surrendering(c.id())) return new BlockPos(c.x(), c.y() + 1, c.z());
                return dev.primordia.neoforge.civ.vehicle.Preaching.called(level, c.id(), index, shown);
            }
        }, level.getDayTime());
    }

    /** Citizens called to the square of a city that has just been taken. */
    private static final int GIVING_UP = 9;

    /** A city whose people keep the townsfolk's day: where it is, what stands, and how one of them is shown and sent in. */
    public interface Streets {
        int x();
        int y();
        int z();
        int citizens();
        dev.primordia.core.civ.CityKit.Look look();
        /** Whether rain keeps them in now. */
        default boolean rained() { return true; }
        /** What it stands on. */
        default dev.primordia.core.civ.rival.CityGround ground() { return dev.primordia.core.civ.rival.CityGround.SQUARE; }
        /** The size that stands, whose houses they live in; null while nothing does. */
        @Nullable CitySize built();
        /** Where each of its houses is entered from. */
        default List<int[]> doors(CitySize built) { return dev.primordia.core.civ.CityBuilder.doors(look(), built); }
        /** What is done where in it. */
        default List<dev.primordia.core.civ.CityLife.Place> places(CitySize built) {
            return dev.primordia.core.civ.CityLife.places(built, w -> dev.primordia.core.civ.CityWards.kindOf(look(), built, w));
        }
        /** How many of its people are shown when all are out. */
        default int shown() { return dev.primordia.core.civ.rival.CityRoutine.shown(citizens()); }
        /** Whether they are only there to be seen, and need no more than a crowd's simple mind. */
        default boolean onlySeen() { return false; }
        /** The citizens out now, by index. */
        Map<Integer, CreatureEntity> out();
        /** Shows a citizen at a spot; null if it can't be. */
        @Nullable CreatureEntity comeOut(int index, BlockPos at);
        /** Takes a shown citizen out of the world: gone indoors, or no longer wanted. */
        void goIn(CreatureEntity e);
        /** Whether everyone, the night watch too, should be indoors now. */
        default boolean sheltering() { return false; }
        /** Where this citizen, of so many shown, stands to listen to a preacher, at any hour; null if it doesn't. */
        @Nullable default BlockPos called(int index, int shown) { return null; }
    }

    /** Whether a siege's night is being fought at a city: only its defenders are out of doors. */
    static boolean besieged(MinecraftServer server, UUID city) {
        return dev.primordia.neoforge.civ.war.Sieges.on(server, city).filter(dev.primordia.neoforge.civ.war.Sieges.Siege::fighting).isPresent();
    }

    /** The day of any city's townsfolk, at a time of day there. */
    public static void townsfolk(ServerLevel level, Streets c, long time) {
        Townsfolk.pass(level, c, time);
    }

    /** Runs the townsfolk's routine once, as if a player stood near (tests). */
    public static void forTestsTownsfolk(ServerLevel level, RivalCity c) {
        townsfolk(level, c, shown.get().computeIfAbsent(c.id(), k -> new ArrayList<>()));
    }

    /** Shows the lords in a city's Hall once, as if a player stood near (tests). */
    public static void forTestsHall(ServerLevel level, RivalCity c) {
        hall(level, c, shown.get().computeIfAbsent(c.id(), k -> new ArrayList<>()));
    }

    /** Runs the chief's and market keeper's routine once, as if a player stood near (tests). */
    public static void forTestsWorkingFolk(ServerLevel level, RivalCity c) {
        List<UUID> list = shown.get().computeIfAbsent(c.id(), k -> new ArrayList<>());
        chief(level, c, list, true);
        keeper(level, c, list);
    }

    /** Takes one shown citizen out of the world: gone indoors, or no longer wanted. */
    static void send(MinecraftServer server, UUID city, CreatureEntity e) {
        List<UUID> list = shown.get().get(city);
        if (list != null) list.remove(e.getUUID());
        ours.get().remove(e.getUUID());
        e.discard();
    }

    /**
     * By day, a citizen at work in each ward building with a trade. They keep the townsfolk's hours: out of the
     * nearest house in the morning and over to work, back to that house at dusk and in through its door.
     */
    static void workers(ServerLevel level, RivalCity c, CitySize stands) {
        CitySize size = CityLooks.old(c, stands);
        List<int[]> doors = dev.primordia.core.civ.CityDress.doors(CityLooks.pieces(level, c), size);
        List<UUID> list = shown.get().computeIfAbsent(c.id(), k -> new ArrayList<>());
        long time = level.getDayTime();
        Map<Integer, dev.primordia.core.civ.rival.Voice.Role> seats = dev.primordia.core.civ.rival.VoiceJobs.seats(jobs(level.getServer(), c, stands).stream().map(Map.Entry::getValue).toList());
        int n = 0;
        for (dev.primordia.core.civ.CityGrid.Ward w : dev.primordia.core.civ.CityGrid.WARDS) {
            Optional<dev.primordia.core.civ.CityWards.Job> job = dev.primordia.core.civ.CityWards.job(CityLooks.look(level.getServer(), c, dev.primordia.core.civ.CityDress.pieceOf(w)), size, w, CityPlanning.shown(level.getServer(), c.id()));
            if (job.isEmpty()) continue;
            int index = dev.primordia.core.civ.rival.CityRoutine.WORKER + n;
            if (n++ >= WORKERS) break;
            String role = WORKER + w.id();
            BlockPos at = new BlockPos(c.x() + job.get().dx(), c.y() + job.get().y(), c.z() + job.get().dz());
            BlockPos door = null;
            double best = Double.MAX_VALUE;
            for (int[] d : doors) {
                double dist = Math.hypot(d[0] - job.get().dx(), d[1] - job.get().dz());
                if (dist < best) { best = dist; door = new BlockPos(c.x() + d[0], c.y() + 1, c.z() + d[1]); }
            }
            CreatureEntity e = shownAs(level.getServer(), list, role);
            if (besieged(level.getServer(), c.id())) {
                if (e != null && Townsfolk.sheltered(level, e, door)) send(level.getServer(), c.id(), e);
                continue;
            }
            var phase = dev.primordia.core.civ.rival.CityRoutine.phase(time, index);
            if (rained(level, c) && phase == dev.primordia.core.civ.rival.CityRoutine.Phase.OUT) phase = dev.primordia.core.civ.rival.CityRoutine.Phase.GOING_HOME;
            if (dev.primordia.core.civ.rival.FolkTalk.Folk.of(job.get().name()).filter(dev.primordia.core.civ.rival.FolkTalk.Folk::apart).isPresent()) phase = dev.primordia.core.civ.rival.CityRoutine.Phase.OUT; // a tavern and a gang are up all night
            switch (phase) {
                case HOME -> { if (e != null) send(level.getServer(), c.id(), e); }
                case GOING_HOME -> {
                    if (e == null) continue;
                    if (door == null || e.position().distanceTo(Vec3.atBottomCenterOf(door)) <= dev.primordia.core.civ.rival.CityRoutine.AT_DOOR) {
                        if (door != null) level.playSound(null, door, net.minecraft.sounds.SoundEvents.WOODEN_DOOR_CLOSE, net.minecraft.sounds.SoundSource.NEUTRAL, 0.6f, 1f);
                        send(level.getServer(), c.id(), e); // home for the night
                        continue;
                    }
                    e.restrictTo(door, 1);
                    if (e.getNavigation().isDone()) e.getNavigation().moveTo(door.getX() + 0.5, door.getY(), door.getZ() + 0.5, 0.8);
                }
                case OUT -> {
                    boolean walking = door != null && dev.primordia.core.civ.rival.CityRoutine.justLeft(time, index);
                    if (e == null) {
                        if (walking) level.playSound(null, door, net.minecraft.sounds.SoundEvents.WOODEN_DOOR_OPEN, net.minecraft.sounds.SoundSource.NEUTRAL, 0.6f, 1f);
                        e = spawn(level, c, role, walking ? door : at);
                        if (e == null) continue;
                        dev.primordia.core.civ.rival.Voice.Role voice = seats.get(n - 1);
                        e.setCustomName(voice == null ? net.minecraft.network.chat.Component.literal(job.get().name() + " of " + c.name()).withStyle(ChatFormatting.GRAY)
                                : net.minecraft.network.chat.Component.empty().append(CityVoices.title(level.getServer(), c, voice)).withStyle(ChatFormatting.YELLOW));
                    }
                    // Work starts once the walk is done; one that couldn't find its way in is simply there by then.
                    if (!walking && e.position().distanceTo(Vec3.atBottomCenterOf(at)) > 8) {
                        e.getNavigation().stop();
                        e.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
                    }
                    walk(e, at, 3);
                }
            }
        }
    }

    /** The townsfolk shown now, those at work, the chief and the keeper aside. */
    public static List<CreatureEntity> citizens(MinecraftServer server, UUID city) {
        List<CreatureEntity> out = new ArrayList<>();
        for (UUID id : shown.get().getOrDefault(city, List.of()))
            if (find(server, id) instanceof CreatureEntity e && CITIZEN.equals(e.getPersistentData().getString(TAG_ROLE))) out.add(e);
        return out;
    }

    /** A city's working citizens in ward order, as {@link #workers} shows them: ward id and trade. */
    public static List<Map.Entry<String, String>> jobs(MinecraftServer server, RivalCity c, CitySize stands) {
        return workplaces(server, c, stands).stream().map(w -> Map.entry(w.getKey(), w.getValue().name())).toList();
    }

    /** The same with where each of them works. */
    static List<Map.Entry<String, dev.primordia.core.civ.CityWards.Job>> workplaces(MinecraftServer server, RivalCity c, CitySize stands) {
        CitySize size = CityLooks.old(c, stands);
        List<Map.Entry<String, dev.primordia.core.civ.CityWards.Job>> out = new ArrayList<>();
        for (dev.primordia.core.civ.CityGrid.Ward w : dev.primordia.core.civ.CityGrid.WARDS) {
            if (out.size() >= WORKERS) break;
            dev.primordia.core.civ.CityWards.job(CityLooks.look(server, c, dev.primordia.core.civ.CityDress.pieceOf(w)), size, w, CityPlanning.shown(server, c.id())).ifPresent(j -> out.add(Map.entry(w.id(), j)));
        }
        return out;
    }

    /** Sends one role's shown citizens home (out of the world). */
    static void dismiss(MinecraftServer server, UUID city, String role) {
        List<UUID> list = shown.get().get(city);
        if (list == null) return;
        list.removeIf(id -> {
            Entity e = find(server, id);
            if (e == null || !role.equals(e.getPersistentData().getString(TAG_ROLE))) return false;
            ours.get().remove(id);
            e.discard();
            return true;
        });
    }

    /** Shows a city's working citizens now, as if a player stood near (tests). */
    public static void forTestsShowWorkers(ServerLevel level, RivalCity c, CitySize size) {
        workers(level, c, size);
    }

    /** Takes a city's shown folk out of the world (tests). */
    public static void forTestsHide(MinecraftServer server, UUID city) {
        hide(server, city);
    }

    /** The working citizens a city shows now (tests). */
    public static List<String> forTestsWorkers(MinecraftServer server, UUID city) {
        List<String> out = new ArrayList<>();
        for (UUID id : shown.get().getOrDefault(city, List.of()))
            if (find(server, id) instanceof CreatureEntity e && e.getPersistentData().getString(TAG_ROLE).startsWith(WORKER))
                out.add(e.getCustomName() == null ? "" : e.getCustomName().getString());
        return out;
    }

    @Nullable
    /** The name and the clothes of who stands by a city's bell, if they are out ({@link Civilizations#chief}). */
    public static void titleChief(MinecraftServer server, UUID city) {
        RivalCity c = RivalCityData.get(server).get(city).orElse(null);
        if (c == null) return;
        for (UUID id : shown.get().getOrDefault(city, List.of()))
            if (find(server, id) instanceof CreatureEntity e && CHIEF.equals(e.getPersistentData().getString(TAG_ROLE)))
                title(server, c, e);
    }

    /** A ruler is known by their cloak and crown, which cover the clothes a governor wears. */
    private static void title(MinecraftServer server, RivalCity c, CreatureEntity e) {
        e.setCustomName(net.minecraft.network.chat.Component.literal(Civilizations.chief(server, c)).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
        e.setDress(Civilizations.rulerIn(server, c) ? Dress.pack(Dress.Job.RULER, Civilizations.colour(server, c), Civilizations.look(server, c.id())) : 0);
    }

    /** How much taller a city's chief stands than its citizens. */
    static final double CHIEF_TALLER = 0.5;

    /**
     * A chief is picked out of a crowd from across the square (0.39.0 playtest: "the chief of a town should be way more
     * obvious"): half as tall again as its people, in a headdress and mantle of the city's colour with a staff in hand,
     * its name always up and a light round it.
     */
    static void dressChief(CreatureEntity e, int colour) {
        dev.primordia.neoforge.tribe.RivalLife.dressChief(e, colour, CHIEF_TALLER);
        var mantle = new net.minecraft.world.item.ItemStack(dev.primordia.neoforge.tribe.Outfits.MANTLE.get());
        mantle.set(net.minecraft.core.component.DataComponents.DYED_COLOR, new net.minecraft.world.item.component.DyedItemColor(colour & 0xFFFFFF, false));
        e.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, mantle);
        e.setDropChance(net.minecraft.world.entity.EquipmentSlot.CHEST, 0f);
        e.setGlowingTag(true);
    }

    public static CreatureEntity spawn(ServerLevel level, RivalCity c, String role, BlockPos at) {
        Optional<Genome> body = SpeciesRegistry.get(level.getServer()).find(c.species()).map(s -> s.body());
        if (body.isEmpty() || !level.isLoaded(at)) return null;
        CreatureEntity e = Primordia.CREATURE.get().create(level);
        if (e == null) return null;
        e.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360f, 0);
        e.finalizeSpawn(level, level.getCurrentDifficultyAt(e.blockPosition()), MobSpawnType.EVENT, null);
        e.setGenome(body.get());
        if (LowCities.is(c)) e.setDwelling(c.dwelling());
        e.setGroupOwner(Owner.settlement(c.id())); // no settlement record: nobody commands it
        e.setPersistenceRequired();
        e.getPersistentData().putUUID(TAG_CITY, c.id());
        e.getPersistentData().putString(TAG_ROLE, role);
        switch (role) {
            case CHIEF -> {
                title(level.getServer(), c, e);
                dressChief(e, Civilizations.colour(level.getServer(), c));
            }
            case KEEPER -> e.setCustomName(net.minecraft.network.chat.Component.empty().append(CityVoices.title(level.getServer(), c, dev.primordia.core.civ.rival.Voice.Role.KEEPER)).withStyle(ChatFormatting.YELLOW));
            default -> {}
        }
        e.restrictTo(role.equals(KEEPER) ? at : new BlockPos(c.x(), c.y(), c.z()), role.equals(KEEPER) ? 2 : CityPlan.PLAZA + 2);
        ours.get().add(e.getUUID());
        if (!level.addFreshEntity(e)) {
            ours.get().remove(e.getUUID());
            return null;
        }
        e.addTag(dev.primordia.neoforge.nest.Raids.RAIDER_TAG); // keeps plant-eaters from fleeing their own city
        shown.get().computeIfAbsent(c.id(), k -> new ArrayList<>()).add(e.getUUID());
        return e;
    }

    /**
     * A citizen come out to answer a preacher's music, facing {@code towards}. It is apart from those the city shows: whoever
     * called it out sends it in again ({@link #leave}), and it is never saved.
     */
    @Nullable
    public static CreatureEntity performer(ServerLevel level, RivalCity c, BlockPos at, Vec3 towards) {
        CreatureEntity e = apart(level, c, PERFORMER, at, towards);
        if (e != null) e.setCustomName(Notify.text("civ.preaching.set.performer", c.name()));
        return e;
    }

    /** One of a city's folk apart from those it shows, at a post, facing {@code towards}: whoever called it out sends it in again. */
    @Nullable
    static CreatureEntity apart(ServerLevel level, RivalCity c, String role, BlockPos at, Vec3 towards) {
        boolean showing = shown.get().containsKey(c.id());
        CreatureEntity e = spawn(level, c, role, at);
        if (e == null) return null;
        shown.get().get(c.id()).remove(e.getUUID());
        if (!showing) shown.get().remove(c.id());
        e.restrictTo(at, 1);
        e.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, towards);
        e.yBodyRot = e.yBodyRotO = e.yHeadRotO = e.getYHeadRot();
        return e;
    }

    /** Whether this is one of the folk a rival city shows. */
    public static boolean shows(Entity e) {
        return ours.get().contains(e.getUUID());
    }

    /** Whether this is a city's performer, which is never saved. */
    public static boolean performs(Entity e) {
        return PERFORMER.equals(e.getPersistentData().getString(TAG_ROLE));
    }

    /** A performer goes in again. */
    public static void leave(CreatureEntity e) {
        ours.get().remove(e.getUUID());
        e.discard();
    }

    /** A shown citizen's number, which it keeps; others of the city's folk come before them all. */
    public static int number(Entity e) {
        return CITIZEN.equals(e.getPersistentData().getString(TAG_ROLE)) ? e.getPersistentData().getInt(TAG_INDEX) : -1;
    }

    static void hide(MinecraftServer server, UUID city) {
        for (UUID id : shown.get().getOrDefault(city, List.of())) {
            Entity e = find(server, id);
            ours.get().remove(id);
            if (e != null) e.discard();
        }
        shown.get().remove(city);
    }

    /** The city folk shown now (for tests and the routes). */
    public static List<Entity> folk(MinecraftServer server, UUID city) {
        List<Entity> out = new ArrayList<>();
        for (UUID id : shown.get().getOrDefault(city, List.of())) { Entity e = find(server, id); if (e != null) out.add(e); }
        return out;
    }

    @Nullable
    static Entity find(MinecraftServer server, UUID id) {
        for (ServerLevel l : server.getAllLevels()) { Entity e = l.getEntity(id); if (e != null) return e; }
        return null;
    }

    // ---- talking to a city ------------------------------------------------------------------------------------

    /** The city whose Hall stands at {@code pos}. */
    static Optional<RivalCity> cityAtHall(MinecraftServer server, String dim, BlockPos pos) {
        for (RivalCity c : RivalCityData.get(server).all())
            if (c.placed() && c.dim().equals(dim) && c.x() == pos.getX() && c.y() + 1 == pos.getY() && c.z() == pos.getZ()) return Optional.of(c);
        return Optional.empty();
    }

    /** The Hall shows the city's card: who it is and, for a town's member, where the town stands with it. */
    static void hallUsed(ServerPlayer p, BlockPos pos) {
        Optional<RivalCity> found = cityAtHall(p.server, p.level().dimension().location().toString(), pos);
        if (found.isEmpty()) return;
        RivalCities.meet(p);
        RivalCity c = RivalCityData.get(p.server).get(found.get().id()).orElse(found.get());
        // One card, not a run of chat lines: who the city is and, for a town's member, where the town stands with it.
        Notify.Readout card = Notify.readout("hall", Component.literal(c.name()));
        card.line(Notify.Tone.NEWS, "civ.rival_city_world.level", c.name(), c.trait().displayName, c.size().displayName.toLowerCase(), c.people(), c.level());
        card.line(Component.literal(c.trait().description).withStyle(ChatFormatting.GRAY));
        Optional<Town> town = RivalCities.townOf(p.server, p.getUUID());
        if (town.isEmpty()) {
            card.line(Notify.Tone.NOTE, "civ.rival_city_world.deals_with_towns_found").send(p);
            return;
        }
        // A besieged city's Hall is barred: no talks, invitations or routes while its walls are under attack
        // (playtest 19 Dec).
        if (dev.primordia.neoforge.civ.war.Sieges.on(p.server, c.id()).isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.rival_city_world.hall_barred", c.name());
            return;
        }
        // A town's member gets the "Other towns" menu on this city: where the town stands, and what can be done as
        // buttons (invite it to a festival, open a route, set its governor's focus). Sneak-use still turns the focus.
        long online = TownSavedData.get(p.server).onlineDays(town.get().id());
        CityStanding s = RivalCityData.get(p.server).standing(c.id(), town.get().id(), online);
        if (s.holds() && p.isShiftKeyDown()) Governors.hallUsed(p, c, town.get(), s, online);
        else dev.primordia.neoforge.civ.TownsMenu.open(p, c.id().toString());
    }

    /** Whether a city trades with nobody because it is besieged; tells the player so (playtest 23 Dec: its keeper went on selling). */
    static boolean shut(ServerPlayer p, UUID city) {
        if (!dev.primordia.neoforge.civ.war.Sieges.shut(p.server, city)) return false;
        Notify.bar(p, Notify.Tone.NOTE, "civ.rival_city_world.market_shut", RivalCityData.get(p.server).get(city).map(RivalCity::name).orElse("?"));
        return true;
    }

    /**
     * The market keeper: use it holding a full crate (on an open route) to
     * deliver it; otherwise it talks on its own screen, where its goods are bought, emeralds are changed, trade routes open and deals are signed (playtest 19 Dec:
     * routes open here only, not at the Town Hall).
     */
    static void keeperUsed(ServerPlayer p, UUID city, net.minecraft.world.item.ItemStack held, Entity keeper) {
        Optional<RivalCity> found = RivalCityData.get(p.server).get(city);
        if (found.isEmpty() || shut(p, city)) return;
        RivalCity c = found.get();
        RivalCities.meet(p);
        Optional<Town> town = RivalCities.townOf(p.server, p.getUUID());
        boolean open = town.isPresent() && TradeRoutes.isOpen(p.server, city, town.get().id());
        if (town.isPresent() && !p.isSecondaryUseActive()) {
            if (held.is(net.minecraft.world.item.Items.EMERALD)) {
                CityTalk.keeper(p, c, keeper); // to change them, never to hand them over as a crate
                return;
            }
            if (open && held.getCount() >= dev.primordia.core.civ.rival.TradeRoute.CRATE) {
                TradeRoutes.handOver(p, c, held);
                return;
            }
        }
        CityTalk.keeper(p, c, keeper);
    }

    /** For tests: a player uses one of the city's keepers with what is in their hand. */
    public static void forTestsKeeper(ServerPlayer p, UUID city, Entity keeper) {
        keeperUsed(p, city, p.getMainHandItem(), keeper);
    }

    /** A player turns to the chief, who is greeted first if it is time for that ({@link Greetings}). */
    private static void chiefMet(ServerPlayer p, UUID city, Entity chief) {
        Optional<RivalCity> c = RivalCityData.get(p.server).get(city);
        if (c.isPresent() && dev.primordia.neoforge.civ.war.Sieges.on(p.server, city).isEmpty()) {
            RivalCities.meet(p);
            if (Greetings.first(p, c.get(), Greetings.CITY, chief, CityTalk.speaks(p.server, c.get()))) {
                Listeners.listen(p, chief);
                return;
            }
        }
        chiefUsed(p, city, chief);
    }

    /** The chief talks: where your town stands with the city, what the city values, what it is short of. */
    static void chiefUsed(ServerPlayer p, UUID city, Entity chief) {
        chiefUsed(p, city, chief, Optional.empty());
    }

    /** The same, with what came of a greeting before it. */
    static void chiefUsed(ServerPlayer p, UUID city, Entity chief, Optional<net.minecraft.network.chat.Component> greeted) {
        Optional<RivalCity> found = RivalCityData.get(p.server).get(city);
        if (found.isEmpty()) return;
        RivalCity c = found.get();
        // No talks under siege (playtest 23 Dec): the chief's answer is its last stand, once the square is taken.
        if (dev.primordia.neoforge.civ.war.Sieges.on(p.server, city).isPresent()) {
            if (!dev.primordia.neoforge.civ.war.Sieges.onDuty(chief)) Notify.bar(p, Notify.Tone.NOTE, "civ.rival_city_world.chief_silent", c.name());
            return;
        }
        RivalCities.meet(p);
        Optional<Town> town = RivalCities.townOf(p.server, p.getUUID());
        Optional<CityStanding> standing = town.flatMap(t -> RivalCityData.get(p.server).existing(c.id(), t.id()));
        String want = c.wants().isEmpty() ? null : itemName(c.wants().get(p.getRandom().nextInt(c.wants().size())));
        long salt = p.getRandom().nextInt(1 << 16); // a different variant from visit to visit
        List<String> lines = dev.primordia.core.civ.rival.ChiefTalk.lines(c.name(), c.trait(), town.map(Town::name).orElse(null),
                standing.flatMap(CityStanding::held).map(CityStanding.Held::kind),
                town.map(t -> RivalCities.relation(p.server, c, t)).orElse(0),
                standing.map(CityStanding::attacked).orElse(false), want, salt);
        // The chief's words on a screen of their own, the chief drawn beside them (playtest 19 Dec).
        CityTalk.chief(p, c, chief, town, lines, greeted);
    }

    public static String itemName(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        return rl == null ? id : BuiltInRegistries.ITEM.get(rl).getDescription().getString();
    }

    /** Takes a city out of the world record: its claims go; its blocks stay. */
    public static void forget(MinecraftServer server, UUID city) {
        hide(server, city);
        Conquest.dropped(server, city, "no land in reach takes it");
        Claims.releaseAll(server, claimant(city));
        RivalCityData.get(server).forgetCity(city);
        RivalActs.Data.get(server).forget(city);
        Civilizations.forget(server, city);
        CityLooks.Data.get(server).remove(city);
        CityHands.Data.get(server).remove(city);
        Colosseums.forget(server, city);
        BigCityWorld.forget(server, city);
        FreeCities.forget(server, city);
        CityPlanning.Data.get(server).remove(city);
        dev.primordia.neoforge.tribe.Villages.forget(server, city);
        Safety.forget(server, city);
        Troubles.forget(server, city);
        Unrest.forget(server, city);
    }

    static ChunkPos chunkOf(RivalCity c) {
        return new ChunkPos(new BlockPos(c.x(), 0, c.z()));
    }
}
