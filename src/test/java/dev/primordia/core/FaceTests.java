package dev.primordia.core;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.HomeFace;
import dev.primordia.core.look.PartArt;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.progress.UnlockRule;
import dev.primordia.core.voice.Voice;
import dev.primordia.core.wild.BodyPlan;
import dev.primordia.core.wild.WildDesigns;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static dev.primordia.core.CoreTests.check;

/** Each home body's own starter face, and the mouths grown out of the best of them. Run from {@link LookTests}. */
final class FaceTests {
    private FaceTests() {}

    static final List<String> FOUND = List.of("mouth_long_bill", "mouth_duck_bill", "mouth_horn_beak", "mouth_river_jaws", "mouth_stag_jaws", "mouth_gape", "mouth_tube");

    static final List<String> SOFT = List.of("mouth_small", "mouth_muzzle", "mouth_siphon", "mouth_tendrils", "mouth_grin", "mouth_petals", "mouth_snuffler");

    static void run() {
        ArtLookup art = RealParts.art();
        int bodies = 0;
        boolean faced = true, chews = true;
        for (String id : RealParts.ALL.keySet()) if (id.contains(":kit_home_")) {
            bodies++;
            PartArt face = art.get(HomeFace.id(id)).orElse(null);
            faced &= face != null && face.geo().bone("own_face").isPresent();
            for (int t = 2; t <= 3; t++) faced &= art.get(HomeFace.id(id) + "_" + t).filter(a -> a.geo().bone("own_face").isPresent()).isPresent();
            chews &= face != null && face.anim().has("eat");
        }
        check("every home body has a starter face of its own at every tier (" + bodies + ")", bodies == 24 && faced);
        check("every starter face has its own way of eating", chews);

        boolean drawn = true, free = true, eats = true, voiced = true;
        for (String n : FOUND) for (String tier : List.of("", "_2", "_3")) {
            String id = "primordia:" + n + tier;
            PartArt a = art.get(id).orElse(null);
            drawn &= a != null && RealParts.PARTS.get(id).isPresent();
            free &= a != null && a.geo().bone("own_face").isEmpty();
            eats &= a != null && a.anim().has("eat");
            voiced &= Voice.timbre("primordia:" + n) != Voice.CRITTER;
        }
        check("the seven found mouths are parts with art at every tier", drawn);
        check("a found mouth is made for no one head", free);
        check("a found mouth has its own way of eating", eats);
        check("a found mouth has a voice", voiced);
        boolean soft = true, tiers = true;
        for (String n : SOFT) soft &= art.get("primordia:" + n).filter(a -> a.anim().has("eat") && a.anim().has("bite")).isPresent();
        for (String t : List.of("", "_2", "_3")) tiers &= art.get("primordia:mouth_snuffler" + t).filter(a -> a.anim().has("eat")).isPresent();
        check("the mouths of other stars and the snuffler snout each eat in their own way", soft);
        check("the snuffler snout has art at every tier", tiers);
        wild();
    }

    /** The mouths the biomes' fossils gained change nothing about the species that live there. */
    private static void wild() {
        Set<String> worn = new HashSet<>();
        boolean same = true;
        int late = 0;
        for (long world = 1; world <= 8; world++) for (int row = 0; row < WildSheet.BIOMES.length; row++) for (int i = 0; i < 4; i++) {
            Genome g = RealParts.species(world, row, i);
            for (var p : g.parts()) worn.add(p.partId().substring(p.partId().indexOf(':') + 1));
            List<PartDefinition> natives = RealParts.natives(row), before = natives.stream().filter(d -> !FOUND.contains(d.id().substring(d.id().indexOf(':') + 1)) && !d.id().endsWith(":mouth_snuffler")).toList();
            late += natives.size() - before.size();
            String biome = WildSheet.BIOMES[row][1];
            same &= g.equals(WildDesigns.generate(new Random(world * 31 + biome.hashCode() * 0x9E3779B97F4A7C15L + i), BodyPlan.forSpecies(world, biome, i),
                    RealParts.ALL.values().stream().filter(d -> d.unlock().type() == UnlockRule.Type.STARTER).toList(), before, RealParts.PARTS));
        }
        check("biomes hold the found mouths' fossils", late > 0);
        check("no wild species wears a mouth that is there to be found", FOUND.stream().noneMatch(worn::contains) && !worn.contains("mouth_snuffler"));
        check("a biome's new mouths leave its species as they were", same);
    }
}
