package dev.primordia.neoforge.client;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.SquadMarks;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.TroopBody;
import dev.primordia.core.look.TroopLook;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;

import java.util.LinkedHashMap;
import java.util.Map;

/** The bodies a town's people and troops are drawn with ({@link TroopLook}), one for each species and troop about. */
final class TroopLooks {
    private TroopLooks() {}

    record Look(Genome of, Genome genome, TroopBody body, CreatureRig rig, long key) {}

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
        if (body == 0 || key == 0) return new Look(g, g, TroopBody.NONE, c.rig(), key);
        long mixed = key ^ body * 0x9E3779B97F4A7C15L;
        Look was = SEEN.get(mixed);
        if (was != null && was.of == g) return was;
        TroopLook.Look looks = TroopLook.of(g, SquadMarks.troop(body).orElse(null), PartDataLoader.INSTANCE);
        Look now = new Look(g, looks.genome(), looks.body(), new CreatureRig(looks.genome(), PartDataLoader.INSTANCE), mixed);
        SEEN.put(mixed, now);
        return now;
    }
}
