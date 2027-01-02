package dev.primordia.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.GeoModel;
import dev.primordia.core.look.PartAnim;
import dev.primordia.core.look.PartArt;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.PartTiers;
import dev.primordia.core.part.Stats;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.UnlockRule;
import dev.primordia.core.wild.BodyPlan;
import dev.primordia.core.wild.WildDesigns;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;

/** Every part as the game has it, with all its tiers and art, and the wild species made of them. For previews and samples. */
public final class RealParts {
    private RealParts() {}

    private static final Map<String, List<PartDefinition>> BY_TAG = new HashMap<>();
    static final Map<String, PartDefinition> ALL = load();
    public static final PartLookup PARTS = PartLookup.of(ALL);

    private static Map<String, PartDefinition> load() {
        Map<String, PartDefinition> out = new TreeMap<>();
        try (var files = Files.list(Path.of("src/main/resources/data/primordia/parts"))) {
            for (Path f : files.sorted().toList()) {
                String id = "primordia:" + f.getFileName().toString().replace(".json", "");
                JsonObject json = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
                JsonObject unlock = json.getAsJsonObject("unlock");
                out.putAll(PartTiers.expand(part(id, json, unlock), json.has("tiers") ? json.get("tiers").getAsInt() : 1));
                if (unlock != null && unlock.has("biome_tag")) BY_TAG.computeIfAbsent(unlock.get("biome_tag").getAsString(), k -> new ArrayList<>()).add(out.get(id));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out;
    }

    private static PartDefinition part(String id, JsonObject json, JsonObject unlock) {
        JsonObject s = json.has("stats") ? json.getAsJsonObject("stats") : new JsonObject();
        boolean starter = unlock != null && unlock.get("type").getAsString().equals("starter");
        return new PartDefinition(id, PartSlot.byId(json.get("slot").getAsString()).orElseThrow(), json.get("complexity").getAsInt(), json.get("cost").getAsInt(),
                new Stats(of(s, "health"), of(s, "speed"), of(s, "attack"), of(s, "defence"), of(s, "perception"), of(s, "jump")), Set.copyOf(names(json, "abilities")),
                json.has("reach") ? json.get("reach").getAsDouble() : 0.5, json.has("diet") ? Diet.parse(json.get("diet").getAsString()).orElseThrow() : Diet.NONE,
                starter ? new UnlockRule(UnlockRule.Type.STARTER, "", 0) : unlock != null && unlock.has("mob") ? new UnlockRule(UnlockRule.Type.MOB, unlock.get("mob").getAsString(), 0) : UnlockRule.NONE, null, names(json, "moves"), null, "", false,
                dev.primordia.core.work.BodyWork.Kind.parse(names(json, "work")), dev.primordia.core.sense.Sense.parse(names(json, "senses")));
    }

    private static double of(JsonObject stats, String name) {
        return stats.has(name) ? stats.get(name).getAsDouble() : 0;
    }

    private static List<String> names(JsonObject json, String list) {
        List<String> out = new ArrayList<>();
        if (json.has(list)) json.getAsJsonArray(list).forEach(e -> out.add(e.getAsString()));
        return out;
    }

    /** The parts native to a row of {@link WildSheet#BIOMES}: those its fossils hold. */
    static List<PartDefinition> natives(int row) { return natives(WildSheet.BIOMES[row][2]); }

    /** The parts of a land with these biome tags. */
    static List<PartDefinition> natives(String tags) {
        List<PartDefinition> natives = new ArrayList<>();
        for (String tag : tags.split(" ")) natives.addAll(BY_TAG.getOrDefault(tag, List.of()));
        return natives;
    }

    /** Species {@code i} of a row of {@link WildSheet#BIOMES}, as WildSpawns makes it. */
    static Genome species(long world, int row, int i) {
        String biome = WildSheet.BIOMES[row][1];
        List<PartDefinition> common = ALL.values().stream().filter(d -> d.unlock().type() == UnlockRule.Type.STARTER).toList(), natives = new ArrayList<>();
        for (String tag : WildSheet.BIOMES[row][2].split(" ")) natives.addAll(BY_TAG.getOrDefault(tag, List.of()));
        long seed = world * 31 + biome.hashCode() * 0x9E3779B97F4A7C15L + i;
        return WildDesigns.generate(new Random(seed), BodyPlan.forSpecies(world, biome, i), common, natives, PARTS);
    }

    /** The art of every part and tier; a tier with none of its own wears its part's. */
    static ArtLookup art() { return Read.ART; }

    /** Read once, and only by who asks: it is every picture of every part, which takes seconds. */
    private static final class Read {
        static final ArtLookup ART = read();
    }

    private static ArtLookup read() {
        Map<String, PartArt> map = new HashMap<>();
        for (String id : ALL.keySet()) {
            PartArt a = art(id, id);
            if (a == null) for (int t = PartTiers.tierOf(id) - 1; t >= 1 && a == null; t--) a = art(id, PartTiers.id(PartTiers.baseOf(id), t));
            if (a != null) map.put(id, a);
        }
        for (var t : dev.primordia.core.civ.war.Troop.all()) for (String name : t.parts().keySet()) for (String style : dev.primordia.core.look.TroopParts.STYLES)
            map.computeIfAbsent(dev.primordia.core.look.TroopParts.id(name, style), id -> art(id, id));
        for (String id : dev.primordia.core.look.KinWear.ids()) map.computeIfAbsent(id, k -> art(k, k));
        for (String name : new java.io.File("src/main/resources/assets/primordia/parts").list((d, n) -> n.contains("_apex_"))) // drawn for one apex, and no part (ApexLook)
            map.put("primordia:" + name, art("primordia:" + name, "primordia:" + name));
        for (String name : new java.io.File("src/main/resources/assets/primordia/parts").list((d, n) -> n.endsWith("_sea") || n.startsWith("mouth_basic_home_"))) // a mouth as a swimmer wears it (SeaFace), or a home body (HomeFace)
            map.put("primordia:" + name, art("primordia:" + name, "primordia:" + name));
        return ArtLookup.of(map);
    }

    static PartArt art(String id, String from) {
        String base = "/assets/primordia/parts/" + from.substring(from.indexOf(':') + 1) + "/";
        try (var geo = RealParts.class.getResourceAsStream(base + "geo.json"); var anim = RealParts.class.getResourceAsStream(base + "anim.json")) {
            if (geo == null) return null;
            return new PartArt(id, GeoModel.parse(new String(geo.readAllBytes())), LookPreview.png(base + "texture.png"), LookPreview.png(base + "mask.png"),
                    LookPreview.png(base + "glow.png"), anim == null ? PartAnim.NONE : PartAnim.parse(new String(anim.readAllBytes())));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
