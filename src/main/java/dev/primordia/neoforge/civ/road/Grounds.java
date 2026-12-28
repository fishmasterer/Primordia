package dev.primordia.neoforge.civ.road;

import dev.primordia.core.civ.road.Footing;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

/** The surface of a world as {@link Footing} sees it: only what is loaded. */
public final class Grounds {
    private Grounds() {}

    /** How far from its place a party may be put into the world, when that is in a hole. */
    private static final int ASIDE = 32;

    public static Footing.Ground of(ServerLevel level) {
        return new Footing.Ground() {
            @Override
            public int y(int x, int z) {
                return level.hasChunk(x >> 4, z >> 4) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) : UNKNOWN;
            }

            @Override
            public boolean wet(int x, int z) {
                return !level.getFluidState(new BlockPos(x, y(x, z) - 1, z)).isEmpty();
            }
        };
    }

    public static boolean hole(ServerLevel level, double x, double z) {
        return Footing.hole(of(level), (int) Math.floor(x), (int) Math.floor(z));
    }

    /** The first free block above the surface at a spot. */
    public static BlockPos top(ServerLevel level, Footing.Spot s) {
        return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(s.x(), 0, s.z()));
    }

    /**
     * Where a party whose place is (x, z) comes into the world, on its way to (tx, tz): there, or beside the hole or the cliff that is there,
     * on its far side if that is near.
     */
    public static BlockPos stand(ServerLevel level, double x, double z, double tx, double tz) {
        Footing.Spot here = new Footing.Spot((int) Math.floor(x), (int) Math.floor(z));
        Footing.Ground g = of(level);
        if (!Footing.hole(g, here.x(), here.z()) && !Footing.cliff(g, here.x(), here.z())) return top(level, here);
        return top(level, Footing.along(g, x, z, tx, tz, 2, ASIDE).or(() -> Footing.near(g, x, z, ASIDE)).filter(s -> level.isPositionEntityTicking(new BlockPos(s.x(), 0, s.z()))).orElse(here));
    }
}
