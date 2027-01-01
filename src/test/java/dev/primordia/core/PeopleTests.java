package dev.primordia.core;

import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.Stats;
import dev.primordia.core.people.Contest;
import dev.primordia.core.people.People;
import dev.primordia.core.people.WayOfLife;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.UnlockRule;
import dev.primordia.core.social.Display;
import dev.primordia.core.social.Taste;
import dev.primordia.core.wild.BodyPlan;
import dev.primordia.core.wild.Climate;
import dev.primordia.core.wild.Land;
import dev.primordia.core.wild.WildDesigns;
import dev.primordia.core.wild.WildPool;
import dev.primordia.core.wild.spawn.Niche.Rhythm;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** What a people is by its species' body ({@link People}, docs/peoples.md). Run with the other Civilization rule tests. */
final class PeopleTests {
    private PeopleTests() {}

    private static final Taste TASTE = new Taste(List.of(Display.CALL, Display.DANCE), Display.GLOW, 1, "minecraft:apple");

    private static void check(String name, boolean ok) {
        CivTests.check("peoples: " + name, ok);
    }

    /** A body with legs. */
    private static People.Body body(Diet diet, double health, double attack, double defence, String... abilities) {
        return new People.Body(diet, new Stats(health, 0.25, attack, defence, 16, 0.42), ids(abilities), true);
    }

    private static People.Body legless(Diet diet, String... abilities) {
        return new People.Body(diet, new Stats(14, 0.25, 4, 2, 16, 0.42), ids(abilities), false);
    }

    private static Set<String> ids(String... abilities) {
        return java.util.Arrays.stream(abilities).map(a -> "primordia:" + a).collect(java.util.stream.Collectors.toSet());
    }

    private static People of(People.Body b, Dwelling home) { return People.of(b, home, TASTE); }

    private static WayOfLife way(People.Body b) { return of(b, Dwelling.LAND).way(); }

    static void run() {
        ways();
        waking();
        sameForASpecies();
        shares();
        PeopleTradeTests.run();
    }

    private static void ways() {
        check("a hunter of the sea is a pack, or a stalker that hides", way(legless(Diet.CARNIVORE, "swim")) == WayOfLife.PACK && way(legless(Diet.CARNIVORE, "gills", "stealth")) == WayOfLife.STALKER);
        check("anything else with no legs that swims is a school", way(legless(Diet.HERBIVORE, "gills")) == WayOfLife.SCHOOL && way(legless(Diet.OMNIVORE, "swim", "stealth")) == WayOfLife.SCHOOL);
        check("so is what lives in the sea, whatever its body, before wings or claws count", of(body(Diet.OMNIVORE, 14, 4, 4, "glide", "dig"), Dwelling.WATER).way() == WayOfLife.SCHOOL);
        check("a swimmer with legs lives on land", way(body(Diet.HERBIVORE, 14, 2, 2, "swim")) == WayOfLife.HERD);
        check("no legs alone make no swimmer", way(legless(Diet.HERBIVORE)) == WayOfLife.HERD);
        check("wings come before claws that dig", way(body(Diet.CARNIVORE, 14, 8, 2, "glide", "dig")) == WayOfLife.WING);
        check("who digs, or lives in the caves, burrows", way(body(Diet.CARNIVORE, 14, 8, 2, "dig")) == WayOfLife.BURROWER && of(body(Diet.HERBIVORE, 14, 2, 2), Dwelling.UNDERGROUND).way() == WayOfLife.BURROWER);
        check("a hunter that hides is a stalker", way(body(Diet.CARNIVORE, 30, 5, 9, "stealth")) == WayOfLife.STALKER);
        check("so is a frail one that hits hard", way(body(Diet.CARNIVORE, People.FRAIL, 6, 4)) == WayOfLife.STALKER);
        check("a sturdy one, or one that hits no harder than it is guarded, is a pack", way(body(Diet.CARNIVORE, People.FRAIL + 1, 6, 4)) == WayOfLife.PACK && way(body(Diet.CARNIVORE, People.FRAIL, 5, 4)) == WayOfLife.PACK);
        for (Diet d : List.of(Diet.HERBIVORE, Diet.OMNIVORE)) {
            check(d.id() + ": armour makes a tank", way(body(d, 14, 5, People.ARMOURED)) == WayOfLife.TANK);
            check(d.id() + ": not if it is thin, or little beside its health or its attack", way(body(d, 10, 1, People.ARMOURED - 1)) != WayOfLife.TANK
                    && way(body(d, 30, 1, People.ARMOURED)) != WayOfLife.TANK && way(body(d, 14, 7, People.ARMOURED)) != WayOfLife.TANK);
        }
        check("other plant eaters are a herd, and so is what has no mouth", way(body(Diet.HERBIVORE, 14, 9, 1, "stealth")) == WayOfLife.HERD && way(body(Diet.NONE, 14, 1, 1)) == WayOfLife.HERD);
        check("what eats both is a pack if it is fierce, else a scavenger", way(body(Diet.OMNIVORE, 14, 3 + People.FIERCE, 3)) == WayOfLife.PACK && way(body(Diet.OMNIVORE, 14, 3, 3)) == WayOfLife.SCAVENGER);
        check("a contest to each way, and none for a scavenger", java.util.Arrays.stream(WayOfLife.values()).map(w -> w.contest).distinct().count() == WayOfLife.values().length
                && WayOfLife.SCAVENGER.contest == Contest.NONE && WayOfLife.PACK.contest == Contest.FIGHT && WayOfLife.HERD.contest == Contest.STAND);
    }

    private static void waking() {
        check("night eyes are for the night, a stalker's too", of(body(Diet.HERBIVORE, 14, 2, 2, "night_eyes"), Dwelling.LAND).waking() == Rhythm.NOCTURNAL
                && of(body(Diet.CARNIVORE, 14, 8, 2, "stealth", "night_eyes"), Dwelling.LAND).waking() == Rhythm.NOCTURNAL);
        check("other stalkers are out at dusk and dawn", of(body(Diet.CARNIVORE, 14, 8, 2, "stealth"), Dwelling.LAND).waking() == Rhythm.CREPUSCULAR);
        check("everybody else by day", of(body(Diet.HERBIVORE, 14, 2, 2, "stealth"), Dwelling.LAND).waking() == Rhythm.DIURNAL);
        for (WayOfLife w : WayOfLife.values()) for (String k : List.of("way." + w.id(), "contest." + w.contest.id()))
            check("there are words for " + k, CivTests.LANG.contains("\"primordia.ui.its_people." + k + "\""));
        for (Rhythm r : List.of(Rhythm.DIURNAL, Rhythm.NOCTURNAL, Rhythm.CREPUSCULAR)) check("there are words for " + r.id(), CivTests.LANG.contains("\"primordia.ui.its_people.waking." + r.id() + "\""));
    }

    private static void sameForASpecies() {
        for (int row = 0; row < WildSheet.BIOMES.length; row++) {
            Genome g = people(7, row, 3, WildPool.THIRD);
            People p = People.of(g, RealParts.PARTS, Dwelling.LAND);
            check("the same body is the same people", p.equals(People.of(g.withParts(List.copyOf(g.parts())), RealParts.PARTS, Dwelling.LAND)));
            check("it likes two displays and dislikes another", p.taste().likes().size() == 2 && !p.taste().likes(p.taste().dislike()));
        }
    }

    /** People {@code i} of a row of {@link WildSheet#BIOMES}, drawn as WildSpawns.designForCity draws a rival city's. */
    static Genome people(long world, int row, int i, WildPool era) {
        String biome = WildSheet.BIOMES[row][1];
        Land land = WildLandTests.land(row);
        Climate climate = land == Land.SNOW ? Climate.COLD : land == Land.DESERT || land == Land.JUNGLE || biome.equals("minecraft:savanna") ? Climate.HOT : Climate.TEMPERATE;
        long city = new java.util.SplittableRandom(world * 7919 + row * 131 + i).nextLong(), seed = world * 31 + city * 0x9E3779B97F4A7C15L + 0x2545F4914F6CDD1DL;
        List<PartDefinition> common = RealParts.ALL.values().stream().filter(d -> d.unlock().type() == UnlockRule.Type.STARTER).toList();
        return WildDesigns.generate(new Random(seed), BodyPlan.forSpecies(world, biome, (int) Math.floorMod(city, 1L << 20), climate, land, era), climate, land, era,
                common, RealParts.natives(row), RealParts.PARTS);
    }

    /** Every way of life is out there, and none is most of them. */
    private static void shares() {
        for (WildPool era : List.of(WildPool.FIRST, WildPool.THIRD)) {
            Map<WayOfLife, Integer> n = new EnumMap<>(WayOfLife.class);
            Map<Rhythm, Integer> awake = new EnumMap<>(Rhythm.class);
            int all = 0;
            for (long world = 1; world <= 100; world++) for (int row = 0; row < WildSheet.BIOMES.length; row++) for (int i = 0; i < 4; i++) {
                People p = People.of(people(world, row, i, era), RealParts.PARTS, Dwelling.LAND);
                n.merge(p.way(), 1, Integer::sum);
                awake.merge(p.waking(), 1, Integer::sum);
                all++;
            }
            StringBuilder table = new StringBuilder("Peoples of " + all + " land cities, parts " + era + ":");
            for (WayOfLife w : WayOfLife.values()) table.append(String.format(java.util.Locale.ROOT, " %s %.1f%%", w.id(), 100.0 * n.getOrDefault(w, 0) / all));
            for (Rhythm r : awake.keySet()) table.append(String.format(java.util.Locale.ROOT, "%s %s %.1f%%", r == Rhythm.DIURNAL ? ";" : "", r.id(), 100.0 * awake.get(r) / all));
            System.out.println(table);
            int of = all;
            java.util.function.ToDoubleFunction<WayOfLife> share = w -> (double) n.getOrDefault(w, 0) / of;
            check("herds and packs are common: " + table, share.applyAsDouble(WayOfLife.HERD) >= 0.05 && share.applyAsDouble(WayOfLife.PACK) >= 0.05);
            check("and so are two other ways: " + table, java.util.Arrays.stream(WayOfLife.values()).filter(w -> w != WayOfLife.HERD && w != WayOfLife.PACK && share.applyAsDouble(w) >= 0.05).count() >= 2);
            check("no way is nearly half of all: " + table, java.util.Arrays.stream(WayOfLife.values()).allMatch(w -> share.applyAsDouble(w) <= 0.45));
        }
    }
}
