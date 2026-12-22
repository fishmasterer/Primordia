package dev.primordia.core.wild;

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
import java.util.Collections;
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
     * @param plan  its body plan's name ({@link BodyPlan})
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

    /** The body plans that suit a way of life at this gravity: tall and springy where it is light, low and broad where it is heavy. */
    static List<String> plans(Role role, double gravity) {
        boolean prey = role == Role.PREY;
        if (role == Role.SWIMMER) return List.of("swimmer");
        if (gravity < LIGHT) return prey ? List.of("strider", "longneck", "hopper", "critter", "grazer") : List.of("runner", "stalker", "skitter", "strider");
        if (gravity > HEAVY) return prey ? List.of("tank", "grazer", "critter", "crawler", "longneck") : List.of("brute", "stalker", "crawler", "skitter");
        return prey ? List.of("grazer", "longneck", "hopper", "critter", "tank", "strider") : List.of("stalker", "runner", "brute", "skitter", "crawler");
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

    /** Legs that suit light, middling and heavy worlds. All of them wild creatures' own. */
    private static final List<String> LIGHT_LEGS = List.of("leg_strider", "leg_jumper", "leg_fast", "leg_insect", "leg_talon"),
            MIDDLE_LEGS = List.of("leg_strider", "leg_talon", "leg_padded", "leg_insect", "leg_fast", "leg_stout", "leg_jumper"),
            HEAVY_LEGS = List.of("leg_stout", "leg_armored", "leg_padded", "magma_treads", "leg_insect");
    private static final List<String> PREY_MOUTHS = List.of("mouth_beak", "mouth_grazer", "mouth_proboscis", "mouth_tusks", "fungal_maw"),
            HUNTER_MOUTHS = List.of("mouth_crusher", "mouth_mandibles"),
            SEA_MOUTHS = List.of("mouth_filter", "mouth_beak", "mouth_mandibles", "mouth_crusher");
    private static final List<String> EYES = List.of("eyes_basic", "eyes_slit", "eyes_cluster", "eyes_turret", "eyes_stalk");
    /** Showy pieces a body plan's own dressing never picks. */
    private static final List<String> SHOWY = List.of("detail_sail", "detail_tail_spikes", "detail_antennae");
    private static final List<String> ARMS = List.of("arm_claw", "arm_pincer", "arm_scythe", "arm_grasper");
    private static final List<String> FINS = List.of("fin_tail", "fin_side", "fin_dorsal");

    /** How often a species wears its family's leg, mouth, detail and body piece. */
    private static final double FAMILY_LEG = 0.3, FAMILY_MOUTH = 0.35, FAMILY_DETAIL = 0.55, FAMILY_BODY = 0.35;

    /**
     * @param parts  every part there is
     * @param lookup the same, by id
     */
    public static Genome design(PlanetRecipe planet, Native who, Iterable<PartDefinition> parts, PartLookup lookup) {
        // One shuffle of legs and mouths for the whole planet, dealt out in turn, so neighbours don't wear the same.
        Random deal = new Random(new SplittableRandom(planet.seed() ^ 0x5BE0CD19137E2179L).nextLong());
        List<String> legs = dealt(deal, planet.gravity() < LIGHT ? LIGHT_LEGS : planet.gravity() > HEAVY ? HEAVY_LEGS : MIDDLE_LEGS);
        List<String> plants = dealt(deal, PREY_MOUTHS), meat = dealt(deal, HUNTER_MOUTHS), sea = dealt(deal, SEA_MOUTHS);

        // Its id and name come first, from draws of their own: they must stay the same when a family's parts change.
        SplittableRandom seeds = new SplittableRandom(planet.seed() * 31 + who.index() * 0x9E3779B97F4A7C15L);
        Random born = new Random(seeds.nextLong()), r = new Random(seeds.nextLong());
        List<PartDefinition> family = new ArrayList<>(), ears = new ArrayList<>();
        for (PartDefinition d : parts) {
            if (d.id().startsWith("primordia:" + planet.life().family() + "_")) family.add(d);
            if (d.id().startsWith("primordia:ears_")) ears.add(d);
        }
        List<PartDefinition> own = new ArrayList<>();
        PartDefinition leg = of(family, PartSlot.LEG), mouth = of(family, PartSlot.MOUTH), detail = of(family, PartSlot.DETAIL), body = of(family, PartSlot.BODY);
        boolean hunts = who.role() == Role.HUNTER, swims = who.role() == Role.SWIMMER;
        boolean mouthFits = mouth != null && (swims || (mouth.diet() == dev.primordia.core.progress.Diet.CARNIVORE) == hunts);
        boolean wearsLeg = leg != null && r.nextDouble() < FAMILY_LEG, wearsMouth = mouthFits && r.nextDouble() < FAMILY_MOUTH;
        boolean wearsBody = body != null && r.nextDouble() < FAMILY_BODY;
        // Everything here belongs to the family by something it wears.
        boolean wearsDetail = detail != null && (r.nextDouble() < FAMILY_DETAIL || !wearsLeg && !wearsMouth && !wearsBody);

        if (wearsLeg) own.add(leg);
        else add(own, lookup, swims ? "leg_paddle" : legs.get(who.index() % legs.size()));
        List<String> mouths = swims ? sea : hunts ? meat : plants;
        if (wearsMouth) own.add(mouth);
        else add(own, lookup, mouths.get((swims ? 0 : who.index() / 2) % mouths.size()));
        add(own, lookup, EYES.get(r.nextInt(EYES.size())));
        if (swims) add(own, lookup, FINS.get(r.nextInt(FINS.size())));
        else {
            if (r.nextDouble() < 0.35) add(own, lookup, SHOWY.get(r.nextInt(SHOWY.size())));
            if (hunts && r.nextDouble() < 0.4) add(own, lookup, ARMS.get(r.nextInt(ARMS.size())));
            if (planet.gravity() < LIGHT && r.nextDouble() < 0.4) add(own, lookup, r.nextBoolean() ? "wing_stub" : "wing_membrane");
        }

        int plan = 0;
        for (int i = 0; i < BodyPlan.ALL.size(); i++) if (BodyPlan.ALL.get(i).name().equals(who.plan())) plan = i;
        Genome g = WildDesigns.generate(born, plan, Climate.TEMPERATE, ears, own, lookup);
        if (wearsDetail) g = with(g, detail, lookup);
        if (wearsBody) g = with(g, body, lookup);
        Genome shaped = shaped(g, planet.gravity(), lookup);
        if (WildDesigns.valid(shaped, lookup)) g = shaped;
        return new Genome(g.format(), g.id(), g.name(), g.author(), g.segments(), g.spineLength(), g.parts(), coat(planet, who, g.paint(), r),
                g.generation(), g.dnaSpent(), g.build());
    }

    private static List<String> dealt(Random r, List<String> from) {
        List<String> out = new ArrayList<>(from);
        Collections.shuffle(out, r);
        return out;
    }

    private static void add(List<PartDefinition> to, PartLookup lookup, String id) {
        lookup.get("primordia:" + id).ifPresent(to::add);
    }

    private static PartDefinition of(List<PartDefinition> family, PartSlot slot) {
        return family.stream().filter(d -> d.slot() == slot).min(java.util.Comparator.comparing(PartDefinition::id)).orElse(null);
    }

    /** With this part too, if the body has room for it. */
    private static Genome with(Genome g, PartDefinition part, PartLookup lookup) {
        Genome more = GenomeEdits.addPart(g, part);
        return WildDesigns.valid(more, lookup) ? more : g;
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
        return new Paint(base, side, WildDesigns.hsb(signal[0], signal[1], signal[2]), marks[r.nextInt(marks.length)]);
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
