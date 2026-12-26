package dev.primordia.neoforge.tribe;

import dev.primordia.core.tribe.RivalChiefTalk;
import dev.primordia.core.tribe.RivalChiefTalk.Deed;
import dev.primordia.neoforge.clock.WorldClock;
import net.minecraft.server.MinecraftServer;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The last thing a rival tribe's chief saw the player's tribe do to it (a gift, a song, a theft, a fallen guard...),
 * which it brings up when greeted for {@link RivalChiefTalk#MEMORY_DAYS} days ({@link RivalChiefScreen}). A rival
 * belongs to one player tribe, so one deed per rival is enough.
 */
public final class ChiefMemory {
    private ChiefMemory() {}

    private record Seen(Deed deed, long day) {}

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Seen>> SEEN = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: table talk; a restart only makes a chief forget a few days early

    public static void saw(MinecraftServer server, UUID rival, Deed deed) {
        SEEN.get().put(rival, new Seen(deed, WorldClock.day(server)));
    }

    static void forget(UUID rival) {
        SEEN.get().remove(rival);
    }

    /** What the chief still remembers, if anything. */
    public static Optional<Deed> recall(MinecraftServer server, UUID rival) {
        Seen s = SEEN.get().get(rival);
        if (s == null || WorldClock.day(server) - s.day() > RivalChiefTalk.MEMORY_DAYS) return Optional.empty();
        return Optional.of(s.deed());
    }
}
