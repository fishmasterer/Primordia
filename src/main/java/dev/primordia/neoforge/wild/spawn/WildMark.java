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
    /** Moves on land and in water in one (waders and every swimmer), like an axolotl. */
    public boolean amphibious;
    /** Ticks in a row with no player within the far range (not saved: a reload starts the count again). */
    public int farTicks;
    /** Ticks in a row in somebody's city or camp (not saved either; see Settled). */
    public int townTicks;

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

    /** How a kind of sea life lives. */
    public dev.primordia.core.wild.SeaLife.Way way() { return dev.primordia.core.wild.SeaLife.of(niche); }

    /** Lives in the water full time (a school), rather than on land. */
    public boolean aquatic() {
        return context == Niche.Context.WATER || context == Niche.Context.SURFACE;
    }

    /** The movement mode a niche gives: amphibious for water niches and {@code "move": "amphibious"}. */
    public static boolean amphibious(Niche n) {
        return n.context() == Niche.Context.WATER || n.context() == Niche.Context.SURFACE || "amphibious".equals(n.body().move());
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putLong("Herd", herd);
        t.putString("Niche", niche);
        t.putString("Context", context.id());
        t.putLong("SpawnedAt", spawnedAt);
        if (rememberedUntil > 0) t.putLong("RememberedUntil", rememberedUntil);
        t.putString("Rhythm", rhythm.id());
        if (amphibious) t.putBoolean("Amphibious", true);
        return t;
    }

    public static WildMark load(CompoundTag t) {
        Niche.Context ctx = Niche.Context.LAND;
        for (Niche.Context c : Niche.Context.values()) if (c.id().equals(t.getString("Context"))) ctx = c;
        WildMark m = new WildMark(t.getLong("Herd"), t.getString("Niche"), ctx, t.getLong("SpawnedAt"));
        m.rememberedUntil = t.getLong("RememberedUntil");
        for (Niche.Rhythm r : Niche.Rhythm.values()) if (r.id().equals(t.getString("Rhythm"))) m.rhythm = r;
        m.amphibious = t.getBoolean("Amphibious") || m.aquatic();
        return m;
    }
}
