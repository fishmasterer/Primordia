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
import dev.primordia.core.progress.MobParts;
import dev.primordia.core.progress.UnlockRule;
import dev.primordia.core.wild.BodyPlan;
import dev.primordia.core.wild.Climate;
import dev.primordia.core.wild.EmpireBodies;
import dev.primordia.core.wild.Land;
import dev.primordia.core.wild.PlanetNatives;
import dev.primordia.core.wild.WildDesigns;
import dev.primordia.core.wild.WildPool;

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
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * The wild species of a world already being played stay the animals they are when parts are added ({@code WildPool}). What the species of
 * every kind of biome, of generated planets and of empires were in 0.48.0 is kept in wild-species-0.48.0.txt, a number for each: their
 * names, bodies, parts and colours. wild-species-0.49.0.txt has those of worlds begun in 0.49.0, whose species have its new parts, and wild-species-0.50.0.txt those of worlds begun in 0.50.0, which are dealt four more body plans. Eyes and coat patterns are left out, for they are given after the draw.
 *
 * <p>If this fails, existing worlds would get other animals: mend the draw, and do not write the numbers anew. {@code main} with the
 * argument {@code print}, {@code print new} or {@code print new new} prints them as they are now. Only the newest list, before its release is out, may change.
 */
public final class WildPoolTests {
    private static final Map<WildPool, String> RELEASES = Map.of(WildPool.FIRST, "0.48.0", WildPool.SECOND, "0.49.0", WildPool.THIRD, "0.50.0");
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
    private static List<Genome> biome(WildPool era, String tag, List<PartDefinition> natives, List<PartDefinition> common) {
        List<Genome> out = new ArrayList<>();
        Land land = Land.of("test:" + tag, tag::equals).orElse(null);
        Climate climate = tag.contains("snowy") || tag.contains("taiga") ? Climate.COLD : tag.contains("desert") || tag.contains("savanna") ? Climate.HOT : Climate.TEMPERATE;
        for (long world = 1; world <= 4; world++) for (int i = 0; i < era.plans(); i++)
            out.add(WildDesigns.generate(new Random(world * 31 + tag.hashCode() * 0x9E3779B97F4A7C15L + i), BodyPlan.forSpecies(world, tag, i, climate, land, era),
                    climate, land, era, common, natives, RealParts.PARTS));
        return out;
    }

    private static List<Genome> planets(Collection<PartDefinition> all) {
        List<Genome> out = new ArrayList<>();
        for (Star s : Galaxy.generate(42, 300).stars().stream().filter(s -> s.role() == Star.Role.NONE).limit(25).toList())
            for (PlanetRecipe r : StarPlanets.roll(s))
                if (!r.life().isNone()) for (var who : PlanetNatives.of(r)) out.add(PlanetNatives.design(r, who, all, RealParts.PARTS));
        return out;
    }

    private static List<Genome> empires(WildPool era, Collection<PartDefinition> all) {
        List<Genome> out = new ArrayList<>();
        for (long seed = 1; seed <= 60; seed++) out.add(EmpireBodies.draw(seed, era, all, RealParts.PARTS));
        return out;
    }

    private static Map<String, String> now(WildPool era) throws IOException {
        Map<String, String> out = new LinkedHashMap<>();
        List<PartDefinition> common = starters(RealParts.ALL.values());
        natives().forEach((tag, natives) -> out.put(tag, number(biome(era, tag, natives, common))));
        out.put("no_fossils", number(biome(era, "no_fossils", List.of(), common)));
        out.put("planets", number(planets(RealParts.ALL.values())));
        out.put("empires", number(empires(era, RealParts.ALL.values())));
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
        for (WildPool era : WildPool.values()) for (var e : natives().entrySet()) {
            List<PartDefinition> with = new ArrayList<>(e.getValue());
            with.addAll(fresh);
            check(era + ": new parts leave the species of " + e.getKey() + " as they were", biome(era, e.getKey(), with, more).equals(biome(era, e.getKey(), e.getValue(), common)));
        }
        check("new parts leave planets' species as they were", planets(all).equals(planets(RealParts.ALL.values())));
        for (WildPool era : WildPool.values())
            check(era + ": new parts leave empires' peoples as they were", empires(era, all).equals(empires(era, RealParts.ALL.values())));
    }

    /** Every part the second list adds that lies in some biome's fossils is worn by a species there, and a mob's own part by none. */
    private static void newWorlds() throws IOException {
        Set<String> wild = new TreeSet<>(), worn = new TreeSet<>();
        List<PartDefinition> common = starters(RealParts.ALL.values());
        for (var e : natives().entrySet()) {
            e.getValue().forEach(d -> wild.add(d.id()));
            for (Genome g : biome(WildPool.SECOND, e.getKey(), e.getValue(), common)) g.parts().forEach(p -> worn.add(p.partId()));
        }
        empires(WildPool.SECOND, RealParts.ALL.values()).forEach(g -> g.parts().forEach(p -> worn.add(p.partId())));
        for (String id : wild) if (WildPool.SECOND.has(id) && !WildPool.FIRST.has(id)) check("a species of a new world wears " + id, worn.contains(id));
        for (PartDefinition d : RealParts.ALL.values()) if (MobParts.isMobs(d.id(), RealParts.PARTS))
            check("no list has a mob's own part: " + d.id(), !WildPool.FIRST.has(d.id()) && !WildPool.SECOND.has(d.id()) && !WildPool.THIRD.has(d.id()));
    }

    /** The plans of 0.50.0 are dealt only to worlds begun with it, each wears bodies there already were, and the editor's bodies are as they were. */
    private static void newPlans() {
        check("old worlds draw from the first twelve body plans, new ones from all " + BodyPlan.ALL.size(),
                WildPool.FIRST.plans() == BodyPlan.FIRST && WildPool.SECOND.plans() == BodyPlan.FIRST && WildPool.THIRD.plans() == BodyPlan.ALL.size());
        Set<String> old = new TreeSet<>();
        for (BodyPlan plan : BodyPlan.ALL.subList(0, BodyPlan.FIRST)) old.addAll(WildDesigns.kitsOf(plan));
        check("the first plans have " + old.size() + " bodies, which are the editor's", old.size() == 24 && old.equals(new TreeSet<>(dev.primordia.core.part.HomeBodies.ALL)));
        for (BodyPlan plan : BodyPlan.ALL.subList(BodyPlan.FIRST, BodyPlan.ALL.size()))
            check("the " + plan.name() + " wears bodies there already were: " + WildDesigns.kitsOf(plan), !WildDesigns.kitsOf(plan).isEmpty() && old.containsAll(WildDesigns.kitsOf(plan)));
        check("the third list has no part the second has not", RealParts.ALL.keySet().stream().allMatch(id -> WildPool.THIRD.has(id) == WildPool.SECOND.has(id)));
        for (WildPool era : WildPool.values()) {
            Set<Integer> dealt = new TreeSet<>();
            for (long world = 1; world <= 40; world++) for (String biome : List.of("minecraft:plains", "minecraft:desert", "minecraft:swamp"))
                for (int i = 0; i < 8; i++) dealt.add(BodyPlan.forSpecies(world, biome, i, Climate.TEMPERATE, Land.of(biome, t -> false).orElse(null), era));
            boolean any = dealt.stream().anyMatch(p -> p >= BodyPlan.FIRST);
            check(era + (era == WildPool.THIRD ? ": deals the new plans " : ": deals none of the new plans ") + dealt, any == (era == WildPool.THIRD));
        }
    }

    public static void main(String[] args) throws IOException {
        if (args.length > 0) {
            now(args.length > 2 ? WildPool.THIRD : args.length > 1 ? WildPool.SECOND : WildPool.FIRST).forEach((where, n) -> System.out.println(where + " " + n));
            return;
        }
        for (WildPool era : WildPool.values()) {
            Map<String, String> now = now(era);
            List<String> then = Files.readAllLines(Path.of("src/test/resources/wild-species-" + RELEASES.get(era) + ".txt"));
            check("the species of " + RELEASES.get(era) + " are all here (" + then.size() + ")", then.size() > 20);
            for (String line : then) {
                String[] w = line.split(" ");
                check("species are as in " + RELEASES.get(era) + ": " + w[0], w[1].equals(now.get(w[0])));
            }
        }
        newWorlds();
        newPlans();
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
