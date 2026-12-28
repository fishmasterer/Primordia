package dev.primordia.neoforge.civ.field;

import com.mojang.logging.LogUtils;
import dev.primordia.core.field.FieldLand;
import dev.primordia.core.field.FieldPlan;
import dev.primordia.core.field.FieldRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The battle worlds: one for each kind of land, opened when a battle needs it and closed when it has stood empty a
 * while. As {@code RuntimePlanets}, but with nothing to keep: its files are deleted when it closes, and any a crash left
 * behind before it opens, so ground made for one battle is never mixed with another's. All of it is for the server thread.
 */
public final class FieldWorlds {
    private FieldWorlds() {}

    private static final Logger LOG = LogUtils.getLogger();

    private static final class Open {
        final FieldLevel level;
        /** The plan of every battle standing there, each in a slot never used since the world opened. Read by the threads that make chunks. */
        final Map<Integer, FieldPlan> plans;
        int slots, empty;

        Open(FieldLevel level, Map<Integer, FieldPlan> plans) {
            this.level = level;
            this.plans = plans;
        }
    }

    private static final ServerScoped<Map<FieldLand, Open>> open = ServerScoped.of(() -> new EnumMap<>(FieldLand.class)); // memory-only: the levels open now

    /** Whether a battle on this land may be opened now. If not, worlds standing empty are told to close at once, so the next try may find room. */
    static boolean hasRoom(FieldLand land) {
        if (open.get().containsKey(land) || open.get().size() < FieldRules.WORLDS) return true;
        for (Open o : open.get().values()) o.empty = Math.max(o.empty, FieldRules.GRACE); // one in use is set back to 0 on the next tick
        return false;
    }

    public static Optional<FieldLevel> level(FieldLand land) {
        return Optional.ofNullable(open.get().get(land)).map(o -> o.level);
    }

    /** Where a battle's ground is: its world, and its slot there. */
    record Spot(FieldLevel level, int slot) {}

    /** Gives a battle new ground in the world of its land, opening it if it is closed. Nothing is made until chunks are asked for. Null if it can't be opened. */
    @Nullable
    static Spot open(MinecraftServer server, FieldPlan plan) {
        FieldLand land = plan.place().land();
        Open here = open.get().get(land);
        if (here == null) {
            if (!clear(server, FieldLevel.key(land))) return null;
            Map<Integer, FieldPlan> plans = new ConcurrentHashMap<>();
            FieldLevel level;
            try {
                var access = server.registryAccess();
                var type = access.lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(ResourceKey.create(Registries.DIMENSION_TYPE, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "battlefield")));
                var biome = access.lookupOrThrow(Registries.BIOME).getOrThrow(ResourceKey.create(Registries.BIOME, ResourceLocation.withDefaultNamespace(land.biome)));
                level = new FieldLevel(server, land, new LevelStem(type, new FieldChunks(new FixedBiomeSource(biome), plans::get)));
            } catch (RuntimeException e) {
                LOG.error("Primordia could not open the battle world of {}", land.id(), e);
                return null;
            }
            server.forgeGetWorldMap().put(level.dimension(), level);
            server.markWorldsDirty();
            here = new Open(level, plans);
            open.get().put(land, here);
            NeoForge.EVENT_BUS.post(new LevelEvent.Load(level));
            level.setSpawnSettings(false, false);
            LOG.info("Opened the battle world of {}", land.id());
        }
        here.empty = 0;
        int slot = here.slots++;
        here.plans.put(slot, plan);
        return new Spot(here.level, slot);
    }

    /** A battle is over: what is still being made of its ground may stay empty. */
    static void done(Spot spot) {
        Open o = open.get().get(spot.level().land());
        if (o != null && o.level == spot.level()) o.plans.remove(spot.slot());
    }

    /** Closes the worlds nobody has been in for a while. {@code wanted} are those a battle is using or being made in. */
    static void tick(MinecraftServer server, Set<FieldLevel> wanted) {
        for (Open o : List.copyOf(open.get().values())) {
            if (wanted.contains(o.level) || !o.level.players().isEmpty()) {
                o.empty = 0;
                continue;
            }
            if (++o.empty < FieldRules.GRACE) continue;
            // As RuntimePlanets: let the chunks finish and save over the next ticks, and only then close.
            o.level.getChunkSource().removeTicketsOnClosing();
            if (!o.level.busy()) shut(server, o);
        }
    }

    private static void shut(MinecraftServer server, Open o) {
        FieldLand land = o.level.land();
        NeoForge.EVENT_BUS.post(new LevelEvent.Unload(o.level));
        open.get().remove(land);
        server.forgeGetWorldMap().remove(o.level.dimension(), o.level);
        server.markWorldsDirty();
        try {
            o.level.close();
        } catch (IOException e) {
            LOG.error("Primordia could not close the battle world of {} cleanly", land.id(), e);
            return; // its files may still be held; they are cleared before it opens again
        }
        LOG.info("Closed the battle world of {}", land.id());
        clear(server, FieldLevel.key(land));
    }

    /** Deletes the ground a world made for one fight has on disk. Only while it is closed. False if some is left. */
    public static boolean clear(MinecraftServer server, ResourceKey<Level> world) {
        Path folder = DimensionType.getStorageFolder(world, server.getWorldPath(LevelResource.ROOT));
        for (String kind : List.of("region", "entities", "poi")) {
            Path dir = folder.resolve(kind);
            if (!Files.isDirectory(dir)) continue;
            try (var files = Files.newDirectoryStream(dir, "*.mc[ac]")) {
                for (Path file : files) Files.delete(file);
            } catch (IOException e) {
                LOG.error("Primordia could not clear old battlefields in {}", dir, e);
                return false;
            }
        }
        return true;
    }

    /** Lets a world close on the next tick, once nobody is in it. */
    public static void forTestsEmpty(FieldLand land) {
        Open o = open.get().get(land);
        if (o != null) o.empty = FieldRules.GRACE;
    }
}
