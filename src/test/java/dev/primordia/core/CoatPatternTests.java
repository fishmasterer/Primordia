package dev.primordia.core;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.genome.CoatPatterns;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.Img;
import dev.primordia.core.part.GenomeValidator;
import dev.primordia.core.part.HomeBodies;
import dev.primordia.core.wild.Land;
import dev.primordia.core.wild.WildPatterns;
import dev.primordia.core.wild.spawn.Niche.Bucket;

import java.io.IOException;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** Coat patterns: each shows on a body, how rare each is, who may wear it, and which wild species do. Run with {@code ./gradlew coatPatternTests}. */
public final class CoatPatternTests {
    private static int passed, failed;

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }

    private static Genome wearing(Genome g, String pattern) {
        return GenomeEdits.withPaint(g, new Paint(0xB9854B, 0xEFE3C2, 0x2A1C14, pattern));
    }

    private static Img atlas(Genome g) throws IOException {
        return CreatureLook.build(g, RealParts.PARTS, new CreatureRig(g, RealParts.PARTS), RealParts.art()).atlas();
    }

    /** How much of a sheet's painted part differs from another's. */
    private static double differs(Img a, Img b) {
        int all = 0, off = 0;
        for (int y = 0; y < a.h(); y++) for (int x = 0; x < a.w(); x++) {
            int p = a.get(x, y), q = b.get(x, y);
            if (p >>> 24 == 0) continue;
            all++;
            if (Math.abs((p >> 16 & 255) - (q >> 16 & 255)) + Math.abs((p >> 8 & 255) - (q >> 8 & 255)) + Math.abs((p & 255) - (q & 255)) > 30) off++;
        }
        return off / (double) all;
    }

    public static void main(String[] args) throws IOException {
        shown();
        tiers();
        locks();
        wild();
        System.out.println("Coat pattern tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void shown() throws IOException {
        for (String kit : List.of("primordia:kit_home_sabrecat", "primordia:kit_home_brute")) {
            Genome g = HomeBodies.wear(LookPreview.starter(Paint.DEFAULT), kit, RealParts.PARTS);
            Img plain = atlas(wearing(g, "solid"));
            check(kit + ": a wild coat's marking is drawn too", differs(atlas(wearing(g, "calm")), atlas(wearing(g, "calm_rosettes"))) > 0.01);
            Set<Long> looks = new HashSet<>();
            for (String p : CoatPatterns.all()) {
                Img worn = atlas(wearing(g, p));
                long sum = 0;
                for (int y = 0; y < worn.h(); y++) for (int x = 0; x < worn.w(); x++) sum = sum * 31 + worn.get(x, y);
                check(kit + ": " + p + " is a look of its own", looks.add(sum));
                if (p.equals("solid")) continue;
                double off = differs(plain, worn);
                check(kit + ": " + p + " shows: " + off, off > 0.01);
            }
        }
    }

    private static void tiers() {
        check("three are open to all, and all three are common", CoatPatterns.known(Set.of()).equals(CoatPatterns.OPEN) && CoatPatterns.OPEN.size() == 3
                && CoatPatterns.of(Bucket.COMMON).containsAll(CoatPatterns.OPEN));
        check("each is in one tier", CoatPatterns.all().size() == 39 && new HashSet<>(CoatPatterns.all()).size() == 39);
        check("a wild coat's pattern goes by its own name", CoatPatterns.kind("calm_glow_spots").equals("glow_spots") && CoatPatterns.tier("calm_glow_spots") == Bucket.VERY_RARE);
        check("no pattern, a wild plain coat and an unknown one are plain", CoatPatterns.free(null) && CoatPatterns.kind("calm").equals("solid") && CoatPatterns.free("no_such"));
        check("a pattern learnt is not counted as a part", CoatPatterns.parts(List.of("primordia:leg_stout", CoatPatterns.unlockId("net"))) == 1);
        Random random = new Random(5);
        boolean free = true;
        for (int i = 0; i < 300; i++) free &= CoatPatterns.free(dev.primordia.core.genome.HideIdeas.surprise(random).pattern());
        check("Surprise me gives only patterns anybody may wear", free);
    }

    private static boolean locked(String before, String after, Set<String> unlocked) {
        Genome g = LookPreview.starter(Paint.DEFAULT);
        return GenomeValidator.validate(wearing(g, before), wearing(g, after), RealParts.PARTS, new GenomeValidator.PlayerContext(unlocked, 0)).stream()
                .anyMatch(v -> v.code().equals("locked_pattern"));
    }

    private static void locks() {
        check("an open one can be put on by anybody", !locked("solid", "stripes", Set.of()));
        check("but not every common one", locked("solid", "saddle", Set.of()) && !locked("solid", "saddle", Set.of(CoatPatterns.unlockId("saddle"))));
        Paint mine = new Paint(1, 2, 3, "spots"), theirs = new Paint(4, 5, 6, "saddle");
        check("a scheme gives its colours without a pattern not learnt", CoatPatterns.allowed(mine, theirs, Set.of()).equals(new Paint(4, 5, 6, "spots"))
                && CoatPatterns.allowed(mine, theirs, Set.of(CoatPatterns.unlockId("saddle"))).equals(theirs));
        check("a rare one can't", locked("solid", "rosettes", Set.of()));
        check("until it is learnt", !locked("solid", "rosettes", Set.of(CoatPatterns.unlockId("rosettes"))));
        check("and learning one opens no other", locked("solid", "net", Set.of(CoatPatterns.unlockId("rosettes"))));
        check("a pattern already worn may stay", !locked("rosettes", "rosettes", Set.of()));
        check("also when it was a wild one's", !locked("calm_glow_spots", "glow_spots", Set.of()));
    }

    private static void wild() throws IOException {
        for (String kind : List.of("mammal", "reptile", "bird", "amphibian", "insect")) {
            Map<Bucket, Integer> n = new EnumMap<>(Bucket.class);
            Random random = new Random(9);
            for (int i = 0; i < 20000; i++) {
                String p = WildPatterns.of(kind, Land.JUNGLE, random.nextDouble(), random.nextDouble());
                n.merge(CoatPatterns.tier(p), 1, Integer::sum);
                if (p.equals("glow_spots")) check("glow spots are only on other planets", false);
            }
            int c = n.getOrDefault(Bucket.COMMON, 0), u = n.getOrDefault(Bucket.UNCOMMON, 0), r = n.getOrDefault(Bucket.RARE, 0), v = n.getOrDefault(Bucket.VERY_RARE, 0);
            check(kind + ": the rarer the tier, the fewer wear it: " + n, c > u && u > r && r > v);
        }
        Genome body = HomeBodies.wear(LookPreview.starter(Paint.DEFAULT), "primordia:kit_home_sabrecat", RealParts.PARTS);
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 400; i++) {
            Genome g = wearing(body, "solid").withId(new UUID(i * 0x9E3779B97F4A7C15L, i));
            Genome worn = WildPatterns.wear(g, null);
            if (!WildPatterns.wear(g, null).equals(worn)) check("a species keeps its pattern", false);
            seen.add(worn.paint().pattern());
        }
        check("species of one body differ: " + seen, seen.size() > 6 && seen.contains("solid"));
        Genome soft = WildPatterns.wear(wearing(body, "calm").withId(new UUID(0, 1)), null);
        check("a wild coat stays a soft one under its marking: " + soft.paint().pattern(), soft.paint().pattern().startsWith("calm"));
        Genome herd = wearing(body, "calm_spots");
        Set<Paint> paints = new HashSet<>();
        for (int i = 0; i < CoatPatterns.INDIVIDUALS; i++) {
            Genome one = CoatPatterns.individual(herd, i);
            paints.add(one.paint());
            check("animal " + i + " of a herd is of its species and wears its pattern", one.id().equals(herd.id()) && CoatPatterns.kind(one.paint().pattern()).equals("spots")
                    && CoatPatterns.individual(one.paint().pattern()) == i && one.paint().accent() == herd.paint().accent());
            check("and is made an individual once", CoatPatterns.individual(one, i + 1) == one || i == 0);
            if (i > 0) check("animal " + i + " looks unlike the first", differs(atlas(herd), atlas(one)) > 0.05);
        }
        check("the animals of a herd differ", paints.size() == CoatPatterns.INDIVIDUALS);
        Genome players = wearing(body, "spots");
        check("a player's design is the same on everybody", CoatPatterns.individual(players, 2) == players);
        Genome native_ = wearing(body, "calm_glow_spots");
        check("another planet's native keeps its own coat", WildPatterns.wear(native_, Land.GRASS) == native_);
        Genome bare = wearing(LookPreview.starter(Paint.DEFAULT), "solid");
        check("a body without a sculpture is left alone", WildPatterns.wear(bare, Land.GRASS) == bare);
    }
}
