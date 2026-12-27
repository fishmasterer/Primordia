package dev.primordia.core.job;

import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.RoleSkills;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The shipped jobs, the same as the files under {@code data/primordia/jobs} (job system redesign). The game loads the
 * files over these, so a data pack can retune a job; code that runs without the game (core tests, the off-screen
 * simulation) reads these.
 */
public final class JobCatalogue {
    private JobCatalogue() {}

    /** Carries what lies about: in the pack, at a Nest, in a tribe and in its town. Saved as "gatherer" by old packs. */
    public static final String HAULER = "hauler";
    /** The tribe's healer seat (was a hidden side effect of the Den), unlocked by the Mender's Hut. */
    public static final String HEALER = "healer";
    /** The scout, at a Nest and in a town: walks the edge of the land, brings back leads and sees raids sooner. */
    public static final String SCOUT = "scout";
    /** The Fisher of a town (in a tribe the gatherers fish, {@link JobFold}): brings fish to the store from open water near the camp. */
    public static final String FISHER = "fisher";
    /** Town jobs (job system step 7): the Miner digs at a rock face by its board, the Crier plays in the square. */
    public static final String MINER = "miner", CRIER = "crier";

    /** The shipped jobs by id, in default job order. */
    public static final Map<String, JobDef> BUILTIN;

    static {
        Map<String, JobDef> m = new LinkedHashMap<>();
        // Speed, arm parts, a grazer mouth.
        put(m, new JobDef(Roles.GATHERER, JobDef.TRIBE, "minecraft:wheat", JobDef.ALWAYS, Roles.GATHERER, 0,
                new RoleSkills.Weights(0.2, Map.of("speed", 0.35, "arms", 0.2, "part:primordia:mouth_grazer", 0.25,
                        "part:primordia:arm_grasper", 0.1)),
                List.of(Tasks.HARVEST, Tasks.FORAGE)));
        // Attack, claws, bite and sprint.
        put(m, new JobDef(Roles.HUNTER, JobDef.TRIBE, "minecraft:bone", JobDef.MEAT, Roles.HUNTER, 1,
                new RoleSkills.Weights(0.1, Map.of("attack", 0.4, "part:primordia:arm_claw", 0.15, "ability:primordia:bite", 0.15,
                        "ability:primordia:sprint", 0.15, "speed", 0.15)),
                List.of(Tasks.HUNT, Tasks.SCOUT)));
        // Arm parts (grasping hands), then size.
        put(m, new JobDef(Roles.BUILDER, JobDef.TRIBE, "minecraft:oak_planks", JobDef.ALWAYS, Roles.BUILDER, 2,
                new RoleSkills.Weights(0.1, Map.of("arms", 0.3, "part:primordia:arm_grasper", 0.2, "size", 0.25)),
                List.of(Tasks.BUILD, Tasks.FETCH)));
        // Health, armour and intimidate.
        put(m, new JobDef(Roles.GUARD, JobDef.TRIBE, "minecraft:shield", JobDef.HUT + "watch_post", Roles.GUARD, 3,
                new RoleSkills.Weights(0.1, Map.of("health", 0.35, "defence", 0.35, "ability:primordia:intimidate", 0.2)),
                List.of(Tasks.GUARD_POST)));
        // Speed and size (carrying), wings (scouting the route).
        put(m, new JobDef(Roles.TRADER, JobDef.TRIBE, "minecraft:emerald", JobDef.HUT + "larder", Roles.TRADER, 4,
                new RoleSkills.Weights(0.1, Map.of("speed", 0.3, "size", 0.25, "wings", 0.2)),
                List.of(Tasks.TRADE)));
        // Health and speed (reaching the hurt), hands.
        put(m, new JobDef(HEALER, JobDef.TRIBE, "minecraft:glistering_melon_slice", JobDef.HUT + "mender", Roles.IDLE, 5,
                new RoleSkills.Weights(0.1, Map.of("health", 0.3, "speed", 0.3, "arms", 0.2)),
                List.of(Tasks.HEAL, Tasks.TEND)));
        // Attack and size (swinging a pickaxe), arms.
        put(m, new JobDef(MINER, JobDef.TRIBE, "minecraft:iron_pickaxe", JobDef.TOWN, Roles.BUILDER, 6,
                new RoleSkills.Weights(0.1, Map.of("attack", 0.3, "size", 0.25, "arms", 0.25)),
                List.of(Tasks.MINE)));
        // Calls and size (a loud voice), speed.
        put(m, new JobDef(CRIER, JobDef.TRIBE, "minecraft:note_block", JobDef.TOWN, Roles.IDLE, 7,
                new RoleSkills.Weights(0.1, Map.of("size", 0.3, "speed", 0.2, "ability:primordia:intimidate", 0.2)),
                List.of(Tasks.CRY)));
        // Size and arms (carrying).
        put(m, new JobDef(HAULER, JobDef.TRIBE, "minecraft:chest", JobDef.TOWN, Roles.GATHERER, 8,
                new RoleSkills.Weights(0.1, Map.of("size", 0.45, "arms", 0.3)), List.of(Tasks.HAUL)));
        // Senses, speed, wings.
        put(m, new JobDef(SCOUT, JobDef.TRIBE, "minecraft:spyglass", JobDef.TOWN, Roles.IDLE, 9,
                new RoleSkills.Weights(0.1, Map.of("perception", 0.35, "speed", 0.3, "wings", 0.25)), List.of(Tasks.SCOUT)));
        // Size and attack (breaking ground), arms.
        put(m, new JobDef(Roles.EARTHWORKS, JobDef.TRIBE, "minecraft:iron_shovel", JobDef.TOWN, Roles.IDLE, 10,
                new RoleSkills.Weights(0.1, Map.of("size", 0.35, "attack", 0.2, "arms", 0.25)), List.of(Tasks.PAVE)));
        // Speed and paddling (webbed feet, fins), grasping hands, a long neck.
        put(m, new JobDef(FISHER, JobDef.TRIBE, "minecraft:cod", JobDef.TOWN, Roles.GATHERER, 11,
                new RoleSkills.Weights(0.1, Map.of("speed", 0.25, "arms", 0.2, "part:primordia:leg_paddle", 0.2,
                        "part:primordia:fin_side", 0.15, "part:primordia:arm_grasper", 0.1)), List.of(Tasks.FISH)));
        BUILTIN = java.util.Collections.unmodifiableMap(m);
    }

    private static void put(Map<String, JobDef> m, JobDef d) {
        m.put(d.id(), d);
    }

    public static Optional<JobDef> builtin(String id) {
        return Optional.ofNullable(BUILTIN.get(id));
    }

    /** The tribe job ids in default order. */
    public static List<String> tribeIds() {
        return tribe(BUILTIN.values()).stream().map(JobDef::id).toList();
    }

    /** The tribe jobs among {@code all}, in their default order (ties by id). */
    public static List<JobDef> tribe(java.util.Collection<JobDef> all) {
        List<JobDef> out = new ArrayList<>();
        for (JobDef d : all) if (d.tribe()) out.add(d);
        out.sort(Comparator.comparingInt(JobDef::order).thenComparing(JobDef::id));
        return out;
    }

    /** Every tribe job's skill weights, by id. */
    public static Map<String, RoleSkills.Weights> weights() {
        Map<String, RoleSkills.Weights> out = new LinkedHashMap<>();
        for (JobDef d : tribe(BUILTIN.values())) out.put(d.id(), d.weights());
        return out;
    }

    /** The off-screen simulation role a job counts as; unknown jobs count as idle. */
    public static String simRole(Map<String, JobDef> jobs, String id) {
        JobDef d = jobs.get(id);
        return d == null ? Roles.IDLE : d.simRole();
    }
}
