package dev.primordia.neoforge.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.terrain.StampField;
import dev.primordia.core.terrain.TerrainScript;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

import java.util.List;

/**
 * The density function {@code primordia:terrain_script}: a planet's ground height with its {@link TerrainScript}'s
 * stamps and landing pads on it (docs/planet-terrain-plan.md, layer 2).
 *
 * <pre>{ "type": "primordia:terrain_script", "plain": &lt;the plain ground&gt;, "seed": "primordia:hush/stamps",
 *   "layers": [ ... ], "pads": [ ... ] }</pre>
 *
 * {@code plain} and the result are in the game's offset units (ground at y = 128 + 128 * offset). {@code plain} must
 * depend on x and z only and hold no cache marker, since a pad asks it for the ground at its centre from anywhere
 * near. {@code seed} names a noise used only to tell worlds and planets apart: the world generator seeds every noise
 * from the world seed and the noise's name, and a few samples of it salt the stamps.
 */
public final class TerrainScriptFunction implements DensityFunction {
    private static final Codec<TerrainScript.Kind> KIND = Codec.STRING.xmap(TerrainScript.Kind::byName, k -> k.name().toLowerCase(java.util.Locale.ROOT));

    private static final Codec<TerrainScript.Paint> PAINT = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.xmap(TerrainScript.Zone::byName, z -> z.name().toLowerCase(java.util.Locale.ROOT)).fieldOf("zone").forGetter(TerrainScript.Paint::zone),
            Codec.STRING.fieldOf("block").forGetter(TerrainScript.Paint::block),
            Codec.INT.optionalFieldOf("depth", 1).forGetter(TerrainScript.Paint::depth),
            Codec.DOUBLE.optionalFieldOf("cover", 1.0).forGetter(TerrainScript.Paint::cover)
    ).apply(i, TerrainScript.Paint::new));

    private static final Codec<TerrainScript.Fill> FILL = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("block").forGetter(TerrainScript.Fill::block),
            Codec.DOUBLE.fieldOf("share").forGetter(TerrainScript.Fill::share)
    ).apply(i, TerrainScript.Fill::new));

    private static final Codec<TerrainScript.Layer> LAYER = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("name").forGetter(TerrainScript.Layer::name),
            KIND.fieldOf("kind").forGetter(TerrainScript.Layer::kind),
            Codec.INT.fieldOf("cell").forGetter(TerrainScript.Layer::cell),
            Codec.DOUBLE.fieldOf("chance").forGetter(TerrainScript.Layer::chance),
            Codec.DOUBLE.fieldOf("min_radius").forGetter(TerrainScript.Layer::minRadius),
            Codec.DOUBLE.fieldOf("max_radius").forGetter(TerrainScript.Layer::maxRadius),
            Codec.DOUBLE.optionalFieldOf("bias", 1.0).forGetter(TerrainScript.Layer::bias),
            Codec.DOUBLE.fieldOf("relief").forGetter(TerrainScript.Layer::relief),
            Codec.DOUBLE.fieldOf("max_relief").forGetter(TerrainScript.Layer::maxRelief),
            Codec.DOUBLE.optionalFieldOf("wobble", 0.0).forGetter(TerrainScript.Layer::wobble),
            Codec.DOUBLE.optionalFieldOf("width", 0.0).forGetter(TerrainScript.Layer::width),
            Codec.DOUBLE.optionalFieldOf("field", 1.0).forGetter(TerrainScript.Layer::field),
            Codec.INT.optionalFieldOf("field_scale", 0).forGetter(TerrainScript.Layer::fieldScale),
            PAINT.listOf().optionalFieldOf("paints", List.of()).forGetter(TerrainScript.Layer::paints),
            FILL.optionalFieldOf("fill").forGetter(l -> java.util.Optional.ofNullable(l.fill()))
    ).apply(i, (name, kind, cell, chance, minRadius, maxRadius, bias, relief, maxRelief, wobble, width, field, fieldScale, paints, fill) ->
            new TerrainScript.Layer(name, kind, cell, chance, minRadius, maxRadius, bias, relief, maxRelief, wobble, width, field, fieldScale, paints, fill.orElse(null))));

    static final Codec<TerrainScript.Pad> PAD = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("x").forGetter(TerrainScript.Pad::x),
            Codec.INT.fieldOf("z").forGetter(TerrainScript.Pad::z),
            Codec.INT.fieldOf("radius").forGetter(TerrainScript.Pad::radius),
            Codec.INT.fieldOf("ease").forGetter(TerrainScript.Pad::ease),
            Codec.INT.optionalFieldOf("min_y", -64).forGetter(TerrainScript.Pad::minY)
    ).apply(i, TerrainScript.Pad::new));

    /** A whole terrain script. The one place its fields are listed: a planet's data file and a saved {@code PlanetRecipe} both use it. */
    public static final MapCodec<TerrainScript> SCRIPT = RecordCodecBuilder.mapCodec(i -> i.group(
            LAYER.listOf().optionalFieldOf("layers", List.of()).forGetter(TerrainScript::layers),
            PAD.listOf().optionalFieldOf("pads", List.of()).forGetter(TerrainScript::pads)
    ).apply(i, TerrainScript::new));

    public static final MapCodec<TerrainScriptFunction> DATA_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            DensityFunction.HOLDER_HELPER_CODEC.fieldOf("plain").forGetter(f -> f.plain),
            DensityFunction.NoiseHolder.CODEC.fieldOf("seed").forGetter(f -> f.seed),
            SCRIPT.forGetter(f -> f.script)
    ).apply(i, TerrainScriptFunction::new));

    public static final KeyDispatchDataCodec<TerrainScriptFunction> CODEC = KeyDispatchDataCodec.of(DATA_CODEC);

    private final DensityFunction plain;
    private final DensityFunction.NoiseHolder seed;
    private final TerrainScript script;
    private final StampField field;
    /** The plain ground at each pad's centre, worked out when first asked. NaN until then. */
    private final double[] padGround;

    public TerrainScriptFunction(DensityFunction plain, DensityFunction.NoiseHolder seed, TerrainScript script) {
        this.plain = plain;
        this.seed = seed;
        this.script = script;
        this.field = new StampField(script, salt(seed));
        this.padGround = new double[script.pads().size()];
        java.util.Arrays.fill(padGround, Double.NaN);
    }

    /** A number that differs by world seed and by the seed noise's name. The same for every copy of this function in a world. */
    private static long salt(DensityFunction.NoiseHolder seed) {
        long salt = 0x1F83D9ABFB41BD6BL;
        for (int i = 0; i < 6; i++) {
            double v = seed.getValue(i * 7919.37 + 0.41, i * 104.73 + 0.17, i * -6113.59 + 0.83);
            salt = StampField.mix(salt ^ Double.doubleToLongBits(v));
        }
        return salt;
    }

    public TerrainScript script() {
        return script;
    }

    /** The stamps as this world lays them. */
    public StampField field() {
        return field;
    }

    /** The plain ground's height at x, z, in blocks, before stamps and pads. */
    public double plainGround(int x, int z) {
        return blocks(plain.compute(new SinglePointContext(x, 0, z)));
    }

    private static double blocks(double offset) {
        return 128 + 128 * offset;
    }

    @Override
    public double compute(FunctionContext context) {
        int x = context.blockX(), z = context.blockZ();
        double ground = field.ground(x, z, blocks(plain.compute(context)), this::padGround);
        return (ground - 128) / 128;
    }

    private double padGround(int index, TerrainScript.Pad pad) {
        double g = padGround[index];
        if (Double.isNaN(g)) {
            // A race here writes the same number twice.
            g = blocks(plain.compute(new SinglePointContext(pad.x(), 0, pad.z())));
            padGround[index] = g;
        }
        return g;
    }

    @Override
    public void fillArray(double[] array, ContextProvider provider) {
        provider.fillAllDirectly(array, this);
    }

    @Override
    public DensityFunction mapAll(Visitor visitor) {
        return visitor.apply(new TerrainScriptFunction(plain.mapAll(visitor), visitor.visitNoise(seed), script));
    }

    @Override
    public double minValue() {
        return plain.minValue() - script.maxDrop() / 128;
    }

    @Override
    public double maxValue() {
        return plain.maxValue() + script.maxRise() / 128;
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {
        return CODEC;
    }
}
