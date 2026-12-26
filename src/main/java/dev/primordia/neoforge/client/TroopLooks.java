package dev.primordia.neoforge.client;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.SquadMarks;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.TroopLook;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;

import java.util.LinkedHashMap;
import java.util.Map;

/** The bodies a town's people and troops are drawn with ({@link TroopLook}), one for each species, kind, tier and branch about. */
final class TroopLooks {
    private TroopLooks() {}

    record Look(Genome of, Genome genome, CreatureRig rig, long key) {}

    private static final int MOST = 256;
    private static final Map<Long, Look> SEEN = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, Look> eldest) {
            return size() > MOST;
        }
    };

    /** How a creature is drawn now: its own body, unless it is a town's. Null while its design hasn't come. */
    static Look of(CreatureEntity c) {
        Genome g = c.genome().orElse(null);
        if (g == null) return null;
        int body = SquadMarks.body(c.squadMarks());
        long key = c.genomeKey();
        if (body == 0 || key == 0) return new Look(g, g, c.rig(), key);
        long mixed = key ^ body * 0x9E3779B97F4A7C15L;
        Look was = SEEN.get(mixed);
        if (was != null && was.of == g) return was;
        int tier = SquadMarks.tier(body);
        Genome looks = SquadMarks.isOwn(body) ? TroopLook.own(g, tier, PartDataLoader.INSTANCE)
                : TroopLook.of(g, SquadMarks.kind(body), tier, SquadMarks.branch(body), PartDataLoader.INSTANCE);
        Look now = new Look(g, looks, new CreatureRig(looks, PartDataLoader.INSTANCE), mixed);
        SEEN.put(mixed, now);
        return now;
    }
}
