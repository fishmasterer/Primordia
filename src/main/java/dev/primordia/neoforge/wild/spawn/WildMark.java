package dev.primordia.neoforge.wild.spawn;

import dev.primordia.core.wild.spawn.Niche;
import net.minecraft.nbt.CompoundTag;

/**
 * The spawned mark on a wild creature the spawner made (or an old never-despawning one from before it): which herd
 * and niche it belongs to, when it spawned, and until when someone's interaction keeps it.
 */
public final class WildMark {
    /** The herd it spawned with; 0 for old creatures marked when an existing world was first loaded. */
    public final long herd;
    public final String niche;
    public final Niche.Context context;
    public final long spawnedAt;
    public long rememberedUntil;
    /** How the herd spends its day (from its niche). */
    public Niche.Rhythm rhythm = Niche.Rhythm.DIURNAL;
    /** Ticks in a row with no player within the far range (not saved: a reload starts the count again). */
    public int farTicks;

    public WildMark(long herd, String niche, Niche.Context context, long spawnedAt, Niche.Rhythm rhythm) {
        this(herd, niche, context, spawnedAt);
        this.rhythm = rhythm;
    }

    public WildMark(long herd, String niche, Niche.Context context, long spawnedAt) {
        this.herd = herd;
        this.niche = niche;
        this.context = context;
        this.spawnedAt = spawnedAt;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putLong("Herd", herd);
        t.putString("Niche", niche);
        t.putString("Context", context.id());
        t.putLong("SpawnedAt", spawnedAt);
        if (rememberedUntil > 0) t.putLong("RememberedUntil", rememberedUntil);
        t.putString("Rhythm", rhythm.id());
        return t;
    }

    public static WildMark load(CompoundTag t) {
        Niche.Context ctx = Niche.Context.LAND;
        for (Niche.Context c : Niche.Context.values()) if (c.id().equals(t.getString("Context"))) ctx = c;
        WildMark m = new WildMark(t.getLong("Herd"), t.getString("Niche"), ctx, t.getLong("SpawnedAt"));
        m.rememberedUntil = t.getLong("RememberedUntil");
        for (Niche.Rhythm r : Niche.Rhythm.values()) if (r.id().equals(t.getString("Rhythm"))) m.rhythm = r;
        return m;
    }
}
