package dev.primordia.neoforge.test;

import com.mojang.logging.LogUtils;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.rival.CityGround;
import dev.primordia.core.civ.rival.CitySites;
import dev.primordia.core.civ.rival.CoastRules;
import dev.primordia.core.civ.rival.DryLand;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Cities on land the game really makes: how they sit on slopes and shores. {@code CityLandGameTests} builds a few and checks them.
 * Development only: {@code ./gradlew runGameTestServer -PcitySamples=8100:12} builds a city at each of twelve spots of a seed, says what
 * is wrong with each and writes its blocks to build/city-samples/ for tools/town-preview. No game test runs.
 */
public final class CityLandSampler {
    private CityLandSampler() {}

    private static final Logger LOG = LogUtils.getLogger();
    /** How far past a city's bank the land is looked at. */
    private static final int PAST = 6;

    public static void registerIfAsked() {
        String asked = System.getProperty("primordia.citySamples");
        if (asked == null) return;
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> {
            try {
                Path to = Path.of(System.getProperty("primordia.citySamples.to"));
                Files.createDirectories(to);
                String[] a = asked.split(":");
                ServerLevel level = ValleySampler.level(e.getServer(), Long.parseLong(a[0])), wild = ValleySampler.level(e.getServer(), Long.parseLong(a[0]));
                int from = a.length > 2 ? Integer.parseInt(a[2]) : 0;
                for (int i = from; i < from + Integer.parseInt(a[1]); i++) {
                    long began = System.nanoTime();
                    Optional<City> c = city(level, wild, i);
                    if (c.isEmpty()) continue;
                    var wrong = c.get().faults();
                    LOG.info("CityLand: {} {} in {} s: {}", i, c.get(), (System.nanoTime() - began) / 1_000_000_000L, String.valueOf(wrong));
                    c.get().write(to.resolve(a[0] + "-" + i + ".txt"));
                }
            } catch (IOException x) {
                throw new java.io.UncheckedIOException(x);
            } catch (Throwable x) {
                LOG.error("CityLand", x);
            }
            Runtime.getRuntime().halt(0);
        });
    }

    /** The {@code i}th spot's city, of the plan its land takes; a square one of each size in turn where it takes none. */
    static Optional<City> city(ServerLevel level, ServerLevel wild, int i) {
        CoastRules.Land land = RivalCities.land(level);
        int x = i % 10 * 1700, z = i / 10 * 1700;
        if (land.sea(x, z) || !land.dry(x, z)) return Optional.empty();
        Optional<CityGround> on = i % 2 == 0 ? CitySites.choose(land, x, z, i, s -> true) : Optional.empty();
        return Optional.of(build(level, wild, x, z, on, i / 2 % 4 + 1));
    }

    static City build(ServerLevel level, ServerLevel wild, int x, int z, Optional<CityGround> on, int size) {
        MinecraftServer server = level.getServer();
        RivalCityData data = RivalCityData.get(server);
        var s = RivalCityRules.start(size);
        RivalCity c = new RivalCity(UUID.randomUUID(), "Landham", UUID.randomUUID(), 0, RivalTrait.values()[Math.floorMod(x / 1700 + z / 1700, RivalTrait.values().length)], level.dimension().location().toString(),
                x, RivalCity.UNPLACED, z, size, size, s.citizens(), s.buildings(), s.stock(), 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, 0, false);
        if (on.isPresent()) c = c.on(on.get());
        data.put(c);
        int reach = data.half(c) + RivalCityLayout.WIDE_BANK + PAST + 2;
        var laid = RivalCityWorld.buildNow(level, c.id());
        return new City(level, wild, laid.orElse(null), reach);
    }

    /** The top of the land or its water, under trees and plants. */
    private static int ground(ServerLevel level, int x, int z) {
        level.getChunk(x >> 4, z >> 4);
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
        while (y > level.getMinBuildHeight() && soft(level.getBlockState(new BlockPos(x, y, z)))) y--;
        return y;
    }

    private static boolean soft(BlockState s) {
        return s.getFluidState().isEmpty() && (s.isAir() || s.canBeReplaced() || s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES) || s.is(Blocks.MUSHROOM_STEM)
                || s.is(Blocks.BROWN_MUSHROOM_BLOCK) || s.is(Blocks.RED_MUSHROOM_BLOCK) || s.is(Blocks.BAMBOO) || s.is(Blocks.SUGAR_CANE) || s.is(Blocks.CACTUS)
                || s.is(Blocks.MELON) || s.is(Blocks.PUMPKIN) || s.is(Blocks.BEE_NEST));
    }

    /** A city as it stands on its land, and the same land with nothing built on it. */
    record City(ServerLevel level, ServerLevel wild, RivalCity c, int reach) {
        CitySize size() {
            return RivalCityWorld.builtSize(RivalCityData.get(level.getServer()).shown(c.id())).orElse(CitySize.VILLAGE);
        }

        private double out(int dx, int dz) {
            return c.ground().planned() ? c.ground().beyond(dx, dz, size()) : Math.max(Math.abs(dx), Math.abs(dz)) - (RivalCityLayout.footprint(size()) - 1);
        }

        @Override
        public String toString() {
            if (c == null) return "nowhere to stand";
            int low = 1000, high = -1000;
            for (int dx = -reach; dx <= reach; dx += 6) for (int dz = -reach; dz <= reach; dz += 6) {
                int y = ground(wild, c.x() + dx, c.z() + dz);
                low = Math.min(low, y);
                high = Math.max(high, y);
            }
            return c.trait() + " " + size() + " " + c.ground() + " at " + c.x() + ", " + c.y() + ", " + c.z() + " in " + level.getBiome(new BlockPos(c.x(), c.y(), c.z())).unwrapKey().map(k -> k.location().getPath()).orElse("?")
                    + ", land " + low + " to " + high;
        }

        /** What is wrong with how it sits, by kind: how often, and the first few spots. */
        Map<String, List<String>> faults() {
            Map<String, List<String>> out = new LinkedHashMap<>();
            if (c == null) return out;
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int dx = -reach + 1; dx < reach; dx++) for (int dz = -reach + 1; dz < reach; dz++) {
                int x = c.x() + dx, z = c.z() + dz;
                double d = out(dx, dz);
                level.getChunk(x >> 4, z >> 4);
                int top = d <= 0 ? c.y() : ground(level, x, z);
                if (d <= 0) {
                    if (level.getBlockState(p.set(x, c.y() - 1, z)).isAir()) add(out, "nothing under the city", x, c.y(), z);
                }
                if (d > 0 && d <= RivalCityLayout.WIDE_BANK + 1) for (int[] o : new int[][] {{1, 0}, {0, 1}, {-1, 0}, {0, -1}}) {
                    int there = out(dx + o[0], dz + o[1]) <= 0 ? c.y() : ground(level, x + o[0], z + o[1]);
                    int before = Math.abs(ground(wild, x, z) - ground(wild, x + o[0], z + o[1]));
                    if (there - top > 3 && there - top > before + 1 && RivalCityWorld.natural(level.getBlockState(p.set(x + o[0], there, z + o[1])))) add(out, "cliff", x, top, z);
                }
                if (d <= RivalCityLayout.WIDE_BANK + 1) for (int y = Math.max(top - 6, level.getMinBuildHeight() + 1); y <= top + 75; y++) {
                    String is = wrong(level, x, y, z, d > 0);
                    if (is != null && !is.equals(wrong(wild, x, y, z, d > 0))) add(out, d <= 0 ? is + ", in the city" : is, x, y, z);
                }
                if (d > 0 && d <= RivalCityLayout.WIDE_BANK + 1) afloat(out, x, top, z);
                if (d <= 0) for (int y = c.y() + 1; y <= c.y() + 45; y++) {
                    BlockState s = level.getBlockState(p.set(x, y, z));
                    if (s.is(net.neoforged.neoforge.common.Tags.Blocks.ORES) || s.is(Blocks.GRAVEL) || s.is(Blocks.STONE) && y > c.y() + 12) if (wild.getBlockState(p).is(s.getBlock())) add(out, "land in the city", x, y, z);
                }
            }
            gates(out);
            return out;
        }

        /** What is wrong with one block, if anything. */
        private static String wrong(ServerLevel in, int x, int y, int z, boolean outside) {
            BlockPos at = new BlockPos(x, y, z);
            BlockState s = in.getBlockState(at), under = in.getBlockState(at.below());
            if (s.isAir()) return null;
            if (s.is(Blocks.WATER) && s.getFluidState().isSource()) {
                if (under.isAir()) return "water on air";
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    in.getChunk(at.getX() + side.getStepX() >> 4, at.getZ() + side.getStepZ() >> 4);
                    if (in.getBlockState(at.relative(side)).isAir()) return "water beside air";
                }
                return null;
            }
            if (s.getFluidState().is(FluidTags.LAVA)) return "lava";
            if (s.getBlock() instanceof FallingBlock && under.isAir()) return "sand on air";
            String name = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
            boolean grown = s.is(Blocks.CACTUS) || s.is(Blocks.BAMBOO) || s.is(Blocks.SUGAR_CANE) || s.is(Blocks.VINE); // the city's own hangs true in its plan
            if ((outside || grown && under.isAir()) && !s.is(BlockTags.LEAVES) && !name.endsWith("mushroom") && !s.canSurvive(in, at)) return "cannot stay: " + name;
            return null;
        }

        /** Trunks whose tree was cut off under them. */
        private void afloat(Map<String, List<String>> out, int x, int top, int z) {
            for (int y = top + 2; y <= top + 30; y++) {
                BlockPos at = new BlockPos(x, y, z);
                if (!level.getBlockState(at).is(BlockTags.LOGS) || level.getBlockState(at.below()).is(BlockTags.LOGS)) continue;
                Set<BlockPos> tree = new HashSet<>(Set.of(at));
                ArrayDeque<BlockPos> next = new ArrayDeque<>(tree);
                boolean stands = false;
                while (!next.isEmpty() && !stands && tree.size() < 600) {
                    BlockPos b = next.poll();
                    BlockState under = level.getBlockState(b.below());
                    stands = !under.is(BlockTags.LOGS) && !soft(under) && under.getFluidState().isEmpty();
                    for (BlockPos n : BlockPos.betweenClosed(b.offset(-1, -1, -1), b.offset(1, 1, 1))) if (level.getBlockState(n).is(BlockTags.LOGS) && tree.add(n.immutable())) next.add(n.immutable());
                }
                if (!stands && !(wild.getBlockState(at).is(BlockTags.LOGS) && !wild.getBlockState(at.below()).is(BlockTags.LOGS))) add(out, "trunk in the air", x, y, z);
            }
        }

        private static void add(Map<String, List<String>> out, String what, int x, int y, int z) {
            out.computeIfAbsent(what, k -> new Counted()).add(x + " " + y + " " + z);
        }

        /** The gates one can't walk out of. */
        List<String> shut() {
            Map<String, List<String>> out = new LinkedHashMap<>();
            gates(out);
            return out.values().stream().flatMap(List::stream).toList();
        }

        /** Whether one can walk from each gate out past the bank. */
        private void gates(Map<String, List<String>> out) {
            for (CityGround.Gate g : c.ground().gates(size())) {
                int gx = c.x() + g.dx() + 2 * g.outX(), gz = c.z() + g.dz() + 2 * g.outZ();
                BlockPos from = feet(gx, c.y() + 1, gz, 3);
                if (from == null) {
                    add(out, "gate shut", gx, c.y(), gz);
                    continue;
                }
                Set<BlockPos> seen = new HashSet<>(Set.of(from));
                ArrayDeque<BlockPos> next = new ArrayDeque<>(seen);
                boolean gone = false;
                while (!next.isEmpty() && !gone) {
                    BlockPos b = next.poll();
                    gone = out(b.getX() - c.x(), b.getZ() - c.z()) > RivalCityLayout.WIDE_BANK;
                    for (Direction side : Direction.Plane.HORIZONTAL) {
                        BlockPos to = feet(b.getX() + side.getStepX(), b.getY(), b.getZ() + side.getStepZ(), 1);
                        if (to != null && out(to.getX() - c.x(), to.getZ() - c.z()) > -4 && seen.add(to)) next.add(to);
                    }
                }
                if (!gone) add(out, "gate leads nowhere", gx, c.y(), gz);
            }
        }

        /** Where one stands or swims in a column, at most a step up and three down. */
        private BlockPos feet(int x, int y, int z, int up) {
            level.getChunk(x >> 4, z >> 4);
            for (int k = up; k >= -3; k--) {
                BlockPos at = new BlockPos(x, y + k, z);
                if (free(at) && free(at.above()) && !free(at.below())) return at;
                if (free(at) && !level.getFluidState(at.below()).isEmpty()) return at;
            }
            return null;
        }

        private boolean free(BlockPos at) {
            BlockState s = level.getBlockState(at);
            return s.getFluidState().isEmpty() && (s.getCollisionShape(level, at).isEmpty() || s.is(BlockTags.LEAVES) || s.is(BlockTags.DOORS) || s.is(BlockTags.FENCE_GATES));
        }

        /** What can be seen of it, as tools/town-preview reads it. */
        void write(Path to) throws IOException {
            if (c == null) return;
            List<String> lines = new ArrayList<>();
            lines.add("# " + to.getFileName().toString().replace(".txt", "") + "-" + size().name().toLowerCase(java.util.Locale.ROOT));
            for (int dx = -reach + 1; dx < reach; dx++) for (int dz = -reach + 1; dz < reach; dz++) for (int y = c.y() + 60; y >= c.y() - 40; y--) {
                BlockPos at = new BlockPos(c.x() + dx, y, c.z() + dz);
                BlockState s = level.getBlockState(at);
                if (s.isAir()) continue;
                boolean seen = !s.isSolidRender(level, at);
                for (Direction side : Direction.values()) seen |= !level.getBlockState(at.relative(side)).isSolidRender(level, at) && !(s.is(Blocks.WATER) && level.getBlockState(at.relative(side)).is(Blocks.WATER));
                if (seen) lines.add(dx + " " + (y - c.y() + 41) + " " + dz + " " + net.minecraft.commands.arguments.blocks.BlockStateParser.serialize(s));
            }
            Files.write(to, lines);
        }
    }

    /** How often a fault was found, of a list {@link City#faults} gave. */
    static int count(List<String> found) {
        return ((Counted) found).all;
    }

    /** Keeps the first few and counts the rest. */
    private static final class Counted extends ArrayList<String> {
        private int all;

        @Override
        public boolean add(String s) {
            all++;
            return size() < 9 && super.add(s);
        }

        @Override
        public String toString() {
            return all + " " + super.toString();
        }
    }
}
