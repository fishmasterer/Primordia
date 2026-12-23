package dev.primordia.neoforge.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.terrain.Dressing;
import dev.primordia.core.terrain.DressingField;
import dev.primordia.core.terrain.Land;
import dev.primordia.core.terrain.LandForm;
import dev.primordia.core.terrain.Region;
import dev.primordia.core.terrain.StampField;
import dev.primordia.core.terrain.TerrainScript;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

import java.util.List;
import java.util.Optional;

/**
 * The density function {@code primordia:terrain_script}: a planet's ground height with its {@link TerrainScript}'s
 * stamps and landing pads on it (docs/planet-terrain-plan.md, layer 2).
 *
 * <pre>{ "type": "primordia:terrain_script", "plain": &lt;the plain ground&gt;, "seed": "primordia:hush/stamps",
 *   "layers": [ ... ], "pads": [ ... ], "set": [ ... ], "land": { ... }, "dressing": { ... }, "regions": [ ... ] }</pre>
 *
 * The last four are for rolled planets (docs/generated-planets.md) and may be left out. A script with {@code land}
 * draws its own plain ground from its own seed, and {@code plain} and {@code seed} do nothing.
 *
 * {@code plain} and the result are in the game's offset units (ground at y = 128 + 128 * offset). {@code plain} must
 * depend on x and z only and hold no cache marker, since a pad asks it for the ground at its centre from anywhere
 * near. {@code seed} names a noise used only to tell worlds and planets apart: the world generator seeds every noise
 * from the world seed and the noise's name, and a few samples of it salt the stamps.
 */
public final class TerrainScriptFunction implements DensityFunction, DressingField.Lie {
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
            FILL.optionalFieldOf("fill").forGetter(l -> Optional.ofNullable(l.fill()))
    ).apply(i, (name, kind, cell, chance, minRadius, maxRadius, bias, relief, maxRelief, wobble, width, field, fieldScale, paints, fill) ->
            new TerrainScript.Layer(name, kind, cell, chance, minRadius, maxRadius, bias, relief, maxRelief, wobble, width, field, fieldScale, paints, fill.orElse(null))));

    static final Codec<TerrainScript.Pad> PAD = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("x").forGetter(TerrainScript.Pad::x),
            Codec.INT.fieldOf("z").forGetter(TerrainScript.Pad::z),
            Codec.INT.fieldOf("radius").forGetter(TerrainScript.Pad::radius),
            Codec.INT.fieldOf("ease").forGetter(TerrainScript.Pad::ease),
            Codec.INT.optionalFieldOf("min_y", -64).forGetter(TerrainScript.Pad::minY)
    ).apply(i, TerrainScript.Pad::new));

    private static final Codec<TerrainScript.Set> SET = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("layer").forGetter(TerrainScript.Set::layer),
            Codec.INT.fieldOf("x").forGetter(TerrainScript.Set::x),
            Codec.INT.fieldOf("z").forGetter(TerrainScript.Set::z),
            Codec.DOUBLE.fieldOf("radius").forGetter(TerrainScript.Set::radius),
            Codec.DOUBLE.fieldOf("relief").forGetter(TerrainScript.Set::relief)
    ).apply(i, TerrainScript.Set::new));

    /** A land form: written only when it is not plain, so a planet saved before there were forms reads and writes as it did. */
    private static final Codec<LandForm> FORM = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.xmap(LandForm.Kind::byId, LandForm.Kind::id).fieldOf("kind").forGetter(LandForm::kind),
            Codec.DOUBLE.optionalFieldOf("a", 0.0).forGetter(LandForm::a),
            Codec.DOUBLE.optionalFieldOf("b", 0.0).forGetter(LandForm::b),
            Codec.DOUBLE.optionalFieldOf("c", 0.0).forGetter(LandForm::c)
    ).apply(i, LandForm::new));

    private static final Codec<Land> LAND = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.fieldOf("seed").forGetter(Land::seed),
            Codec.DOUBLE.fieldOf("low").forGetter(Land::low),
            Codec.DOUBLE.fieldOf("mid").forGetter(Land::mid),
            Codec.DOUBLE.fieldOf("high").forGetter(Land::high),
            Codec.INT.fieldOf("scale").forGetter(Land::scale),
            Codec.DOUBLE.optionalFieldOf("hills", 0.0).forGetter(Land::hills),
            Codec.INT.optionalFieldOf("hill_scale", 48).forGetter(Land::hillScale),
            Codec.DOUBLE.optionalFieldOf("warp", 0.0).forGetter(Land::warp),
            Codec.DOUBLE.optionalFieldOf("peaks", 0.0).forGetter(Land::peaks),
            Codec.DOUBLE.optionalFieldOf("range", 0.0).forGetter(Land::range),
            Codec.DOUBLE.optionalFieldOf("terrace", 0.0).forGetter(Land::terrace),
            FORM.optionalFieldOf("form", LandForm.PLAIN).forGetter(Land::form)
    ).apply(i, Land::new));

    private static final Codec<Dressing.Patch> PATCH = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("block").forGetter(Dressing.Patch::block),
            Codec.STRING.optionalFieldOf("layer", "").forGetter(Dressing.Patch::layer),
            Codec.DOUBLE.fieldOf("share").forGetter(Dressing.Patch::share),
            Codec.INT.fieldOf("scale").forGetter(Dressing.Patch::scale)
    ).apply(i, Dressing.Patch::new));

    private static final Codec<Dressing.Band> BAND = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("block").forGetter(Dressing.Band::block),
            Codec.INT.fieldOf("thick").forGetter(Dressing.Band::thick)
    ).apply(i, Dressing.Band::new));

    private static final Codec<Dressing.Thing> THING = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("name").forGetter(Dressing.Thing::name),
            Codec.STRING.xmap(Dressing.Shape::byName, k -> k.name().toLowerCase(java.util.Locale.ROOT)).fieldOf("shape").forGetter(Dressing.Thing::shape),
            Codec.STRING.fieldOf("body").forGetter(Dressing.Thing::body),
            Codec.STRING.optionalFieldOf("accent", "").forGetter(Dressing.Thing::accent),
            Codec.DOUBLE.fieldOf("count").forGetter(Dressing.Thing::count),
            Codec.INT.fieldOf("min").forGetter(Dressing.Thing::min),
            Codec.INT.fieldOf("max").forGetter(Dressing.Thing::max),
            Codec.DOUBLE.optionalFieldOf("field", 1.0).forGetter(Dressing.Thing::field),
            Codec.INT.optionalFieldOf("scale", 0).forGetter(Dressing.Thing::scale),
            Codec.BOOL.optionalFieldOf("wet", false).forGetter(Dressing.Thing::wet)
    ).apply(i, Dressing.Thing::new));

    private static final Codec<Dressing> DRESSING = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.optionalFieldOf("top", "").forGetter(Dressing::top),
            Codec.STRING.optionalFieldOf("under", "").forGetter(Dressing::under),
            Codec.STRING.optionalFieldOf("bed", "").forGetter(Dressing::bed),
            Codec.INT.optionalFieldOf("sea", Dressing.NO_SEA).forGetter(Dressing::sea),
            PATCH.listOf().optionalFieldOf("patches", List.of()).forGetter(Dressing::patches),
            Codec.STRING.optionalFieldOf("steep", "").forGetter(Dressing::steep),
            Codec.DOUBLE.optionalFieldOf("slope", 0.0).forGetter(Dressing::slope),
            BAND.listOf().optionalFieldOf("bands", List.of()).forGetter(Dressing::bands),
            THING.listOf().optionalFieldOf("things", List.of()).forGetter(Dressing::things)
    ).apply(i, Dressing::new));

    private static final Codec<Region.Where> WHERE = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.optionalFieldOf("layer", "").forGetter(Region.Where::layer),
            Codec.DOUBLE.optionalFieldOf("within", 0.0).forGetter(Region.Where::within),
            Codec.DOUBLE.optionalFieldOf("share", 1.0).forGetter(Region.Where::share),
            Codec.INT.optionalFieldOf("scale", 0).forGetter(Region.Where::scale),
            Codec.DOUBLE.optionalFieldOf("above", Region.Where.NO_FLOOR).forGetter(Region.Where::above),
            Codec.DOUBLE.optionalFieldOf("below", Region.Where.NO_ROOF).forGetter(Region.Where::below)
    ).apply(i, Region.Where::new));

    private static final Codec<Region> REGION = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("name").forGetter(Region::name),
            WHERE.fieldOf("where").forGetter(Region::where),
            DRESSING.fieldOf("dressing").forGetter(Region::dressing),
            Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("swaps", java.util.Map.of()).forGetter(Region::swaps),
            Codec.INT.fieldOf("sky_color").forGetter(Region::sky),
            Codec.INT.fieldOf("fog_color").forGetter(Region::fog)
    ).apply(i, Region::new));

    /** A whole terrain script. The one place its fields are listed: a planet's data file and a saved {@code PlanetRecipe} both use it. */
    public static final MapCodec<TerrainScript> SCRIPT = RecordCodecBuilder.mapCodec(i -> i.group(
            LAYER.listOf().optionalFieldOf("layers", List.of()).forGetter(TerrainScript::layers),
            PAD.listOf().optionalFieldOf("pads", List.of()).forGetter(TerrainScript::pads),
            SET.listOf().optionalFieldOf("set", List.of()).forGetter(TerrainScript::set),
            LAND.optionalFieldOf("land").forGetter(s -> Optional.ofNullable(s.land())),
            DRESSING.optionalFieldOf("dressing").forGetter(s -> Optional.ofNullable(s.dressing())),
            REGION.listOf().optionalFieldOf("regions", List.of()).forGetter(TerrainScript::regions) // none in recipes from before planets had them
    ).apply(i, (layers, pads, set, land, dressing, regions) -> new TerrainScript(layers, pads, set, land.orElse(null), dressing.orElse(null), regions)));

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
    private final DressingField dress;
    /** The plain ground at each pad's centre, worked out when first asked. NaN until then. */
    private final double[] padGround;

    public TerrainScriptFunction(DensityFunction plain, DensityFunction.NoiseHolder seed, TerrainScript script) {
        this.plain = plain;
        this.seed = seed;
        this.script = script;
        this.field = new StampField(script, salt(seed));
        this.dress = script.dressing() == null ? null : new DressingField(field);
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

    /** The planet's blocks, rocks and plants, if its script says any. */
    public Optional<DressingField> dress() {
        return Optional.ofNullable(dress);
    }

    /** The plain ground's height at x, z, in blocks, before stamps and pads. */
    public double plainGround(int x, int z) {
        if (script.land() != null) return script.land().at(x, z);
        return blocks(plain.compute(new SinglePointContext(x, 0, z)));
    }

    /** The finished ground's height at x, z, in blocks, before caves and roughness. */
    @Override
    public double height(int x, int z) {
        return field.ground(x, z, plainGround(x, z), this::padGround);
    }

    @Override
    public double slope(int x, int z) {
        return Math.hypot(height(x + 2, z) - height(x - 2, z), height(x, z + 2) - height(x, z - 2)) / 4;
    }

    private static double blocks(double offset) {
        return 128 + 128 * offset;
    }

    @Override
    public double compute(FunctionContext context) {
        int x = context.blockX(), z = context.blockZ();
        double ground = field.ground(x, z, script.land() != null ? script.land().at(x, z) : blocks(plain.compute(context)), this::padGround);
        return (ground - 128) / 128;
    }

    private double padGround(int index, TerrainScript.Pad pad) {
        double g = padGround[index];
        if (Double.isNaN(g)) {
            // A race here writes the same number twice.
            g = plainGround(pad.x(), pad.z());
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
        return (script.land() != null ? (script.land().min() - 128) / 128 : plain.minValue()) - script.maxDrop() / 128;
    }

    @Override
    public double maxValue() {
        return (script.land() != null ? (script.land().max() - 128) / 128 : plain.maxValue()) + script.maxRise() / 128;
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {
        return CODEC;
    }
}
