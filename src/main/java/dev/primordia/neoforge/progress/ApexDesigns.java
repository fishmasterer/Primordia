package dev.primordia.neoforge.progress;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.SpineSegment;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

/**
 * Fixed apex designs from {@code data/<namespace>/apex/<name>.json}: a name, body length, paint and part list.
 * The species id comes from the file name, so every apex of a kind is the same species.
 */
public final class ApexDesigns {
    private ApexDesigns() {}

    public static final ResourceLocation BADLANDS = ResourceLocation.fromNamespaceAndPath("primordia", "apex/badlands.json");
    public static final ResourceLocation JUNGLE = ResourceLocation.fromNamespaceAndPath("primordia", "apex/jungle.json");
    public static final ResourceLocation SNOWY = ResourceLocation.fromNamespaceAndPath("primordia", "apex/snowy.json");
    /** The optional Nether apex, in a soul sand valley (Nether integration step 2). Not one of the {@link Lair}s. */
    public static final ResourceLocation SOUL_SAND = ResourceLocation.fromNamespaceAndPath("primordia", "apex/soul_sand.json");

    /** Selke's and Loft's: the one that swims and the one that flies. */
    public static final ResourceLocation SELKE = ResourceLocation.fromNamespaceAndPath("primordia", "apex/selke.json");
    public static final ResourceLocation LOFT = ResourceLocation.fromNamespaceAndPath("primordia", "apex/loft.json");

    /** The species id of an apex design: every apex of a kind is the same species. */
    public static UUID idOf(ResourceLocation file) {
        return UUID.nameUUIDFromBytes(file.toString().getBytes(StandardCharsets.UTF_8));
    }

    /** The biomes with an apex lair, nearest first when a fossil hands out a map. Deep dark and deep ocean come later. */
    public enum Lair {
        BADLANDS("the badlands", ApexDesigns.BADLANDS),
        JUNGLE("the jungle", ApexDesigns.JUNGLE),
        SNOWY("the snowy peaks", ApexDesigns.SNOWY);

        public final String where;
        public final ResourceLocation design;

        Lair(String where, ResourceLocation design) {
            this.where = where;
            this.design = design;
        }

        /** The lair kind for a biome, or null if no apex lives there. */
        @javax.annotation.Nullable
        public static Lair of(net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> biome) {
            if (biome.is(net.minecraft.tags.BiomeTags.IS_BADLANDS)) return BADLANDS;
            if (biome.is(net.minecraft.tags.BiomeTags.IS_JUNGLE)) return JUNGLE;
            if (biome.is(net.minecraft.world.level.biome.Biomes.SNOWY_SLOPES) || biome.is(net.minecraft.world.level.biome.Biomes.FROZEN_PEAKS)
                    || biome.is(net.minecraft.world.level.biome.Biomes.JAGGED_PEAKS) || biome.is(net.minecraft.world.level.biome.Biomes.GROVE)) return SNOWY;
            return null;
        }
    }

    public static Genome badlands(ServerLevel level) {
        return load(level, BADLANDS);
    }

    /** The apex for the lair at this spot: its biome's design, or the badlands apex where the biome has none. */
    public static Genome forLair(ServerLevel level, net.minecraft.core.BlockPos centre) {
        Lair lair = Lair.of(level.getBiome(centre));
        return load(level, lair == null ? BADLANDS : lair.design);
    }

    public static Genome load(ServerLevel level, ResourceLocation file) {
        JsonObject json;
        try (var in = level.getServer().getResourceManager().getResourceOrThrow(file).open()) {
            json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            throw new IllegalStateException("Missing or broken apex design " + file, e);
        }
        UUID id = idOf(file);
        JsonObject p = json.getAsJsonObject("paint");
        Paint paint = new Paint(Integer.parseInt(p.get("base").getAsString(), 16), Integer.parseInt(p.get("accent").getAsString(), 16),
                Integer.parseInt(p.get("detail").getAsString(), 16), p.get("pattern").getAsString());
        Genome g = new Genome(Genome.CURRENT_FORMAT, id, json.get("name").getAsString(), id,
                List.of(new SpineSegment(0, 0.26, 0), new SpineSegment(0.5, 0.42, 0), new SpineSegment(1, 0.24, 8)),
                json.get("length").getAsDouble(), List.of(), paint, 1, 0);
        for (var e : json.getAsJsonArray("parts")) {
            g = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get(e.getAsString())
                    .orElseThrow(() -> new IllegalStateException("Apex " + file + " names an unknown part " + e.getAsString())));
        }
        return g;
    }
}
