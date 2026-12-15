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

    public static Genome badlands(ServerLevel level) {
        return load(level, BADLANDS);
    }

    public static Genome load(ServerLevel level, ResourceLocation file) {
        JsonObject json;
        try (var in = level.getServer().getResourceManager().getResourceOrThrow(file).open()) {
            json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            throw new IllegalStateException("Missing or broken apex design " + file, e);
        }
        UUID id = UUID.nameUUIDFromBytes(file.toString().getBytes(StandardCharsets.UTF_8));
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
