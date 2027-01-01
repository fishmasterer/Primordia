package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.HomeShape;
import dev.primordia.core.civ.rival.DoorRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.people.People;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.util.SharedTestWorld;
import dev.primordia.neoforge.util.Where;
import dev.primordia.neoforge.work.Building;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The home markets of cities on the land whose people get where others don't (docs/doors.md): a roost beside wing people's, a burrow beside
 * burrowers'. Goods cost there what they are worth. In the city's own streets a tenth comes on top, once its home market stands. Kept with the
 * doors of the cities below ({@link Doors.Data}).
 */
public final class HomeMarkets {
    private HomeMarkets() {}

    private static final int SHOW = 64, HIDE = 88, FILL = 12, SPOTS = 8, WATCHED = 160;
    /** The most its ground may rise and fall, and how far past the city's graded bank its middle lies. */
    private static final int UNEVEN = 4, OUT = 14;
    /** Nobody may be this near a burrow when its way in is stopped up again. */
    private static final int AWAY = 14;
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    private static final ServerScoped<Map<UUID, Set<Integer>>> UNFIT = ServerScoped.of(HashMap::new); // memory-only: spots that were no good are looked at again after a restart
    private static final ServerScoped<Set<UUID>> VISITED = ServerScoped.of(HashSet::new); // memory-only: where somebody has been since it was last put right

    public static void register() {
        WorldClock.every(20, HomeMarkets::tick);
    }

    // ---- where -----------------------------------------------------------------------------------------------------------

    /** What kind of home market a city's people would have, if any. */
    static Optional<HomeShape> kind(MinecraftServer server, RivalCity c) {
        if (c.castle() || !c.dwelling().buildable() || CityPeople.plain(c.id())) return Optional.empty();
        return CityPeople.of(server, c).map(People::way).flatMap(HomeShape::of);
    }

    /** A city's home market, once it stands. */
    public static Optional<Doors.Home> of(MinecraftServer server, RivalCity c) {
        return Optional.ofNullable(Doors.home(server, c.id())).filter(h -> c.placed());
    }

    private static BlockPos at(Doors.Home h, int[] o) {
        return h.at().offset(o[0], o[1], o[2]);
    }

    public static BlockPos keeper(Doors.Home h) {
        return at(h, h.shape().keeper());
    }

    public static BlockPos customer(Doors.Home h) {
        return at(h, h.shape().customer());
    }

    /** Whether a player trades with this city at its home market. */
    static boolean at(ServerPlayer p, RivalCity c) {
        if (!p.level().dimension().location().toString().equals(c.dim())) return false;
        return of(p.server, c).filter(h -> {
            Vec3 d = p.position().subtract(Vec3.atBottomCenterOf(keeper(h)));
            return h.shape().in(d.x, d.y, d.z);
        }).isPresent();
    }

    /** What a town's player pays on top of the prices at home, in the rest of the city: nothing if their town holds it. */
    static double toll(ServerPlayer p, RivalCity c, UUID town) {
        return of(p.server, c).isEmpty() || at(p, c) || RivalCities.holder(p.server, c.id()).filter(town::equals).isPresent() ? 0 : DoorRules.TOLL;
    }

    /** What its keepers say of it, if it has one. */
    static Optional<Component> line(ServerPlayer p, RivalCity c, UUID town) {
        return of(p.server, c).map(h -> {
            if (at(p, c)) return Notify.text(h.shape() == HomeShape.ROOST ? "civ.home.here_roost" : "civ.home.here_burrow");
            BlockPos k = keeper(h);
            MutableComponent out = Notify.text(there(h), Where.describe(p, c.dim(), k.getX(), k.getY(), k.getZ()));
            return out.append(" ").append(Notify.text(toll(p, c, town) == 0 ? "civ.doors.toll_yours" : "civ.home.toll"));
        });
    }

    private static String there(Doors.Home h) {
        return h.shape() == HomeShape.ROOST ? "civ.home.there_roost" : "civ.home.there_burrow";
    }

    /** The same for the Atlas, which is read anywhere. */
    static Optional<Component> book(MinecraftServer server, RivalCity c) {
        return of(server, c).map(h -> Notify.text(there(h),
                dev.primordia.core.text.Coords.of(keeper(h).getX(), keeper(h).getY(), keeper(h).getZ())).append(" ").append(Notify.text("civ.home.toll")));
    }

    // ---- what stands there -----------------------------------------------------------------------------------------------

    static void tick(MinecraftServer server) {
        if (!RivalCities.enabled() || SharedTestWorld.is(server)) return;
        for (RivalCity c : RivalCityData.get(server).places()) {
            if (!c.placed() || c.castle() || !c.dwelling().buildable()) continue;
            ServerLevel level = RivalCities.level(server, c.dim()).orElse(null);
            if (level == null || level.players().isEmpty()) {
                Doors.hide(server, c.id());
                continue;
            }
            Doors.Home h = Doors.home(server, c.id());
            if (h == null) look(level, c);
            else tend(level, c, h);
        }
    }

    private static double nearest(ServerLevel level, Vec3 at) {
        double far = Double.MAX_VALUE;
        for (ServerPlayer p : level.players()) if (!p.isSpectator()) far = Math.min(far, p.position().distanceTo(at));
        return far;
    }

    /** Looks at one more spot round a city that somebody is near, and lays its home market there if it is any good. */
    private static void look(ServerLevel level, RivalCity c) {
        MinecraftServer server = level.getServer();
        if (!PrimordiaConfig.get(PrimordiaConfig.RIVAL_CITY_BUILDS) || RivalCityWorld.builtSize(RivalCityData.get(server).shown(c.id())).isEmpty()) return;
        if (nearest(level, new Vec3(c.x(), c.y(), c.z())) > WATCHED) return;
        Set<Integer> unfit = UNFIT.get().computeIfAbsent(c.id(), k -> new HashSet<>());
        if (unfit.size() >= SPOTS) return;
        HomeShape shape = kind(server, c).orElse(null);
        if (shape == null) {
            for (int i = 0; i < SPOTS; i++) unfit.add(i);
            return;
        }
        for (int i = 0; i < SPOTS; i++) {
            if (unfit.contains(i)) continue;
            int[] o = spot(c, Math.max(RivalCityData.get(server).half(c), c.reach()), i);
            if (!loaded(level, o[0], o[1], shape.yard + 2)) continue;
            Integer y = ground(level, o[0], o[1], shape);
            if (y == null) {
                unfit.add(i);
                return;
            }
            put(level, c, shape, new BlockPos(o[0], y, o[1]));
            return;
        }
    }

    /** One of the spots round a city, off to the side of its gates, the first by chance. */
    private static int[] spot(RivalCity c, int half, int i) {
        double turn = Math.toRadians(22.5 + 45 * Math.floorMod(i + c.id().hashCode(), SPOTS));
        double x = Math.cos(turn), z = Math.sin(turn), far = (half + RivalCityLayout.WIDE_BANK + OUT) / Math.max(Math.abs(x), Math.abs(z));
        return new int[] {c.x() + (int) Math.round(x * far), c.z() + (int) Math.round(z * far)};
    }

    private static boolean loaded(ServerLevel level, int x, int z, int r) {
        return level.hasChunksAt(new BlockPos(x - r, 0, z - r), new BlockPos(x + r, 0, z + r));
    }

    /** The height of dry, even, open ground that is nobody's and holds nothing anybody built, or null. */
    private static Integer ground(ServerLevel level, int x, int z, HomeShape shape) {
        int r = shape.yard, n = 0;
        int[] tops = new int[(2 * r + 1) * (2 * r + 1)];
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            if (!shape.onYard(dx, dz)) continue;
            BlockPos at = top(level, x + dx, z + dz);
            if (at == null || Claims.ownerAt(level.getServer(), level.dimension(), at).isPresent()) return null;
            tops[n++] = at.getY();
        }
        Arrays.sort(tops, 0, n);
        int y = tops[n / 2];
        if (tops[n - 1] - tops[0] > UNEVEN || y + shape.high >= level.getMaxBuildHeight()) return null;
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) for (int dy = -UNEVEN / 2; dy <= shape.high; dy++)
            if (shape.onYard(dx, dz) && !Doors.natural(level, new BlockPos(x + dx, y + dy, z + dz))) return null;
        return y;
    }

    /** The top of the ground under any trees, or null where it is water. */
    private static BlockPos top(ServerLevel level, int x, int z) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
        for (int i = 0; i < 40 && at.getY() > level.getMinBuildHeight(); i++, at.move(0, -1, 0)) {
            BlockState s = level.getBlockState(at);
            if (!s.getFluidState().isEmpty()) return null;
            if (!s.isAir() && !s.canBeReplaced() && !s.is(BlockTags.LOGS) && !s.is(BlockTags.LEAVES)) return at.immutable();
        }
        return null;
    }

    private static Doors.Home put(ServerLevel level, RivalCity c, HomeShape shape, BlockPos at) {
        Doors.Home h = new Doors.Home(shape, at);
        clear(level, c, h);
        lay(level, c, h);
        Doors.home(level.getServer(), c.id(), h);
        return h;
    }

    static void tend(ServerLevel level, RivalCity c, Doors.Home h) {
        MinecraftServer server = level.getServer();
        double far = nearest(level, Vec3.atBottomCenterOf(keeper(h)));
        if (far > HIDE || far > SHOW && Doors.folk(server, c.id()).isEmpty()) {
            Doors.hide(server, c.id());
            return;
        }
        if (!loaded(level, h.at().getX(), h.at().getZ(), h.shape().yard + 1)) return;
        if (Claims.ownerAt(server, level.dimension(), h.at()).isPresent()) { // somebody took the ground, or the city itself, where nobody may dig: it looks for another spot
            Doors.hide(server, c.id());
            Doors.home(server, c.id(), null);
            return;
        }
        if (far < AWAY) VISITED.get().add(c.id());
        else if ((VISITED.get().remove(c.id()) || !stands(level, h)) && PrimordiaConfig.get(PrimordiaConfig.RIVAL_CITY_BUILDS)) lay(level, c, h);
        BlockPos post = keeper(h);
        if (!level.areEntitiesLoaded(ChunkPos.asLong(post))) return;
        List<UUID> folk = Doors.folk(server, c.id());
        folk.removeIf(id -> !(level.getEntity(id) instanceof CreatureEntity e) || !e.isAlive());
        Doors.stand(level, c, folk, Doors.KEEPER, 0, post, customer(h), Notify.text("civ.home.keeper", c.name(), h.shape().title));
    }

    private static boolean stands(ServerLevel level, Doors.Home h) {
        var m = h.shape().mark();
        return level.getBlockState(h.at().offset(m.x(), m.y(), m.z())).is(Blocks.BARREL);
    }

    /** What the ground there is topped with. Sand and gravel would fall into a burrow. */
    private static BlockState turf(ServerLevel level, Doors.Home h) {
        int r = h.shape().yard + 2;
        BlockPos at = top(level, h.at().getX() + r, h.at().getZ() + r);
        BlockState s = at == null ? Blocks.COARSE_DIRT.defaultBlockState() : level.getBlockState(at);
        return s.getBlock() instanceof FallingBlock || !s.is(dev.primordia.neoforge.dwell.Burrowing.SOFT) ? Blocks.COARSE_DIRT.defaultBlockState() : s;
    }

    /** Levels its ground: clears what grows over it and fills in what is open under it. */
    private static void clear(ServerLevel level, RivalCity c, Doors.Home h) {
        Claimant me = RivalCityWorld.claimant(c.id());
        HomeShape shape = h.shape();
        BlockState turf = turf(level, h);
        for (int x = -shape.yard; x <= shape.yard; x++) for (int z = -shape.yard; z <= shape.yard; z++) {
            if (!shape.onYard(x, z) || Doors.foreign(level, me, h.at().offset(x, 0, z))) continue;
            for (int y = shape.high; y >= 1; y--) {
                BlockPos at = h.at().offset(x, y, z);
                if (Doors.natural(level, at) && !level.getBlockState(at).isAir()) level.setBlock(at, Blocks.AIR.defaultBlockState(), QUIET);
            }
            for (int y = 0; y >= -FILL; y--) {
                BlockPos at = h.at().offset(x, y, z);
                BlockState is = level.getBlockState(at);
                if (y == 0 ? Doors.natural(level, at) && !is.is(turf.getBlock()) : is.canBeReplaced()) level.setBlock(at, y == 0 ? turf : Blocks.DIRT.defaultBlockState(), QUIET);
                else if (y < 0) break;
            }
        }
    }

    /** Puts up what isn't there, without touching what somebody built or anybody who stands in it. */
    private static void lay(ServerLevel level, RivalCity c, Doors.Home h) {
        Claimant me = RivalCityWorld.claimant(c.id());
        BlockState turf = turf(level, h);
        List<BlockPos> laid = new ArrayList<>();
        for (var b : h.shape().blocks()) {
            BlockPos at = h.at().offset(b.x(), b.y(), b.z());
            Optional<BlockState> st = b.state().equals(HomeShape.TOP) ? Optional.of(turf) : Building.stateOf(b.state());
            BlockState is = level.getBlockState(at);
            if (st.isEmpty() || is.is(st.get().getBlock()) || Doors.foreign(level, me, at) || !Doors.natural(level, at)) continue;
            if (st.get().isCollisionShapeFullBlock(level, at) && !level.getEntitiesOfClass(Entity.class, new AABB(at), e -> !e.isSpectator()).isEmpty()) continue;
            level.setBlock(at, st.get(), QUIET);
            laid.add(at);
        }
        for (BlockPos at : laid) { // fences reach for one another
            BlockState is = level.getBlockState(at), joined = Block.updateFromNeighbourShapes(is, level, at);
            if (joined != is) level.setBlock(at, joined, QUIET);
        }
    }

    static void forget(UUID city) {
        UNFIT.get().remove(city);
        VISITED.get().remove(city);
    }

    // ---- tests -----------------------------------------------------------------------------------------------------------

    /** Test tools: a city's home market stands here now, of this kind, whoever its people are. */
    public static Doors.Home putNow(ServerLevel level, RivalCity c, HomeShape shape, BlockPos at) {
        RivalCityWorld.make(level, at, shape.yard + 2);
        Doors.Home h = put(level, c, shape, at);
        tend(level, c, h);
        return h;
    }

    public static void forTestsTend(ServerLevel level, RivalCity c) {
        tend(level, c, Doors.home(level.getServer(), c.id()));
    }

    /** Test tools: the nearest city of the land that stands, and its home market of this kind, whoever its people are. */
    public static Optional<RivalCity> buildNow(ServerLevel level, HomeShape shape, BlockPos from) {
        MinecraftServer server = level.getServer();
        Optional<RivalCity> c = RivalCityData.get(server).places().stream().filter(o -> o.placed() && !o.castle() && o.dwelling().buildable() && o.dim().equals(level.dimension().location().toString()))
                .filter(o -> RivalCityWorld.builtSize(RivalCityData.get(server).shown(o.id())).isPresent())
                .min(java.util.Comparator.comparingDouble(o -> Math.hypot(o.x() - from.getX(), o.z() - from.getZ())));
        if (c.isEmpty()) return c;
        if (of(server, c.get()).filter(h -> h.shape() == shape).isPresent()) return c;
        Doors.hide(server, c.get().id());
        Doors.home(server, c.get().id(), null);
        return lookNow(level, c.get(), shape).isPresent() ? c : Optional.empty();
    }

    /** Test hook: looks at every spot round a city at once. */
    public static Optional<Doors.Home> lookNow(ServerLevel level, RivalCity c, HomeShape shape) {
        for (int i = 0; i < SPOTS && of(level.getServer(), c).isEmpty(); i++) {
            int[] o = spot(c, Math.max(RivalCityData.get(level.getServer()).half(c), c.reach()), i);
            RivalCityWorld.make(level, new BlockPos(o[0], 0, o[1]), shape.yard + 2);
            Integer y = ground(level, o[0], o[1], shape);
            if (y != null) put(level, c, shape, new BlockPos(o[0], y, o[1]));
        }
        return of(level.getServer(), c);
    }

    public static boolean forTestsAt(ServerPlayer p, RivalCity c) { return at(p, c); }

    public static String forTestsLine(ServerPlayer p, RivalCity c, UUID town) { return line(p, c, town).map(Component::getString).orElse(""); }

    public static List<CreatureEntity> forTestsFolk(ServerLevel level, UUID city) { return Doors.forTestsFolk(level, city); }
}
