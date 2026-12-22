package dev.primordia.core.wild;

import dev.primordia.core.anim.Vec3;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.genome.BodyBuild;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.PartShape;
import dev.primordia.core.genome.SpineSegment;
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
                out.add(new Native(out.size(), home, Role.SWIMMER, "swimmer"));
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
     * it is heavy. Most are {@link AlienBody}s, which are found nowhere on the home planet.
     */
    static List<String> plans(Role role, double gravity) {
        boolean prey = role == Role.PREY;
        if (role == Role.SWIMMER) return List.of("swimmer");
        List<String> out = new ArrayList<>();
        for (AlienBody b : AlienBody.ALL)
            if ((prey ? b.kin().prey() : b.kin().hunter()) && (gravity >= LIGHT || b.kin().light()) && (gravity <= HEAVY || b.kin().heavy())) out.add(b.name());
        if (gravity < LIGHT) out.addAll(prey ? List.of("strider", "hopper") : List.of("skitter"));
        else if (gravity > HEAVY) out.addAll(prey ? List.of("tank", "crawler") : List.of("brute"));
        else out.addAll(prey ? List.of("longneck", "hopper") : List.of("stalker", "skitter"));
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

    /**
     * What a planet's life is made of. Every species there takes after it, and only some wear something else, so that
     * one world is all hair and hooves and the next all tentacles.
     */
    enum Stuff {
        BEAST(List.of("leg_flatfoot", "leg_hoof"), List.of("mouth_muzzle"), List.of("mouth_grin"), List.of("arm_hand", "arm_knuckle"),
                List.of("eyes_basic", "eyes_slit"), List.of("head_mane", "ears_side", "horns_ram"), List.of("torso_hump")),
        SOFT(List.of("leg_tentacle"), List.of("mouth_siphon"), List.of("mouth_tendrils", "mouth_ring"), List.of("arm_tentacle"),
                List.of("eyes_almond", "eyes_stalk"), List.of("antennae", "head_dome"), List.of("back_sacs")),
        CRYSTAL(List.of("leg_shard", "leg_insect"), List.of("mouth_comb"), List.of("mouth_petals", "mouth_ring"), List.of("arm_pincer", "arm_scythe"),
                List.of("eyes_beads", "eyes_cluster"), List.of("head_casque", "horn_single"), List.of("back_crystals")),
        LEAF(List.of("leg_hoof", "leg_tentacle"), List.of("mouth_siphon", "mouth_comb"), List.of("mouth_petals", "mouth_tendrils"), List.of("arm_hand", "arm_tentacle"),
                List.of("eyes_beads", "eyes_turret", "eyes_almond"), List.of("detail_antlers", "head_mane"), List.of("back_fronds"));

        final List<String> legs, plants, meat, arms, eyes, heads, backs;

        Stuff(List<String> legs, List<String> plants, List<String> meat, List<String> arms, List<String> eyes, List<String> heads, List<String> backs) {
            this.legs = legs;
            this.plants = plants;
            this.meat = meat;
            this.arms = arms;
            this.eyes = eyes;
            this.heads = heads;
            this.backs = backs;
        }
    }

    /** How often a species wears what its planet's life is made of rather than anything else. */
    private static final double TRUE_TO_KIND = 0.65;
    private static final List<String> SEA_MOUTHS = List.of("mouth_tendrils", "mouth_ring", "mouth_siphon", "mouth_filter", "mouth_petals");
    private static final List<String> FINS = List.of("fin_tail", "fin_side", "fin_dorsal");
    /** How often a species wears its family's leg, mouth, detail and body piece. */
    private static final double FAMILY_LEG = 0.2, FAMILY_MOUTH = 0.25, FAMILY_DETAIL = 0.45, FAMILY_BODY = 0.3;

    static Stuff stuff(PlanetRecipe planet) {
        return Stuff.values()[new SplittableRandom(planet.seed() ^ 0x3C6EF372FE94F82BL).nextInt(Stuff.values().length)];
    }

    /** The leg and mouth of one species. */
    private record Limbs(String leg, String mouth) {}

    /** Legs and mouths for all of a planet's species, dealt so that none wears another's while there are any left. */
    private static Limbs limbs(PlanetRecipe planet, Native who) {
        Random r = new Random(new SplittableRandom(planet.seed() ^ 0x5BE0CD19137E2179L).nextLong());
        Stuff own = stuff(planet);
        Set<String> used = new java.util.HashSet<>();
        for (Native n : of(planet)) {
            boolean primate = AlienBody.of(n.plan()).map(AlienBody::primate).orElse(false);
            String leg = n.role() == Role.SWIMMER ? "leg_paddle" : primate ? "leg_flatfoot" : dealt(r, own, s -> s.legs, used);
            String mouth = switch (n.role()) {
                case SWIMMER -> SEA_MOUTHS.get(r.nextInt(SEA_MOUTHS.size()));
                case PREY -> primate ? "mouth_muzzle" : dealt(r, own, s -> s.plants, used);
                case HUNTER -> primate ? "mouth_grin" : dealt(r, own, s -> s.meat, used);
            };
            used.add(leg);
            used.add(mouth);
            if (n.index() == who.index()) return new Limbs(leg, mouth);
        }
        throw new IllegalArgumentException(who + " is not from there");
    }

    /** One of a kind of part: the planet's own, or now and then any other, and one not {@code used} yet if there is one. */
    private static String dealt(Random r, Stuff own, java.util.function.Function<Stuff, List<String>> kind, Set<String> used) {
        List<String> mine = kind.apply(own), all = java.util.Arrays.stream(Stuff.values()).map(kind).flatMap(List::stream).distinct().toList();
        List<String> from = r.nextDouble() < TRUE_TO_KIND ? mine : all;
        List<String> left = from.stream().filter(p -> !used.contains(p)).toList();
        if (left.isEmpty()) left = all.stream().filter(p -> !used.contains(p)).toList();
        if (left.isEmpty()) left = all;
        return left.get(r.nextInt(left.size()));
    }

    /**
     * @param parts  every part there is
     * @param lookup the same, by id
     */
    public static Genome design(PlanetRecipe planet, Native who, Iterable<PartDefinition> parts, PartLookup lookup) {
        // Its id and name come first, from draws of their own: they must stay the same when a family's parts change.
        SplittableRandom seeds = new SplittableRandom(planet.seed() * 31 + who.index() * 0x9E3779B97F4A7C15L);
        Random born = new Random(seeds.nextLong()), r = new Random(seeds.nextLong());
        List<PartDefinition> family = new ArrayList<>(), ears = new ArrayList<>();
        for (PartDefinition d : parts) {
            if (d.id().startsWith("primordia:" + planet.life().family() + "_")) family.add(d);
            if (d.id().startsWith("primordia:ears_") && d.unlock().type() == dev.primordia.core.progress.UnlockRule.Type.STARTER) ears.add(d);
        }
        AlienBody body = AlienBody.of(who.plan()).orElse(null);
        boolean hunts = who.role() == Role.HUNTER, swims = who.role() == Role.SWIMMER, primate = body != null && body.primate();
        PartDefinition leg = of(family, PartSlot.LEG), mouth = of(family, PartSlot.MOUTH), detail = of(family, PartSlot.DETAIL), back = of(family, PartSlot.BODY);
        boolean mouthFits = mouth != null && (swims || (mouth.diet() == dev.primordia.core.progress.Diet.CARNIVORE) == hunts);
        boolean wearsLeg = !primate & r.nextDouble() < FAMILY_LEG && leg != null, wearsMouth = !primate & r.nextDouble() < FAMILY_MOUTH && mouthFits;
        boolean wearsBack = r.nextDouble() < FAMILY_BODY && back != null;
        // Everything here belongs to the family by something it wears.
        boolean wearsDetail = detail != null && (r.nextDouble() < FAMILY_DETAIL || !wearsLeg && !wearsMouth && !wearsBack);

        Limbs limbs = limbs(planet, who);
        Stuff own = stuff(planet);
        if (!wearsLeg) leg = part(lookup, limbs.leg());
        if (!wearsMouth) mouth = part(lookup, limbs.mouth());
        PartDefinition eyes = part(lookup, dealt(r, own, s -> s.eyes, Set.of()));
        PartDefinition arm = part(lookup, primate ? (who.plan().equals("ape") ? "arm_knuckle" : "arm_hand") : dealt(r, own, s -> s.arms, Set.of()));
        PartDefinition head = part(lookup, primate ? (r.nextBoolean() ? "ears_side" : "head_mane") : dealt(r, own, s -> s.heads, Set.of()));
        PartDefinition ridge = part(lookup, dealt(r, own, s -> s.backs, Set.of()));
        boolean crowned = !swims && (primate || r.nextDouble() < 0.6), ridged = !wearsBack && r.nextDouble() < (primate ? 0.2 : 0.5);

        Genome g;
        if (body != null) {
            g = built(body, planet.gravity(), born, r, leg, mouth, eyes, arm);
        } else {
            List<PartDefinition> worn = new ArrayList<>();
            for (PartDefinition d : new PartDefinition[]{leg, mouth, eyes, swims ? part(lookup, FINS.get(r.nextInt(FINS.size()))) : null,
                    r.nextDouble() < (swims ? 0.5 : hunts ? 0.4 : 0) ? arm : null}) if (d != null) worn.add(d);
            int plan = 0;
            for (int i = 0; i < BodyPlan.ALL.size(); i++) if (BodyPlan.ALL.get(i).name().equals(who.plan())) plan = i;
            g = WildDesigns.generate(born, plan, Climate.TEMPERATE, ears, worn, lookup);
            Genome shaped = shaped(g, planet.gravity(), lookup);
            if (WildDesigns.valid(shaped, lookup)) g = shaped;
        }
        if (crowned) g = with(g, head, lookup);
        if (ridged) g = with(g, ridge, lookup);
        if (wearsDetail) g = with(g, detail, lookup);
        if (wearsBack) g = with(g, back, lookup);
        return new Genome(g.format(), g.id(), g.name(), g.author(), g.segments(), g.spineLength(), g.parts(), coat(planet, who, g.paint(), r),
                g.generation(), g.dnaSpent(), g.build());
    }

    /** An {@link AlienBody} of flesh: its proportions vary by species, and by its planet's pull as {@link #shaped} says. */
    private static Genome built(AlienBody body, double gravity, Random born, Random r, PartDefinition leg, PartDefinition mouth, PartDefinition eyes, PartDefinition arm) {
        java.util.UUID id = new java.util.UUID(born.nextLong(), born.nextLong());
        String name = WildDesigns.name(born);
        double light = Math.max(0, Math.min(0.8, 1 - gravity)), heavy = Math.max(0, Math.min(0.6, gravity - 1));
        double size = around(r, 0.88, 0.14), girth = size * around(r, 1, 0.18) * (1 - 0.12 * light + 0.25 * heavy), skull = size * around(r, 1.02, 0.2);
        double leggy = body.legLong() * around(r, 1, 0.15) * (1 + 0.3 * light - 0.5 * heavy), long_ = body.armLong() * around(r, 1, 0.15);
        List<SpineSegment> spine = new ArrayList<>();
        for (double[] s : body.spine()) spine.add(new SpineSegment(s[0], s[1] < 0.02 ? s[1] : Math.min(0.7, s[1] * (s[0] >= 0.9 ? skull : girth)), s[2]));
        List<PartPlacement> worn = new ArrayList<>();
        double thick = body.legWide() * around(r, 1, 0.12) * (1 - 0.15 * light + 0.6 * heavy);
        PartShape legs = PartShape.DEFAULT.withLength(leggy).withWidth(thick);
        PartShape arms = PartShape.DEFAULT.withLength(long_).withBend(body.upright() ? -0.8 : 0);
        double limb = Math.max(0.5, size);
        if (leg != null) for (double at : body.legs()) worn.add(new PartPlacement(leg.id(), at, 90, Vec3.ZERO, limb, true, legs));
        if (mouth != null) worn.add(new PartPlacement(mouth.id(), 1, 0, Vec3.ZERO, Math.min(1.3, 1.05 * skull), false));
        if (eyes != null) worn.add(new PartPlacement(eyes.id(), 0.95, eyes.id().endsWith("eyes_basic") ? 40 : around(r, 25, 15), Vec3.ZERO, Math.min(1.3, around(r, 1, 0.2)), true));
        if (arm != null) for (double at : body.arms()) worn.add(new PartPlacement(arm.id(), at, 95, Vec3.ZERO, Math.min(1.3, 1.15 * size), true, arms));
        String[] marks = WildDesigns.PATTERNS;
        Paint bare = new Paint(0x808080, 0xB0B0B0, 0x303030, marks[r.nextInt(marks.length)]);
        BodyBuild b = body.build();
        return new Genome(Genome.CURRENT_FORMAT, id, name, WildDesigns.WILD, spine, body.length() * size, worn, bare, 1, 0,
                new BodyBuild(b.depth(), b.headWide() * around(r, 1, 0.08), b.headTall() * around(r, 1, 0.08)));
    }

    private static double around(Random r, double middle, double spread) {
        return middle + (r.nextDouble() * 2 - 1) * spread;
    }

    private static PartDefinition part(PartLookup lookup, String id) {
        return lookup.get("primordia:" + id).orElse(null);
    }

    private static PartDefinition of(List<PartDefinition> family, PartSlot slot) {
        return family.stream().filter(d -> d.slot() == slot).min(java.util.Comparator.comparing(PartDefinition::id)).orElse(null);
    }

    /** With this part too, if the body has room for it. */
    private static Genome with(Genome g, PartDefinition part, PartLookup lookup) {
        if (part == null) return g;
        Genome more = GenomeEdits.addPart(g, part);
        return WildDesigns.sound(more, lookup) ? more : g;
    }

    /**
     * The body its planet's pull makes: where it is light, long thin legs under a slim body with its neck held high;
     * where it is heavy, short thick legs under a broad low one.
     */
    static Genome shaped(Genome g, double gravity, PartLookup lookup) {
        double light = Math.max(0, Math.min(0.8, 1 - gravity)), heavy = Math.max(0, Math.min(0.6, gravity - 1));
        double length = 1 + 0.45 * light - 1.0 * heavy, width = 1 - 0.3 * light + 1.2 * heavy, girth = 1 - 0.15 * light + 0.3 * heavy;
        List<PartPlacement> parts = new ArrayList<>();
        for (PartPlacement p : g.parts()) {
            boolean leg = lookup.get(p.partId()).map(d -> d.slot() == PartSlot.LEG).orElse(false);
            PartShape s = p.shape();
            parts.add(leg ? p.withShape(s.withLength(s.length() * length).withWidth(s.width() * width)) : p);
        }
        List<SpineSegment> spine = new ArrayList<>();
        for (SpineSegment s : g.segments()) {
            // The head stays in proportion: a heavy world's is smaller for its body.
            double neck = s.t() > 0.6 && s.t() < 0.95 ? 14 * light - 20 * heavy : 0;
            spine.add(new SpineSegment(s.t(), Math.min(0.7, s.radius() * (s.t() >= 0.9 ? 1 - 0.5 * heavy : girth)), s.pitchDeg() + neck, s.depth()));
        }
        BodyBuild b = g.build();
        return new Genome(g.format(), g.id(), g.name(), g.author(), spine, g.spineLength(), parts, g.paint(), g.generation(), g.dnaSpent(),
                b.withDepth(b.depth() * (1 - 0.5 * heavy)));
    }

    /**
     * Colours for where it lives. A plant eater is its ground's colour, a shade off so it can still be seen, with
     * its belly the colour of what lies among it. A hunter is dark, in the hue of the rock, the ground or the haze, and
     * wears the planet's own signal colour: the opposite of its sky, which stands out against it.
     */
    static Paint coat(PlanetRecipe planet, Native who, Paint natural, Random r) {
        List<Dressing> all = new ArrayList<>();
        if (planet.script().dressing() != null) all.add(planet.script().dressing());
        planet.script().regions().forEach(region -> all.add(region.dressing()));
        Dressing here = who.home() >= 0 && who.home() < all.size() ? all.get(who.home()) : null;
        String top = here == null || here.top().isEmpty() ? planet.palette().surface() : here.top();
        String among = here == null || here.patches().isEmpty() ? planet.palette().under() : here.patches().get(0).block();
        float[] ground = Climate.rgbToHsb(GroundTints.of(top)), rock = Climate.rgbToHsb(GroundTints.of(planet.palette().rock()));
        float[] signal = signal(planet);
        float off = (r.nextFloat() - 0.5f) * 0.05f;
        if (who.role() == Role.SWIMMER) { // the sea's own blue-greens, dark above and pale below
            float hue = 0.45f + 0.2f * r.nextFloat();
            return new Paint(WildDesigns.hsb(hue, 0.5f, 0.42f), WildDesigns.hsb(hue, 0.18f, 0.82f), WildDesigns.hsb(signal[0], signal[1], signal[2]), natural.pattern());
        }
        if (who.role() == Role.PREY) {
            float v = ground[2] > 0.5f ? ground[2] * 0.76f : Math.min(0.85f, ground[2] * 1.3f + 0.14f);
            int base = WildDesigns.hsb(turn(ground[0] + off), Math.min(0.8f, ground[1] * 0.95f), v);
            int belly = Climate.mix(GroundTints.of(among), 0xF2EAD8, 0.35f);
            return new Paint(base, belly, WildDesigns.hsb(turn(ground[0] + off), Math.min(1, ground[1] + 0.1f), v * 0.42f), natural.pattern());
        }
        // Rock, ground or haze by turns, so a planet's hunters are not one colour. Dark on bright ground; on dark ground
        // paler, so it isn't lost against it.
        float[] from = switch (Math.floorMod(who.index() / 2 + (int) (planet.seed() >>> 9), 3)) {
            case 0 -> rock;
            case 1 -> ground;
            default -> Climate.rgbToHsb(planet.fogColor());
        };
        float v = ground[2] > 0.42f ? 0.26f + r.nextFloat() * 0.14f : 0.5f + r.nextFloat() * 0.14f;
        int base = WildDesigns.hsb(turn(from[0] + off), Math.min(0.6f, from[1] * 0.8f + 0.12f), v);
        int side = Climate.mix(base, GroundTints.of(top), 0.35f);
        String[] marks = WildDesigns.SIGNAL_PATTERNS;
        String mark = r.nextDouble() < 0.4 ? "veins" : marks[r.nextInt(marks.length)];
        return new Paint(base, side, WildDesigns.hsb(signal[0], signal[1], signal[2]), mark);
    }

    /** The loud colour a planet's creatures share: across the wheel from its sky, or any one where the sky has none. */
    static float[] signal(PlanetRecipe planet) {
        float[] sky = Climate.rgbToHsb(planet.skyColor());
        if (sky[1] < 0.15f) return WildDesigns.SIGNALS[(int) Math.floorMod(planet.seed() >> 7, (long) WildDesigns.SIGNALS.length)];
        return new float[]{turn(sky[0] + 0.5f), 0.82f, 0.95f};
    }

    private static float turn(float hue) {
        return hue - (float) Math.floor(hue);
    }
}
