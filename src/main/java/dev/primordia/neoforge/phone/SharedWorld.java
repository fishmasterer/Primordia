package dev.primordia.neoforge.phone;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;

/**
 * The world several phones share (docs/shared-world.md): a server on the owner's Mac that {@code tools/shared-world} starts when somebody
 * wants in. With {@code -Dprimordia.shared=<file>} it keeps that file saying how it is, so that the app needn't read the log, and with
 * {@code -Dprimordia.shared.idle=<seconds>} it saves and stops by itself once nobody has been in for that long. Without the first
 * property nothing here exists.
 */
public final class SharedWorld {
    private SharedWorld() {}

    private static final Logger LOG = LogUtils.getLogger();
    private static final String PROPERTY = "primordia.shared";
    private static final int EVERY = 40;

    private static long lastSomebody;

    /** Whether this server is that world. */
    static boolean on() {
        String to = System.getProperty(PROPERTY);
        return to != null && !to.isBlank();
    }

    public static void registerIfAsked() {
        String to = System.getProperty(PROPERTY);
        if (to == null || to.isBlank()) return;
        Path file = Path.of(to).toAbsolutePath();
        int idle = Integer.getInteger(PROPERTY + ".idle", 0);
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> {
            if (!e.getServer().isDedicatedServer()) return;
            lastSomebody = System.nanoTime();
            write(file, e.getServer(), "ready");
        });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            MinecraftServer server = e.getServer();
            if (!server.isDedicatedServer() || server.getTickCount() % EVERY != 0) return;
            if (server.getPlayerCount() > 0) lastSomebody = System.nanoTime();
            write(file, server, "ready");
            if (idle > 0 && empty() >= idle && server.isRunning()) {
                LOG.info("Primordia: nobody has been in the shared world for {} seconds, so it saves and stops", idle);
                server.halt(false);
            }
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> { if (e.getServer().isDedicatedServer()) write(file, e.getServer(), "stopping"); });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> { if (e.getServer().isDedicatedServer()) write(file, e.getServer(), "stopped"); });
    }

    /** Seconds since somebody was in. */
    private static long empty() {
        return (System.nanoTime() - lastSomebody) / 1_000_000_000L;
    }

    private static void write(Path file, MinecraftServer server, String state) {
        JsonObject o = new JsonObject();
        o.addProperty("state", state);
        o.addProperty("pid", ProcessHandle.current().pid());
        o.addProperty("at", System.currentTimeMillis());
        o.addProperty("port", server.getPort());
        JsonArray names = new JsonArray();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) names.add(p.getGameProfile().getName());
        o.add("players", names);
        o.addProperty("emptySeconds", server.getPlayerCount() > 0 ? 0 : empty());
        // Of 50 there are: above that the world runs slow.
        o.addProperty("tickMs", Double.parseDouble(String.format(Locale.ROOT, "%.1f", server.getAverageTickTimeNanos() / 1e6)));
        Runtime r = Runtime.getRuntime();
        o.addProperty("memoryMb", (r.totalMemory() - r.freeMemory()) >> 20);
        try {
            Path part = file.resolveSibling(file.getFileName() + ".part");
            Files.writeString(part, o + "\n");
            Files.move(part, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); // a reader never sees half of it
        } catch (IOException x) {
            LOG.warn("Primordia: the shared world can't write {}", file, x);
        }
    }
}
