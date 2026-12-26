package dev.primordia.neoforge.test;

import com.mojang.logging.LogUtils;
import dev.primordia.core.galaxy.PlanetFamily;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetPlants;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.PlanetRises;
import dev.primordia.core.galaxy.PlanetSites;
import dev.primordia.core.galaxy.Site;
import dev.primordia.core.planetgen.PlanetRoller;
import dev.primordia.core.planetgen.PlanetScore;
import dev.primordia.core.planetgen.RolledPlanet;
import dev.primordia.core.terrain.LandForm;
import dev.primordia.core.terrain.PlanetDepth;
import dev.primordia.core.terrain.Rise;
import dev.primordia.core.terrain.StampField;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Development only: real chunks of rolled planets, for a person to look at (docs/generated-planets.md).
 * {@code ./gradlew runGameTestServer -PplanetSamples=50} rolls planets as a galaxy would, five to a star, makes the
 * ground round each first landing pad and saves it to build/planet-samples/ for tools/planet-samples to draw. No game
 * test runs. {@code -PplanetSamples=50:7:3} starts from another number (7) and makes only every planet from the
 * fourth on (3), to go on with a run that was stopped. {@code -PplanetSamples=looks} makes one planet of every look,
 * {@code sites} the ground round one of every kind of site, and {@code forms} one planet of every land form, round the
 * spot that shows it best. {@code rises} makes two planets of every kind of {@link Rise}, round their first group.
 */
public final class PlanetSampler {
    private PlanetSampler() {}

    private static final Logger LOG = LogUtils.getLogger();
    private static final int HEIGHT = 384, STAR = 5;
    /** How many chunks are saved each way from the middle, and which chunk that is. */
    private static int radius = 16;
    private static ChunkPos middle = new ChunkPos(0, 0);

    public static void registerIfAsked() {
        String asked = System.getProperty("primordia.planetSamples");
        if (asked == null) return;
        String[] parts = asked.split(":");
        boolean looks = parts[0].equals("looks");
        boolean sites = parts[0].equals("sites"), forms = parts[0].equals("forms"), rises = parts[0].equals("rises");
        int count = looks || sites || forms || rises ? PlanetRoller.looks() : Integer.parseInt(parts[0]), from = parts.length > 2 ? Integer.parseInt(parts[2]) : 0;
        long seed = parts.length > 1 ? Long.parseLong(parts[1]) : 1;
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> {
            try {
                Path to = Path.of(System.getProperty("primordia.planetSamples.to"));
                if (sites) sites(e.getServer(), to, seed);
                else if (rises) rises(e.getServer(), to, seed);
                else if (forms) forms(e.getServer(), to, seed);
                else sample(e.getServer(), to, count, seed, from, looks);
            } catch (IOException x) {
                throw new java.io.UncheckedIOException(x);
            }
            // Straight out: an ordinary stop would first save every planet, and nobody wants these.
            Runtime.getRuntime().halt(0);
        });
    }

    private static void sample(MinecraftServer server, Path dir, int count, long seed, int from, boolean looks) throws IOException {
        Files.createDirectories(dir);
        List<RolledPlanet> planets = new ArrayList<>();
        List<String> index = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            List<RolledPlanet> near = planets.subList(i / STAR * STAR, i);
            // Near a star it is hot, far out it is cold.
            RolledPlanet p = looks ? PlanetRoller.ofLook(i, StampField.mix(seed * 1000003 + i)) : PlanetRoller.roll(StampField.mix(seed * 1000003 + i), RolledPlanet.Climate.values()[Math.min(3, i % STAR)], near, i / STAR);
            planets.add(p);
            index.add(line(i, p));
        }
        Files.write(dir.resolve("planets.tsv"), index);
        // A star of its own for every run: an address the test world knows from the last one would open that planet again.
        String star = "sample-" + Long.toHexString(System.currentTimeMillis());
        for (int i = from; i < count; i++) {
            long start = System.nanoTime();
            PlanetId id = new PlanetId(star, i);
            ServerLevel level = RuntimePlanets.make(server, planets.get(i).recipe(id, "Sample " + i, PlanetFamily.BARREN));
            save(level, dir, String.format(Locale.ROOT, "p%02d", i));
            regions(level, dir, String.format(Locale.ROOT, "p%02d", i));
            // No tick may pass, or the game tests would start. So let go of its chunks by hand, for their memory.
            var chunks = level.getChunkSource();
            for (int k = 0; k < 400 && chunks.getLoadedChunksCount() > 0; k++) {
                chunks.tick(() -> true, false);
                while (chunks.pollTask()) Thread.onSpinWait();
            }
            Runtime memory = Runtime.getRuntime();
            LOG.info("PlanetSampler: {} of {}, {}, in {} s; {} chunks still held, {} MB in use", i + 1, count, planets.get(i).look(), (System.nanoTime() - start) / 1000000000L,
                    chunks.getLoadedChunksCount(), (memory.totalMemory() - memory.freeMemory()) >> 20);
        }
    }

    /** The ground round one site of every kind, each on a planet of another look. */
    private static void sites(MinecraftServer server, Path dir, long seed) throws IOException {
        Files.createDirectories(dir);
        radius = 6;
        List<String> index = new ArrayList<>();
        String star = "sample-" + Long.toHexString(System.currentTimeMillis());
        int i = 0, look = (int) Math.floorMod(StampField.mix(seed), PlanetRoller.looks());
        for (Site.Kind kind : Site.Kind.values()) {
            for (;; look = (look + 5) % PlanetRoller.looks()) {
                RolledPlanet p = PlanetRoller.ofLook(look, StampField.mix(seed * 1000003 + look));
                PlanetRecipe bare = p.recipe(new PlanetId(star, i), "Sample " + i, PlanetFamily.BARREN);
                Site site = PlanetSites.one(bare, kind).orElse(null);
                if (site == null) continue;
                PlanetRecipe recipe = bare.withSites(List.of(site));
                middle = new ChunkPos(site.x() >> 4, site.z() >> 4);
                ServerLevel level = RuntimePlanets.make(server, recipe);
                String name = String.format(Locale.ROOT, "p%02d", i);
                save(level, dir, name);
                regions(level, dir, name);
                index.add(line(i, p) + "\t" + kind.id() + "=" + (site.x() - (middle.x - radius) * 16) + "=" + (site.z() - (middle.z - radius) * 16) + "=" + site.turn());
                LOG.info("PlanetSampler: {} on {} at {}, {}", kind, p.look(), site.x(), site.z());
                break;
            }
            look = (look + 5) % PlanetRoller.looks();
            i++;
        }
        Files.write(dir.resolve("planets.tsv"), index);
    }

    /** One planet of every land form, each round the spot that shows its form best. */
    private static void forms(MinecraftServer server, Path dir, long seed) throws IOException {
        Files.createDirectories(dir);
        List<String> index = new ArrayList<>(), named = new ArrayList<>();
        String star = "sample-" + Long.toHexString(System.currentTimeMillis());
        int i = 0;
        for (LandForm.Kind kind : LandForm.Kind.values()) {
            RolledPlanet p = PlanetRoller.ofForm(kind, StampField.mix(seed * 1000003 + i));
            int[] at = p.script().land().form().showcase(p.seed());
            middle = new ChunkPos(at[0] >> 4, at[1] >> 4);
            ServerLevel level = RuntimePlanets.make(server, p.recipe(new PlanetId(star, i), "Sample " + i, PlanetFamily.BARREN));
            String name = String.format(Locale.ROOT, "p%02d", i);
            save(level, dir, name);
            regions(level, dir, name);
            index.add(line(i, p));
            named.add(name + "\t" + kind.id());
            LOG.info("PlanetSampler: {} on {}, round {}, {}", kind, p.look(), at[0], at[1]);
            var chunks = level.getChunkSource();
            for (int k = 0; k < 400 && chunks.getLoadedChunksCount() > 0; k++) {
                chunks.tick(() -> true, false);
                while (chunks.pollTask()) Thread.onSpinWait();
            }
            i++;
        }
        Files.write(dir.resolve("planets.tsv"), index);
        Files.write(dir.resolve("forms.tsv"), named); // which form each is; planets.tsv keeps its columns for Render
    }

    /** Two planets of every kind of rise, each round the first of them. */
    private static void rises(MinecraftServer server, Path dir, long seed) throws IOException {
        Files.createDirectories(dir);
        radius = 8;
        List<String> index = new ArrayList<>();
        String star = "sample-" + Long.toHexString(System.currentTimeMillis());
        for (int i = 0; i < Rise.Kind.values().length * 2; i++) {
            Rise.Kind kind = Rise.Kind.values()[i / 2];
            RolledPlanet p = PlanetRoller.ofLook((int) Math.floorMod(StampField.mix(seed + i), PlanetRoller.looks()), StampField.mix(seed * 1000003 + i));
            PlanetRecipe bare = p.recipe(new PlanetId(star, i), "Sample " + i, PlanetFamily.BARREN);
            List<Rise> rises = PlanetRises.lay(bare, kind);
            LOG.info("PlanetSampler: {} {} on {}: {}", rises.size(), kind, p.look(), rises);
            middle = new ChunkPos(rises.getFirst().x() >> 4, rises.getFirst().z() >> 4);
            ServerLevel level = RuntimePlanets.make(server, bare.withDepth(PlanetDepth.PLAIN.with(rises)));
            String name = String.format(Locale.ROOT, "p%02d", i);
            long start = System.nanoTime();
            save(level, dir, name);
            LOG.info("PlanetSampler: made in {} ms", (System.nanoTime() - start) / 1000000);
            regions(level, dir, name);
            Rise first = rises.getFirst();
            index.add(line(i, p) + "\t" + kind.id() + "=" + (first.x() - (middle.x - radius) * 16) + "=" + (first.z() - (middle.z - radius) * 16) + "=" + first.top() + "=" + first.reach() + "=" + first.turn());
        }
        Files.write(dir.resolve("planets.tsv"), index);
    }

    /** A planet's line in planets.tsv. */
    private static String line(int i, RolledPlanet p) {
        return String.join("\t", String.format(Locale.ROOT, "p%02d", i), p.kind(), p.look(), p.palette(), p.climate().name(), String.format("#%06x", p.sky()),
                String.format("#%06x", p.fog()), String.valueOf(p.air()), PlanetScore.of(p).toString(),
                String.join(";", p.script().regions().stream().map(r -> r.name() + String.format("=#%06x=#%06x", r.sky(), r.fog())).toList()));
    }

    /** Which region each four blocks by four are in, by the biome the game gave them: 0 for the planet's own ground. */
    private static void regions(ServerLevel level, Path dir, String name) throws IOException {
        int n = radius * 8;
        byte[] out = new byte[n * n];
        for (int z = 0; z < n; z++) for (int x = 0; x < n; x++) {
            String biome = level.getChunk(middle.x + (x >> 2) - radius, middle.z + (z >> 2) - radius).getNoiseBiome(middle.x * 4 + x - n / 2, 20, middle.z * 4 + z - n / 2).unwrapKey().orElseThrow().location().getPath();
            out[z * n + x] = (byte) (biome.endsWith("_2") ? 1 : biome.endsWith("_3") ? 2 : 0);
        }
        Files.write(dir.resolve(name + ".regions"), out);
        // Its plant colours, a region to a line: grass, then leaves.
        PlanetRecipe recipe = RuntimePlanets.recipe(level.getServer(), level.dimension().location().toString()).orElseThrow();
        Files.write(dir.resolve(name + ".plants"), PlanetPlants.all(recipe).orElse(List.of()).stream().map(p -> String.format("#%06x\t#%06x", p.grass(), p.leaves())).toList());
    }

    /** The ground round 0, 0 of any level, for {@link FieldSampler}. */
    static void save(ServerLevel level, Path dir, String name, int chunks) throws IOException {
        radius = chunks;
        middle = new ChunkPos(0, 0);
        save(level, dir, name);
        Files.write(dir.resolve(name + ".regions"), new byte[chunks * chunks * 64]);
    }

    /** Every block of the square of chunks round the middle, as numbers into a list of names; y, then z, then x. */
    private static void save(ServerLevel level, Path dir, String name) throws IOException {
        int n = radius * 32;
        ByteBuffer out = ByteBuffer.allocate(n * n * HEIGHT * 2).order(ByteOrder.LITTLE_ENDIAN);
        List<Block> names = new ArrayList<>(List.of(net.minecraft.world.level.block.Blocks.AIR));
        java.util.Map<Block, Integer> at = new java.util.HashMap<>(java.util.Map.of(net.minecraft.world.level.block.Blocks.AIR, 0));
        // Asked for together, so they are made on every core; then waited for one by one.
        level.getChunkSource().addRegionTicket(TicketType.START, middle, radius + 1, net.minecraft.util.Unit.INSTANCE);
        for (int cx = -radius; cx < radius; cx++) for (int cz = -radius; cz < radius; cz++) {
            LevelChunk chunk = level.getChunk(middle.x + cx, middle.z + cz);
            var sections = chunk.getSections();
            for (int s = 0; s < sections.length && s < HEIGHT / 16; s++) {
                if (sections[s].hasOnlyAir()) continue;
                for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                    Block b = sections[s].getBlockState(x, y, z).getBlock();
                    if (b == net.minecraft.world.level.block.Blocks.AIR) continue;
                    int id = at.computeIfAbsent(b, k -> {
                        names.add(k);
                        return names.size() - 1;
                    });
                    out.putShort((((s * 16 + y) * n + (cz + radius) * 16 + z) * n + (cx + radius) * 16 + x) * 2, (short) id);
                }
            }
        }
        level.getChunkSource().removeRegionTicket(TicketType.START, middle, radius + 1, net.minecraft.util.Unit.INSTANCE);
        Files.write(dir.resolve(name + ".bin"), out.array());
        Files.write(dir.resolve(name + ".names"), names.stream().map(b -> BuiltInRegistries.BLOCK.getKey(b).toString()).toList());
    }
}
