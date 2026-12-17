package dev.primordia.neoforge.stage;

import dev.primordia.neoforge.Primordia;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/**
 * Leaves a one-line note in a single-player world's folder with the stage its owner has reached, so Select World can
 * say "Tribe stage" without loading the save. Written when the world saves and when the owner leaves.
 */
@EventBusSubscriber(modid = Primordia.MODID)
public final class WorldStageNote {
    public static final String FILE = "primordia_stage.txt";

    private WorldStageNote() {}

    @SubscribeEvent
    public static void saved(LevelEvent.Save e) {
        if (e.getLevel() instanceof net.minecraft.server.level.ServerLevel level && level.dimension() == net.minecraft.world.level.Level.OVERWORLD) {
            MinecraftServer server = level.getServer();
            var owner = server.getSingleplayerProfile();
            if (owner != null) {
                ServerPlayer p = server.getPlayerList().getPlayer(owner.getId());
                if (p != null) write(server, p);
            }
        }
    }

    @SubscribeEvent
    public static void left(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && p.getServer() != null && p.getServer().getSingleplayerProfile() != null && p.getUUID().equals(p.getServer().getSingleplayerProfile().getId())) {
            write(p.getServer(), p);
        }
    }

    private static void write(MinecraftServer server, ServerPlayer p) {
        String stage = Stages.current(p);
        if (stage == null || stage.isEmpty()) return;
        Path file = server.getWorldPath(LevelResource.ROOT).resolve(FILE);
        try {
            Files.writeString(file, stage + "\n", StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            // Only a label in the world list; never worth failing a save over.
        }
    }
}
