package dev.primordia.core;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.wild.BodyPlan;
import dev.primordia.core.wild.WildDesigns;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Contact sheet of wild species: each row is a biome, each column one of its four species, generated the same
 * way WildSpawns does (biome's native fossil parts from the real part files, starter parts everywhere).
 *
 * <p>Usage: java -cp ... dev.primordia.core.WildSheet out.png [worldSeed]
 */
public final class WildSheet {
    /** Display name, biome id, and the biome tags it carries that part files use. */
    static final String[][] BIOMES = {
            {"Plains", "minecraft:plains", "c:is_plains"},
            {"Forest", "minecraft:forest", "minecraft:is_forest"},
            {"Desert", "minecraft:desert", "c:is_desert"},
            {"Badlands", "minecraft:badlands", "minecraft:is_badlands"},
            {"Savanna", "minecraft:savanna", "minecraft:is_savanna"},
            {"Jungle", "minecraft:jungle", "minecraft:is_jungle"},
            {"Snowy taiga", "minecraft:snowy_taiga", "c:is_snowy minecraft:is_taiga"},
            {"Swamp", "minecraft:swamp", "c:is_swamp"},
            {"Beach", "minecraft:beach", "minecraft:is_beach"},
            {"Dark forest", "minecraft:dark_forest", "minecraft:is_forest c:is_spooky"},
            {"Birch forest", "minecraft:birch_forest", "minecraft:is_forest c:is_birch_forest"},
            {"Flower forest", "minecraft:flower_forest", "minecraft:is_forest c:is_floral"},
            {"Windswept hills", "minecraft:windswept_hills", "minecraft:is_hill c:is_windswept"},
    };

    /** The first {@code count} wild species of biome {@code row}, generated the way WildSpawns does. */
    static List<Genome> species(long worldSeed, int row, int count) throws IOException {
        Pattern tagP = Pattern.compile("\"biome_tag\"\\s*:\\s*\"([^\"]+)\""), typeP = Pattern.compile("\"unlock\"[^}]*\"type\"\\s*:\\s*\"(\\w+)\"");
        List<PartDefinition> starters = new ArrayList<>();
        Map<String, List<PartDefinition>> byTag = new java.util.HashMap<>();
        try (var files = Files.list(Path.of("src/main/resources/data/primordia/parts"))) {
            for (Path f : files.sorted().toList()) {
                String id = "primordia:" + f.getFileName().toString().replace(".json", "");
                var def = LookPreview.PARTS.get(id);
                if (def.isEmpty()) continue; // no art yet
                String json = Files.readString(f);
                Matcher t = typeP.matcher(json);
                String type = t.find() ? t.group(1) : "";
                if (type.equals("starter")) starters.add(def.get());
                Matcher m = tagP.matcher(json);
                if (type.equals("fossil") && m.find()) byTag.computeIfAbsent(m.group(1), k -> new ArrayList<>()).add(def.get());
            }
        }
        String biomeId = BIOMES[row][1];
        List<PartDefinition> natives = new ArrayList<>();
        for (String tag : BIOMES[row][2].split(" ")) natives.addAll(byTag.getOrDefault(tag, List.of()));
        List<Genome> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            long seed = worldSeed * 31 + biomeId.hashCode() * 0x9E3779B97F4A7C15L + i; // as WildSpawns.designFor
            out.add(WildDesigns.generate(new Random(seed), BodyPlan.forSpecies(worldSeed, biomeId, i), starters, natives, LookPreview.PARTS));
        }
        return out;
    }

    public static void main(String[] args) throws IOException {
        String out = args.length > 0 ? args[0] : "wild.png";
        long worldSeed = args.length > 1 ? Long.parseLong(args[1]) : 20261216L;
        ArtLookup art = LookPreview.classpathArt();
        int cw = 380, ch = 300, cols = 4, rows = BIOMES.length;
        LookPreview r = new LookPreview(cw * cols, ch * rows);
        String[][] labels = new String[rows][cols];
        for (int row = 0; row < rows; row++) {
            List<Genome> species = species(worldSeed, row, cols);
            for (int i = 0; i < cols; i++) {
                int plan = BodyPlan.forSpecies(worldSeed, BIOMES[row][1], i);
                Genome g = species.get(i);
                CreatureLook look = CreatureLook.build(g, LookPreview.PARTS, new CreatureRig(g, LookPreview.PARTS), art);
                LookPreview.Cam c = LookPreview.Cam.orbit(new Vec3(0, 0.5, 0.1), 145, 16, 4.6, i * cw, row * ch, cw, ch);
                r.clear(0x9CC7F0, 0xD7E8F7, c);
                r.ground(c);
                r.creature(c, g, look, new CreatureRig.Motion(0, 1, 0, 0), 0, FaceInput.NONE);
                labels[row][i] = BIOMES[row][0] + " · " + g.name() + " (" + BodyPlan.ALL.get(plan).name() + ")";
            }
        }
        BufferedImage bi = new BufferedImage(r.w, r.h, BufferedImage.TYPE_INT_RGB);
        bi.setRGB(0, 0, r.w, r.h, r.rgb, 0, r.w);
        var gfx = bi.createGraphics();
        gfx.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        gfx.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 15));
        for (int row = 0; row < rows; row++) for (int i = 0; i < cols; i++) {
            gfx.setColor(new java.awt.Color(0x1B2A30));
            gfx.drawString(labels[row][i], i * cw + 8, row * ch + 20);
            gfx.setColor(new java.awt.Color(0x0B1316));
            gfx.drawRect(i * cw, row * ch, cw - 1, ch - 1);
        }
        gfx.dispose();
        ImageIO.write(bi, "png", new File(out));
    }
}
