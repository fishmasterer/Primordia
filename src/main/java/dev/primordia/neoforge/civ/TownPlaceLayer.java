package dev.primordia.neoforge.civ;

import com.mojang.serialization.Codec;
import dev.primordia.core.civ.CapitalPlaces;
import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownDress;
import dev.primordia.core.civ.TownStreets;
import dev.primordia.core.civ.TownWall;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.work.Blueprint;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.work.Building;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The citizens of a Capital raise its places ({@link CapitalPlaces}): one after the other, a few blocks every 5 seconds, for
 * free, as they do the Hall. Each stands level at the height most of its land has, over a stone base where that falls away.
 * They start on one only if nothing somebody built is on its ground, and never take a block that isn't theirs.
 */
public final class TownPlaceLayer {
    private TownPlaceLayer() {}

    /** Blocks laid in a pass. */
    static final int PER_PASS = 48;

    /** How high above the ground under the Hall each town's places stand, by the place's id: measured once, so they stay where they are. */
    public static final class Data extends WorldStore<Map<UUID, Map<String, Integer>>> {
        public static final String NAME = "primordia_town_places";
        static final Codec<Map<UUID, Map<String, Integer>>> CODEC = WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, WorldCodecs.map(Codec.STRING, Codec.INT)), "Towns", Map.<UUID, Map<String, Integer>>of()).codec();
        public static final Kind<Map<UUID, Map<String, Integer>>, Data> KIND = WorldStore.kind(NAME, SaveFormats.TOWN_PLACES, CODEC, Map::of, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Map<UUID, Map<String, Integer>> m) {
            super(KIND, m);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    /** A place in one palette: its blocks, what the other looks' put at each spot, and those of theirs where this one has nothing. */
    private record Drawn(List<TownWall.Spot> spots, Set<Long> at, Map<Long, Set<String>> earlier, List<TownWall.Spot> outgrown) {}

    private static final ServerScoped<Map<String, Drawn>> DRAWN = ServerScoped.of(HashMap::new); // memory-only: worked out from the palette
    /** When each town is looked over again, and what its leader has heard is in the way. */
    private static final ServerScoped<Map<UUID, Long>> REST = ServerScoped.of(HashMap::new); // memory-only: they look again a minute later anyway
    private static final ServerScoped<Map<UUID, Set<String>>> TOLD = ServerScoped.of(HashMap::new); // memory-only: told once more after a restart

    static void lay(MinecraftServer server) {
        if (!TownRefits.on()) return;
        for (Town t : List.copyOf(TownSavedData.get(server).all())) {
            if (!t.capital()) continue;
            long now = server.overworld().getGameTime();
            if (now < REST.get().getOrDefault(t.id(), 0L)) continue;
            if (layFor(server, t, PER_PASS) == 0) REST.get().put(t.id(), now + TownDressLayer.REST);
        }
        Data data = Data.get(server);
        for (UUID id : List.copyOf(data.get().keySet())) if (TownSavedData.get(server).get(id).isEmpty()) data.update(m -> WorldCodecs.without(m, id));
    }

    /** One pass for a Capital, on the first place that needs something; returns the blocks changed. */
    public static int layFor(MinecraftServer server, Town town, int budget) {
        ServerLevel level = Towns.levelOf(server, town);
        if (!town.capital() || level == null || Towns.sizeState(server, town).citizens() == 0) return 0;
        for (CapitalPlaces p : CapitalPlaces.ALL) {
            int done = raise(server, level, town, p, budget);
            if (done > 0) return done;
        }
        return 0;
    }

    /** Raises all of them now, for the Test menu's towns. */
    public static void finish(MinecraftServer server, Town town) {
        for (int i = 0; i < 20 && layFor(server, town, Integer.MAX_VALUE) > 0; i++);
    }

    private static Drawn drawn(CapitalPlaces p, String palette, List<String> looks) {
        return DRAWN.get().computeIfAbsent(p + "/" + palette + "/" + looks, k -> {
            List<TownWall.Spot> spots = p.spots(palette);
            Set<Long> at = new HashSet<>();
            Map<Long, Set<String>> earlier = new HashMap<>();
            Map<Long, TownWall.Spot> outgrown = new LinkedHashMap<>();
            for (TownWall.Spot s : spots) at.add(CityBuilder.Plan.keyOf(s.x(), s.y(), s.z()));
            for (String look : looks) for (TownWall.Spot s : p.spots(look)) {
                if (TownWall.isAir(s.block())) continue;
                long key = CityBuilder.Plan.keyOf(s.x(), s.y(), s.z());
                earlier.computeIfAbsent(key, x -> new HashSet<>()).add(TownWall.id(s.block()));
                if (!at.contains(key)) outgrown.putIfAbsent(key, s);
            }
            return new Drawn(spots, at, earlier, List.copyOf(outgrown.values()));
        });
    }

    private static int raise(MinecraftServer server, ServerLevel level, Town town, CapitalPlaces p, int budget) {
        BlockPos hall = Towns.hallOf(town);
        int x0 = p.minX(), z0 = p.minZ(), end = CapitalPlaces.SIDE - 1;
        if (!level.hasChunksAt(hall.offset(x0 - 1, 0, z0 - 1), hall.offset(x0 + end + 1, 0, z0 + end + 1))) return 0;
        Claimant land = new Claimant(Claimant.SETTLEMENT, town.id());
        for (int x = 0; x <= end; x += 11) for (int z = 0; z <= end; z += 11) {
            BlockPos at = hall.offset(x0 + x, 0, z0 + z);
            if (!TownDressLayer.ours(server, level, at, land)) return blocked(server, town, p, "land", "", at);
        }
        String palette = TownBuildings.palette(server, town, level, hall);
        Drawn d = drawn(p, palette, TownDressLayer.looks(level, town, hall));
        Integer kept = Data.get(server).get().getOrDefault(town.id(), Map.of()).get(p.id);
        int rise = kept != null ? kept : 0;
        if (kept == null) {
            int[] heights = new int[CapitalPlaces.SIDE * CapitalPlaces.SIDE];
            for (int x = 0; x <= end; x++) for (int z = 0; z <= end; z++) heights[x * CapitalPlaces.SIDE + z] = TownWallLayer.landAt(level, hall, x0 + x, z0 + z, Map.of());
            int[] sorted = heights.clone();
            Arrays.sort(sorted);
            rise = sorted[sorted.length / 2];
            for (int i = 0; i < heights.length; i++)
                if (heights[i] - rise > TownDress.MAX_RISE || rise - heights[i] > TownDress.MAX_DIP)
                    return blocked(server, town, p, "steep", "", hall.offset(x0 + i / CapitalPlaces.SIDE, heights[i], z0 + i % CapitalPlaces.SIDE));
            BlockPos from = hall.above(rise);
            for (TownWall.Spot s : d.spots()) {
                BlockPos at = TownDressLayer.at(from, s);
                if (Building.matches(level, at, s.block()) || TownDressLayer.may(level, at, s, d.earlier()) || TownDressLayer.tree(level, at)) continue;
                return blocked(server, town, p, "built", level.getBlockState(at).getBlock().getName().getString(), at);
            }
            clearTrees(level, from.offset(x0, 0, z0), end);
            int measured = rise;
            Data.get(server).update(m -> WorldCodecs.with(m, town.id(), WorldCodecs.with(m.getOrDefault(town.id(), Map.of()), p.id, measured)));
            tell(server, town, "civ.capital.rising", Notify.text("civ.capital.place." + p.id));
        }
        BlockPos from = hall.above(rise);
        int done = 0;
        for (TownWall.Spot s : d.outgrown()) {
            BlockPos at = TownDressLayer.at(from, s);
            if (!TownDressLayer.known(d.earlier().get(CityBuilder.Plan.keyOf(s.x(), s.y(), s.z())), TownWallLayer.id(level.getBlockState(at))) || TownRefits.holdsSomething(level, at)) continue;
            level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
        }
        CityKit kit = TownWall.kit(palette);
        for (int x = x0; x <= x0 + end; x++)
            for (int z = z0; z <= z0 + end; z++)
                for (int y = -1; y >= -TownDress.MAX_DIP && done < budget; y--) {
                    BlockPos at = from.offset(x, y - 1, z);
                    BlockState have = level.getBlockState(at);
                    if (!have.canBeReplaced() && !have.is(BlockTags.LEAVES)) break;
                    if (TownDressLayer.put(level, at, kit.stone().at(x, y, z))) done++;
                }
        for (TownWall.Spot s : d.spots()) {
            if (done >= budget) return done;
            BlockPos at = TownDressLayer.at(from, s);
            if (Building.matches(level, at, s.block()) || !TownDressLayer.may(level, at, s, d.earlier())) continue;
            if (TownDressLayer.put(level, at, s.block())) done++;
        }
        for (int x = x0; x <= x0 + end; x++)
            for (int z = z0; z <= z0 + end; z++)
                for (int y = 1; y <= TownDress.MAX_RISE && done < budget; y++) {
                    if (d.at().contains(CityBuilder.Plan.keyOf(x, y, z))) continue;
                    BlockPos at = from.offset(x, y - 1, z);
                    if (!level.getBlockState(at).isAir() && TownStreets.natural(TownWallLayer.id(level.getBlockState(at))) && TownDressLayer.put(level, at, Blueprint.AIR)) done++;
                }
        return done;
    }

    private static void clearTrees(ServerLevel level, BlockPos corner, int end) {
        List<BlockPos> gone = new ArrayList<>();
        for (BlockPos at : BlockPos.betweenClosed(corner.offset(-1, -TownDress.MAX_DIP, -1), corner.offset(end + 1, Building.CLEAR_ABOVE, end + 1)))
            if (TownDressLayer.tree(level, at)) gone.add(at.immutable());
        for (BlockPos at : gone) level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
    }

    /** Tells the leader what keeps a place from going up, once for each thing. */
    private static int blocked(MinecraftServer server, Town town, CapitalPlaces p, String why, String what, BlockPos at) {
        if (server.getPlayerList().getPlayer(town.leader()) != null && TOLD.get().computeIfAbsent(town.id(), k -> new HashSet<>()).add(p.id + why + what + at))
            tell(server, town, "civ.capital.blocked_" + why, Notify.text("civ.capital.place." + p.id), at.getX(), at.getY(), at.getZ(), what);
        return 0;
    }

    private static void tell(MinecraftServer server, Town town, String key, Object... args) {
        ServerPlayer leader = server.getPlayerList().getPlayer(town.leader());
        if (leader != null) Notify.event(leader, "town", key, args);
    }

    /** Whether a place stands or is going up, for tests. */
    public static Optional<Integer> stands(MinecraftServer server, Town town, CapitalPlaces p) {
        return Optional.ofNullable(Data.get(server).get().getOrDefault(town.id(), Map.of()).get(p.id));
    }
}
