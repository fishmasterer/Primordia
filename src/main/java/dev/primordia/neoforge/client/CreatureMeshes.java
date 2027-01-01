package dev.primordia.neoforge.client;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.MeshLod;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.TroopBody;
import dev.primordia.neoforge.client.look.CreatureLooks;
import dev.primordia.neoforge.data.PartDataLoader;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

/**
 * Per-design render caches, by genome content key: the look (atlas textures) and the far-distance keyframe
 * meshes. Looking a design up by its long key skips hashing the whole genome every frame, and every creature of
 * a species shares one set of keyframes.
 */
public final class CreatureMeshes {
    /** What bodies are drawn with: every part, and those only troops grow. */
    private static final dev.primordia.core.part.PartLookup PARTS = dev.primordia.core.look.WeaponLook.with(dev.primordia.core.look.TroopParts.with(PartDataLoader.INSTANCE));

    private CreatureMeshes() {}

    public static final class Species {
        final Genome genome;
        final CreatureRig rig;
        final TroopBody troop;
        CreatureLooks.Entry look;
        int lookStamp;
        final MeshLod.Keyframes keyframes;

        Species(Genome genome, CreatureRig rig, TroopBody troop) {
            this.genome = genome;
            this.troop = troop;
            this.rig = rig;
            this.keyframes = new MeshLod.Keyframes(m -> {
                CreatureRig.Pose pose = rig.pose(m, CreatureRig.FLAT, look().lift());
                BodyMesher.Built built = BodyMesher.built(genome, PARTS, rig, pose, m, 0, look().look(), FaceInput.NONE);
                return new MeshLod.Posed(pose, built.boxes()).with(built.mesh() == null ? null : dev.primordia.core.look.Grasp.of(genome, PARTS, rig, pose, m, 0, look().look(), built.mesh())).wearing(built.mesh() == null ? null : built.mesh().wear());
            });
        }

        /** A pose that all far bodies of the design share: a step of its walk, or, from {@link MeshLod#WALK_FRAMES} on, standing. */
        public MeshLod.Posed pose(int frame) { return keyframes.get(MeshLod.keyframeMotion(frame)); }

        /** The design's look, re-fetched only if the look cache has evicted anything since. */
        public CreatureLooks.Entry look() {
            if (look == null || lookStamp != CreatureLooks.evictions()) {
                look = CreatureLooks.get(genome, rig, troop);
                lookStamp = CreatureLooks.evictions();
            }
            return look;
        }
    }

    private static final Long2ObjectOpenHashMap<Species> BY_KEY = new Long2ObjectOpenHashMap<>();

    public static Species get(long key, Genome genome, CreatureRig rig) {
        return get(key, genome, rig, TroopBody.NONE);
    }

    public static Species get(long key, Genome genome, CreatureRig rig, TroopBody troop) {
        Species s = BY_KEY.get(key);
        if (s == null || s.genome != genome || s.rig != rig || !s.troop.equals(troop)) BY_KEY.put(key, s = new Species(genome, rig, troop));
        return s;
    }

    /** How many designs have cached meshes (debug overlay and tests). */
    public static int size() { return BY_KEY.size(); }

    /** Drops every cached mesh (art or part data reloaded, or logout). */
    public static void clear() { BY_KEY.clear(); }
}
