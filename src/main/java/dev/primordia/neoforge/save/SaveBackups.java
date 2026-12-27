package dev.primordia.neoforge.save;

import com.mojang.logging.LogUtils;
import dev.primordia.core.save.Backups;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Zips the world's Primordia files the first time anything is about to be upgraded from an older save version, once
 * per server start. The zip holds {@code data/primordia_*.dat} (every world file) and {@code playerdata/*.dat} (where
 * player attachments live), as they are on disk before this run saves anything upgraded.
 *
 * <p>A failed backup logs an error and the load carries on: refusing to open the world would be worse.
 */
public final class SaveBackups {
    private SaveBackups() {}

    private static final Logger LOG = LogUtils.getLogger();
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");

    /** Whether this server has already taken its backup (or tried to). */
    private static final ServerScoped<AtomicBoolean> taken = ServerScoped.of(AtomicBoolean::new); // memory-only: once per server start

    /** Called before an upgrade step runs on {@code what}. Does nothing where no server runs (a client reading a payload). */
    public static void beforeUpgrade(String what) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || !taken.get().compareAndSet(false, true)) return;
        take(server, "before upgrading " + what);
    }

    /** A file that could not be read at all: back it up before the empty store that replaces it is saved. */
    public static void unreadable(String what) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        taken.get().set(true);
        take(server, "because " + what + " could not be read");
    }

    /** Some entries of {@code what} could not be read and will be gone at its next save. One backup for each server start is enough. */
    public static void skipped(String what) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || !taken.get().compareAndSet(false, true)) return;
        take(server, "because parts of " + what + " could not be read");
    }

    /** Takes a backup now, whether or not one was taken this run. Returns the zip, or null if it failed. */
    public static Path take(MinecraftServer server, String why) {
        Path world = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        try {
            Path zip = Backups.write(world, "primordia-" + LocalDateTime.now().format(STAMP), Backups::isPrimordiaFile, Backups.KEEP);
            LOG.info("Primordia backed up this world's save files {} to {}", why, zip);
            return zip;
        } catch (Exception e) {
            LOG.error("Primordia could not back up this world's save files {}; loading carries on without a backup", why, e);
            return null;
        }
    }
}
