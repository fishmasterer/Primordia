package dev.primordia.neoforge.worldgen;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Decoder;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.Site;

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

    // Sixteen fields is the most a group takes: whatever comes next goes inside one of these.
    private static final Codec<PlanetRecipe> FIELDS = RecordCodecBuilder.create(i -> i.group(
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
