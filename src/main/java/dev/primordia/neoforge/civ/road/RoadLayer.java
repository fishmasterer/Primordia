package dev.primordia.neoforge.civ.road;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownStreets;
import dev.primordia.core.civ.road.BridgeShape;
import dev.primordia.core.civ.road.RoadRules;
import dev.primordia.core.civ.road.RouteLine;
import dev.primordia.core.civ.road.ShapeRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Puts a road's blocks down where its land is loaded (roads design, "How it works far from players"): the paved
 * stretch the crew has reached, its deck, piers and rails over water, lantern posts on a town's road, survey stakes
 * along the stretch still to come, the crew's camp at the road head and a marker where it stopped. It only ever
 * changes natural ground, as the streets do; a player's blocks are left alone, and a stretch paved by hand counts.
 */
public final class RoadLayer {
    private RoadLayer() {}

    /** Road columns laid per road each pass (every 5 seconds), so a watched road head moves as the crew works. */
    static final int PER_PASS = 6;
    /** Stakes stand this far to the right of the centre line; the camp to the left. */
    static final int STAKE_SIDE = 2, CAMP_SIDE = -3;
    /** A member this near the road head sees the crew there by day. */
    static final int SEE_CREW = 64;
    static final String CREW_TAG = "PrimordiaRoadCrew";

    /** Ticks between two slices of the work, and how many of them make a pass over every road: 5 seconds. */
    static final int SLICE = 5, SLICES = 20;
    /** Where the pass over the roads has got to. */
    private static final dev.primordia.neoforge.util.ServerScoped<int[]> at = dev.primordia.neoforge.util.ServerScoped.of(() -> new int[1]); // memory-only: a place in a list that is gone through again and again

    /** A twentieth of the roads each time, so that a map full of them is no hitch. */
    static void pass(MinecraftServer server) {
        if (!Roads.enabled()) return;
        Roads.Data d = Roads.Data.get(server);
        List<Roads.Road> all = d.all();
        int slice = at.get()[0]++ % SLICES;
        boolean dirty = false;
        for (int i = slice; i < all.size(); i += SLICES) {
            Roads.Road r = all.get(i);
            if (!r.line.usable()) continue;
            Optional<Town> town = TownSavedData.get(server).get(r.builder);
            Optional<String> dim = town.map(t -> t.hall().dim())
                    .or(() -> dev.primordia.neoforge.civ.rival.RivalCityData.get(server).get(r.builder).map(c -> c.dim()));
            if (dim.isEmpty()) continue;
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(dim.get())));
            if (level == null || !near(level, r)) continue;
            // Nothing changes under a player's feet or before their nose: a city's crew waits until they have gone on.
            if (town.isEmpty()) watched = level.players().stream().filter(p -> !p.isSpectator()).map(p -> new RouteLine.Point(p.getBlockX(), p.getBlockZ())).toList();
            try {
                dirty |= layRoad(server, level, town, r, PER_PASS);
            } finally {
                watched = List.of();
            }
        }
        if (dirty) d.setDirty();
    }

    /** Whether any of a road's land is loaded. */
    private static boolean near(ServerLevel level, Roads.Road r) {
        for (RouteLine.Point p : r.line.points()) if (level.isLoaded(new BlockPos(p.x(), 0, p.z()))) return true;
        return false;
    }

    /** A city's crew lays nothing this near a player. */
    static final int KEEPS_OFF = 24;
    /** Where the players are, for the road being laid now. */
    private static List<RouteLine.Point> watched = List.of();

    /** One pass over one road. Returns whether its record changed. */
    public static boolean layRoad(MinecraftServer server, ServerLevel level, Town town, Roads.Road r, int budget) {
        return layRoad(server, level, Optional.of(town), r, budget);
    }

    /** As above, for a town's road or (no town) a rival city's. */
    public static boolean layRoad(MinecraftServer server, ServerLevel level, Optional<Town> builderTown, Roads.Road r, int budget) {
        may = mayWork(server, level, r);
        try {
            return work(server, level, builderTown, r, budget);
        } finally {
            may = p -> true;
        }
    }

    /** Where the road being laid now may change blocks. Every block a crew sets asks it. */
    private static java.util.function.Predicate<BlockPos> may = p -> true;

    /**
     * Crews change wild land, their own builder's and a target city's: never land anyone else has claimed, and never a
     * player town's land for a city's crew.
     */
    static java.util.function.Predicate<BlockPos> mayWork(MinecraftServer server, ServerLevel level, Roads.Road r) {
        boolean toCity = dev.primordia.neoforge.civ.rival.RivalCityData.get(server).get(r.target).isPresent();
        Map<Long, Boolean> chunks = new HashMap<>();
        return p -> chunks.computeIfAbsent(net.minecraft.world.level.ChunkPos.asLong(p), k -> {
            var owner = dev.primordia.neoforge.claim.Claims.ownerAt(server, level.dimension(), p);
            return owner.isEmpty() || owner.get().id().equals(r.builder) || toCity && owner.get().id().equals(r.target);
        });
    }

    private static boolean work(MinecraftServer server, ServerLevel level, Optional<Town> builderTown, Roads.Road r, int budget) {
        int tier = Roads.tier(server, r);
        boolean changed = resurvey(level, r) | surveyAhead(level, r, budget * 4);
        if (builderTown.isEmpty()) changed |= autoPay(r); // a city builds its own bridges and cuttings
        List<RouteLine.Point> cols = r.columns();
        RoadRules.Plan plan = r.plan();
        int n = r.length();
        // A stretch paved by hand (or by another road sharing it) at the road head counts, free.
        while (r.laid == r.progress && r.progress < plan.reach() && (handPaved(level, cols.get(r.progress)) || Roads.laidByAnother(server, level, r, cols.get(r.progress)))) {
            r.progress++;
            r.laid++;
            changed = true;
        }
        changed |= book(level, r, plan);
        changed |= bringDown(level, r, plan, tier);
        int laidNow = 0;
        while (r.laid < r.progress && r.laid < plan.reach() && laidNow < budget) {
            RouteLine.Point c = cols.get(r.laid);
            if (!loaded(level, cols, r.laid) || watched(c)) break;
            if (builderTown.isEmpty()) {
                int stretch = r.laid / LOOK_SPAN;
                if (!r.left.contains(stretch) && r.free != stretch) {
                    Optional<Boolean> built = built(server, level, r, stretch);
                    if (built.isEmpty()) break; // not all of it can be seen yet
                    if (built.get()) r.left.add(stretch);
                    else r.free = stretch;
                }
                if (r.left.contains(stretch)) { // the road stops short of what somebody built and goes on behind it
                    r.laid++;
                    laidNow++;
                    changed = true;
                    continue;
                }
            }
            if (may.test(new BlockPos(c.x(), 0, c.z()))) layColumn(level, cols, r.laid, plan, tier, r);
            r.laid++;
            laidNow++;
            changed = true;
        }
        repair(server, level, builderTown, r, plan, tier); // what was looked over today is not saved
        if (builderTown.isEmpty()) {
            if (!r.finished && r.laid >= n && n > 0) { r.finished = true; changed = true; }
            return changed;
        }
        Town town = builderTown.get();
        changed |= projects(server, level, town, r, plan);
        changed |= stakes(level, town, r, tier);
        if (!r.finished && r.laid >= n && n > 0) {
            r.finished = true;
            changed = true;
            removeCamp(level, r);
            Roads.tell(server, town, Notify.text("civ.roads.finished", Roads.name(server, r.target), n).withStyle(net.minecraft.ChatFormatting.GOLD));
        } else if (!r.finished) changed |= camp(server, level, r);
        return changed;
    }

    private static boolean watched(RouteLine.Point c) {
        for (RouteLine.Point p : watched) if (p.dist(c) < KEEPS_OFF) return true;
        return false;
    }

    /** A city's crew looks at a stretch of this many columns before it lays it, and this far to each side, above and below. */
    static final int LOOK_SPAN = 8;
    private static final int LOOK_SIDE = 8, LOOK_UP = 8, LOOK_DOWN = 3;

    /**
     * Whether anybody has built on or beside a stretch of a road: a house, a fence, a field, a chest. What crews laid doesn't count, nor what
     * stands on the land of a rival city or in the camp the path goes to. Empty while some of it isn't loaded.
     */
    private static Optional<Boolean> built(MinecraftServer server, ServerLevel level, Roads.Road r, int stretch) {
        List<RouteLine.Point> cols = r.columns();
        int from = stretch * LOOK_SPAN, to = Math.min(cols.size(), from + LOOK_SPAN) - 1;
        RouteLine.Point a = cols.get(from), b = cols.get(to), end = cols.get(cols.size() - 1);
        int x0 = Math.min(a.x(), b.x()) - LOOK_SIDE, x1 = Math.max(a.x(), b.x()) + LOOK_SIDE, z0 = Math.min(a.z(), b.z()) - LOOK_SIDE, z1 = Math.max(a.z(), b.z()) + LOOK_SIDE;
        if (!level.hasChunksAt(x0, z0, x1, z1)) return Optional.empty();
        Map<Long, Boolean> city = new HashMap<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            if (r.path && Math.hypot(end.x() - x, end.z() - z) <= CAMP) continue;
            if (city.computeIfAbsent(net.minecraft.world.level.ChunkPos.asLong(x >> 4, z >> 4), k -> dev.primordia.neoforge.claim.Claims.ownerAt(server, level.dimension(), p.set(k.intValue() << 4, 0, (int) (k >> 32) << 4))
                    .filter(o -> o.kind().equals(dev.primordia.core.claim.Claimant.CITY)).isPresent())) continue;
            int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, x, z) - 1;
            for (int y = top; y > top - LOOK_UP - LOOK_DOWN; y--) {
                BlockState s = level.getBlockState(p.set(x, y, z));
                if (s.isAir()) continue;
                boolean made = s.hasBlockEntity() ? !s.is(BlockTags.BEEHIVES) : dev.primordia.neoforge.civ.rival.RivalCityWorld.made(s) || s.is(BlockTags.CROPS);
                if (made && !Roads.ours(s) && !CrewWork.is(level, p)) return Optional.of(true);
            }
        }
        return Optional.of(false);
    }

    /** From the end of a path this far all round is the camp it goes to. */
    private static final int CAMP = 40;

    /** How far a road reaches to each side at a column: a dirt path is two wide where it lies on the ground. */
    private static int[] reach(Roads.Road r, List<RouteLine.Point> cols, List<RoadRules.Cell> cells, int i) {
        int half = BridgeShape.half(cols, cells, i);
        return new int[]{r.path && half == RoadRules.HALF_WIDTH ? 0 : -half, half};
    }

    /** The stop the crew waits at, and unknown ground ahead, are looked at again when loaded: hand work there counts. */
    static boolean resurvey(ServerLevel level, Roads.Road r) {
        RoadRules.Plan plan = r.plan();
        if (plan.stop().isEmpty() || r.progress < plan.reach()) return false;
        RoadRules.Stop s = plan.stop().get();
        long day = WorldClock.day(level.getServer());
        if (s.project() && r.repairDay == day) return false;
        boolean changed = false;
        List<RouteLine.Point> cols = r.columns();
        int span = Math.max(s.length(), 1) + RoadRules.SHORT_BRIDGE + 2;
        int seen = s.index();
        for (int i = s.index(); i < Math.min(cols.size(), s.index() + span); i++) {
            if (r.hanging.containsKey(i)) { // its old deck is no ground
                seen = i + 1;
                continue;
            }
            Integer before = r.survey.get(cols.get(i).key());
            if (!Roads.survey(level, cols.get(i), r.survey)) break;
            seen = i + 1;
            changed |= !java.util.Objects.equals(before, r.survey.get(cols.get(i).key()));
        }
        if (seen == Math.min(cols.size(), s.index() + span)) r.repairDay = day; // all of it looked at: enough for today
        if (changed) r.changed();
        return changed;
    }

    /** Whether a column and what stands beside it (rails, posts) are loaded, so none of it is left out. */
    static boolean loaded(ServerLevel level, List<RouteLine.Point> cols, int i) {
        for (int s : new int[]{-BridgeShape.DECK - 3, 0, BridgeShape.DECK + 3}) {
            RouteLine.Point p = RouteLine.side(cols, i, s);
            if (!level.isLoaded(new BlockPos(p.x(), 0, p.z()))) return false;
        }
        return true;
    }

    /** Columns past a dip's edge the crew looks for its far side, or for where a bridge comes down to the ground. */
    private static final int LOOKS_ACROSS = 160;
    /** Books what was laid before 0.39.1 as the crew's, a loaded stretch at a time: the paving, the old bridges, tunnel timbers and lantern posts. */
    private static boolean book(ServerLevel level, Roads.Road r, RoadRules.Plan plan) {
        if (r.unbooked.isEmpty()) return false;
        List<RouteLine.Point> cols = r.columns();
        List<Integer> done = new ArrayList<>();
        for (int from : r.unbooked) {
            int to = Math.min(Math.min(from + REPAIR_SPAN, r.laid), plan.reach());
            if (to > from && !(loaded(level, cols, from) && loaded(level, cols, to - 1))) continue;
            for (int i = from; i < to; i++) {
                RoadRules.Cell c = plan.cells().get(i);
                int was = r.hanging.getOrDefault(i, Roads.Road.AS_IT_IS), y = was == Roads.Road.AS_IT_IS ? c.y() : was;
                for (int s = -STAKE_SIDE; s <= STAKE_SIDE; s++) {
                    RouteLine.Point p = RouteLine.side(cols, i, s);
                    boolean road = Math.abs(s) <= RoadRules.HALF_WIDTH;
                    if (road) book(level, p, y, y, PAVING);
                    if (road) book(level, p, y - 8, y - 1, java.util.Set.of("minecraft:cobblestone"));
                    else book(level, p, y - 2, y + 5, BESIDE);
                    if (c.kind() == RoadRules.Kind.TUNNEL) book(level, p, y + 1, y + RoadRules.HEADROOM + 2, TIMBERS);
                }
                for (int down = y - 1; c.deck() && down > y - 40 && PIERS.contains(id(level.getBlockState(new BlockPos(cols.get(i).x(), down, cols.get(i).z())))); down--)
                    book(level, cols.get(i), down, down, PIERS);
            }
            done.add(from);
        }
        done.forEach(r.unbooked::remove);
        return !done.isEmpty();
    }

    private static void book(ServerLevel level, RouteLine.Point p, int from, int to, java.util.Set<String> laid) {
        for (int y = from; y <= to; y++) {
            BlockPos at = new BlockPos(p.x(), y, p.z());
            if (laid.contains(id(level.getBlockState(at)))) CrewWork.mark(level, at, true);
        }
    }

    private static final java.util.Set<String> PAVING = java.util.stream.IntStream.rangeClosed(0, 2).boxed()
            .flatMap(t -> java.util.stream.Stream.of(TownStreets.block(t), TownStreets.deck(t))).collect(java.util.stream.Collectors.toUnmodifiableSet());
    private static final java.util.Set<String> BESIDE = java.util.Set.of("minecraft:oak_fence", "minecraft:spruce_fence", "minecraft:stone_brick_wall", "minecraft:lantern", "minecraft:oak_sign");
    private static final java.util.Set<String> TIMBERS = java.util.Set.of("minecraft:spruce_log", "minecraft:spruce_planks", "minecraft:lantern");

    /** Columns of an old bridge done again at a time. */
    private static final int BROUGHT_DOWN = 32;

    /**
     * Takes down the narrow bridges and tunnels of before 0.39.1 where they are loaded, and lays them again wide, and down to
     * the ground where they ended in the air.
     */
    private static boolean bringDown(ServerLevel level, Roads.Road r, RoadRules.Plan plan, int tier) {
        if (r.hanging.isEmpty()) return false;
        List<RouteLine.Point> cols = r.columns();
        List<Integer> now = new ArrayList<>();
        for (int i : r.hanging.keySet()) {
            if (now.size() >= BROUGHT_DOWN || i >= plan.reach()) break;
            if (loaded(level, cols, i)) now.add(i);
        }
        java.util.TreeSet<Integer> again = new java.util.TreeSet<>(now);
        for (int i : now) {
            int y = r.hanging.remove(i);
            if (y == Roads.Road.AS_IT_IS) clearSides(level, cols, i, plan.cells().get(i).y());
            else takeDown(level, cols, i, y);
            if (plan.cells().get(i).kind() == RoadRules.Kind.TUNNEL) unframe(level, cols, i, plan.cells().get(i).y());
            // On a bend that may have taken a piece of the columns done before it.
            for (int j = Math.max(0, i - 8); j < i; j++) if (!r.hanging.containsKey(j) && plan.cells().get(j).deck() && loaded(level, cols, j)) again.add(j);
        }
        for (int i : again) if (may.test(new BlockPos(cols.get(i).x(), 0, cols.get(i).z()))) layColumn(level, cols, i, plan, tier, r);
        return !now.isEmpty();
    }

    /** Takes one column of a bridge's deck, rails and pier away: only what a crew lays, where a crew laid it. */
    private static void takeDown(ServerLevel level, List<RouteLine.Point> cols, int i, int y) {
        for (int s = -RoadRules.HALF_WIDTH - 1; s <= RoadRules.HALF_WIDTH + 1; s++) {
            RouteLine.Point p = RouteLine.side(cols, i, s);
            BlockPos at = new BlockPos(p.x(), y, p.z());
            if (Math.abs(s) > RoadRules.HALF_WIDTH && RAILS.contains(id(level.getBlockState(at.above())))) set(level, at.above(), Blocks.AIR.defaultBlockState());
            if (DECKS.contains(id(level.getBlockState(at)))) set(level, at, Blocks.AIR.defaultBlockState());
        }
        RouteLine.Point c = cols.get(i);
        for (int down = y - 1; down > y - 40; down--) {
            BlockPos at = new BlockPos(c.x(), down, c.z());
            if (!PIERS.contains(id(level.getBlockState(at)))) break;
            set(level, at, Blocks.AIR.defaultBlockState());
        }
    }

    /** Takes a lantern post or a bridge's sign away that stood beside a narrow road, where the road is to be wide. */
    private static void clearSides(ServerLevel level, List<RouteLine.Point> cols, int i, int y) {
        for (int s : new int[]{-STAKE_SIDE, STAKE_SIDE}) {
            RouteLine.Point p = RouteLine.side(cols, i, s);
            for (int yy = y + 5; yy >= y - 2; yy--) {
                BlockPos at = new BlockPos(p.x(), yy, p.z());
                String had = id(level.getBlockState(at));
                boolean lamp = had.equals("minecraft:lantern") && POSTS.contains(id(level.getBlockState(at.below())));
                boolean post = POSTS.contains(had) && level.getBlockState(at.above()).isAir();
                if (lamp || post || had.equals("minecraft:oak_sign")) set(level, at, Blocks.AIR.defaultBlockState());
            }
        }
    }

    private static final java.util.Set<String> POSTS = java.util.Set.of("minecraft:spruce_fence", "minecraft:stone_brick_wall");

    /** Takes a narrow tunnel's timbers away, before it is dug wider. */
    private static void unframe(ServerLevel level, List<RouteLine.Point> cols, int i, int y) {
        int wall = RoadRules.HALF_WIDTH + 1, roof = y + RoadRules.HEADROOM + 2;
        for (int s = -wall; s <= wall; s++) {
            RouteLine.Point p = RouteLine.side(cols, i, s);
            for (int yy = y + 1; yy <= roof; yy++) {
                BlockPos at = new BlockPos(p.x(), yy, p.z());
                String had = id(level.getBlockState(at));
                if (Math.abs(s) == wall && had.equals("minecraft:spruce_log") || yy == roof && had.equals("minecraft:spruce_planks") || s == 0 && yy == roof - 1 && had.equals("minecraft:lantern"))
                    set(level, at, Blocks.AIR.defaultBlockState());
            }
        }
    }

    private static final java.util.Set<String> DECKS = java.util.stream.Stream.of(TownStreets.deck(0), TownStreets.deck(1), TownStreets.deck(2),
            "minecraft:spruce_planks", "minecraft:stone_bricks").collect(java.util.stream.Collectors.toUnmodifiableSet()); // a set of literals would refuse the repeats
    private static final java.util.Set<String> RAILS = java.util.Set.of("minecraft:oak_fence", "minecraft:spruce_fence", "minecraft:stone_brick_wall");
    private static final java.util.Set<String> PIERS = java.util.Set.of("minecraft:oak_log", "minecraft:spruce_log", "minecraft:stone_bricks");

    /** Ground nobody has surveyed yet, just ahead of the paving, is looked at once loaded (a rival's road is drawn, not ridden). */
    static boolean surveyAhead(ServerLevel level, Roads.Road r, int count) {
        List<RouteLine.Point> cols = r.columns();
        boolean changed = false;
        for (int i = r.laid; i < Math.min(cols.size(), Math.max(r.progress, r.laid) + 1) && count > 0; i++) {
            if (r.survey.containsKey(cols.get(i).key())) continue;
            if (!Roads.survey(level, cols.get(i), r.survey)) break;
            changed = true;
            count--;
        }
        // A dip whose far side hasn't been seen: the crew looks across before it knows how to bridge it.
        Optional<RoadRules.Stop> stop = r.plan().stop();
        if (stop.isPresent() && (stop.get().kind() == RoadRules.StopKind.UNKNOWN || stop.get().kind() == RoadRules.StopKind.BRIDGE_SITE) && r.ground(stop.get().index()) != null)
            for (int i = stop.get().index() + 1; i < Math.min(cols.size(), stop.get().index() + LOOKS_ACROSS); i++) {
                if (r.survey.containsKey(cols.get(i).key())) continue;
                if (!Roads.survey(level, cols.get(i), r.survey)) break;
                changed = true;
            }
        if (changed) r.changed();
        return changed;
    }

    /** A city's crew answers its own stops: bridges, cuttings and tunnels alike. */
    static boolean autoPay(Roads.Road r) {
        boolean changed = false;
        for (int k = 0; k < 16; k++) {
            RoadRules.Plan plan = r.plan();
            if (plan.stop().isEmpty() || !plan.stop().get().project()) break;
            r.paid.add(plan.stop().get().index());
            r.changed();
            changed = true;
        }
        return changed;
    }

    static boolean handPaved(ServerLevel level, RouteLine.Point c) {
        Optional<RoadRules.Ground> g = Roads.ground(level, c.x(), c.z());
        if (g.isEmpty() || g.get().water()) return false;
        BlockState s = level.getBlockState(new BlockPos(c.x(), g.get().y(), c.z()));
        String id = id(s);
        return TownStreets.tierOf(id) >= 0 && !id.equals("minecraft:gravel")
                || dev.primordia.neoforge.civ.rival.TradeRoutes.isRoadBlock(s) && !TownStreets.natural(id);
    }

    static String id(BlockState s) {
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
    }

    /** Soft natural ground, and nothing laid as a street: gravel and stone bricks may be a player's. */
    static boolean wild(String id) {
        return TownStreets.replaces(id, 3) && TownStreets.tierOf(id) < 0;
    }

    static BlockState block(String id) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id)).defaultBlockState();
    }

    // ---- one column ---------------------------------------------------------------------------------------------

    static void layColumn(ServerLevel level, List<RouteLine.Point> cols, int i, RoadRules.Plan plan, int tier, Roads.Road r) {
        RoadRules.Cell cell = plan.cells().get(i);
        int half = BridgeShape.half(cols, plan.cells(), i);
        // What hangs under a bridge stays above the ground, which is looked at before there is a deck over it.
        Map<Long, Integer> floor = new HashMap<>();
        if (cell.deck()) for (int s = -half; s <= half; s++) {
            RouteLine.Point p = RouteLine.side(cols, i, s);
            Roads.ground(level, p.x(), p.z()).ifPresent(g -> floor.put(p.key(), g.y()));
        }
        int[] wide = reach(r, cols, plan.cells(), i);
        for (int s = wide[0]; s <= wide[1]; s++) {
            RouteLine.Point p = RouteLine.side(cols, i, s);
            lay(level, p.x(), p.z(), cell, tier, cell.deck() ? state(BridgeShape.deck(cols, i, s, tier)) : null);
        }
        steps(level, cols, i, plan.cells(), tier, r);
        if (cell.deck()) {
            for (BridgeShape.Piece p : BridgeShape.column(cols, plan.cells(), i, tier, r::ground)) piece(level, p, floor.getOrDefault(new RouteLine.Point(p.x(), p.z()).key(), Integer.MIN_VALUE));
        } else if (cell.kind() == RoadRules.Kind.TUNNEL && i % ShapeRules.FRAME_EVERY == 0) {
            frame(level, cols, i, cell, i % (2 * ShapeRules.FRAME_EVERY) == 0);
        } else if (RoadRules.lantern(i, tier, cell)) {
            lantern(level, cols, i, cell, half, tier);
        }
    }

    /** A one-block step gets a slab on its low side, on a bridge that comes down too, so wheels can take it. Returns whether any was missing. */
    private static boolean steps(ServerLevel level, List<RouteLine.Point> cols, int i, List<RoadRules.Cell> cells, int tier, Roads.Road r) {
        if (i == 0) return false;
        int y = cells.get(i).y(), before = cells.get(i - 1).y();
        int low = TownStreets.needsSlab(y, before) ? i : TownStreets.needsSlab(before, y) ? i - 1 : -1;
        if (low < 0) return false;
        String step = cells.get(low).deck() ? BridgeShape.step(tier) : TownStreets.slab(tier);
        int[] wide = reach(r, cols, cells, low);
        boolean any = false;
        for (int s = wide[0]; s <= wide[1]; s++) {
            RouteLine.Point p = RouteLine.side(cols, low, s);
            BlockPos at = new BlockPos(p.x(), Math.min(y, before) + 1, p.z());
            if (!level.getBlockState(at).isAir() || !may.test(at)) continue;
            set(level, at, block(step));
            any = true;
        }
        return any;
    }

    /** A lantern on a post beside the road, or only the lantern where the post still stands. Returns whether it was missing. */
    private static boolean lantern(ServerLevel level, List<RouteLine.Point> cols, int i, RoadRules.Cell cell, int half, int tier) {
        RouteLine.Point p = RouteLine.side(cols, i, half + 1);
        Optional<RoadRules.Ground> g = Roads.ground(level, p.x(), p.z());
        if (g.isEmpty() || g.get().water() || Math.abs(g.get().y() - cell.y()) > 3) return false;
        BlockPos top = new BlockPos(p.x(), g.get().y(), p.z()), post = top.above();
        if (!may.test(top)) return false;
        String on = id(level.getBlockState(top));
        if (POSTS.contains(on) && CrewWork.is(level, top)) {
            if (!level.getBlockState(post).isAir()) return false;
            set(level, post, Blocks.LANTERN.defaultBlockState());
            return true;
        }
        if (on.equals("minecraft:lantern") || Math.abs(g.get().y() - cell.y()) > 2) return false;
        clearStake(level, post);
        if (!level.getBlockState(post).isAir() || !level.getBlockState(post.above()).isAir()) return false;
        set(level, post, block(tier >= 2 ? "minecraft:stone_brick_wall" : "minecraft:spruce_fence"));
        set(level, post.above(), Blocks.LANTERN.defaultBlockState());
        return true;
    }

    /** Puts in one piece of a bridge, over air, water and plants only: never into what a player built, nor into the ground. */
    private static boolean piece(ServerLevel level, BridgeShape.Piece p, int floor) {
        boolean any = false;
        BlockPos at = new BlockPos(p.x(), p.y(), p.z());
        BlockState s = level.getBlockState(at), put = state(p.block());
        switch (p.role()) {
            case DECK -> {} // laid with the road
            case EDGE -> {
                if (any = s.isAir() || s.is(Blocks.WATER) || wild(id(s))) set(level, at, put);
            }
            case HANG -> {
                if (any = p.y() > floor && (s.isAir() || wild(id(s)))) set(level, at, put);
            }
            case LEG -> {
                for (int y = p.y(); y > p.y() - 40; y--) {
                    at = new BlockPos(p.x(), y, p.z());
                    s = level.getBlockState(at);
                    if (!s.isAir() && !s.is(Blocks.WATER) && !(s.canBeReplaced() && !s.getFluidState().isEmpty()) && !wild(id(s))) {
                        if (s.is(put.getBlock()) && CrewWork.is(level, at)) continue; // a leg that stands, looked over for gaps
                        break;
                    }
                    set(level, at, put);
                    any = true;
                }
            }
        }
        return any;
    }

    /** The ground below a deck that is laid: past what the crew hung under it. */
    private static int under(ServerLevel level, int x, int y, int z) {
        for (int yy = y - 1; yy > y - 24; yy--) {
            BlockPos at = new BlockPos(x, yy, z);
            BlockState s = level.getBlockState(at);
            if (!s.isAir() && !wild(id(s)) && !CrewWork.is(level, at)) return yy;
        }
        return Integer.MIN_VALUE;
    }

    private static final Map<String, BlockState> STATES = new java.util.concurrent.ConcurrentHashMap<>();

    /** A block written the game's way, with its properties. */
    private static BlockState state(String written) {
        return STATES.computeIfAbsent(written, w -> {
            try {
                return net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), w, false).blockState();
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
                throw new IllegalArgumentException(w, e);
            }
        });
    }

    /** A timber frame in a tunnel: posts let into both walls and a beam across the roof, some with a lantern. Only natural ground gives way to it. */
    static void frame(ServerLevel level, List<RouteLine.Point> cols, int i, RoadRules.Cell cell, boolean lamp) {
        int roof = cell.y() + RoadRules.HEADROOM + 2, wall = BridgeShape.WALLED + 1;
        for (int s = -wall; s <= wall; s++) {
            RouteLine.Point p = RouteLine.side(cols, i, s);
            boolean post = Math.abs(s) == wall;
            for (int y = post ? cell.y() + 1 : roof; y <= roof; y++) {
                BlockPos at = new BlockPos(p.x(), y, p.z());
                if (TownStreets.natural(id(level.getBlockState(at)))) set(level, at, block(post ? "minecraft:spruce_log" : "minecraft:spruce_planks"));
            }
        }
        BlockPos at = new BlockPos(cols.get(i).x(), roof - 1, cols.get(i).z());
        if (lamp && level.getBlockState(at).isAir() && level.getBlockState(at.above()).is(Blocks.SPRUCE_PLANKS))
            set(level, at, Blocks.LANTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true));
    }

    /** Lays one road column at (x, z) as {@code cell} says, changing natural ground only. */
    static void lay(ServerLevel level, int x, int z, RoadRules.Cell cell, int tier, @org.jetbrains.annotations.Nullable BlockState deck) {
        Optional<RoadRules.Ground> g = Roads.ground(level, x, z);
        if (g.isEmpty()) return;
        int top = g.get().y(), y = cell.y();
        BlockPos at = new BlockPos(x, y, z);
        switch (cell.kind()) {
            case DECK, LONG_DECK -> {
                BlockState s = level.getBlockState(at);
                if (y > top || s.is(Blocks.WATER) || s.isAir()) set(level, at, deck);
                else if (TownStreets.natural(id(s))) {
                    for (int yy = y + 1; yy <= top; yy++) if (!TownStreets.natural(id(level.getBlockState(new BlockPos(x, yy, z))))) return;
                    for (int yy = y + 1; yy <= top; yy++) set(level, new BlockPos(x, yy, z), Blocks.AIR.defaultBlockState());
                    set(level, at, block(TownStreets.block(tier)));
                }
            }
            case CUT, TUNNEL -> {
                int roof = cell.kind() == RoadRules.Kind.TUNNEL ? y + RoadRules.HEADROOM + 1 : Math.max(top, y + RoadRules.HEADROOM + 1);
                for (int yy = y + 1; yy <= roof; yy++) {
                    BlockPos p = new BlockPos(x, yy, z);
                    BlockState s = level.getBlockState(p);
                    if (s.isAir()) continue;
                    if (!TownStreets.natural(id(s)) && !s.is(BlockTags.LEAVES) && !(s.canBeReplaced() && s.getFluidState().isEmpty())) return;
                }
                for (int yy = y + 1; yy <= roof; yy++) set(level, new BlockPos(x, yy, z), Blocks.AIR.defaultBlockState());
                BlockState floor = level.getBlockState(at);
                if (floor.isAir() || TownStreets.replaces(id(floor), tier) || TownStreets.natural(id(floor))) set(level, at, block(TownStreets.block(tier)));
            }
            default -> {
                if (g.get().water()) {
                    if (y >= top) set(level, at, block(TownStreets.deck(tier)));
                    return;
                }
                String topId = id(level.getBlockState(new BlockPos(x, top, z)));
                if (y == top) {
                    if (!TownStreets.replaces(topId, tier)) return; // a player's block, or this surface already
                } else if (y < top) {
                    for (int yy = y; yy <= top; yy++) if (!TownStreets.natural(id(level.getBlockState(new BlockPos(x, yy, z))))) return;
                    for (int yy = y + 1; yy <= top; yy++) set(level, new BlockPos(x, yy, z), Blocks.AIR.defaultBlockState());
                } else {
                    if (!TownStreets.natural(topId)) return; // never build over a player's work
                    for (int yy = top + 1; yy < y; yy++) set(level, new BlockPos(x, yy, z), block(TownStreets.fill(tier)));
                }
                set(level, at, block(TownStreets.block(tier)));
            }
        }
        clearAbove(level, x, y, z);
    }

    static void set(ServerLevel level, BlockPos at, BlockState s) {
        if (!may.test(at)) return;
        level.setBlock(at, s, 2);
        CrewWork.mark(level, at, !s.isAir());
    }

    /** Headroom over the road: plants and leaves go, and a tree standing on it loses its trunk. */
    static void clearAbove(ServerLevel level, int x, int y, int z) {
        boolean trunk = false;
        for (int yy = y + 1; yy <= y + 24; yy++) {
            BlockPos at = new BlockPos(x, yy, z);
            BlockState s = level.getBlockState(at);
            if (s.isAir() || Roads.ours(s) && !s.is(RoadBlocks.SURVEY_STAKE.get())) { if (yy > y + RoadRules.HEADROOM && !trunk) break; continue; }
            boolean log = s.is(BlockTags.LOGS) && (yy == y + 1 || trunk);
            boolean tree = s.is(BlockTags.LEAVES) || log || s.is(RoadBlocks.SURVEY_STAKE.get());
            boolean plant = s.canBeReplaced() && s.getFluidState().isEmpty();
            if (log) trunk = true;
            if (tree || plant && yy <= y + RoadRules.HEADROOM) set(level, at, Blocks.AIR.defaultBlockState());
            else if (yy > y + RoadRules.HEADROOM) break;
        }
    }

    // ---- stakes, the camp and markers ---------------------------------------------------------------------------

    /** The town's colour for its stakes: the dye nearest its species' body colour. */
    static DyeColor colour(MinecraftServer server, Town town) {
        int base = TribeSavedData.get(server).get(town.id()).map(t -> t.copy().body().paint().base()).orElse(0xC9A27A);
        DyeColor best = DyeColor.WHITE;
        double bd = Double.MAX_VALUE;
        for (DyeColor d : DyeColor.values()) {
            int c = d.getTextureDiffuseColor();
            double dr = ((c >> 16) & 255) - ((base >> 16) & 255), dg = ((c >> 8) & 255) - ((base >> 8) & 255), db = (c & 255) - (base & 255);
            double dd = dr * dr + dg * dg + db * db;
            if (dd < bd) { bd = dd; best = d; }
        }
        return best;
    }

    /** Stakes beside the stretch still to pave, every 32 columns; those behind the road head come up as it passes. */
    static boolean stakes(ServerLevel level, Town town, Roads.Road r, int tier) {
        boolean changed = false;
        List<RouteLine.Point> cols = r.columns();
        for (Integer i : List.copyOf(r.staked)) {
            if (i >= r.laid) continue;
            r.staked.remove(i);
            changed = true;
            if (i < cols.size()) {
                RouteLine.Point p = RouteLine.side(cols, i, STAKE_SIDE);
                Optional<RoadRules.Ground> g = Roads.ground(level, p.x(), p.z());
                if (g.isPresent()) clearStake(level, new BlockPos(p.x(), g.get().y() + 1, p.z()));
            }
        }
        DyeColor colour = null;
        for (int i = (r.laid / RouteLine.STAKE_EVERY + 1) * RouteLine.STAKE_EVERY; i < cols.size(); i += RouteLine.STAKE_EVERY) {
            if (r.staked.contains(i)) continue;
            RouteLine.Point p = RouteLine.side(cols, i, STAKE_SIDE);
            Optional<RoadRules.Ground> g = Roads.ground(level, p.x(), p.z());
            if (g.isEmpty()) continue;
            r.staked.add(i); // placed once: a stake a player breaks stays broken
            changed = true;
            if (g.get().water()) continue;
            BlockPos at = new BlockPos(p.x(), g.get().y() + 1, p.z());
            BlockState here = level.getBlockState(at);
            if (!here.isAir() && !(here.canBeReplaced() && here.getFluidState().isEmpty())) continue;
            if (colour == null) colour = colour(level.getServer(), town);
            set(level, at, RoadBlocks.SURVEY_STAKE.get().defaultBlockState().setValue(RoadBlocks.COLOR, colour));
        }
        return changed;
    }

    /** Books a road's first columns as paved for (tests). */
    public static void forTestsPaved(Roads.Road r, int columns) {
        r.progress = columns;
    }

    /** A road laid to its end in the old way, as its books come to today's crew (tests). */
    public static void forTestsFromBefore(Roads.Road r, int paidAt) {
        r.paid.add(paidAt);
        r.progress = r.length();
        r.laid = r.length();
        r.asBuilt = -1;
        r.unbookAll();
        r.changed();
    }

    /** Lets a road's holes be looked over again, as on the next day (tests). */
    public static void forTestsNextDay(Roads.Road r) {
        r.repaired.clear();
    }

    static void clearStake(ServerLevel level, BlockPos at) {
        if (level.getBlockState(at).is(RoadBlocks.SURVEY_STAKE.get())) set(level, at, Blocks.AIR.defaultBlockState());
    }

    /** The crew's camp beside the road head: a campfire and a barrel of supplies. It moves up as the road does. */
    static boolean camp(MinecraftServer server, ServerLevel level, Roads.Road r) {
        if (Roads.crew(server, r.builder) == 0 || r.laid >= r.length()) { boolean had = r.camp != Long.MIN_VALUE; removeCamp(level, r); return had; }
        int head = Math.max(0, Math.min(r.length() - 1, r.laid - 1));
        if (r.camp != Long.MIN_VALUE) {
            BlockPos was = BlockPos.of(r.camp);
            RouteLine.Point want = RouteLine.side(r.columns(), head, CAMP_SIDE);
            if (Math.hypot(was.getX() - want.x(), was.getZ() - want.z()) < 12) return false;
            if (!level.isLoaded(was)) return false;
            removeCamp(level, r);
        }
        RouteLine.Point p = RouteLine.side(r.columns(), head, CAMP_SIDE);
        Optional<RoadRules.Ground> g = Roads.ground(level, p.x(), p.z());
        if (g.isEmpty() || g.get().water()) return false;
        BlockPos fire = new BlockPos(p.x(), g.get().y() + 1, p.z());
        RouteLine.Point q = RouteLine.side(r.columns(), Math.max(0, head - 2), CAMP_SIDE);
        BlockPos barrel = new BlockPos(q.x(), fire.getY(), q.z());
        if (!level.getBlockState(fire).isAir() || !level.getBlockState(fire.below()).isSolid()) return false;
        set(level, fire, Blocks.CAMPFIRE.defaultBlockState());
        if (level.getBlockState(barrel).isAir() && level.getBlockState(barrel.below()).isSolid()) set(level, barrel, Blocks.BARREL.defaultBlockState());
        r.camp = fire.asLong();
        return true;
    }

    static void removeCamp(ServerLevel level, Roads.Road r) {
        if (r.camp == Long.MIN_VALUE) return;
        BlockPos fire = BlockPos.of(r.camp);
        if (!level.isLoaded(fire)) return;
        if (level.getBlockState(fire).is(Blocks.CAMPFIRE)) set(level, fire, Blocks.AIR.defaultBlockState());
        for (BlockPos b : BlockPos.betweenClosed(fire.offset(-3, -1, -3), fire.offset(3, 1, 3)))
            if (level.getBlockState(b).is(Blocks.BARREL) && level.getBlockEntity(b) instanceof net.minecraft.world.Container c && c.isEmpty())
                set(level, b.immutable(), Blocks.AIR.defaultBlockState());
        r.camp = Long.MIN_VALUE;
    }

    /** A marker stands no further than this from the road's head. */
    static final int MARKER_REACH = 12;

    /** Where a stop's marker can stand: beside the road on the near bank, or a little way back or further out. */
    static Optional<BlockPos> markerSpot(ServerLevel level, Roads.Road r, RoadRules.Stop s) {
        for (int back = 1; back <= 8; back++) for (int side : new int[]{STAKE_SIDE, -STAKE_SIDE, STAKE_SIDE + 1, -STAKE_SIDE - 1}) {
            RouteLine.Point p = RouteLine.side(r.columns(), Math.max(0, s.index() - back), side);
            Optional<RoadRules.Ground> g = Roads.ground(level, p.x(), p.z());
            if (g.isEmpty() || g.get().water()) continue;
            BlockPos at = new BlockPos(p.x(), g.get().y() + 1, p.z());
            BlockState here = level.getBlockState(at);
            if (may.test(at) && (here.isAir() || here.canBeReplaced() && here.getFluidState().isEmpty())) return Optional.of(at);
        }
        return Optional.empty();
    }

    /**
     * Projects: a marker where the crew waits, taken down once the stop is solved; and a sign with a name at each
     * paid bridge, cutting or tunnel once the road is across it.
     */
    static boolean projects(MinecraftServer server, ServerLevel level, Town town, Roads.Road r, RoadRules.Plan plan) {
        boolean changed = false;
        Optional<RoadRules.Stop> stop = plan.stop().filter(RoadRules.Stop::project).filter(s -> r.progress >= plan.reach());
        boolean loaded = r.marker != Long.MIN_VALUE && level.isLoaded(BlockPos.of(r.marker));
        BlockState now = loaded ? level.getBlockState(BlockPos.of(r.marker)) : null;
        boolean stands = loaded && now.is(RoadBlocks.ROAD_MARKER.get());
        if (stop.isPresent()) {
            RoadBlocks.Marker kind = switch (stop.get().kind()) {
                case CUTTING -> RoadBlocks.Marker.CUTTING;
                case TUNNEL -> RoadBlocks.Marker.TUNNEL;
                default -> RoadBlocks.Marker.BRIDGE_SITE;
            };
            RouteLine.Point head = r.columns().get(Math.max(0, stop.get().index() - 1));
            boolean here = r.marker != Long.MIN_VALUE
                    && Math.hypot(BlockPos.of(r.marker).getX() - head.x(), BlockPos.of(r.marker).getZ() - head.z()) <= MARKER_REACH;
            // Standing where it should, or out of sight: left be. Broken, or for an older stop: a new one goes up.
            if (!here || loaded && !(stands && now.getValue(RoadBlocks.KIND) == kind)) {
                if (stands) set(level, BlockPos.of(r.marker), Blocks.AIR.defaultBlockState());
                Optional<BlockPos> spot = markerSpot(level, r, stop.get());
                long to = spot.map(BlockPos::asLong).orElse(Long.MIN_VALUE);
                spot.ifPresent(at -> set(level, at, RoadBlocks.ROAD_MARKER.get().defaultBlockState().setValue(RoadBlocks.KIND, kind)));
                changed |= r.marker != to;
                r.marker = to;
            }
        } else if (r.marker != Long.MIN_VALUE) {
            if (stands) set(level, BlockPos.of(r.marker), Blocks.AIR.defaultBlockState());
            r.marker = Long.MIN_VALUE;
            changed = true;
        }
        for (int at : r.paid) {
            if (r.named.contains(at) || at >= plan.reach() || r.laid < Math.min(plan.reach(), at + 1)) continue;
            RoadRules.Cell c = plan.cells().get(at);
            int end = at;
            while (end < plan.reach() && plan.cells().get(end).kind() == c.kind()) end++;
            if (r.laid < end) continue;
            RouteLine.Point p = RouteLine.side(r.columns(), Math.max(0, at - 1), -BridgeShape.half(r.columns(), plan.cells(), Math.max(0, at - 1)) - 1);
            Optional<RoadRules.Ground> g = Roads.ground(level, p.x(), p.z());
            if (g.isEmpty()) continue;
            r.named.add(at);
            changed = true;
            if (g.get().water()) continue;
            BlockPos sign = new BlockPos(p.x(), g.get().y() + 1, p.z());
            if (!level.getBlockState(sign).isAir()) continue;
            set(level, sign, Blocks.OAK_SIGN.defaultBlockState());
            String kind = switch (c.kind()) {
                case CUT -> "Cutting";
                case TUNNEL -> "Tunnel";
                default -> "Bridge";
            };
            if (level.getBlockEntity(sign) instanceof SignBlockEntity be) {
                SignText text = new SignText().setMessage(1, Component.literal(Roads.name(server, r.target)))
                        .setMessage(2, Component.literal(kind));
                be.setText(text, true);
                be.setChanged();
            }
        }
        return changed;
    }

    /** Columns of a paved road looked over for holes together. */
    static final int REPAIR_SPAN = 16;

    /**
     * Once a day, holes in each loaded stretch of the paved road are filled: a creeper crater heals by the next morning.
     * A town pays for it as for paving, on a day somebody of it is on; a city's crew mends its own roads.
     */
    static void repair(MinecraftServer server, ServerLevel level, Optional<Town> town, Roads.Road r, RoadRules.Plan plan, int tier) {
        long day = WorldClock.day(server);
        List<RouteLine.Point> cols = r.columns();
        int end = Math.min(r.laid, plan.reach());
        if (town.isPresent() && !Roads.online(server, town.get())) return;
        for (int from = 0; from < end; from += REPAIR_SPAN) {
            int to = Math.min(end, from + REPAIR_SPAN);
            if (r.repaired.getOrDefault(from, -1L) == day || !loaded(level, cols, from) || !loaded(level, cols, to - 1)) continue;
            r.repaired.put(from, day);
            long stock = town.map(t -> TownSavedData.get(server).ledger(t.id()).amount(dev.primordia.core.sim.Resource.MATERIALS)).orElse(Long.MAX_VALUE / 8);
            int mended = 0;
            for (int i = from; i < to && mended < stock * 4; i++) if (!r.hanging.containsKey(i) && !r.left.contains(i / LOOK_SPAN) && mend(level, cols, i, plan.cells(), tier, r)) mended++;
            if (mended == 0 || town.isEmpty()) continue;
            var towns = TownSavedData.get(server);
            towns.putLedger(town.get().id(), towns.ledger(town.get().id()).spend(Map.of(dev.primordia.core.sim.Resource.MATERIALS, (mended + 3) / 4L)));
        }
    }

    /** Fills the holes in one column of road, and puts back its railings, lanterns, supports and slabs. Returns whether anything was missing. */
    private static boolean mend(ServerLevel level, List<RouteLine.Point> cols, int i, List<RoadRules.Cell> cells, int tier, Roads.Road r) {
        RoadRules.Cell c = cells.get(i);
        boolean any = false;
        int half = BridgeShape.half(cols, cells, i);
        int[] wide = reach(r, cols, cells, i);
        for (int s = wide[0]; s <= wide[1]; s++) {
            RouteLine.Point p = RouteLine.side(cols, i, s);
            BlockPos spot = new BlockPos(p.x(), c.y(), p.z());
            BlockState at = level.getBlockState(spot);
            if (!may.test(spot) || !(at.isAir() || at.is(Blocks.WATER) || !c.deck() && TownStreets.replaces(id(at), tier) && TownStreets.tierOf(id(at)) < 0)) continue;
            // As when it was laid: nothing goes on top of, under or inside what a player built there.
            Optional<RoadRules.Ground> g = Roads.ground(level, p.x(), p.z());
            if (g.isEmpty()) continue;
            String top = id(level.getBlockState(new BlockPos(p.x(), g.get().y(), p.z())));
            if (!g.get().water() && !TownStreets.natural(top) && !(g.get().y() == c.y() - 1 && top.equals(TownStreets.fill(tier)))
                    && !CrewWork.is(level, new BlockPos(p.x(), g.get().y(), p.z()))) continue;
            BlockPos below = spot.below();
            if (!c.deck()) for (int y = c.y() - 1; y > c.y() - 8 && (level.getBlockState(below).isAir() || level.getBlockState(below).is(Blocks.WATER)); y--) {
                set(level, below, block(TownStreets.fill(tier)));
                below = below.below();
            }
            set(level, spot, c.deck() ? state(BridgeShape.deck(cols, i, s, tier)) : block(TownStreets.block(tier)));
            any = true;
        }
        if (c.deck()) {
            for (BridgeShape.Piece p : BridgeShape.column(cols, cells, i, tier, r::ground))
                if (may.test(new BlockPos(p.x(), p.y(), p.z()))) any |= piece(level, p, p.role() == BridgeShape.Role.HANG ? under(level, p.x(), c.y(), p.z()) : 0);
        } else if (RoadRules.lantern(i, tier, c)) any |= lantern(level, cols, i, c, half, tier);
        any |= steps(level, cols, i, cells, tier, r);
        return any;
    }

    // ---- the crew at work ---------------------------------------------------------------------------------------

    private static final dev.primordia.neoforge.util.ServerScoped<Map<String, List<CreatureEntity>>> crews = dev.primordia.neoforge.util.ServerScoped.of(HashMap::new); // memory-only: crews shown now, made again when someone is near

    /** The day each road's shown crew last lost somebody: no new one comes out until the next. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<String, Long>> beaten = dev.primordia.neoforge.util.ServerScoped.of(HashMap::new); // memory-only: at worst a crew is seen again after a restart

    /**
     * By day, while a member of the town is near the road head, its Earthworks citizens are seen there with
     * shovels; they go home at dusk or when nobody is watching.
     */
    static void crews(MinecraftServer server) {
        Map<String, Roads.Road> live = new HashMap<>();
        for (Roads.Road r : Roads.Data.get(server).all()) live.put(r.key(), r);
        for (String k : List.copyOf(crews.get().keySet())) {
            Roads.Road r = live.get(k);
            if (r == null || !wantCrew(server, r)) dismiss(k);
        }
        for (Roads.Road r : live.values()) {
            if (!wantCrew(server, r)) continue;
            List<CreatureEntity> have = crews.get().get(r.key());
            BlockPos head = headPos(server, r).orElse(null);
            if (head == null) continue;
            if (have == null && beaten.get().getOrDefault(r.key(), -1L) == WorldClock.day(server)) continue;
            if (have == null) { crews.get().put(r.key(), spawnCrew(server, r, head)); continue; }
            for (CreatureEntity c : have) {
                if (!c.isAlive()) continue;
                if (c.getNavigation().isDone() && c.blockPosition().distSqr(head) > 36)
                    c.getNavigation().moveTo(head.getX() + 0.5, head.getY(), head.getZ() + 0.5, 0.8);
            }
        }
    }

    /** Every few ticks: a crew at its road head digs and lays, each with a breather now and then. */
    static void pave(MinecraftServer server) {
        if (crews.get().isEmpty()) return;
        for (Roads.Road r : Roads.Data.get(server).all()) {
            List<CreatureEntity> have = crews.get().get(r.key());
            BlockPos head = have == null ? null : headPos(server, r).orElse(null);
            if (head == null) continue;
            for (CreatureEntity c : have) if (c.isAlive() && !c.isRemoved()) dig(c, head);
        }
    }

    /** One of a crew at its road head: call it every few ticks. */
    public static void dig(CreatureEntity c, BlockPos head) {
        boolean works = c.getTarget() == null && c.blockPosition().distSqr(head) <= 16 && ((c.tickCount + c.getId() * 37) / 56) % 5 != 0;
        if (works) {
            c.getNavigation().stop();
            c.workAt(net.minecraft.world.phys.Vec3.atCenterOf(head.below()), dev.primordia.core.anim.Activity.PAVE);
        } else if (c.activity() == dev.primordia.core.anim.Activity.PAVE) c.setActivity(dev.primordia.core.anim.Activity.NONE);
    }

    static boolean wantCrew(MinecraftServer server, Roads.Road r) {
        if (r.finished || WorldClock.isNight(server) || Roads.crew(server, r.builder) == 0) return false;
        Optional<Town> t = TownSavedData.get(server).get(r.builder);
        Optional<BlockPos> head = headPos(server, r);
        if (t.isEmpty() || head.isEmpty()) return false;
        for (UUID m : RivalCities.members(server, t.get())) {
            ServerPlayer p = server.getPlayerList().getPlayer(m);
            if (p != null && p.level().dimension().location().toString().equals(t.get().hall().dim())
                    && Math.hypot(p.getX() - head.get().getX(), p.getZ() - head.get().getZ()) <= SEE_CREW) return true;
        }
        return false;
    }

    static Optional<BlockPos> headPos(MinecraftServer server, Roads.Road r) {
        Optional<Town> t = TownSavedData.get(server).get(r.builder);
        if (t.isEmpty() || r.length() == 0) return Optional.empty();
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(t.get().hall().dim())));
        if (level == null) return Optional.empty();
        RouteLine.Point c = r.columns().get(Math.max(0, Math.min(r.length() - 1, r.laid)));
        return Roads.ground(level, c.x(), c.z()).map(g -> new BlockPos(c.x(), g.y() + 1, c.z()));
    }

    static List<CreatureEntity> spawnCrew(MinecraftServer server, Roads.Road r, BlockPos head) {
        List<CreatureEntity> out = new ArrayList<>();
        Optional<Town> t = TownSavedData.get(server).get(r.builder);
        Optional<Genome> body = TribeSavedData.get(server).get(r.builder).map(tr -> tr.copy().body());
        if (t.isEmpty() || body.isEmpty()) return out;
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(t.get().hall().dim())));
        if (level == null) return out;
        int n = Roads.crew(server, r.builder);
        for (int i = 0; i < n; i++) {
            int x = head.getX() + level.getRandom().nextInt(5) - 2, z = head.getZ() + level.getRandom().nextInt(5) - 2;
            Optional<RoadRules.Ground> g = Roads.ground(level, x, z);
            if (g.isEmpty() || g.get().water()) continue;
            CreatureEntity e = Primordia.CREATURE.get().create(level);
            if (e == null) continue;
            e.setGenome(body.get());
            e.moveTo(x + 0.5, g.get().y() + 1, z + 0.5, level.getRandom().nextFloat() * 360, 0);
            e.addTag(CREW_TAG);
            e.setGroupOwner(dev.primordia.core.ownership.Owner.settlement(r.builder));
            e.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SHOVEL));
            e.setDropChance(EquipmentSlot.MAINHAND, 0);
            e.setCustomName(Component.translatable("primordia.ui.road.crew_name"));
            if (!level.addFreshEntity(e)) continue;
            e.addTag(dev.primordia.neoforge.nest.Raids.RAIDER_TAG); // keeps plant-eaters from fleeing people
            out.add(e);
        }
        return out;
    }

    static void dismiss(String key) {
        List<CreatureEntity> l = crews.get().remove(key);
        if (l == null) return;
        for (CreatureEntity c : l) {
            if (c.isDeadOrDying()) beaten.get().put(key, WorldClock.day(c.level().getServer()));
            if (!c.isRemoved()) c.discard();
        }
    }

    /** Whether an entity is a road crew shown at a road head (never saved: it goes when the chunk unloads). */
    public static boolean isCrew(net.minecraft.world.entity.Entity e) {
        return e.getTags().contains(CREW_TAG);
    }
}
