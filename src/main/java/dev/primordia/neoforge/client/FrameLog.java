package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.neoforge.Primordia;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;

/**
 * Development only: with {@code -Dprimordia.frameLog=<file>} a line each second of how the game drew, to lay beside what the server says of the
 * same second (docs/shared-world.md): the time in milliseconds since 1970, frames in it, the longest wait for one in ms, whether in a world, and how many
 * creatures and other entities the last frame drew. The last one says whether what was meant to be in view was.
 */
@EventBusSubscriber(modid = Primordia.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class FrameLog {
    private FrameLog() {}

    private static long second, last;
    private static int frames;
    private static double longest;

    /** Out of the line the debug screen has: "E: 12/340, B: 0, SD: 8". */
    private static int drawn() {
        var m = java.util.regex.Pattern.compile("E: (\\d+)/").matcher(String.valueOf(Minecraft.getInstance().levelRenderer.getEntityStatistics()));
        return Minecraft.getInstance().level != null && m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    @SubscribeEvent
    static void setup(FMLClientSetupEvent setup) {
        String to = System.getProperty("primordia.frameLog");
        if (to == null || to.isBlank()) return;
        Path file = Path.of(to).toAbsolutePath();
        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Post e) -> {
            long now = System.nanoTime();
            if (last != 0) longest = Math.max(longest, (now - last) / 1e6);
            last = now;
            frames++;
            if (second == 0) second = now;
            if (now - second < 1_000_000_000L) return;
            String line = String.format(Locale.ROOT, "%d,%.1f,%.1f,%b,%d%n", System.currentTimeMillis(), frames * 1e9 / (now - second), longest, Minecraft.getInstance().level != null, drawn());
            second = now;
            frames = 0;
            longest = 0;
            try {
                Files.writeString(file, line, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException x) {
                LogUtils.getLogger().warn("Primordia: no frame log", x);
            }
        });
    }
}
