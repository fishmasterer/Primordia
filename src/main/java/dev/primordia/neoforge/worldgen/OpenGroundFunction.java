package dev.primordia.neoforge.worldgen;

import com.mojang.serialization.MapCodec;
import dev.primordia.core.terrain.StampField;
import dev.primordia.core.terrain.TerrainScript;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

import java.util.List;

/**
 * The density function {@code primordia:open_ground}: 1 on open land, falling to 0 on a landing pad. A planet
 * multiplies its rough 3D ground by it, so the overhangs and bumps that make the land interesting leave a pad level.
 *
 * <pre>{ "type": "primordia:open_ground", "pads": [ ... ] }</pre>
 */
public record OpenGroundFunction(List<TerrainScript.Pad> pads) implements DensityFunction.SimpleFunction {
    public static final MapCodec<OpenGroundFunction> DATA_CODEC =
            TerrainScriptFunction.PAD.listOf().fieldOf("pads").xmap(OpenGroundFunction::new, OpenGroundFunction::pads);
    public static final KeyDispatchDataCodec<OpenGroundFunction> CODEC = KeyDispatchDataCodec.of(DATA_CODEC);

    public OpenGroundFunction {
        pads = List.copyOf(pads);
    }

    @Override
    public double compute(FunctionContext context) {
        return 1 - StampField.padWeight(pads, context.blockX(), context.blockZ());
    }

    @Override
    public double minValue() {
        return 0;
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
