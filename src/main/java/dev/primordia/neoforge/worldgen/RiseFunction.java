package dev.primordia.neoforge.worldgen;

import com.mojang.serialization.MapCodec;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.terrain.Rise;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

import java.util.List;

/**
 * The density function {@code primordia:rises}: 1 inside a planet's {@link Rise}s and -1 outside. A planet takes the
 * greater of it and its ground, block by block. Holds nothing that changes, since every thread that makes ground shares it.
 */
public final class RiseFunction implements DensityFunction.SimpleFunction {
    public static final MapCodec<RiseFunction> DATA_CODEC = PlanetRecipes.RISE.listOf().fieldOf("rises").xmap(RiseFunction::new, f -> f.rises);
    public static final KeyDispatchDataCodec<RiseFunction> CODEC = KeyDispatchDataCodec.of(DATA_CODEC);

    /** Half the width of the chart in chunks: no rise reaches past the edge. */
    private static final int HALF = PlanetRecipe.EDGE / 16 + 2;

    private final List<Rise> rises;
    /** Those of each chunk; null where there are none, which is nearly everywhere. */
    private final Rise[][] near = new Rise[4 * HALF * HALF][];

    public RiseFunction(List<Rise> rises) {
        this.rises = List.copyOf(rises);
        for (int cx = -HALF; cx < HALF; cx++) for (int cz = -HALF; cz < HALF; cz++) {
            List<Rise> in = Rise.in(this.rises, cx, cz);
            if (!in.isEmpty()) near[(cx + HALF) * 2 * HALF + cz + HALF] = in.toArray(Rise[]::new);
        }
    }

    @Override
    public double compute(FunctionContext context) {
        int x = context.blockX(), z = context.blockZ(), cx = (x >> 4) + HALF, cz = (z >> 4) + HALF;
        if (cx < 0 || cz < 0 || cx >= 2 * HALF || cz >= 2 * HALF) return -1;
        Rise[] here = near[cx * 2 * HALF + cz];
        if (here == null) return -1;
        for (Rise r : here) if (r.solid(x, context.blockY(), z)) return 1;
        return -1;
    }

    @Override
    public double minValue() {
        return -1;
    }

    @Override
    public double maxValue() {
        return 1;
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {
        return CODEC;
    }
}
