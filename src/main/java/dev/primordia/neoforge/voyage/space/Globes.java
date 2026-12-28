package dev.primordia.neoforge.voyage.space;

import dev.primordia.core.civ.TownLevel;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.deep.BallGround;
import dev.primordia.core.galaxy.deep.BallLook;
import dev.primordia.core.galaxy.deep.BallLooks;
import dev.primordia.core.galaxy.deep.BallMap;
import dev.primordia.core.galaxy.deep.BallSurvey;
import dev.primordia.core.galaxy.deep.CityLight;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.ship.FindShelf;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.Climates;
import dev.primordia.neoforge.voyage.Jumps;
import dev.primordia.neoforge.voyage.Landings;
import dev.primordia.neoforge.voyage.Planets;
import dev.primordia.neoforge.voyage.Voyage;
import dev.primordia.neoforge.voyage.people.EmpireCities;
import dev.primordia.neoforge.voyage.people.PlanetPeoples;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.neoforged.neoforge.common.Tags;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * What the planets of a star have on them that can be seen from the Deep (docs/the-deep.md, "How it looks"): their real
 * ground, worked out away from the server's own thread from their recipes, or for home and the story's planets from the
 * worlds the game makes, and the cities on them.
 */
public final class Globes {
    private Globes() {}

    /** So many planets' ground is kept, the last ones asked for: some 12 KB each. */
    private static final int KEPT = 256;

    private static final ServerScoped<Map<String, CompletableFuture<Optional<BallMap>>>> maps = ServerScoped.of(() -> new LinkedHashMap<>(16, 0.75f, true) { // memory-only: worked out from the recipes
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, CompletableFuture<Optional<BallMap>>> e) {
            return size() > KEPT;
        }
    });

    /** Rolls a star's planets and works out their ground and an empire's cities there. Call it when a ship sets out for a star or arrives. */
    static CompletableFuture<Void> prepare(MinecraftServer server, int star) {
        CompletableFuture<List<PlanetRecipe>> rolls = Landings.prepare(server, star);
        // Nothing to wait for where all of it is ready.
        return rolls.isDone() ? work(server, rolls.join()) : rolls.thenComposeAsync(r -> work(server, r), server);
    }

    private static CompletableFuture<Void> work(MinecraftServer server, List<PlanetRecipe> rolled) {
        List<CompletableFuture<?>> all = new ArrayList<>();
        for (PlanetRecipe r : rolled) {
            String id = r.id().dimension();
            // A planet kept from before stands as it was saved, not as it would be rolled today.
            Landings.rolled(server, id).ifPresent(own -> {
                all.add(maps.get().computeIfAbsent(id, k -> CompletableFuture.supplyAsync(() -> BallLooks.map(own, Globes::fromAfar), Util.backgroundExecutor())
                        .exceptionally(e -> {
                            com.mojang.logging.LogUtils.getLogger().error("Primordia could not draw the ground of {} for its globe", id, e);
                            return Optional.empty();
                        })));
                all.add(EmpireCities.foresee(server, own));
            });
        }
        return CompletableFuture.allOf(all.toArray(CompletableFuture[]::new));
    }

    /** A made planet's ground, if it is worked out by now. */
    static Optional<BallMap> map(String planet) {
        var made = maps.get().get(planet);
        return made == null ? Optional.empty() : made.getNow(Optional.empty());
    }

    // ---- the small ones on a ship's shelf ----------------------------------------------------------------------

    /** The small globes as they were painted, by their world, its water, and whether its real ground was known. */
    private static final ServerScoped<Map<String, CompletableFuture<List<Integer>>>> small = ServerScoped.of(HashMap::new); // memory-only: painted again

    /**
     * What a world's globe on the shelf of finds is painted with ({@link FindShelf}), or empty while that is being worked out. A made planet
     * has its real ground; home and the story's have it once their stars were flown among, and until then land made up in their own colours.
     */
    public static Optional<List<Integer>> small(MinecraftServer server, String world, @Nullable ServerPlayer owner) {
        boolean home = world.equals(FindShelf.HOME);
        BlockPos middle = home ? homeMiddle(server, owner) : BlockPos.ZERO;
        Optional<BallMap> known = map(home ? "home " + middle.getX() + " " + middle.getZ() : world);
        int[] water = Climates.waterOf(server, world);
        String key = world + " " + (home ? middle.toShortString() : "") + java.util.Arrays.toString(water) + known.isPresent();
        CompletableFuture<List<Integer>> done = small.get().get(key);
        if (done != null) return Optional.ofNullable(done.getNow(null));
        Optional<PlanetRecipe> made = home || BallLook.story(world).isPresent() ? Optional.empty() : Landings.rolled(server, world);
        if (made.isEmpty() && dev.primordia.core.galaxy.PlanetId.ofDimension(world).isPresent()) return Optional.empty(); // its star is still being rolled
        int plain = 0x9A9080;
        return Optional.ofNullable(small.get().computeIfAbsent(key, k -> {
            return CompletableFuture.supplyAsync(() -> {
                BallLook look = made.map(r -> BallLooks.of(r, Globes::fromAfar).on(known.or(() -> BallLooks.map(r, Globes::fromAfar)).orElse(null)))
                        .orElseGet(() -> (home ? BallLook.HOME : BallLook.story(world).orElseGet(() -> BallLook.plain(plain, plain >> 1 & 0x7F7F7F, plain))).surveyed(known.orElse(null)));
                return FindShelf.paint(new BallGround(water.length < 2 ? look : look.watered(water[0], water[1]), world.hashCode()));
            }, Util.backgroundExecutor()).exceptionally(e -> {
                com.mojang.logging.LogUtils.getLogger().error("Primordia could not paint the small globe of {}", world, e);
                return java.util.Collections.nCopies(FindShelf.SPECKS.size(), plain);
            });
        }).getNow(null));
    }

    /**
     * How a world looks as a ball, for a picture of it somewhere else than in the sky: its look, its real ground once that is worked out, its
     * water and what goes round it. Asking has the ground worked out for the next time.
     */
    public static CompoundTag face(MinecraftServer server, String world, @Nullable ServerPlayer to) {
        CompoundTag t = new CompoundTag();
        boolean home = world.equals(FindShelf.HOME);
        t.putLong("Seed", world.hashCode());
        int[] water = Climates.waterOf(server, world);
        if (water.length == 2) t.putIntArray("Water", water);
        dev.primordia.core.galaxy.PlanetId.ofDimension(world).map(dev.primordia.core.galaxy.StarPlanets::star).ifPresent(s -> s.ifPresent(a -> prepare(server, a)));
        Optional<PlanetRecipe> made = home ? Optional.empty() : Landings.rolled(server, world);
        BallLook look = home ? BallLook.HOME : made.map(r -> BallLooks.of(r, Globes::fromAfar)).or(() -> BallLook.story(world)).orElse(null);
        if (look != null) t.putIntArray("Look", look.pack());
        BlockPos middle = home ? homeMiddle(server, to) : BlockPos.ZERO;
        map(home ? "home " + middle.getX() + " " + middle.getZ() : world).ifPresent(m -> t.putByteArray("Ground", m.pack()));
        made.flatMap(PlanetRecipe::dealt).ifPresent(c -> t.putIntArray("Heavens", dev.primordia.core.galaxy.PlanetHeavens.pack(c.sky())));
        return t;
    }

    // ---- home and the story's planets -------------------------------------------------------------------------

    /**
     * Looks over home, as one player's ball has it, and the story's planets round a star. It takes seconds for each, a row
     * at a time so that chunks are made in between; so it is asked for as soon as a ship is flown, and never waited for.
     */
    static CompletableFuture<Void> survey(MinecraftServer server, Star star, @Nullable ServerPlayer to) {
        List<CompletableFuture<?>> all = new ArrayList<>();
        for (SystemLayout.Body b : Deep.bodies(server, star)) {
            if (b.kind() != SystemLayout.Kind.HOME && b.kind() != SystemLayout.Kind.STORY) continue;
            ServerLevel level = b.kind() == SystemLayout.Kind.HOME ? server.overworld() : Planets.get(b.id()).map(f -> Jumps.level(server, f.dimension())).orElse(null);
            // A flat world, as the Kiln's, has nothing on it to show, and keeps the look it has.
            if (level == null || level.getChunkSource().getGenerator() instanceof FlatLevelSource || b.id().equals(KILN)) continue;
            String key = key(server, b, to);
            all.add(maps.get().computeIfAbsent(key, k -> {
                BlockPos middle = b.kind() == SystemLayout.Kind.HOME ? homeMiddle(server, to) : BlockPos.ZERO;
                return look(new Made(level), middle, Deep.half(b, Planets.get(b.id()))).thenApply(Optional::of).exceptionally(e -> {
                    com.mojang.logging.LogUtils.getLogger().error("Primordia could not look over {} for its globe", key, e);
                    return Optional.empty();
                });
            }));
        }
        return CompletableFuture.allOf(all.toArray(CompletableFuture[]::new));
    }

    private static CompletableFuture<BallMap> look(Made world, BlockPos middle, double half) {
        BallSurvey survey = new BallSurvey(world, middle.getX(), middle.getZ(), half, world.seaLevel);
        CompletableFuture<Void> rows = CompletableFuture.completedFuture(null);
        for (int j = 0; j < BallSurvey.ROWS; j++) {
            int row = j;
            rows = rows.thenRunAsync(() -> survey.row(row), Util.backgroundExecutor());
        }
        return rows.thenApplyAsync(v -> survey.map(), Util.backgroundExecutor());
    }

    /** The same of a world that isn't open: the tests' server has none of the story's. */
    public static CompletableFuture<BallMap> forTestsLook(ChunkGenerator gen, RandomState random, LevelHeightAccessor heights, double half) {
        return look(new Made(gen, random, heights, sea(gen)), BlockPos.ZERO, half);
    }

    private static final String KILN = "primordia:kiln";

    /** The ground of home, as one player's ball has it, or of a story planet, if it is worked out by now. */
    static Optional<BallMap> surveyed(MinecraftServer server, SystemLayout.Body b, @Nullable ServerPlayer to) {
        return map(key(server, b, to));
    }

    private static BlockPos homeMiddle(MinecraftServer server, @Nullable ServerPlayer to) {
        return to == null ? server.overworld().getSharedSpawnPos() : Deep.homeMiddle(to);
    }

    /** Home's ball has the player's own pad in the middle of its land, so there is one for each pad. */
    private static String key(MinecraftServer server, SystemLayout.Body b, @Nullable ServerPlayer to) {
        if (b.kind() != SystemLayout.Kind.HOME) return b.id();
        BlockPos middle = homeMiddle(server, to);
        return "home " + middle.getX() + " " + middle.getZ();
    }

    /** The level of a world's sea, or NaN where it has none, as among the islands of Loft and the End. */
    private static double sea(ChunkGenerator gen) {
        return gen instanceof NoiseBasedChunkGenerator g && (g.generatorSettings().value().defaultFluid().isAir() || g.generatorSettings().is(NoiseGeneratorSettings.END)) ? Double.NaN : gen.getSeaLevel();
    }

    /** A world as its generator makes it. Safe away from the server's thread: it asks only what chunks being made ask. */
    private record Made(ChunkGenerator gen, RandomState random, LevelHeightAccessor heights, double seaLevel) implements BallSurvey.World {
        Made(ServerLevel level) {
            this(level.getChunkSource().getGenerator(), level.getChunkSource().randomState(), LevelHeightAccessor.create(level.getMinBuildHeight(), level.getHeight()), sea(level.getChunkSource().getGenerator()));
        }

        @Override
        public double height(int x, int z) {
            int h = gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, heights, random);
            return h <= heights.getMinBuildHeight() ? Double.NaN : h;
        }

        @Override
        public int colour(int x, int z, double height) {
            double y = Double.isNaN(seaLevel) ? height : Math.max(height, seaLevel);
            return ground(gen.getBiomeSource().getNoiseBiome(x >> 2, (int) y >> 2, z >> 2, random.sampler()));
        }
    }

    /** What a land's ground looks like from afar: the story planets' own, and any other land's by what kind it is. */
    private static int ground(Holder<Biome> b) {
        Optional<Integer> own = b.unwrapKey().flatMap(k -> BallLook.land(k.location().toString()));
        if (own.isPresent()) return own.get();
        if (b.is(BiomeTags.IS_END)) return 0xDDE0A5;
        if (b.is(BiomeTags.IS_BADLANDS)) return 0xB9683C;
        if (b.is(Tags.Biomes.IS_SNOWY) || b.is(Tags.Biomes.IS_ICY) || b.value().getBaseTemperature() < 0.15f) return 0xE6EEF4;
        if (b.is(Tags.Biomes.IS_DESERT) || b.is(BiomeTags.IS_BEACH) || b.is(Tags.Biomes.IS_SANDY)) return 0xD9CB8C;
        if (b.is(BiomeTags.IS_JUNGLE)) return 0x3C8A34;
        if (b.is(BiomeTags.IS_SAVANNA)) return 0xA6A253;
        if (b.is(Tags.Biomes.IS_SWAMP)) return 0x5B6E44;
        if (b.is(BiomeTags.IS_TAIGA)) return 0x4F7757;
        if (b.is(BiomeTags.IS_FOREST)) return 0x4B8440;
        if (b.is(Tags.Biomes.IS_MOUNTAIN)) return 0x8A9470;
        return 0x74A94C;
    }

    /** A block's colour from afar, as on the game's maps. */
    static int fromAfar(String block) {
        ResourceLocation id = ResourceLocation.tryParse(block);
        return id == null ? 0x808080 : BuiltInRegistries.BLOCK.get(id).defaultMapColor().col;
    }

    /** The ground of a star's planets, as far as it is worked out, by planet: for a player's galaxy map. */
    public static CompoundTag grounds(ServerPlayer p, Star star) {
        CompoundTag out = new CompoundTag();
        for (SystemLayout.Body b : Deep.bodies(p.server, star)) surveyed(p.server, b, p).ifPresent(g -> out.putByteArray(b.id(), g.pack()));
        return out;
    }

    // ---- cities -----------------------------------------------------------------------------------------------

    /**
     * The cities on a body, as one player sees them: whose they are to that player, and bigger as they grow.
     *
     * @param half how far its land reaches each way from its middle
     */
    static List<CityLight> cities(MinecraftServer server, SystemLayout.Body b, double half, @Nullable ServerPlayer to) {
        UUID town = to == null ? null : RivalCities.townOf(server, to.getUUID()).map(t -> t.id()).orElse(null);
        List<CityLight> out = new ArrayList<>();
        if (b.kind() == SystemLayout.Kind.HOME) {
            BlockPos middle = homeMiddle(server, to);
            String home = Level.OVERWORLD.location().toString();
            for (var t : TownSavedData.get(server).all())
                if (t.hall() != null && t.hall().dim().equals(home))
                    add(out, t.hall().x() - middle.getX(), t.hall().z() - middle.getZ(), half, 0.15 + 0.75 * t.level() / TownLevel.MAX, t.id().equals(town) ? CityLight.Who.YOURS : CityLight.Who.OTHERS);
            for (RivalCity c : RivalCityData.get(server).all())
                if (c.dim().equals(home)) add(out, c.x() - middle.getX(), c.z() - middle.getZ(), half, 0.1 + 0.6 * c.level() / TownLevel.MAX, CityLight.Who.PEOPLE);
            return out;
        }
        String team = to == null ? "" : PlanetPeoples.team(server, to.getUUID());
        Landings.rolled(server, b.id()).ifPresent(r -> out.addAll(EmpireCities.seen(server, r, team)));
        for (Outpost o : Voyage.Data.get(server).allOutposts())
            if (o.planet().equals(b.id())) add(out, o.x(), o.z(), half, 0.04 + 0.07 * o.buildings().size() + 0.03 * o.colonists().size(), Objects.equals(o.town(), town) ? CityLight.Who.YOURS : CityLight.Who.OTHERS);
        return out;
    }

    private static void add(List<CityLight> out, double x, double z, double half, double grown, CityLight.Who who) {
        if (Math.max(Math.abs(x), Math.abs(z)) <= half) out.add(CityLight.at(x, z, half, grown, who)); // beyond, it is over no spot of the ball
    }
}
