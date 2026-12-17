package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.rival.CityStanding;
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
 * {@code city} kind, nobody may break or build there, and each building it raises is placed the next time its ground
 * is loaded, at most {@link RivalCityLayout#PER_PASS} every {@link RivalCityLayout#PASS_TICKS} ticks. Near a player
 * its chief, its market keeper and a few citizens are shown, using the rival-camp display approach.
 */
public final class RivalCityWorld {
    private RivalCityWorld() {}

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);

    public static final DeferredBlock<RivalHallBlock> RIVAL_HALL = BLOCKS.register("rival_hall",
            () -> new RivalHallBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_YELLOW).strength(-1, 3_600_000)
                    .sound(SoundType.WOOD).noLootTable()));

    static final String TAG_CITY = "PrimordiaCity", TAG_ROLE = "PrimordiaCityRole";
    static final String CHIEF = "chief", KEEPER = "keeper", CITIZEN = "citizen";
    /** Shown citizens besides the chief and keeper, at most (camps show 6 in all; so does a city). */
    public static final int CITIZENS_SHOWN = 4;
    public static final int SHOW_RANGE = 64, HIDE_RANGE = 96;
    /** Ticks before a city whose ground didn't fit looks for another spot nearby. */
    static final int RESITE_WAIT = 1200;

    /** city id → entity uuids shown now. */
    private static final Map<UUID, List<UUID>> shown = new HashMap<>();
    private static final Set<UUID> ours = new HashSet<>();
    /** city id → game time it may next look for a better site. */
    private static final Map<UUID, Long> resiteAfter = new HashMap<>();

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        // The town that holds a city by force may work its land (guard posts, repairs); nobody else may.
        Claims.addKind(Claimant.CITY, (player, owner) -> {
            MinecraftServer server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
            if (server == null) return null;
            return RivalCities.townOf(server, player)
                    .flatMap(t -> RivalCityData.get(server).existing(owner.id(), t.id()))
                    .flatMap(CityStanding::held)
                    .filter(h -> h.kind() == dev.primordia.core.civ.rival.HeldKind.OCCUPIED || h.kind() == dev.primordia.core.civ.rival.HeldKind.CHARTERED)
                    .map(h -> dev.primordia.core.claim.Relation.MEMBER).orElse(null);
        },
                (server, id) -> RivalCityData.get(server).get(id).map(RivalCity::name).orElse("a rival city"));
        WorldClock.every(RivalCityLayout.PASS_TICKS, RivalCityWorld::tick);
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (!e.getLevel().isClientSide() && cityOf(e.getEntity()).isPresent() && !ours.contains(e.getEntity().getUUID())) e.setCanceled(true);
        });
        // City folk can't be fought, except a besieged city's defenders by its besiegers at night (Force).
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> {
            if (cityOf(e.getEntity()).isPresent() && e.getSource().getEntity() != null
                    && !dev.primordia.neoforge.civ.war.Sieges.fightable(e.getEntity().getServer(), e.getEntity(), e.getSource().getEntity()))
                e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.EntityInteract e) -> {
            if (e.getEntity() instanceof ServerPlayer p && KEEPER.equals(e.getTarget().getPersistentData().getString(TAG_ROLE))) {
                cityOf(e.getTarget()).ifPresent(id -> keeperUsed(p, id, p.getItemInHand(e.getHand())));
                e.setCanceled(true);
                e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
            }
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> {
            shown.clear();
            ours.clear();
            resiteAfter.clear();
        });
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
        for (RivalCity c : data.all()) {
            Optional<ServerLevel> lvl = RivalCities.level(server, c.dim());
            if (lvl.isEmpty()) continue;
            ServerLevel level = lvl.get();
            if (!level.hasChunkAt(new BlockPos(c.x(), 0, c.z()))) {
                if (shown.containsKey(c.id())) hide(server, c.id());
                continue;
            }
            if (!c.placed()) {
                if (now < resiteAfter.getOrDefault(c.id(), 0L)) continue;
                RivalCityLayout.Site site = lay(level, c);
                if (site != RivalCityLayout.Site.GOOD && site != null) {
                    resiteAfter.put(c.id(), now + RESITE_WAIT);
                    resite(server, level, c);
                }
                continue;
            }
            grow(level, c);
            display(level, data.get(c.id()).orElse(c));
        }
    }

    /**
     * Looks once round the first pick for a site that keeps the ring's spacing; the city moves there and is built
     * when that ground loads (and checks out). Within {@link RivalCityRules#RESITE}, so the rumour on the Atlas stays true.
     */
    static void resite(MinecraftServer server, ServerLevel level, RivalCity c) {
        int[] first = {c.x(), c.z()};
        for (int n = 1; n < 8; n++) {
            int[] xz = RivalCityRules.resite(first, n);
            if (!RivalCities.fits(server, level, c.dim(), xz[0], xz[1], c.id())) continue;
            RivalCityData.get(server).put(c.at(xz[0], RivalCity.UNPLACED, xz[1]));
            return;
        }
    }

    // ---- laying a city ----------------------------------------------------------------------------------------

    /**
     * Checks the ground over the city's footprint and, if it fits, lays the city: claims its full-grown ground,
     * levels the plaza and avenues, and puts down the Rival Hall and its bell. Returns null while the ground isn't
     * all loaded yet, else the verdict.
     */
    @Nullable
    public static RivalCityLayout.Site lay(ServerLevel level, RivalCity c) {
        MinecraftServer server = level.getServer();
        if (!dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.RIVAL_CITY_BUILDS)) return null;
        CitySize size = c.size();
        int half = RivalCityLayout.footprint(size);
        int max = RivalCityLayout.maxFootprint();
        // All the ground it can ever grow into: it claims that much now, so later plots never meet a player's build.
        if (!loaded(level, c.x(), c.z(), max)) return null;
        Claimant me = claimant(c.id());
        for (ChunkRef ch : chunks(c.dim(), c.x(), c.z(), max)) {
            Optional<Claimant> owner = Claims.map(server).ownerAt(ch);
            if (owner.isPresent() && !owner.get().equals(me)) return RivalCityLayout.Site.CLAIMED;
        }
        List<RivalCityLayout.Sample> samples = new ArrayList<>();
        for (int[] o : RivalCityLayout.sampleOffsets(half)) samples.add(sample(level, c.x() + o[0], c.z() + o[1], o));
        RivalCityLayout.Site site = RivalCityLayout.judge(samples);
        if (site != RivalCityLayout.Site.GOOD) return site;
        int y = RivalCityLayout.plazaY(samples);
        if (built(level, c.x(), c.z(), max, y) || madeBlocks(level, c.x(), c.z(), max, y) >= MADE_LIMIT) return RivalCityLayout.Site.BUILT;

        for (ChunkRef ch : chunks(c.dim(), c.x(), c.z(), max)) Claims.claim(server, ch, me, 0, null);
        Claims.setPolicy(server, me, new ClaimPolicy(Set.of(), Set.of())); // allies too: no doors, no chests
        BlockState street = streetBlock(size);
        int p = CityPlan.PLAZA;
        for (int dx = -p; dx <= p; dx++) for (int dz = -p; dz <= p; dz++) levelColumn(level, c.x() + dx, y, c.z() + dz, street);
        avenues(level, c.x(), y, c.z(), p + 1, RivalCityLayout.gridEdge(size), street);
        BlockPos hall = new BlockPos(c.x(), y + 1, c.z());
        level.setBlockAndUpdate(hall, RIVAL_HALL.get().defaultBlockState());
        level.setBlockAndUpdate(hall.above(), Blocks.BELL.defaultBlockState().setValue(BellBlock.ATTACHMENT, BellAttachType.FLOOR));
        RivalCityData data = RivalCityData.get(server);
        data.put(c.at(c.x(), y, c.z()));
        data.setShown(c.id(), 0, RivalCityLayout.Wall.NONE.ordinal());
        return RivalCityLayout.Site.GOOD;
    }

    /** The city's new buildings and its wall, as far as its ground is loaded and this pass allows. */
    public static void grow(ServerLevel level, RivalCity c) {
        RivalCityData data = RivalCityData.get(level.getServer());
        int[] s = data.shown(c.id());
        int placed = s[0], wall = s[1];
        CitySize size = c.size();
        RivalCityLayout.Wall want = RivalCityLayout.Wall.of(size);
        if (wall < want.ordinal() && loaded(level, c.x(), c.z(), RivalCityLayout.footprint(size))) {
            buildWall(level, c, size, want);
            avenues(level, c.x(), c.y(), c.z(), CityPlan.PLAZA + 1, RivalCityLayout.gridEdge(size), streetBlock(size));
            wall = want.ordinal();
        }
        int stop = Math.min(c.buildings().size(), placed + RivalCityLayout.PER_PASS);
        while (placed < stop) {
            Optional<CityPlan.Plot> plot = RivalCityLayout.plotFor(placed);
            if (plot.isEmpty()) { placed = c.buildings().size(); break; }
            if (!placeBuilding(level, c, c.buildings().get(placed), plot.get())) break;
            placed++;
        }
        if (placed != s[0] || wall != s[1]) data.setShown(c.id(), placed, wall);
    }

    static boolean placeBuilding(ServerLevel level, RivalCity c, TownBuilding kind, CityPlan.Plot plot) {
        BlockPos hall = new BlockPos(c.x(), c.y(), c.z());
        BlockPos origin = TownBuildings.origin(hall, plot, c.y());
        if (!loaded(level, origin.getX(), origin.getZ(), CityPlan.PLOT)) return false;
        var bp = Blueprints.get(kind.blueprint());
        int h = CityPlan.PLOT / 2;
        for (int dx = -h; dx <= h; dx++) for (int dz = -h; dz <= h; dz++)
            levelColumn(level, origin.getX() + dx, c.y(), origin.getZ() + dz, Blocks.DIRT.defaultBlockState());
        bp.ifPresent(b -> Building.placeAll(level, b, origin, TownBuildings.turns(plot)));
        return true;
    }

    static void buildWall(ServerLevel level, RivalCity c, CitySize size, RivalCityLayout.Wall wall) {
        BlockState body = wall == RivalCityLayout.Wall.STONE ? Blocks.STONE_BRICKS.defaultBlockState() : Blocks.SPRUCE_LOG.defaultBlockState();
        for (int[] o : RivalCityLayout.wallCells(size)) {
            int x = c.x() + o[0], z = c.z() + o[1];
            int ground = Math.max(c.y() - 6, Math.min(c.y() + 6, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1));
            boolean gate = RivalCityLayout.wallAt(o[0], o[1], size).orElse(RivalCityLayout.WallPart.WALL) == RivalCityLayout.WallPart.GATE;
            for (int dy = 1; dy <= wall.height + 1; dy++) {
                BlockPos at = new BlockPos(x, ground + dy, z);
                BlockState put = gate ? (dy == wall.height + 1 ? body : Blocks.AIR.defaultBlockState())
                        : dy <= wall.height ? body : Blocks.AIR.defaultBlockState();
                if (!gate && dy == wall.height + 1) continue; // nothing above a wall
                level.setBlock(at, put, Block.UPDATE_ALL);
            }
            // Down to the ground so it never floats over a dip.
            for (int dy = 0; dy > -6; dy--) {
                BlockPos at = new BlockPos(x, ground + dy, z);
                if (!level.getBlockState(at).canBeReplaced()) break;
                level.setBlock(at, body, Block.UPDATE_ALL);
            }
        }
    }

    static void avenues(ServerLevel level, int cx, int y, int cz, int from, int to, BlockState street) {
        for (int d = from; d <= to; d++) for (int w = -CityPlan.AVENUE; w <= CityPlan.AVENUE; w++) {
            levelColumn(level, cx + d, y, cz + w, street);
            levelColumn(level, cx - d, y, cz + w, street);
            levelColumn(level, cx + w, y, cz + d, street);
            levelColumn(level, cx + w, y, cz - d, street);
        }
    }

    /**
     * Sets the top of a column to {@code top} at {@code y}: clears what stands above, fills a dip below with dirt.
     * A tree trunk is taken out whole, not cut at the clearing's height, and its leaves are told so they decay
     * instead of floating.
     */
    public static void levelColumn(ServerLevel level, int x, int y, int z, BlockState top) {
        for (int dy = 1; dy <= 10; dy++) {
            BlockPos at = new BlockPos(x, y + dy, z);
            if (!level.getBlockState(at).isAir()) level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        for (int dy = 11; dy <= 10 + TRUNK_ABOVE; dy++) {
            BlockPos at = new BlockPos(x, y + dy, z);
            if (!level.getBlockState(at).is(net.minecraft.tags.BlockTags.LOGS)) break;
            level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        level.setBlock(new BlockPos(x, y, z), top, Block.UPDATE_CLIENTS);
        for (int dy = 1; dy <= 8; dy++) {
            BlockPos at = new BlockPos(x, y - dy, z);
            BlockState here = level.getBlockState(at);
            if (!here.canBeReplaced() && here.getFluidState().isEmpty()) break;
            level.setBlock(at, Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /** The street tier of a size, as a player's town lays them (TownStreets): path, gravel, stone. */
    static BlockState streetBlock(CitySize size) {
        return switch (size) {
            case VILLAGE -> Blocks.DIRT_PATH.defaultBlockState();
            case TOWN -> Blocks.GRAVEL.defaultBlockState();
            case CITY -> Blocks.STONE_BRICKS.defaultBlockState();
        };
    }

    static RivalCityLayout.Sample sample(ServerLevel level, int x, int z, int[] o) {
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
        BlockState s = level.getBlockState(new BlockPos(x, top, z));
        boolean wet = s.getFluidState().is(FluidTags.WATER) || s.getFluidState().is(FluidTags.LAVA);
        return new RivalCityLayout.Sample(o[0], o[1], top, wet);
    }

    /** Whether every chunk under a square of half-width {@code half} is loaded. */
    public static boolean loaded(ServerLevel level, int cx, int cz, int half) {
        for (int x = (cx - half) >> 4; x <= (cx + half) >> 4; x++)
            for (int z = (cz - half) >> 4; z <= (cz + half) >> 4; z++)
                if (!level.hasChunk(x, z)) return false;
        return true;
    }

    public static List<ChunkRef> chunks(String dim, int cx, int cz, int half) {
        List<ChunkRef> out = new ArrayList<>();
        for (int x = (cx - half) >> 4; x <= (cx + half) >> 4; x++)
            for (int z = (cz - half) >> 4; z <= (cz + half) >> 4; z++) out.add(new ChunkRef(dim, x, z));
        return out;
    }

    /**
     * Whether anything built stands on the footprint near the ground: a block entity a player would make or has
     * used (a chest, a nest, a furnace, a sign). Natural ones don't count: bee nests, spawners, suspicious sand, and
     * loot chests nobody has opened.
     */
    static boolean built(ServerLevel level, int cx, int cz, int half, int y) {
        for (int x = (cx - half) >> 4; x <= (cx + half) >> 4; x++)
            for (int z = (cz - half) >> 4; z <= (cz + half) >> 4; z++)
                for (var e : level.getChunk(x, z).getBlockEntities().entrySet()) {
                    BlockPos p = e.getKey();
                    if (Math.abs(p.getX() - cx) > half || Math.abs(p.getZ() - cz) > half || Math.abs(p.getY() - y) > BUILT_DEPTH) continue;
                    if (!natural(e.getValue())) return true;
                }
        return false;
    }

    /** Block entities only searched this far above or below the plaza. */
    static final int BUILT_DEPTH = 16;
    /** How far above the cleared ten blocks a trunk is still followed (giant spruce and jungle trees). */
    static final int TRUNK_ABOVE = 30;
    /** This many player-made blocks on the surface and the site counts as built: a farm, a road, a bridge, a wall. */
    public static final int MADE_LIMIT = 8;

    /**
     * Counts player-made blocks on the surface of a square (the top block of each column and the two below it, near
     * the plaza's height): planks, cobblestone, bricks, glass, fences, walls, doors, rails, wool, paths and farmland.
     * Builds with no chest in them have no block entity for {@link #built} to see. A vanilla village counts too,
     * which is right: a rival city shouldn't flatten one either.
     */
    static int madeBlocks(ServerLevel level, int cx, int cz, int half, int y) {
        int n = 0;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = cx - half; x <= cx + half; x++)
            for (int z = cz - half; z <= cz + half; z++) {
                int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
                if (Math.abs(top - y) > BUILT_DEPTH) continue;
                for (int dy = 0; dy < 3; dy++) {
                    if (made(level.getBlockState(at.set(x, top - dy, z)))) {
                        if (++n >= MADE_LIMIT) return n;
                        break;
                    }
                }
            }
        return n;
    }

    static boolean made(BlockState s) {
        return s.is(net.minecraft.tags.BlockTags.PLANKS) || s.is(net.minecraft.tags.BlockTags.WOODEN_SLABS)
                || s.is(net.minecraft.tags.BlockTags.WOODEN_STAIRS) || s.is(net.minecraft.tags.BlockTags.FENCES)
                || s.is(net.minecraft.tags.BlockTags.FENCE_GATES) || s.is(net.minecraft.tags.BlockTags.WALLS)
                || s.is(net.minecraft.tags.BlockTags.DOORS) || s.is(net.minecraft.tags.BlockTags.RAILS)
                || s.is(net.minecraft.tags.BlockTags.WOOL) || s.is(Blocks.FARMLAND) || s.is(Blocks.DIRT_PATH)
                || s.is(Blocks.COBBLESTONE) || s.is(Blocks.STONE_BRICKS) || s.is(Blocks.BRICKS)
                || s.is(Blocks.GLASS) || s.is(Blocks.GLASS_PANE) || s.is(Blocks.HAY_BLOCK) || s.is(Blocks.CRAFTING_TABLE);
    }

    static boolean natural(net.minecraft.world.level.block.entity.BlockEntity e) {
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

    // ---- the city folk ----------------------------------------------------------------------------------------

    static void display(ServerLevel level, RivalCity c) {
        Vec3 hall = new Vec3(c.x() + 0.5, c.y() + 1, c.z() + 0.5);
        boolean active = shown.containsKey(c.id());
        boolean near = false;
        int range = active ? HIDE_RANGE : SHOW_RANGE;
        for (ServerPlayer p : level.players()) if (!p.isSpectator() && p.position().distanceToSqr(hall) <= (double) range * range) { near = true; break; }
        if (!near) {
            if (active) hide(level.getServer(), c.id());
            return;
        }
        List<UUID> list = shown.computeIfAbsent(c.id(), k -> new ArrayList<>());
        list.removeIf(id -> !(find(level.getServer(), id) instanceof CreatureEntity e) || !e.isAlive());
        Map<String, Integer> have = new HashMap<>();
        for (UUID id : list) if (find(level.getServer(), id) instanceof CreatureEntity e)
            have.merge(e.getPersistentData().getString(TAG_ROLE), 1, Integer::sum);
        int placed = RivalCityData.get(level.getServer()).shown(c.id())[0];
        if (have.getOrDefault(CHIEF, 0) == 0) spawn(level, c, CHIEF, new BlockPos(c.x() + 2, c.y() + 1, c.z()));
        Optional<CityPlan.Plot> market = RivalCityLayout.plotOf(c.buildings(), TownBuilding.MARKET)
                .filter(pl -> RivalCityLayout.PLOT_ORDER.indexOf(pl) < placed);
        if (market.isPresent() && have.getOrDefault(KEEPER, 0) == 0) {
            BlockPos o = TownBuildings.origin(new BlockPos(c.x(), c.y(), c.z()), market.get(), c.y());
            // At the plot's edge nearest the plaza, in front of the stall.
            int sx = Integer.signum(c.x() - o.getX()), sz = Integer.signum(c.z() - o.getZ());
            BlockPos front = market.get().ex() >= market.get().ez() ? o.offset(sx * 3, 1, 0) : o.offset(0, 1, sz * 3);
            spawn(level, c, KEEPER, front);
        }
        RandomSource rng = level.getRandom();
        int want = Math.min(CITIZENS_SHOWN, c.citizens());
        for (int i = have.getOrDefault(CITIZEN, 0); i < want; i++) {
            int p = CityPlan.PLAZA;
            if (spawn(level, c, CITIZEN, new BlockPos(c.x() + rng.nextInt(2 * p + 1) - p, c.y() + 1, c.z() + rng.nextInt(2 * p + 1) - p)) == null) break;
        }
    }

    @Nullable
    public static CreatureEntity spawn(ServerLevel level, RivalCity c, String role, BlockPos at) {
        Optional<Genome> body = SpeciesRegistry.get(level.getServer()).find(c.species()).map(s -> s.body());
        if (body.isEmpty() || !level.isLoaded(at)) return null;
        CreatureEntity e = Primordia.CREATURE.get().create(level);
        if (e == null) return null;
        e.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360f, 0);
        e.finalizeSpawn(level, level.getCurrentDifficultyAt(e.blockPosition()), MobSpawnType.EVENT, null);
        e.setGenome(body.get());
        e.setGroupOwner(Owner.settlement(c.id())); // no settlement record: nobody commands it
        e.setPersistenceRequired();
        e.getPersistentData().putUUID(TAG_CITY, c.id());
        e.getPersistentData().putString(TAG_ROLE, role);
        switch (role) {
            case CHIEF -> e.setCustomName(Component.literal("Chief of " + c.name()).withStyle(ChatFormatting.GOLD));
            case KEEPER -> e.setCustomName(Component.literal(c.name() + " market keeper").withStyle(ChatFormatting.YELLOW));
            default -> {}
        }
        e.restrictTo(role.equals(KEEPER) ? at : new BlockPos(c.x(), c.y(), c.z()), role.equals(KEEPER) ? 2 : CityPlan.PLAZA + 2);
        ours.add(e.getUUID());
        if (!level.addFreshEntity(e)) {
            ours.remove(e.getUUID());
            return null;
        }
        e.addTag(dev.primordia.neoforge.nest.Raids.RAIDER_TAG); // keeps plant-eaters from fleeing their own city
        shown.computeIfAbsent(c.id(), k -> new ArrayList<>()).add(e.getUUID());
        return e;
    }

    static void hide(MinecraftServer server, UUID city) {
        for (UUID id : shown.getOrDefault(city, List.of())) {
            Entity e = find(server, id);
            ours.remove(id);
            if (e != null) e.discard();
        }
        shown.remove(city);
    }

    /** The city folk shown now (for tests and the routes). */
    public static List<Entity> folk(MinecraftServer server, UUID city) {
        List<Entity> out = new ArrayList<>();
        for (UUID id : shown.getOrDefault(city, List.of())) { Entity e = find(server, id); if (e != null) out.add(e); }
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
        p.sendSystemMessage(Component.literal(c.name() + ", a " + c.trait().displayName + " " + c.size().displayName.toLowerCase()
                + " of " + c.citizens() + " (level " + c.level() + ")").withStyle(ChatFormatting.GOLD));
        p.sendSystemMessage(Component.literal(c.trait().description).withStyle(ChatFormatting.GRAY));
        Optional<Town> town = RivalCities.townOf(p.server, p.getUUID());
        if (town.isEmpty()) {
            p.sendSystemMessage(Component.literal("It deals with towns. Found one to win it over.").withStyle(ChatFormatting.GRAY));
            return;
        }
        long online = TownSavedData.get(p.server).onlineDays(town.get().id());
        CityStanding s = RivalCityData.get(p.server).standing(c.id(), town.get().id(), online);
        String held = s.held().map(h -> ", it answers to you (" + h.kind().name().toLowerCase() + ")").orElse("");
        p.sendSystemMessage(Component.literal("Relation " + RivalCities.relation(p.server, c, town.get()) + ", loyalty "
                + s.loyalty() + "/" + RivalCityRules.JOIN + held + ".").withStyle(ChatFormatting.YELLOW));
        if (s.holds()) Governors.hallUsed(p, c, town.get(), s, online);
    }

    /** The market keeper tells what the city wants this rotation and what it sells. */
    /**
     * The market keeper: sneak-use to open a trade route; use with a crate in hand to deliver it; otherwise it tells
     * what the city wants this rotation, what it sells, and how your route stands.
     */
    static void keeperUsed(ServerPlayer p, UUID city, net.minecraft.world.item.ItemStack held) {
        Optional<RivalCity> found = RivalCityData.get(p.server).get(city);
        if (found.isEmpty()) return;
        RivalCity c = found.get();
        RivalCities.meet(p);
        Optional<Town> town = RivalCities.townOf(p.server, p.getUUID());
        boolean open = town.isPresent() && TradeRoutes.isOpen(p.server, city, town.get().id());
        if (town.isPresent() && p.isSecondaryUseActive()) {
            if (open) TradeDeals.sign(p, c, town.get());
            else TradeRoutes.open(p, city);
            return;
        }
        if (open && !held.isEmpty()) {
            TradeRoutes.handOver(p, c, held);
            return;
        }
        List<String> wants = new ArrayList<>();
        for (String w : c.wants()) wants.add(itemName(w));
        p.sendSystemMessage(Component.literal(c.name() + " wants " + String.join(", ", wants) + ". It sells "
                + itemName(c.speciality()) + ".").withStyle(ChatFormatting.YELLOW));
        if (town.isEmpty()) return;
        p.sendSystemMessage(Component.literal(open
                ? "Your route: " + dev.primordia.core.civ.rival.TradeRoute.describe(TradeRoutes.grade(p.server, city, town.get()),
                        TradeRoutes.doneToday(p.server, city, town.get().id())) + ". Hand me a crate of " + dev.primordia.core.civ.rival.TradeRoute.CRATE + "."
                : "Sneak-use me to open a trade route (" + dev.primordia.core.civ.rival.TradeRoute.OPEN_COST + " wealth).").withStyle(ChatFormatting.GRAY));
        if (open) TradeDeals.status(p.server, c, town.get()).ifPresent(line -> p.sendSystemMessage(Component.literal(line).withStyle(ChatFormatting.GOLD)));
    }

    static String itemName(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        return rl == null ? id : BuiltInRegistries.ITEM.get(rl).getDescription().getString();
    }

    /** Takes a city out of the world record (tests): its claims go; its blocks stay. */
    public static void forget(MinecraftServer server, UUID city) {
        hide(server, city);
        Claims.releaseAll(server, claimant(city));
        RivalCityData.get(server).forgetCity(city);
        RivalActs.Data.get(server).forget(city);
    }

    static ChunkPos chunkOf(RivalCity c) {
        return new ChunkPos(new BlockPos(c.x(), 0, c.z()));
    }
}
