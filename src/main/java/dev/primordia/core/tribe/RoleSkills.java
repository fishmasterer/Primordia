package dev.primordia.core.tribe;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.CreatureProfile;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.part.Stats;
import dev.primordia.core.sim.Roles;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * How good a body is at each tribe role, from 0.5 to 1.5 (Tribe spec, "Each member's body sets its skills"). Each
 * member's own body decides: kin use the tribe's copy of the chief's body, companions their own. This is Palworld's
 * work suitability (each species' body decides what it can do), and answers the complaint that creature attributes
 * "almost don't matter at all" in Spore's tribal stage.
 *
 * <p>A body is turned into named <b>features</b> (each roughly 0 for a plain starter and 1 for a strong body), and a
 * role's skill is {@code 0.5 + bias + sum(weight * feature)}, clamped. The weights live in
 * {@code data/primordia/jobs/<job>.json} so they can be tuned without code; {@link #DEFAULTS} match the
 * shipped files.
 *
 * <p>Feature names: {@code speed}, {@code attack}, {@code health}, {@code defence}, {@code perception}, {@code size},
 * {@code arms} (arm parts, capped at 2), {@code wings} (capped at 2), {@code part:<id>} (instances of that part,
 * capped at 2), {@code ability:<id>} (1 if the body has it).
 */
public final class RoleSkills {
    private RoleSkills() {}

    public static final double MIN = 0.5, MAX = 1.5;

    /** One role's weights. */
    public record Weights(double bias, Map<String, Double> weights) {
        public Weights {
            weights = Map.copyOf(weights);
        }
    }

    /** The shipped weights, the same as the job files ({@code data/primordia/jobs}); see {@link dev.primordia.core.job.JobCatalogue}. */
    public static final Map<String, Weights> DEFAULTS = Map.copyOf(dev.primordia.core.job.JobCatalogue.weights());

    /** The five first tribe roles, the ones with mastery ranks (TribeUpgrades). */
    public static final List<String> ROLES = List.of(Roles.GATHERER, Roles.BUILDER, Roles.HUNTER, Roles.GUARD, Roles.TRADER);

    /** Every tribe job, in default job order: the five roles, the Healer, the town's Miner and Crier, the Hauler, the Scout and the town's Earthworks crew. */
    public static final List<String> JOBS = dev.primordia.core.job.JobCatalogue.tribeIds();

    /**
     * The jobs a member's talent is drawn from ({@link KinTalent}). Fixed: a talent is worked out from the member's id and
     * this list's length, so a job added here would change every living member's talent.
     */
    public static final List<String> TALENTS = List.of(Roles.GATHERER, Roles.HUNTER, Roles.BUILDER, Roles.GUARD, Roles.TRADER,
            dev.primordia.core.job.JobCatalogue.HEALER, dev.primordia.core.job.JobCatalogue.MINER, dev.primordia.core.job.JobCatalogue.CRIER);

    /** The named features of a body. Unknown part ids are skipped. */
    public static Map<String, Double> features(Genome body, PartLookup parts) {
        Map<String, Double> f = new LinkedHashMap<>();
        if (body == null) return f;
        CreatureProfile p = StatCalculator.profile(body, parts);
        Stats s = p.stats();
        Stats b = Stats.BASE;
        // Each stat is scaled so that a strong but reachable body sits near 1.
        f.put("speed", unit((s.speed() - b.speed()) / 0.12));
        f.put("attack", unit((s.attack() - b.attack()) / 8));
        f.put("health", unit((s.health() - b.health()) / 20));
        f.put("defence", unit(s.defence() / 8));
        f.put("perception", unit((s.perception() - b.perception()) / 8));
        f.put("size", unit((body.maxRadius() - 0.3) / 0.6));
        int arms = 0, wings = 0;
        for (PartPlacement pl : body.parts()) {
            PartDefinition def = parts.get(pl.partId()).orElse(null);
            if (def == null) continue;
            String kind = def.slot().kind().name();
            if (kind.equals("ARM")) arms += pl.instances();
            if (kind.equals("WING")) wings += pl.instances();
            f.merge("part:" + pl.partId(), (double) pl.instances(), Double::sum);
        }
        f.replaceAll((k, v) -> k.startsWith("part:") ? Math.min(2, v) / 2 : v);
        f.put("arms", Math.min(2, arms) / 2.0);
        f.put("wings", Math.min(2, wings) / 2.0);
        for (String a : p.abilities()) f.put("ability:" + a, 1.0);
        return f;
    }

    /** Arm parts on a body (a builder needs at least one). */
    public static boolean hasArms(Map<String, Double> features) {
        return features.getOrDefault("arms", 0.0) > 0;
    }

    public static double skill(Weights w, Map<String, Double> features) {
        double v = MIN + w.bias();
        for (var e : w.weights().entrySet()) v += e.getValue() * features.getOrDefault(e.getKey(), 0.0);
        return Math.max(MIN, Math.min(MAX, v));
    }

    /** Every role's skill for a body. Roles missing from {@code weights} use {@link #DEFAULTS}. */
    public static Map<String, Double> skills(Map<String, Weights> weights, Map<String, Double> features) {
        Map<String, Double> out = new LinkedHashMap<>();
        for (String r : JOBS) {
            Weights w = weights.getOrDefault(r, DEFAULTS.get(r));
            out.put(r, w == null ? 1.0 : skill(w, features));
        }
        return out;
    }

    /** "1.2" for the screen. */
    public static String format(double skill) {
        return String.format(Locale.ROOT, "%.1f", skill);
    }

    private static double unit(double v) {
        return Math.max(0, Math.min(1, v));
    }
}
