package dev.primordia.core.wild;

import dev.primordia.core.anim.Vec3;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.PartShape;
import dev.primordia.core.genome.SpineSegment;
import dev.primordia.core.look.BodyKit;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.terrain.Dressing;
import dev.primordia.core.terrain.DressingField;
import dev.primordia.core.terrain.Ground;
import dev.primordia.core.wild.spawn.Niche;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.SplittableRandom;

/**
 * The creatures of a generated planet whose regions have life of their own (docs/generated-planets.md, "Creatures").
 * Each region has a plant eater that comes in herds and a hunter that lives off it, and a sea has a swimmer. A species
 * is coloured for the ground it lives on, built for the planet's gravity, and wears a part or two of the planet's
 * family among parts any wild creature may have. The same recipe always has the same creatures.
 */
public final class PlanetNatives {
    private PlanetNatives() {}

    /** The home of what lives in the sea, whatever region it lies in. */
    public static final int SEA = -1;
    /** A region with less than this share of the planet as dry land has no creatures of its own: you would never find them. */
    static final double SMALLEST_HOME = 0.04;
    /** Gravity below which creatures grow tall and light, and above which they grow squat and strong. */
    static final double LIGHT = 0.55, HEAVY = 1.05;

    public enum Role { PREY, HUNTER, SWIMMER }

    /**
     * One species.
     *
     * @param index its place among the planet's species
     * @param home  the region it lives in, or {@link #SEA}
     * @param plan  its body plan's name ({@link AlienBody} or {@link BodyPlan})
     */
    public record Native(int index, int home, Role role, String plan) {
        public String id() {
            return "native_" + index;
        }
    }

    // ---- who lives where ---------------------------------------------------------------------------------------

    /** The regions of a planet with room for creatures of their own, and its sea if it has much of one. */
    public static List<Integer> homes(PlanetRecipe planet) {
        Ground ground = new Ground(planet.script());
        DressingField dress = new DressingField(ground.field());
        int[] dry = new int[planet.script().regions().size() + 1];
        int all = 0, wet = 0;
        boolean fluid = !planet.fluid().equals("minecraft:air");
        for (int x = -PlanetRecipe.EDGE; x <= PlanetRecipe.EDGE; x += 40) for (int z = -PlanetRecipe.EDGE; z <= PlanetRecipe.EDGE; z += 40) {
            double y = ground.height(x, z);
            all++;
            if (!fluid || y >= planet.seaLevel()) dry[dress.region(x, z, y)]++;
            else wet++;
        }
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < dry.length; i++) if (dry[i] >= all * SMALLEST_HOME) out.add(i);
        if (out.isEmpty()) out.add(0);
        if (planet.sea() && wet >= all * SMALLEST_HOME) out.add(SEA);
        return out;
    }

    public static List<Native> of(PlanetRecipe planet) {
        return of(planet.seed(), planet.gravity(), planet.life().homes());
    }

    /** A planet's species: no two with the same body plan while there are plans to go round. */
    public static List<Native> of(long seed, double gravity, List<Integer> homes) {
        Random r = new Random(new SplittableRandom(seed ^ 0x1F83D9ABFB41BD6BL).nextLong());
        List<Native> out = new ArrayList<>();
        Set<String> used = new java.util.HashSet<>();
        for (int home : homes) {
            if (home == SEA) {
                // Three kinds share a sea. Their bodies come from a draw of their own, so the species of the land are
                // the same with or without a sea.
                List<String> sea = plans(Role.SWIMMER, gravity);
                int first = (int) Math.floorMod(new SplittableRandom(seed ^ 0x5EA5EA5EA5ECL).nextLong(), (long) sea.size());
                for (int i = 0; i < Math.min(SEA_KINDS, sea.size()); i++)
                    out.add(new Native(out.size(), home, Role.SWIMMER, sea.get((first + i * 2) % sea.size())));
                continue;
            }
            out.add(new Native(out.size(), home, Role.PREY, plan(r, plans(Role.PREY, gravity), used)));
            if (homes.stream().filter(h -> h != SEA).count() == 1) // one kind of ground: two grazers share it
                out.add(new Native(out.size(), home, Role.PREY, plan(r, plans(Role.PREY, gravity), used)));
            out.add(new Native(out.size(), home, Role.HUNTER, plan(r, plans(Role.HUNTER, gravity), used)));
        }
        return out;
    }

    private static String plan(Random r, List<String> from, Set<String> used) {
        List<String> left = from.stream().filter(p -> !used.contains(p)).toList();
        if (left.isEmpty()) left = from;
        String p = left.get(r.nextInt(left.size()));
        used.add(p);
        return p;
    }

    /**
     * The body plans that suit a way of life at this gravity: tall and springy where it is light, low and broad where
     * it is heavy. On land they are all {@link AlienBody}s, which are found nowhere on the home planet.
     */
    static List<String> plans(Role role, double gravity) {
        boolean prey = role == Role.PREY;
        List<String> out = new ArrayList<>();
        if (role == Role.SWIMMER) {
            for (AlienBody b : AlienBody.ALL) if (b.sea()) out.add(b.name());
            return out;
        }
        for (AlienBody b : AlienBody.ALL)
            if ((prey ? b.kin().prey() : b.kin().hunter()) && (gravity >= LIGHT || b.kin().light()) && (gravity <= HEAVY || b.kin().heavy())) out.add(b.name());
        return out;
    }

    /**
     * The species on the land of a region. One too small for creatures of its own has those of the first that isn't.
     */
    public static List<Native> on(PlanetRecipe planet, int region) {
        List<Integer> homes = planet.life().homes();
        int home = homes.contains(region) ? region : homes.stream().filter(h -> h != SEA).findFirst().orElse(SEA);
        return of(planet).stream().filter(n -> n.home() == home).toList();
    }

    /** The places in the wild the species of a region and of the sea take, for the spawner. */
    public static List<Niche> niches(PlanetRecipe planet, int region) {
        List<Native> here = new ArrayList<>(on(planet, region));
        for (Native n : of(planet)) if (n.home() == SEA && !here.contains(n)) here.add(n);
        return here.stream().map(PlanetNatives::niche).toList();
    }

    private static Niche niche(Native n) {
        boolean hunter = n.role() == Role.HUNTER, sea = n.role() == Role.SWIMMER;
        // Hunters come in twos and threes, so that a pack takes on whatever grazes there.
        return new Niche(n.id(), -1, sea ? Niche.Context.WATER : Niche.Context.LAND, hunter ? Niche.Bucket.UNCOMMON : Niche.Bucket.COMMON, 1,
                2, hunter ? 3 : 5, Set.of(), Set.of(), Niche.Where.ANY, Niche.Rhythm.RESTLESS, new Niche.Body(List.of(), List.of(n.plan()), List.of(), "walker", 0));
    }

    /** The species that fills a place {@link #niches} gave. */
    public static java.util.Optional<Native> byNiche(PlanetRecipe planet, String niche) {
        return of(planet).stream().filter(n -> n.id().equals(niche)).findFirst();
    }

    // ---- what they look like -----------------------------------------------------------------------------------

    /** How many species a sea has. */
    static final int SEA_KINDS = 3;

    private static final List<String> SEA_MOUTHS = List.of("mouth_tendrils", "mouth_ring", "mouth_siphon", "mouth_small");
    private static final List<String> FINS = List.of("fin_tail", "fin_side", "fin_dorsal");
    /** How often a species' standout is a piece of its planet's family. */
    private static final double FAMILY = 0.35;

    /**
     * One species, composed whole from what its body lists ({@link AlienBody.Looks}), with one standout piece and no more.
     *
     * @param parts  every part there is
     * @param lookup the same, by id
     */
    public static Genome design(PlanetRecipe planet, Native who, Iterable<PartDefinition> parts, PartLookup lookup) {
        // Its id and name come first, from draws of their own: they must stay the same when a family's parts change.
        SplittableRandom seeds = new SplittableRandom(planet.seed() * 31 + who.index() * 0x9E3779B97F4A7C15L);
        Random born = new Random(seeds.nextLong()), r = new Random(seeds.nextLong());
        PartDefinition family = null;
        for (PartDefinition d : parts)
            if (d.id().startsWith("primordia:" + planet.life().family() + "_") && (d.slot() == PartSlot.DETAIL || d.slot() == PartSlot.BODY)
                    && (family == null || d.id().compareTo(family.id()) < 0)) family = d;
        AlienBody body = AlienBody.of(who.plan()).orElse(null);
        Genome g;
        if (body != null) {
            g = built(body, who.role() == Role.HUNTER, planet.gravity(), born, r, lookup);
            boolean kin = r.nextDouble() < FAMILY;
            String standout = one(r, body.looks().standout());
            g = with(g, kin && family != null ? family : part(lookup, standout), body.back(), lookup);
        } else {
            List<PartDefinition> worn = new ArrayList<>();
            for (String id : List.of("leg_paddle", one(r, SEA_MOUTHS), one(r, List.of("eyes_almond", "eyes_beads", "eyes_dot")), one(r, FINS))) {
                PartDefinition d = part(lookup, id);
                if (d != null) worn.add(d);
            }
            int plan = 0;
            for (int i = 0; i < BodyPlan.ALL.size(); i++) if (BodyPlan.ALL.get(i).name().equals(who.plan())) plan = i;
            g = WildDesigns.generate(born, plan, Climate.TEMPERATE, List.of(), worn, lookup);
        }
        return new Genome(g.format(), g.id(), g.name(), g.author(), g.segments(), g.spineLength(), g.parts(), coat(planet, who),
                g.generation(), g.dnaSpent(), g.build());
    }

    private static String one(Random r, List<String> from) {
        return from.isEmpty() ? "" : from.get(r.nextInt(from.size()));
    }

    /**
     * An {@link AlienBody} of flesh. Its proportions vary a little by species, and by its planet's pull: where that is
     * light, long thin legs under a slim body, and where it is heavy, short thick ones under a broad one.
     */
    public static Genome built(AlienBody body, boolean hunts, double gravity, Random born, Random r, PartLookup lookup) {
        java.util.UUID id = new java.util.UUID(born.nextLong(), born.nextLong());
        String name = WildDesigns.name(born);
        AlienBody.Looks looks = body.looks();
        double light = Math.max(0, Math.min(0.8, 1 - gravity)), heavy = Math.max(0, Math.min(0.6, gravity - 1));
        double size = around(r, 0.95, 0.12), girth = size * around(r, 1, 0.08) * (1 - 0.1 * light + 0.15 * heavy);
        double leggy = body.legLong() * around(r, 1, 0.08) * (1 + 0.25 * light - 0.35 * heavy), thick = body.legWide() * (1 - 0.15 * light + 0.35 * heavy);
        List<SpineSegment> spine = new ArrayList<>();
        for (double[] s : body.spine()) spine.add(new SpineSegment(s[0], s[1] < CreatureLook.NO_TAIL ? s[1] : Math.min(0.7, s[1] * (s[0] >= 0.9 ? size : girth)), s[2]));
        PartShape legs = PartShape.DEFAULT.withLength(leggy).withWidth(thick).withBend(body.legBend());
        PartShape arms = PartShape.DEFAULT.withLength(body.armLong() * around(r, 1, 0.08)).withBend(-1);
        List<PartPlacement> worn = new ArrayList<>();
        // Its sculpted body, if it has one, in place of the plain boxes: as big as the species, and as broad.
        PartDefinition kit = part(lookup, BodyKit.PREFIX + body.name());
        if (kit != null) worn.add(new PartPlacement(kit.id(), 0.5, 0, Vec3.ZERO, Math.max(0.5, Math.min(1.5, size)), false, PartShape.DEFAULT.withWidth(girth / size)));
        String leg = one(r, looks.legs()), arm = one(r, looks.arms()), mouth = one(r, hunts ? looks.meat() : looks.plants()), eyes = one(r, looks.eyes());
        for (double at : body.legs()) put(worn, lookup, leg, at, 90, size, legs);
        for (double at : body.arms()) put(worn, lookup, arm, at, 95, size, arms);
        if (body.sea()) put(worn, lookup, "fin_flipper", 0.6, 100, size, PartShape.DEFAULT);
        put(worn, lookup, mouth, 1, 0, looks.mouth() * size, PartShape.DEFAULT);
        put(worn, lookup, eyes, 0.95, 50, looks.eye() * size, PartShape.DEFAULT);
        return new Genome(Genome.CURRENT_FORMAT, id, name, WildDesigns.WILD, spine, body.length() * size, worn, Coats.ALL.get(0), 1, 0, body.build());
    }

    private static void put(List<PartPlacement> to, PartLookup lookup, String id, double at, double angle, double scale, PartShape shape) {
        PartDefinition d = part(lookup, id);
        if (d != null) to.add(new PartPlacement(d.id(), at, angle, Vec3.ZERO, Math.max(0.5, Math.min(1.5, scale)), d.slot() != PartSlot.MOUTH, shape));
    }

    private static double around(Random r, double middle, double spread) {
        return middle + (r.nextDouble() * 2 - 1) * spread;
    }

    private static PartDefinition part(PartLookup lookup, String id) {
        return lookup.get("primordia:" + id).orElse(null);
    }

    /** With this part too, if the body has room for it; one for the back goes at {@code back}. */
    static Genome with(Genome g, PartDefinition part, double back, PartLookup lookup) {
        if (part == null) return g;
        PartPlacement p = GenomeEdits.defaultPlacement(part, g);
        List<PartPlacement> parts = new ArrayList<>(g.parts());
        parts.add(p.seg() > 0.3 && p.seg() < 0.7 ? GenomeEdits.withSeg(p, back) : p);
        Genome more = g.withParts(parts);
        return WildDesigns.sound(more, lookup) ? more : g;
    }

    /** Its colours: the planet's species share out {@link Coats}, each one that shows up on the ground it lives on. */
    static Paint coat(PlanetRecipe planet, Native who) {
        List<Native> all = of(planet);
        // One that no longer lives here (a find's) has a coat of its own, from no share of the living's.
        if (!all.contains(who)) return Coats.deal(planet.seed() ^ who.index() * 0x9E3779B97F4A7C15L, List.of(GroundTints.of(ground(planet, who.home())))).get(0);
        List<Integer> grounds = all.stream().map(n -> GroundTints.of(ground(planet, n.home()))).toList();
        return Coats.deal(planet.seed(), grounds).get(all.indexOf(who));
    }

    // ---- a planet's people ------------------------------------------------------------------------------------

    /** The bodies with hands to hold tools, for a planet's people (docs/generated-planets.md, "Character"). */
    public static final List<String> HANDS = List.of("ape", "monkey", "rearer");

    /**
     * The body a planet's people wear: one with hands that suits its gravity and that no wild species there has, where
     * there is one, and one with hands whatever else.
     */
    public static String peopleBody(PlanetRecipe planet, long seed) {
        Set<String> wild = new java.util.HashSet<>();
        for (Native n : of(planet)) wild.add(n.plan());
        List<String> fit = new ArrayList<>();
        for (AlienBody b : AlienBody.ALL)
            if (HANDS.contains(b.name()) && (planet.gravity() >= LIGHT || b.kin().light()) && (planet.gravity() <= HEAVY || b.kin().heavy())) fit.add(b.name());
        List<String> fresh = fit.stream().filter(p -> !wild.contains(p)).toList();
        List<String> from = !fresh.isEmpty() ? fresh : !fit.isEmpty() ? fit : HANDS;
        return from.get((int) Math.floorMod(seed, (long) from.size()));
    }

    /** A coat for a planet's people, as an index into {@link Coats#ALL}: one no wild species there wears, where there is one. */
    public static int peopleCoat(PlanetRecipe planet, long seed) {
        List<Native> all = of(planet);
        Set<Paint> worn = new java.util.HashSet<>(Coats.deal(planet.seed(), all.stream().map(n -> GroundTints.of(ground(planet, n.home()))).toList()));
        List<Integer> free = new ArrayList<>();
        for (int i = 0; i < Coats.ALL.size(); i++) if (!worn.contains(Coats.ALL.get(i))) free.add(i);
        if (free.isEmpty()) for (int i = 0; i < Coats.ALL.size(); i++) free.add(i);
        return free.get((int) Math.floorMod(seed >>> 7, (long) free.size()));
    }

    private static String ground(PlanetRecipe planet, int home) {
        List<Dressing> all = new ArrayList<>();
        if (planet.script().dressing() != null) all.add(planet.script().dressing());
        planet.script().regions().forEach(region -> all.add(region.dressing()));
        Dressing here = home >= 0 && home < all.size() ? all.get(home) : null;
        return here == null || here.top().isEmpty() ? planet.palette().surface() : here.top();
    }
}
