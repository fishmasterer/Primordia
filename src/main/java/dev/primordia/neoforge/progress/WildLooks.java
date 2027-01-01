package dev.primordia.neoforge.progress;

import dev.primordia.core.wild.WildPool;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/**
 * Which way a world's wild species are made: world data {@code primordia_wild_looks}. A world begun since lands
 * ({@link dev.primordia.core.wild.Land}) has species that belong to their biome; a world begun before keeps the species
 * it had, since their looks come from the seed each time and nothing else remembers them. So does a world begun before
 * 0.49.0, whose species know only the parts there were, and one begun before 0.50.0, whose species have only the bodies there were
 * ({@link WildPool}).
 *
 * <p>It is settled once, as the overworld opens and before any of its land is made: a world with this data keeps what
 * it says, and one without is new only if its clock has never run. Read from any thread afterwards.
 */
public final class WildLooks extends SavedData {
    public static final String NAME = "primordia_wild_looks";
    public static final Factory<WildLooks> FACTORY = new Factory<>(WildLooks::new, WildLooks::load, null);
    /** The newest way of making species: 1 is with lands, 2 with the parts of 0.49.0 too, and 3 with the body plans of 0.50.0 too. 0 is how every world before them was made. */
    public static final int NEWEST = 3;

    private static volatile int now;
    private int era;

    /** Which way this world's own species are made. */
    public static int era() { return now; }

    /**
     * Which way a niche's species is made here: as the world's own, or for a newcomer the way it came with, in every world. A newcomer
     * is the same species in a world begun before it and in one begun long after, when the world's own way has moved on.
     */
    public static int era(dev.primordia.core.wild.spawn.Niche niche) { return niche.newcomer() ? niche.since() : now; }

    /** Whether species made this way are made for their land. */
    public static boolean lands(int era) { return era >= 1; }

    /** The parts this world's species are drawn from. */
    public static WildPool pool() { return pool(now); }

    /** The parts that species made the way {@code era} says are drawn from. */
    public static WildPool pool(int era) { return era >= 3 ? WildPool.THIRD : era >= 2 ? WildPool.SECOND : WildPool.FIRST; }

    /** For tests: makes species the old way or the new, whatever the world says. */
    public static void force(boolean on) { now = on ? NEWEST : 0; }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((LevelEvent.Load e) -> {
            if (e.getLevel() instanceof ServerLevel level && level.dimension() == Level.OVERWORLD) open(level);
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> now = 0);
    }

    static void open(ServerLevel overworld) {
        var storage = overworld.getDataStorage();
        WildLooks looks = storage.get(FACTORY, NAME);
        if (looks == null) {
            boolean fresh = overworld.getGameTime() == 0;
            looks = storage.computeIfAbsent(FACTORY, NAME);
            looks.era = fresh ? NEWEST : 0;
            looks.setDirty();
        }
        now = looks.era;
    }

    private static WildLooks load(CompoundTag saved, HolderLookup.Provider registries) {
        CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.WILD_LOOKS);
        WildLooks looks = new WildLooks();
        looks.era = tag.getInt("Era");
        return looks;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("Era", era);
        return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.WILD_LOOKS);
    }
}
