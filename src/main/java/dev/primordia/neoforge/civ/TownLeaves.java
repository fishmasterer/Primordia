package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownDress;
import dev.primordia.core.civ.TownWall;
import dev.primordia.core.claim.Claimant;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.work.Blueprints;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Leaves of a tree that is gone don't hang in the air over a town. The game lets such leaves fall by itself, but only near a
 * player, which somebody inside their ship is not, and never while they touch a log: the posts of a town's own wall and houses
 * are logs, and hold up whatever a felled tree left against them. So a town's land is looked over a chunk at a time, and
 * leaves that grew there and hang on no tree fall as they would have. Leaves somebody placed stay, and so do those on a log that is not the town's own.
 */
public final class TownLeaves {
    private TownLeaves() {}

    /** How many leaves away from a log a leaf still hangs on it, as in the game itself. */
    private static final int HANGS = LeavesBlock.DECAY_DISTANCE - 1;

    /** The chunk each town is looked over at next. */
    private static final ServerScoped<Map<UUID, Integer>> NEXT = ServerScoped.of(HashMap::new); // memory-only: it starts over

    /** Looks over one chunk of each town. */
    static void sweep(MinecraftServer server) {
        Map<UUID, Integer> next = NEXT.get();
        List<Town> towns = List.copyOf(TownSavedData.get(server).all());
        next.keySet().removeIf(id -> towns.stream().noneMatch(t -> t.id().equals(id)));
        for (Town t : towns) {
            ServerLevel level = Towns.levelOf(server, t);
            if (level == null || !level.hasChunkAt(Towns.hallOf(t))) continue;
            Area a = area(server, t);
            int i = next.getOrDefault(t.id(), 0) % a.count();
            next.put(t.id(), i + 1);
            fall(server, level, t, a.x0 + i % a.wide(), a.z0 + i / a.wide(), true);
        }
    }

    /** Looks over all of a town now, for the Test menu's towns. Returns how many leaves fell. */
    public static int finish(MinecraftServer server, Town t) {
        ServerLevel level = Towns.levelOf(server, t);
        if (level == null) return 0;
        Area a = area(server, t);
        int fell = 0;
        for (int x = a.x0; x <= a.x1; x++) for (int z = a.z0; z <= a.z1; z++) fell += fall(server, level, t, x, z, false);
        return fell;
    }

    /** The chunks a town and its wall stand in. */
    private record Area(int x0, int z0, int x1, int z1) {
        int wide() {
            return x1 - x0 + 1;
        }

        int count() {
            return wide() * (z1 - z0 + 1);
        }
    }

    private static Area area(MinecraftServer server, Town t) {
        BlockPos hall = Towns.hallOf(t);
        int r = TownWall.farthest(Towns.size(server, t));
        return new Area(hall.getX() - r >> 4, hall.getZ() - r >> 4, hall.getX() + r >> 4, hall.getZ() + r >> 4);
    }

    /** Lets the leaves of one chunk that hang on nothing fall. A chunk at the edge of what is loaded waits: a trunk may stand past it. */
    private static int fall(MinecraftServer server, ServerLevel level, Town t, int cx, int cz, boolean drops) {
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) if (!level.hasChunk(cx + x, cz + z)) return 0;
        List<BlockPos> grown = grown(level.getChunk(cx, cz));
        if (grown.isEmpty()) return 0;
        Set<BlockPos> hang = hanging(level, grown, new Own(server, level, t));
        Claimant land = new Claimant(Claimant.SETTLEMENT, t.id());
        int fell = 0;
        for (BlockPos at : grown) {
            if (hang.contains(at) || !TownWallLayer.ours(server, level, at, land)) continue;
            BlockState s = level.getBlockState(at);
            if (!TownClearing.leaf(s)) continue;
            if (drops) Block.dropResources(s, level, at);
            level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            fell++;
        }
        return fell;
    }

    private static List<BlockPos> grown(LevelChunk chunk) {
        List<BlockPos> out = new ArrayList<>();
        LevelChunkSection[] sections = chunk.getSections();
        for (int i = 0; i < sections.length; i++) {
            if (sections[i].hasOnlyAir() || !sections[i].maybeHas(TownClearing::leaf)) continue;
            int y0 = chunk.getSectionYFromSectionIndex(i) << 4;
            for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++)
                if (TownClearing.leaf(sections[i].getBlockState(x, y, z))) out.add(chunk.getPos().getBlockAt(x, y0 + y, z));
        }
        return out;
    }

    /** Which leaves round these hang on a log, from leaf to leaf, that is not the town's own. */
    private static Set<BlockPos> hanging(ServerLevel level, List<BlockPos> leaves, Own own) {
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (BlockPos p : leaves) {
            x0 = Math.min(x0, p.getX()); y0 = Math.min(y0, p.getY()); z0 = Math.min(z0, p.getZ());
            x1 = Math.max(x1, p.getX()); y1 = Math.max(y1, p.getY()); z1 = Math.max(z1, p.getZ());
        }
        Set<BlockPos> out = new HashSet<>();
        List<BlockPos> edge = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(x0 - HANGS, y0 - HANGS, z0 - HANGS, x1 + HANGS, y1 + HANGS, z1 + HANGS)) {
            BlockState s = level.getBlockState(p);
            if (!s.is(BlockTags.LOGS)) continue;
            BlockPos log = p.immutable();
            boolean holds = false;
            for (Direction d : Direction.values()) holds |= level.getBlockState(log.relative(d)).is(BlockTags.LEAVES);
            if (holds && !own.has(log, s)) edge.add(log);
        }
        for (int far = 1; far <= HANGS && !edge.isEmpty(); far++) {
            List<BlockPos> next = new ArrayList<>();
            for (BlockPos p : edge) for (Direction d : Direction.values()) {
                BlockPos n = p.relative(d);
                if (level.getBlockState(n).is(BlockTags.LEAVES) && out.add(n)) next.add(n);
            }
            edge = next;
        }
        return out;
    }

    /** The logs the town itself set: its wall's, its Hall's and those of its buildings, where they stand as planned. */
    private static final class Own {
        private final MinecraftServer server;
        private final ServerLevel level;
        private final Town town;
        private final BlockPos hall;
        private final Optional<TownWallLayer.Work> wall;
        private final Map<TownBuilding.Placed, Map<BlockPos, Block>> plans = new HashMap<>();

        Own(MinecraftServer server, ServerLevel level, Town town) {
            this.server = server;
            this.level = level;
            this.town = town;
            hall = Towns.hallOf(town);
            wall = TownWallLayer.work(server, level, town, Towns.size(server, town));
        }

        boolean has(BlockPos at, BlockState s) {
            int x = at.getX() - hall.getX(), z = at.getZ() - hall.getZ();
            if (wall.isPresent() && wall.get().has(x, at.getY() - hall.getY() + 1, z, TownWallLayer.id(s))) return true;
            if (TownDress.onHall(x, z)) return TownDressLayer.dressing(level, town, hall, at, s);
            for (TownBuilding.Placed b : TownSavedData.get(server).buildings(town.id()))
                for (CityPlan.Plot p : b.plots())
                    if (x >= p.minX() && x < p.minX() + CityPlan.PLOT && z >= p.minZ() && z < p.minZ() + CityPlan.PLOT) return plans.computeIfAbsent(b, this::logs).get(at) == s.getBlock();
            return false;
        }

        private Map<BlockPos, Block> logs(TownBuilding.Placed b) {
            Map<BlockPos, Block> out = new HashMap<>();
            WorkData.get(server).board().get(b.order()).ifPresent(o -> Blueprints.get(o.blueprint()).ifPresent(bp -> {
                for (var p : Building.steps(bp, o.turns())) if (!p.isAir())
                    Building.stateOf(p.block()).filter(s -> s.is(BlockTags.LOGS)).ifPresent(s -> out.put(Building.posOf(o, p).immutable(), s.getBlock()));
            }));
            return out;
        }
    }
}
