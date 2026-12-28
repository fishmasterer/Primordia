package dev.primordia.neoforge.arena;

import com.mojang.logging.LogUtils;
import dev.primordia.core.crown.ArenaRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.field.FieldWorlds;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.dimension.LevelStem;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.io.IOException;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Opens and closes the one world all arenas stand in, as {@link FieldWorlds} does the battle worlds: opened when a challenge
 * needs it, closed when it has stood empty a while, and its files cleared both times. All of it is for the server thread.
 */
public final class ArenaWorld {
    private ArenaWorld() {}

    private static final Logger LOG = LogUtils.getLogger();

    private static final class Open {
        @Nullable ArenaLevel level;
        /** The ground of every arena in use, each in a slot never used since the world opened. Read by the threads that make chunks. */
        final Map<Integer, ArenaChunks.Ground> grounds = new ConcurrentHashMap<>();
        int slots, empty;
    }

    private static final ServerScoped<Open[]> open = ServerScoped.of(() -> new Open[1]); // memory-only: the world as it is open now

    public static Optional<ArenaLevel> level() {
        return Optional.ofNullable(open.get()[0]).map(o -> o.level);
    }

    /** Where an arena is: its world, and its slot there. */
    record Spot(ArenaLevel level, int slot) {}

    /** Gives a challenge new ground, opening the world if it is closed. Nothing is made until chunks are asked for. Null if it can't be opened. */
    @Nullable
    static Spot take(MinecraftServer server, ArenaChunks.Ground ground) {
        Open o = open.get()[0];
        if (o == null) {
            if (!FieldWorlds.clear(server, ArenaLevel.KEY)) return null;
            o = new Open();
            try {
                var access = server.registryAccess();
                var type = access.lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(ResourceKey.create(Registries.DIMENSION_TYPE, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "arena")));
                Map<Integer, ArenaChunks.Ground> grounds = o.grounds;
                o.level = new ArenaLevel(server, new LevelStem(type, new ArenaChunks(grounds::get, access)));
            } catch (RuntimeException e) {
                LOG.error("Primordia could not open the arena world", e);
                return null;
            }
            server.forgeGetWorldMap().put(ArenaLevel.KEY, o.level);
            server.markWorldsDirty();
            open.get()[0] = o;
            NeoForge.EVENT_BUS.post(new LevelEvent.Load(o.level));
            o.level.setSpawnSettings(false, false);
            LOG.info("Opened the arena world");
        }
        o.empty = 0;
        int slot = o.slots++;
        o.grounds.put(slot, ground);
        return new Spot(o.level, slot);
    }

    /** A challenge is over: what is still being made of its ground may stay empty. */
    static void done(Spot spot) {
        Open o = open.get()[0];
        if (o != null && o.level == spot.level()) o.grounds.remove(spot.slot());
    }

    /** Closes the world once nobody has been in it for a while. */
    static void tick(MinecraftServer server, boolean wanted) {
        Open o = open.get()[0];
        if (o == null) return;
        if (wanted || !o.level.players().isEmpty()) {
            o.empty = 0;
            return;
        }
        if (++o.empty < ArenaRules.GRACE) return;
        // As RuntimePlanets: let the chunks finish over the next ticks, and only then close.
        o.level.getChunkSource().removeTicketsOnClosing();
        if (o.level.busy()) return;
        NeoForge.EVENT_BUS.post(new LevelEvent.Unload(o.level));
        open.get()[0] = null;
        server.forgeGetWorldMap().remove(ArenaLevel.KEY, o.level);
        server.markWorldsDirty();
        try {
            o.level.close();
        } catch (IOException e) {
            LOG.error("Primordia could not close the arena world cleanly", e);
            return; // its files may still be held; they are cleared before it opens again
        }
        LOG.info("Closed the arena world");
        FieldWorlds.clear(server, ArenaLevel.KEY);
    }

    /** Lets it close on the next tick, once nobody is in it. */
    public static void forTestsEmpty() {
        Open o = open.get()[0];
        if (o != null) o.empty = ArenaRules.GRACE;
    }
}
