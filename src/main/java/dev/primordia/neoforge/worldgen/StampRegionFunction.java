package dev.primordia.neoforge.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.terrain.StampField;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * The density function {@code primordia:stamp_region}: 1 where a spot belongs to one layer of a planet's terrain
 * script, 0 elsewhere (docs/planet-terrain-plan.md, layer 4). A planet's noise router hands it to the biome source
 * as "erosion" or "ridges", so a region's biome lies exactly where its shapes are: the crater biome on the craters.
 *
 * <pre>{ "type": "primordia:stamp_region", "script": "primordia:hush/offset", "layer": "spires", "measure": "field" }</pre>
 *
 * {@code script} is the planet's offset function, which holds its {@code primordia:terrain_script}. {@code measure}
 * is {@code field} (inside one of the layer's fields, where its stamps gather) or {@code cover} (on one of its
 * stamps, out to {@code within} of its radius).
 */
public final class StampRegionFunction implements DensityFunction {
    public static final MapCodec<StampRegionFunction> DATA_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            DensityFunction.HOLDER_HELPER_CODEC.fieldOf("script").forGetter(f -> f.script),
            Codec.STRING.fieldOf("layer").forGetter(f -> f.layer),
            Codec.STRING.fieldOf("measure").forGetter(f -> f.cover ? "cover" : "field"),
            Codec.DOUBLE.optionalFieldOf("within", 1.0).forGetter(f -> f.within)
    ).apply(i, (script, layer, measure, within) -> new StampRegionFunction(script, layer, measure.equals("cover"), within)));
    public static final KeyDispatchDataCodec<StampRegionFunction> CODEC = KeyDispatchDataCodec.of(DATA_CODEC);

    private final DensityFunction script;
    private final String layer;
    private final boolean cover;
    private final double within;
    /** The planet's stamps and this layer's place among them, found on first use (the script is not bound while data loads). */
    private volatile StampField field;
    private volatile int index = -1;

    public StampRegionFunction(DensityFunction script, String layer, boolean cover, double within) {
        this.script = script;
        this.layer = layer;
        this.cover = cover;
        this.within = within;
    }

    private StampField field() {
        StampField f = field;
        if (f == null) {
            TerrainScriptFunction[] found = new TerrainScriptFunction[1];
            script.mapAll(fn -> {
                if (fn instanceof TerrainScriptFunction t) found[0] = t;
                return fn;
            });
            if (found[0] == null) throw new IllegalStateException("primordia:stamp_region: its script holds no primordia:terrain_script");
            f = found[0].field();
            index = f.layer(layer);
            if (index < 0) throw new IllegalStateException("primordia:stamp_region: the script has no layer called " + layer);
            field = f;
        }
        return f;
    }

    @Override
    public double compute(FunctionContext context) {
        StampField f = field();
        boolean in = cover ? f.covered(index, context.blockX(), context.blockZ(), within) : f.inField(index, context.blockX(), context.blockZ());
        return in ? 1 : 0;
    }

    @Override
    public void fillArray(double[] array, ContextProvider provider) {
        provider.fillAllDirectly(array, this);
    }

    @Override
    public DensityFunction mapAll(Visitor visitor) {
        return visitor.apply(new StampRegionFunction(script.mapAll(visitor), layer, cover, within));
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
