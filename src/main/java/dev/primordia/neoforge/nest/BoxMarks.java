package dev.primordia.neoforge.nest;

import dev.primordia.core.nest.Box;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.OpenCreaturesPayload.Marks;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/**
 * What the box remembers of a creature: its star, that it has come since its owner last looked, and when and in which land it joined.
 * They lie in the creature's own persistent data, so they go with it wherever it is moved.
 */
public final class BoxMarks {
    private BoxMarks() {}

    /** Where a saved entity keeps its persistent data. */
    static final String DATA = "NeoForgeData";
    private static final String STAR = "PrimordiaStar", NEW = "PrimordiaNew", JOINED = "PrimordiaJoined", LAND = "PrimordiaLand";

    /** It has just come to trust somebody, here and today. */
    public static void joined(CreatureEntity c) {
        CompoundTag t = c.getPersistentData();
        t.putLong(JOINED, WorldClock.day(c.level().getServer()));
        t.putString(LAND, c.level().getBiome(c.blockPosition()).unwrapKey().map(k -> Box.land(k.location().getPath())).orElse(""));
    }

    /** It went straight into the box: it is marked there until its owner has looked at it. */
    public static void fresh(CreatureEntity c) { c.getPersistentData().putBoolean(NEW, true); }

    /** Whoever has been taken out of the box is no newcomer when it goes back in. */
    static void taken(CreatureEntity c) { c.getPersistentData().remove(NEW); }

    static Marks of(CompoundTag data, int bond, boolean alpha, MinecraftServer server) {
        int flags = (data.getBoolean(STAR) ? Marks.STAR : 0) | (data.getBoolean(NEW) ? Marks.NEW : 0) | (alpha ? Marks.ALPHA : 0);
        return new Marks(flags, bond, data.contains(JOINED) ? (int) Math.max(0, WorldClock.day(server) - data.getLong(JOINED)) : -1, data.getString(LAND));
    }

    /** The marks of one of {@code p}'s, stored or here in the world; null if it is neither. */
    private static CompoundTag data(ServerPlayer p, UUID id) {
        var stored = CreatureStorage.get(p.server).stored(p.getUUID(), id);
        if (stored.isPresent()) {
            CompoundTag t = stored.get();
            if (!t.contains(DATA)) t.put(DATA, new CompoundTag());
            CreatureStorage.get(p.server).setDirty();
            return t.getCompound(DATA);
        }
        return p.serverLevel().getEntity(id) instanceof CreatureEntity c && c.isTame() && c.isOwnedBy(p) ? c.getPersistentData() : null;
    }

    /** Puts its star on, or takes it off. False if it isn't there. */
    public static boolean star(ServerPlayer p, UUID id) {
        CompoundTag t = data(p, id);
        if (t == null) return false;
        if (t.getBoolean(STAR)) t.remove(STAR);
        else t.putBoolean(STAR, true);
        return true;
    }

    /** One with a star can't be let go. */
    static boolean starred(ServerPlayer p, UUID id) {
        CompoundTag t = data(p, id);
        return t != null && t.getBoolean(STAR);
    }

    public static void seen(ServerPlayer p, UUID id) {
        CompoundTag t = data(p, id);
        if (t != null) t.remove(NEW);
    }
}
