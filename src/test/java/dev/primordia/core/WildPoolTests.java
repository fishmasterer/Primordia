package dev.primordia.core;

import com.google.gson.JsonParser;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.progress.UnlockRule;
import dev.primordia.core.wild.BodyPlan;
import dev.primordia.core.wild.Climate;
import dev.primordia.core.wild.EmpireBodies;
import dev.primordia.core.wild.Land;
import dev.primordia.core.wild.PlanetNatives;
import dev.primordia.core.wild.WildDesigns;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * The wild species of a world already being played stay the animals they are when parts are added ({@code WildPool}). What the species of
 * every kind of biome, of generated planets and of empires were in 0.48.0 is kept in wild-species-0.48.0.txt, a number for each: their
 * names, bodies, parts and colours. Eyes and coat patterns are left out, for they are given after the draw.
 *
 * <p>If this fails, existing worlds would get other animals: mend the draw, and do not write the numbers anew. {@code main} with the
 * argument {@code print} prints them as they are now.
 */
public final class WildPoolTests {
    private static final Path THEN = Path.of("src/test/resources/wild-species-0.48.0.txt");
    private static int passed, failed;

    /** Every biome tag whose fossils hold a part, with those parts. */
    private static Map<String, List<PartDefinition>> natives() throws IOException {
        Map<String, List<PartDefinition>> out = new TreeMap<>();
        try (Stream<Path> files = Files.list(Path.of("src/main/resources/data/primordia/parts"))) {
            for (Path f : files.sorted().toList()) {
                var unlock = JsonParser.parseString(Files.readString(f)).getAsJsonObject().getAsJsonObject("unlock");
                if (unlock == null || !unlock.has("biome_tag") || !unlock.get("type").getAsString().equals("fossil")) continue;
                out.computeIfAbsent(unlock.get("biome_tag").getAsString(), k -> new ArrayList<>())
                        .add(RealParts.ALL.get("primordia:" + f.getFileName().toString().replace(".json", "")));
            }
        }
        return out;
    }

    /** A number for these species: who they are, and not what is given to them later. */
    private static String number(List<Genome> species) {
        long h = 1469598103934665603L;
        for (Genome g : species) {
            StringBuilder s = new StringBuilder(g.id() + g.name() + String.format(Locale.ROOT, "%.4f", g.spineLength()));
            g.segments().forEach(b -> s.append(String.format(Locale.ROOT, " %.4f", b.radius())));
            for (PartPlacement p : g.parts())
                s.append(' ').append(RealParts.PARTS.get(p.partId()).filter(d -> d.slot().is(PartSlot.EYES)).isPresent() ? "eyes" : p.partId());
            s.append(g.paint().base()).append(' ').append(g.paint().accent()).append(' ').append(g.paint().detail());
            for (int i = 0; i < s.length(); i++) h = (h ^ s.charAt(i)) * 1099511628211L;
        }
        return Long.toHexString(h);
    }

    private static List<PartDefinition> starters(Collection<PartDefinition> all) {
        return all.stream().filter(d -> d.unlock().type() == UnlockRule.Type.STARTER).toList();
    }

    /** The species of a tag's biome in a few worlds, one on each body plan, as WildSpawns makes them. */
    private static List<Genome> biome(String tag, List<PartDefinition> natives, List<PartDefinition> common) {
        List<Genome> out = new ArrayList<>();
        Land land = Land.of("test:" + tag, tag::equals).orElse(null);
        Climate climate = tag.contains("snowy") || tag.contains("taiga") ? Climate.COLD : tag.contains("desert") || tag.contains("savanna") ? Climate.HOT : Climate.TEMPERATE;
        for (long world = 1; world <= 4; world++) for (int i = 0; i < BodyPlan.ALL.size(); i++)
            out.add(WildDesigns.generate(new Random(world * 31 + tag.hashCode() * 0x9E3779B97F4A7C15L + i), BodyPlan.forSpecies(world, tag, i, climate, land),
                    climate, land, common, natives, RealParts.PARTS));
        return out;
    }

    private static List<Genome> planets(Collection<PartDefinition> all) {
        List<Genome> out = new ArrayList<>();
        for (Star s : Galaxy.generate(42, 300).stars().stream().filter(s -> s.role() == Star.Role.NONE).limit(25).toList())
            for (PlanetRecipe r : StarPlanets.roll(s))
                if (!r.life().isNone()) for (var who : PlanetNatives.of(r)) out.add(PlanetNatives.design(r, who, all, RealParts.PARTS));
        return out;
    }

    private static List<Genome> empires(Collection<PartDefinition> all) {
        List<Genome> out = new ArrayList<>();
        for (long seed = 1; seed <= 60; seed++) out.add(EmpireBodies.draw(seed, all, RealParts.PARTS));
        return out;
    }

    private static Map<String, String> now() throws IOException {
        Map<String, String> out = new LinkedHashMap<>();
        List<PartDefinition> common = starters(RealParts.ALL.values());
        natives().forEach((tag, natives) -> out.put(tag, number(biome(tag, natives, common))));
        out.put("no_fossils", number(biome("no_fossils", List.of(), common)));
        out.put("planets", number(planets(RealParts.ALL.values())));
        out.put("empires", number(empires(RealParts.ALL.values())));
        return out;
    }

    private static PartDefinition called(PartDefinition d, String id, UnlockRule unlock) {
        return new PartDefinition(id, d.slot(), d.complexity(), d.cost(), d.stats(), d.abilities(), d.reach(), d.diet(), unlock, d.display(), d.moves(), d.guard());
    }

    /** A new part of every slot, in a biome's fossils, among the starters and anywhere else, moves nobody. */
    private static void newParts() throws IOException {
        List<PartDefinition> fresh = new ArrayList<>(), freshStarters = new ArrayList<>();
        for (PartDefinition d : RealParts.ALL.values()) {
            if (fresh.stream().anyMatch(f -> f.slot() == d.slot())) continue;
            for (String name : List.of("primordia:a_new_", "primordia:z_new_")) { // before all the others, and after them
                fresh.add(called(d, name + fresh.size(), d.unlock().type() == UnlockRule.Type.STARTER ? UnlockRule.NONE : d.unlock()));
                freshStarters.add(called(d, name + "starter_" + fresh.size(), new UnlockRule(UnlockRule.Type.STARTER, "", 0)));
            }
        }
        List<PartDefinition> all = new ArrayList<>(RealParts.ALL.values()), common = starters(all), more = new ArrayList<>(common);
        all.addAll(fresh);
        all.addAll(freshStarters);
        more.addAll(freshStarters);
        check("there is a new part of several slots (" + fresh.size() + ")", fresh.size() >= 14);
        for (var e : natives().entrySet()) {
            List<PartDefinition> with = new ArrayList<>(e.getValue());
            with.addAll(fresh);
            check("new parts leave the species of " + e.getKey() + " as they were", biome(e.getKey(), with, more).equals(biome(e.getKey(), e.getValue(), common)));
        }
        check("new parts leave planets' species as they were", planets(all).equals(planets(RealParts.ALL.values())));
        check("new parts leave empires' peoples as they were", empires(all).equals(empires(RealParts.ALL.values())));
    }

    public static void main(String[] args) throws IOException {
        if (args.length > 0) {
            now().forEach((where, n) -> System.out.println(where + " " + n));
            return;
        }
        Map<String, String> now = now();
        List<String> then = Files.readAllLines(THEN);
        check("the species of 0.48.0 are all here (" + then.size() + ")", then.size() > 20);
        for (String line : then) {
            String[] w = line.split(" ");
            check("species are as in 0.48.0: " + w[0], w[1].equals(now.get(w[0])));
        }
        newParts();
        System.out.println("Wild pool tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void check(String name, boolean ok) {
        if (ok) {
            passed++;
            return;
        }
        failed++;
        System.out.println("FAIL: " + name);
    }
}
