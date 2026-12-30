package dev.primordia.core;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.GenomeValidator;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.progress.UnlockRule;
import dev.primordia.core.wild.BodyPlan;
import dev.primordia.core.wild.Climate;
import dev.primordia.core.wild.Land;
import dev.primordia.core.wild.WildDesigns;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** Wild species made for their land ({@link Land}): what a snowfield, a desert and a swamp each come to hold, with the game's own parts. */
public final class WildLandTests {
    private static int passed, failed;

    /** Species {@code i} of a row of {@link WildSheet#BIOMES} in a land, as WildSpawns makes it in a world begun since lands. */
    static Genome species(long world, int row, int i, Land land) {
        String biome = WildSheet.BIOMES[row][1];
        List<PartDefinition> common = RealParts.ALL.values().stream().filter(d -> d.unlock().type() == UnlockRule.Type.STARTER).toList();
        long seed = world * 31 + biome.hashCode() * 0x9E3779B97F4A7C15L + i;
        return WildDesigns.generate(new Random(seed), BodyPlan.forSpecies(world, biome, i, Climate.TEMPERATE, land), Climate.TEMPERATE, land,
                common, RealParts.natives(row), RealParts.PARTS);
    }

    static Land land(int row) {
        Set<String> tags = Set.of(WildSheet.BIOMES[row][2].split(" "));
        return Land.of(WildSheet.BIOMES[row][1], tags::contains).orElse(null);
    }

    static String kind(Genome g) {
        for (PartPlacement p : g.parts()) if (p.partId().contains("kit_home_")) return WildDesigns.kindOf(p.partId());
        return "none";
    }

    static void lands() {
        check("plains are grass", land(0) == Land.GRASS);
        check("a forest is forest", land(1) == Land.FOREST);
        check("a desert and the badlands are desert", land(2) == Land.DESERT && land(3) == Land.DESERT);
        check("a jungle is jungle", land(5) == Land.JUNGLE);
        check("a snowy taiga is snow before it is forest", land(6) == Land.SNOW);
        check("a swamp is swamp", land(7) == Land.SWAMP);
        check("a dark forest is its own land", land(9) == Land.DARK);
        check("windswept hills are hills", land(12) == Land.HILLS);
        check("the sea has no land", Land.of("minecraft:ocean", t -> t.equals("minecraft:is_ocean")).isEmpty());
        check("an unknown biome has no land", Land.of("mod:strange", t -> false).isEmpty());
    }

    static void sameWithoutALand() {
        boolean same = true, named = true;
        for (long world = 1; world <= 6; world++) for (int row = 0; row < WildSheet.BIOMES.length; row++) for (int i = 0; i < 4; i++) {
            Genome old = RealParts.species(world, row, i);
            String biome = WildSheet.BIOMES[row][1];
            List<PartDefinition> common = RealParts.ALL.values().stream().filter(d -> d.unlock().type() == UnlockRule.Type.STARTER).toList();
            long seed = world * 31 + biome.hashCode() * 0x9E3779B97F4A7C15L + i;
            Genome none = WildDesigns.generate(new Random(seed), BodyPlan.forSpecies(world, biome, i, Climate.TEMPERATE, null), Climate.TEMPERATE, null,
                    common, RealParts.natives(row), RealParts.PARTS);
            same &= old.equals(none);
            // With a land its plan may differ, so only the draw of id and name is compared, on the same plan.
            Genome in = WildDesigns.generate(new Random(seed), BodyPlan.forSpecies(world, biome, i), Climate.TEMPERATE, land(row), common,
                    RealParts.natives(row), RealParts.PARTS);
            named &= in.id().equals(old.id()) && in.name().equals(old.name());
        }
        check("without a land a species is exactly what it was", same);
        check("a land changes neither a species' id nor its name", named);
    }

    static void belonging() {
        Map<Land, Map<String, Integer>> kinds = new HashMap<>();
        Map<Land, Integer> count = new HashMap<>();
        boolean valid = true, sized = true, apart = true, sculpted = true;
        int alike = 0, biomes = 0;
        for (long world = 1; world <= 40; world++) for (int row = 0; row < WildSheet.BIOMES.length; row++) {
            Land land = land(row);
            if (land == null) continue;
            Set<Integer> plans = new HashSet<>();
            List<Integer> coats = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                Genome g = species(world * 7919, row, i, land);
                valid &= WildDesigns.valid(g, RealParts.PARTS);
                double[] s = GenomeValidator.size(g, RealParts.PARTS);
                sized &= s[0] <= GenomeValidator.MAX_WIDTH && s[1] <= GenomeValidator.MAX_HEIGHT && s[2] <= GenomeValidator.MAX_LENGTH;
                sculpted &= !kind(g).equals("none");
                kinds.computeIfAbsent(land, k -> new HashMap<>()).merge(kind(g), 1, Integer::sum);
                count.merge(land, 1, Integer::sum);
                plans.add(BodyPlan.forSpecies(world * 7919, WildSheet.BIOMES[row][1], i, Climate.TEMPERATE, land));
                coats.add(g.paint().base());
            }
            apart &= plans.size() == 4;
            biomes++;
            if (new HashSet<>(coats).size() == 1) alike++;
        }
        check("every species in a land is a sound creature", valid);
        check("none is bigger than the size limit: the big ones are giants and apexes", sized);
        check("every one wears a sculpted body", sculpted);
        check("a biome's four species still take four different plans", apart);
        check("a biome's four species almost never all wear one coat (" + alike + " of " + biomes + ")", alike * 50 < biomes);
        Map<String, Integer> snow = kinds.get(Land.SNOW), desert = kinds.get(Land.DESERT), swamp = kinds.get(Land.SWAMP), jungle = kinds.get(Land.JUNGLE);
        int snows = count.get(Land.SNOW), deserts = count.get(Land.DESERT), swamps = count.get(Land.SWAMP);
        check("snow has no reptiles, amphibians or insects (" + snow + ")", snow.getOrDefault("reptile", 0) + snow.getOrDefault("amphibian", 0) + snow.getOrDefault("insect", 0) == 0);
        check("snow is mostly mammals, with birds", snow.getOrDefault("mammal", 0) * 2 > snows && snow.getOrDefault("bird", 0) > 0);
        check("a desert is mostly reptiles and insects (" + desert + ")", (desert.getOrDefault("reptile", 0) + desert.getOrDefault("insect", 0)) * 10 > deserts * 6);
        check("a desert has no amphibians", desert.getOrDefault("amphibian", 0) == 0);
        check("a swamp has more amphibians than mammals (" + swamp + ")", swamp.getOrDefault("amphibian", 0) > swamp.getOrDefault("mammal", 0));
        check("a swamp is not one kind only", swamp.size() >= 4 && swamp.getOrDefault("amphibian", 0) * 10 < swamps * 7);
        check("a jungle has all five kinds (" + jungle + ")", jungle.size() == 5);
    }

    static void sizes() {
        int small = 0, bigger = 0, n = 0;
        for (long world = 1; world <= 40; world++) for (int row : new int[]{0, 2, 8}) for (int i = 0; i < 4; i++) {
            Land land = land(row);
            String biome = WildSheet.BIOMES[row][1];
            List<PartDefinition> common = RealParts.ALL.values().stream().filter(d -> d.unlock().type() == UnlockRule.Type.STARTER).toList();
            long seed = world * 31 + biome.hashCode() * 0x9E3779B97F4A7C15L + i;
            int plan = BodyPlan.forSpecies(world, biome, i, Climate.TEMPERATE, land);
            // The same plan with no land: its length as drawn.
            double drawn = WildDesigns.generate(new Random(seed), plan, Climate.TEMPERATE, null, common, RealParts.natives(row), RealParts.PARTS).spineLength();
            double got = WildDesigns.generate(new Random(seed), plan, Climate.TEMPERATE, land, common, RealParts.natives(row), RealParts.PARTS).spineLength();
            n++;
            if (got < drawn * 0.85) small++;
            if (got > drawn * 1.001) bigger++;
        }
        check("some species are small ones (" + small + " of " + n + ")", small * 10 > n && small * 10 < n * 6);
        check("none is bigger than it was drawn", bigger == 0);
    }

    static void suitedParts() {
        int beaked = 0, birds = 0;
        for (long world = 1; world <= 60; world++) for (int row : new int[]{0, 1, 5}) for (int i = 0; i < 4; i++) {
            Genome g = species(world * 104729, row, i, land(row));
            if (!kind(g).equals("bird")) continue;
            // Only where its biome has a beak to give: a mouth is never brought in from another biome's fossils.
            boolean has = RealParts.natives(row).stream().anyMatch(d -> d.id().contains("beak"))
                    || RealParts.ALL.values().stream().anyMatch(d -> d.unlock().type() == UnlockRule.Type.STARTER && d.id().contains("beak"));
            if (!has) continue;
            birds++;
            if (g.parts().stream().anyMatch(p -> p.partId().contains("beak"))) beaked++;
        }
        check("birds turn up where there are beaks (" + birds + ")", birds > 10);
        check("a bird has a beak where its biome has one (" + beaked + " of " + birds + ")", beaked * 10 >= birds * 9);
    }

    public static void main(String[] args) {
        lands();
        sameWithoutALand();
        belonging();
        sizes();
        suitedParts();
        System.out.println("Wild land tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void check(String name, boolean ok) {
        if (ok) {
            passed++;
            return;
        }
        failed++;
        System.out.println("FAIL: " + name);
    }
}
