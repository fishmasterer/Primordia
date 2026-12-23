package dev.primordia.neoforge.worldgen;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Decoder;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.mojang.serialization.MapCodec;
import dev.primordia.core.galaxy.PlanetCharacter;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.Site;
import dev.primordia.core.terrain.PlanetDepth;
import dev.primordia.core.terrain.Rise;

/** How a {@link PlanetRecipe} is saved. The whole recipe is kept, so changing how planets are rolled never changes one already visited. */
public final class PlanetRecipes {
    private PlanetRecipes() {}

    private static final Codec<PlanetId> ID = Codec.STRING.comapFlatMap(
            s -> PlanetId.ofDimension(s).map(DataResult::success).orElseGet(() -> DataResult.error(() -> "Not a planet's id: " + s)), PlanetId::dimension);

    private static final Codec<PlanetRecipe.Palette> PALETTE = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("rock").forGetter(PlanetRecipe.Palette::rock),
            Codec.STRING.fieldOf("surface").forGetter(PlanetRecipe.Palette::surface),
            Codec.STRING.fieldOf("under").forGetter(PlanetRecipe.Palette::under)
    ).apply(i, PlanetRecipe.Palette::new));

    private static final Codec<PlanetRecipe.Ground> GROUND = RecordCodecBuilder.create(i -> i.group(
            Codec.DOUBLE.fieldOf("height").forGetter(PlanetRecipe.Ground::height),
            Codec.DOUBLE.fieldOf("swell").forGetter(PlanetRecipe.Ground::swell),
            Codec.DOUBLE.fieldOf("hills").forGetter(PlanetRecipe.Ground::hills),
            Codec.DOUBLE.fieldOf("rough").forGetter(PlanetRecipe.Ground::rough)
    ).apply(i, PlanetRecipe.Ground::new));

    private static final Codec<PlanetRecipe.Life> LIFE = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("family").forGetter(PlanetRecipe.Life::family),
            Codec.INT.fieldOf("species").forGetter(PlanetRecipe.Life::species),
            Codec.BOOL.optionalFieldOf("apex", false).forGetter(PlanetRecipe.Life::apex),
            Codec.INT.optionalFieldOf("lair_x", 0).forGetter(PlanetRecipe.Life::lairX),
            Codec.INT.optionalFieldOf("lair_z", 0).forGetter(PlanetRecipe.Life::lairZ),
            Codec.INT.listOf().optionalFieldOf("homes", java.util.List.of()).forGetter(PlanetRecipe.Life::homes) // none in recipes from before creatures had home regions
    ).apply(i, PlanetRecipe.Life::new));

    private static final Codec<Site.Kind> SITE_KIND = Codec.STRING.comapFlatMap(
            s -> Site.Kind.byId(s).map(DataResult::success).orElseGet(() -> DataResult.error(() -> "No kind of site called " + s)), Site.Kind::id);

    private static final Codec<Site> SITE = RecordCodecBuilder.create(i -> i.group(
            SITE_KIND.fieldOf("kind").forGetter(Site::kind),
            Codec.INT.fieldOf("x").forGetter(Site::x),
            Codec.INT.fieldOf("z").forGetter(Site::z),
            Codec.INT.optionalFieldOf("turn", 0).forGetter(Site::turn),
            Codec.LONG.fieldOf("seed").forGetter(Site::seed)
    ).apply(i, Site::new));

    private static <E extends Enum<E>> Codec<E> named(Class<E> of) {
        return Codec.STRING.comapFlatMap(s -> PlanetCharacter.byId(of, s).map(DataResult::success)
                .orElseGet(() -> DataResult.error(() -> "No " + of.getSimpleName() + " called " + s)), e -> e.name().toLowerCase(java.util.Locale.ROOT));
    }

    private static final Codec<PlanetCharacter.Place> PLACE = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("x").forGetter(PlanetCharacter.Place::x),
            Codec.INT.fieldOf("z").forGetter(PlanetCharacter.Place::z),
            Codec.INT.optionalFieldOf("turn", 0).forGetter(PlanetCharacter.Place::turn),
            Codec.INT.fieldOf("size").forGetter(PlanetCharacter.Place::size),
            Codec.INT.optionalFieldOf("nation", 0).forGetter(PlanetCharacter.Place::nation)
    ).apply(i, PlanetCharacter.Place::new));

    private static final Codec<PlanetCharacter.People> PEOPLE = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.fieldOf("seed").forGetter(PlanetCharacter.People::seed),
            Codec.STRING.fieldOf("body").forGetter(PlanetCharacter.People::body),
            Codec.INT.fieldOf("coat").forGetter(PlanetCharacter.People::coat),
            PLACE.listOf().fieldOf("places").forGetter(PlanetCharacter.People::places)
    ).apply(i, PlanetCharacter.People::new));

    private static final Codec<PlanetCharacter.Day> DAY = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("length").forGetter(PlanetCharacter.Day::length),
            named(PlanetCharacter.Spin.class).optionalFieldOf("spin", PlanetCharacter.Spin.TURNING).forGetter(PlanetCharacter.Day::spin)
    ).apply(i, PlanetCharacter.Day::new));

    private static final Codec<PlanetCharacter.Moon> MOON = RecordCodecBuilder.create(i -> i.group(
            Codec.DOUBLE.fieldOf("size").forGetter(PlanetCharacter.Moon::size),
            Codec.INT.fieldOf("colour").forGetter(PlanetCharacter.Moon::colour),
            Codec.INT.fieldOf("days").forGetter(PlanetCharacter.Moon::days)
    ).apply(i, PlanetCharacter.Moon::new));

    private static final Codec<PlanetCharacter.Ring> RING = RecordCodecBuilder.create(i -> i.group(
            named(PlanetCharacter.RingKind.class).fieldOf("kind").forGetter(PlanetCharacter.Ring::kind),
            Codec.INT.optionalFieldOf("colour", 0).forGetter(PlanetCharacter.Ring::colour),
            Codec.INT.optionalFieldOf("tilt", 0).forGetter(PlanetCharacter.Ring::tilt)
    ).apply(i, PlanetCharacter.Ring::new));

    private static final Codec<PlanetCharacter.Giant> GIANT = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("colour").forGetter(PlanetCharacter.Giant::colour),
            Codec.INT.fieldOf("bands").forGetter(PlanetCharacter.Giant::bands),
            Codec.DOUBLE.fieldOf("size").forGetter(PlanetCharacter.Giant::size)
    ).apply(i, PlanetCharacter.Giant::new));

    private static final Codec<PlanetCharacter.Sky> SKY = RecordCodecBuilder.create(i -> i.group(
            MOON.listOf().optionalFieldOf("moons", java.util.List.of()).forGetter(PlanetCharacter.Sky::moons),
            RING.optionalFieldOf("ring", PlanetCharacter.Ring.NONE).forGetter(PlanetCharacter.Sky::ring),
            Codec.BOOL.optionalFieldOf("second_sun", false).forGetter(PlanetCharacter.Sky::secondSun),
            GIANT.optionalFieldOf("giant").forGetter(PlanetCharacter.Sky::giant)
    ).apply(i, PlanetCharacter.Sky::new));

    private static final Codec<PlanetCharacter.Weather> WEATHER = RecordCodecBuilder.create(i -> i.group(
            named(PlanetCharacter.WeatherKind.class).fieldOf("kind").forGetter(PlanetCharacter.Weather::kind),
            Codec.DOUBLE.optionalFieldOf("share", 0.0).forGetter(PlanetCharacter.Weather::share),
            Codec.BOOL.optionalFieldOf("aurora", false).forGetter(PlanetCharacter.Weather::aurora)
    ).apply(i, PlanetCharacter.Weather::new));

    /** A planet's character (since runtime_planets v2). Every part but its tech is optional, so a later part can be added the same way. */
    static final Codec<PlanetCharacter> CHARACTER = RecordCodecBuilder.create(i -> i.group(
            named(PlanetCharacter.Tech.class).fieldOf("tech").forGetter(PlanetCharacter::tech),
            PEOPLE.optionalFieldOf("people").forGetter(PlanetCharacter::people),
            DAY.optionalFieldOf("day", PlanetCharacter.Day.HOME_DAY).forGetter(PlanetCharacter::day),
            SKY.optionalFieldOf("sky", PlanetCharacter.Sky.EMPTY).forGetter(PlanetCharacter::sky),
            WEATHER.optionalFieldOf("weather", PlanetCharacter.Weather.CLEAR).forGetter(PlanetCharacter::weather),
            named(PlanetCharacter.Grade.class).optionalFieldOf("grade", PlanetCharacter.Grade.FAIR).forGetter(PlanetCharacter::grade),
            Codec.BOOL.optionalFieldOf("giant", false).forGetter(PlanetCharacter::giant),
            named(PlanetCharacter.Ecology.class).optionalFieldOf("ecology", PlanetCharacter.Ecology.PLAIN).forGetter(PlanetCharacter::ecology)
    ).apply(i, PlanetCharacter::new));

    /**
     * A character that doesn't read (a part from a later version, a broken file) is logged and dropped, never the
     * planet with it: the recipe loads with none, as one from before characters, and is dealt one again as it opens.
     */
    private static final Codec<java.util.Optional<PlanetCharacter>> LENIENT_CHARACTER = Codec.of(
            new com.mojang.serialization.Encoder<>() {
                @Override
                public <T> DataResult<T> encode(java.util.Optional<PlanetCharacter> input, DynamicOps<T> ops, T prefix) {
                    return input.map(c -> CHARACTER.encode(c, ops, prefix)).orElseGet(() -> DataResult.success(prefix));
                }
            },
            new Decoder<>() {
                @Override
                public <T> DataResult<Pair<java.util.Optional<PlanetCharacter>, T>> decode(DynamicOps<T> ops, T input) {
                    DataResult<Pair<PlanetCharacter, T>> read;
                    try {
                        read = CHARACTER.decode(ops, input);
                    } catch (IllegalArgumentException e) {
                        read = DataResult.error(e::getMessage);
                    }
                    if (read.result().isPresent()) return DataResult.success(read.result().get().mapFirst(java.util.Optional::of));
                    LOG.warn("Primordia drops a planet character it can't read, and keeps the planet: {}", read.error().map(DataResult.Error::message).orElse("?"));
                    return DataResult.success(Pair.of(java.util.Optional.empty(), input));
                }
            });

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** For tests: reads a character on its own, as the recipe does. */
    public static java.util.Optional<PlanetCharacter> forTestsReadCharacter(net.minecraft.nbt.Tag tag) {
        return LENIENT_CHARACTER.parse(net.minecraft.nbt.NbtOps.INSTANCE, tag).getOrThrow();
    }

    private static final Codec<PlanetDepth.Caves> CAVES = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.xmap(PlanetDepth.Style::byId, PlanetDepth.Style::id).fieldOf("style").forGetter(PlanetDepth.Caves::style),
            Codec.DOUBLE.fieldOf("halls").forGetter(PlanetDepth.Caves::halls),
            Codec.DOUBLE.fieldOf("tunnels").forGetter(PlanetDepth.Caves::tunnels),
            Codec.DOUBLE.fieldOf("mouths").forGetter(PlanetDepth.Caves::mouths),
            Codec.DOUBLE.fieldOf("threads").forGetter(PlanetDepth.Caves::threads),
            Codec.DOUBLE.fieldOf("wide").forGetter(PlanetDepth.Caves::wide),
            Codec.DOUBLE.fieldOf("tall").forGetter(PlanetDepth.Caves::tall)
    ).apply(i, PlanetDepth.Caves::new));

    static final Codec<Rise> RISE = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.xmap(Rise.Kind::byId, Rise.Kind::id).fieldOf("kind").forGetter(Rise::kind),
            Codec.INT.fieldOf("x").forGetter(Rise::x),
            Codec.INT.fieldOf("z").forGetter(Rise::z),
            Codec.INT.fieldOf("base").forGetter(Rise::base),
            Codec.INT.fieldOf("top").forGetter(Rise::top),
            Codec.INT.fieldOf("radius").forGetter(Rise::radius),
            Codec.DOUBLE.optionalFieldOf("turn", 0.0).forGetter(Rise::turn),
            Codec.LONG.fieldOf("seed").forGetter(Rise::seed)
    ).apply(i, Rise::new));

    /** Unlike a character, a depth that doesn't read is an error: without it a planet's new chunks would not meet the ones already made. */
    private static final Codec<PlanetDepth> DEPTH = RecordCodecBuilder.create(i -> i.group(
            CAVES.fieldOf("caves").forGetter(PlanetDepth::caves),
            RISE.listOf().optionalFieldOf("rises", java.util.List.of()).forGetter(PlanetDepth::rises)
    ).apply(i, PlanetDepth::new));

    // Sixteen fields is the most a group takes: whatever comes next goes in OUTER, beside this one.
    private static final MapCodec<PlanetRecipe> FIRST = RecordCodecBuilder.mapCodec(i -> i.group(
            ID.fieldOf("id").forGetter(PlanetRecipe::id),
            Codec.STRING.fieldOf("name").forGetter(PlanetRecipe::name),
            Codec.LONG.fieldOf("seed").forGetter(PlanetRecipe::seed),
            Codec.STRING.fieldOf("archetype").forGetter(PlanetRecipe::archetype),
            Codec.DOUBLE.fieldOf("gravity").forGetter(PlanetRecipe::gravity),
            Codec.STRING.listOf().fieldOf("hazards").forGetter(PlanetRecipe::hazards),
            Codec.INT.fieldOf("sea_level").forGetter(PlanetRecipe::seaLevel),
            Codec.STRING.fieldOf("fluid").forGetter(PlanetRecipe::fluid),
            PALETTE.fieldOf("palette").forGetter(PlanetRecipe::palette),
            Codec.INT.fieldOf("sky_color").forGetter(PlanetRecipe::skyColor),
            Codec.INT.fieldOf("fog_color").forGetter(PlanetRecipe::fogColor),
            GROUND.fieldOf("ground").forGetter(PlanetRecipe::ground),
            TerrainScriptFunction.SCRIPT.codec().fieldOf("script").forGetter(PlanetRecipe::script),
            LIFE.optionalFieldOf("life", PlanetRecipe.Life.NONE).forGetter(PlanetRecipe::life), // none in recipes from before planets had life
            Codec.STRING.optionalFieldOf("kind", "").forGetter(PlanetRecipe::kind),
            SITE.listOf().optionalFieldOf("sites", java.util.List.of()).forGetter(PlanetRecipe::sites) // none in recipes from before there were any
    ).apply(i, PlanetRecipe::new));

    private static final Codec<PlanetRecipe> FIELDS = RecordCodecBuilder.create(i -> i.group(
            FIRST.forGetter(r -> r),
            LENIENT_CHARACTER.optionalFieldOf("character", java.util.Optional.empty()).forGetter(PlanetRecipe::dealt), // none in recipes from before planets had one
            DEPTH.optionalFieldOf("depth").forGetter(PlanetRecipe::deep) // none in recipes from before planets had their own caves
    ).apply(i, (r, c, d) -> {
        PlanetRecipe with = c.map(r::withCharacter).orElse(r);
        return d.map(with::withDepth).orElse(with);
    }));

    /** Reads a recipe; one whose numbers make no planet is an error to skip, not a crash. */
    public static final Codec<PlanetRecipe> CODEC = Codec.of(FIELDS, new Decoder<>() {
        @Override
        public <T> DataResult<Pair<PlanetRecipe, T>> decode(DynamicOps<T> ops, T input) {
            try {
                return FIELDS.decode(ops, input);
            } catch (IllegalArgumentException e) {
                return DataResult.error(e::getMessage);
            }
        }
    });
}
