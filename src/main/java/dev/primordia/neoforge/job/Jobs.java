package dev.primordia.neoforge.job;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.content.ContentRegistry;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.job.JobDef;
import dev.primordia.core.tribe.RoleSkills;
import dev.primordia.neoforge.content.ContentPipeline;
import dev.primordia.neoforge.content.ContentType;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The job list on the game side (job system redesign): {@code data/<ns>/jobs/<id>.json} through the content pipeline,
 * so {@code /reload}, client sync and {@code /primordia content} work. The file's path is the job id. Jobs missing
 * from the loaded files fall back to {@link JobCatalogue#BUILTIN}.
 */
public final class Jobs {
    private Jobs() {}

    public static final ContentRegistry<JobDef> REGISTRY = new ContentRegistry<>("jobs");

    static final Codec<JobDef> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.optionalFieldOf("scope", JobDef.TRIBE).forGetter(JobDef::scope),
            Codec.STRING.optionalFieldOf("icon", "").forGetter(JobDef::icon),
            Codec.STRING.optionalFieldOf("unlock", JobDef.ALWAYS).forGetter(JobDef::unlock),
            Codec.STRING.optionalFieldOf("sim_role", "").forGetter(JobDef::simRole),
            Codec.INT.optionalFieldOf("order", 50).forGetter(JobDef::order),
            Codec.DOUBLE.optionalFieldOf("bias", 0.0).forGetter(d -> d.weights().bias()),
            Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).optionalFieldOf("weights", Map.of()).forGetter(d -> d.weights().weights()),
            Codec.STRING.listOf().optionalFieldOf("tasks", List.of()).forGetter(JobDef::tasks)
    ).apply(i, (scope, icon, unlock, sim, order, bias, weights, tasks) ->
            new JobDef("", scope, icon, unlock, sim, order, new RoleSkills.Weights(bias, weights), tasks)));

    public static void register() {
        ContentPipeline.register(ContentType.of("jobs", CODEC, REGISTRY));
    }

    /** Every job by id: the shipped ones, with loaded files over them. */
    public static Map<String, JobDef> all() {
        Map<String, JobDef> out = new LinkedHashMap<>(JobCatalogue.BUILTIN);
        REGISTRY.all().forEach((key, d) -> {
            String id = key.substring(key.indexOf(':') + 1);
            out.put(id, d.withId(id));
        });
        return out;
    }

    public static Optional<JobDef> get(String id) {
        return Optional.ofNullable(all().get(id));
    }

    /** Every tribe job's skill weights by id, for {@link RoleSkills#skills}. */
    public static Map<String, RoleSkills.Weights> weights() {
        Map<String, RoleSkills.Weights> out = new LinkedHashMap<>(RoleSkills.DEFAULTS);
        for (JobDef d : all().values()) if (d.tribe()) out.put(d.id(), d.weights());
        return out;
    }

    /** Every job's skill weights by id, the creature jobs too: what {@link dev.primordia.core.nest.NestRoles} rates a body by. */
    public static Map<String, RoleSkills.Weights> allWeights() {
        Map<String, RoleSkills.Weights> out = new LinkedHashMap<>();
        for (JobDef d : all().values()) out.put(d.id(), d.weights());
        return out;
    }

    /** How good a body is at each Nest role (work pips), from the loaded parts and job files. Works on both sides. */
    public static Map<String, dev.primordia.core.nest.NestRoles.Rating> rate(dev.primordia.core.genome.Genome body) {
        return dev.primordia.core.nest.NestRoles.rate(body, dev.primordia.neoforge.data.PartDataLoader.INSTANCE, allWeights());
    }
}
