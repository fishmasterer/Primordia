package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.rival.CityGround;
import dev.primordia.core.civ.rival.Extent;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads the ground a city or castle is to stand on before the first block of it is changed, of any width: how high it lies, where it is wet, and whether
 * anyone has built there. It goes chunk by chunk from the middle out, over as many passes as it takes, and asks for the chunks it needs, so the
 * whole footprint never has to be loaded at once.
 */
final class SiteSurvey {
    /** Chunks read in one pass (all of an 81-wide city's ground), and chunks asked for ahead that nobody has loaded. */
    static final int PER_PASS = 64, AHEAD = 96;

    private final int x, z;
    private final Extent max;
    private final CityGround ground;
    private final ArrayDeque<long[]> left = new ArrayDeque<>();
    /** Where to sample, by chunk. */
    private final Map<Long, List<int[]>> offsets = new HashMap<>();
    private final List<RivalCityLayout.Sample> samples = new ArrayList<>();
    /** The same for what lies past a plan's quay or drop, read as its chunks come: they don't all stay to the end. */
    private final Map<Long, List<int[]>> looks = new HashMap<>();
    private final List<RivalCityLayout.Sample> edge = new ArrayList<>();
    private int made;
    @Nullable private String built;

    /** @param now the ground of what is built now; {@code max} all it will ever hold */
    SiteSurvey(RivalCity c, Extent now, Extent max) {
        this.x = c.x();
        this.z = c.z();
        this.max = max;
        this.ground = c.ground();
        for (int[] o : RivalCityLayout.sampleOffsets(now))
            if (on(o[0], o[1])) offsets.computeIfAbsent(net.minecraft.world.level.ChunkPos.asLong(x + o[0] >> 4, z + o[1] >> 4), k -> new ArrayList<>()).add(o);
        for (int[] o : BigCityWorld.edgeLooks(ground)) looks.computeIfAbsent(net.minecraft.world.level.ChunkPos.asLong(x + o[0] >> 4, z + o[1] >> 4), k -> new ArrayList<>()).add(o);
        List<long[]> all = new ArrayList<>();
        for (var ch : RivalCityWorld.claimed(c, max)) // of a city on a plan the ground round it too, for its quay or its drop
            all.add(new long[] {ch.x(), ch.z()});
        all.sort(Comparator.comparingLong(at -> Math.max(Math.abs(at[0] - (x >> 4)), Math.abs(at[1] - (z >> 4)))));
        left.addAll(all);
    }

    /** Whether a spot is on the city's ground: of a plan the corners it leaves out are somebody else's to build on. */
    private boolean on(int dx, int dz) {
        return ground.planned() ? ground.beyond(dx, dz, dev.primordia.core.civ.CitySize.CITY) <= 0 : max.out(dx, dz) <= 0;
    }

    boolean at(int x, int z, Extent max) {
        return this.x == x && this.z == z && this.max.equals(max);
    }

    /** Reads what is loaded, and asks for some of what isn't. Whether all of it has been read. */
    boolean read(ServerLevel level) {
        int asked = 0, read = 0;
        List<long[]> wait = new ArrayList<>();
        while (!left.isEmpty() && read < PER_PASS && asked < AHEAD) {
            long[] c = left.poll();
            if (RivalCityWorld.ready(level, (int) c[0], (int) c[1])) {
                chunk(level, (int) c[0], (int) c[1]);
                read++;
            } else {
                RivalCityWorld.ask(level, (int) c[0], (int) c[1]);
                wait.add(c);
                asked++;
            }
        }
        for (int i = wait.size() - 1; i >= 0; i--) left.addFirst(wait.get(i));
        return left.isEmpty();
    }

    private void chunk(ServerLevel level, int cx, int cz) {
        for (int[] o : offsets.getOrDefault(net.minecraft.world.level.ChunkPos.asLong(cx, cz), List.of())) samples.add(RivalCityWorld.sample(level, x + o[0], z + o[1], o));
        for (int[] o : looks.getOrDefault(net.minecraft.world.level.ChunkPos.asLong(cx, cz), List.of())) edge.add(RivalCityWorld.sample(level, x + o[0], z + o[1], o));
        if (built != null) return;
        for (var e : level.getChunk(cx, cz).getBlockEntities().entrySet()) {
            BlockPos p = e.getKey();
            if (!on(p.getX() - x, p.getZ() - z) || RivalCityWorld.natural(e.getValue())) continue;
            // What stands near the surface, wherever on a slope that is; not what lies in a cave far under it.
            if (p.getY() < level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ()) - RivalCityWorld.BUILT_DEPTH) continue;
            built = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(e.getValue().getType()) + " at " + p.toShortString();
            return;
        }
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int bx = Math.max(x - max.x(), cx << 4); bx <= Math.min(x + max.x(), (cx << 4) + 15); bx++)
            for (int bz = Math.max(z - max.z(), cz << 4); bz <= Math.min(z + max.z(), (cz << 4) + 15); bz++) {
                if (!on(bx - x, bz - z)) continue;
                int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz) - 1;
                for (int dy = 0; dy < 3; dy++) if (RivalCityWorld.made(level.getBlockState(at.set(bx, top - dy, bz)))) {
                    if (++made >= RivalCityWorld.MADE_LIMIT) { built = "built blocks, the last at " + at.toShortString(); return; }
                    break;
                }
            }
    }

    /** The land past its quay or its drop. */
    List<RivalCityLayout.Sample> edge() {
        return edge;
    }

    List<RivalCityLayout.Sample> samples() {
        return samples;
    }

    /** The level its square is laid at: for a wide place the middle of all its ground, so as much is cut away as is filled in. */
    int y() {
        if (!RivalCityLayout.wide(max.most())) return RivalCityLayout.plazaY(samples);
        List<Integer> ys = new ArrayList<>();
        for (RivalCityLayout.Sample s : samples) ys.add(s.y());
        ys.sort(Integer::compare);
        return ys.get(ys.size() / 2);
    }

    /** What someone has built on the ground, for the log, or null. */
    @Nullable
    String built() {
        return built;
    }
}
