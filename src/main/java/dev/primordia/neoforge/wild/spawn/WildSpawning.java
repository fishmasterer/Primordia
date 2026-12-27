package dev.primordia.neoforge.wild.spawn;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.primordia.core.wild.spawn.BucketOdds;
import dev.primordia.core.wild.spawn.Habitats;
import dev.primordia.core.wild.spawn.Niche;
import dev.primordia.core.wild.spawn.SpawnConditions;
import dev.primordia.core.wild.spawn.SpawnRules;
import dev.primordia.neoforge.content.ContentPipeline;
import dev.primordia.neoforge.content.ContentType;
import dev.primordia.neoforge.progress.WildSpawns;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.Locale;

/**
 * Wild spawning from habitat files ({@code data/<namespace>/habitats/}): the rules load with the other content, the
 * {@link WildSpawner} places herds from them, and {@code /primordia spawns here} shows what can spawn where you stand.
 */
public final class WildSpawning {
    private WildSpawning() {}

    public static void register() {
        ContentPipeline.register(ContentType.of("habitats", HabitatCodecs.HABITAT, Habitats.REGISTRY));
        NeoForge.EVENT_BUS.addListener(WildSpawning::commands);
        WildSpawner.register();
    }

    /** The bucket odds in use. */
    public static BucketOdds odds() {
        return WildSpawner.odds();
    }

    /** What lives in the biome at a position. */
    public static Habitats.Resolved habitat(ServerLevel level, net.minecraft.core.BlockPos pos) {
        return NicheSpecies.resolve(level, dev.primordia.neoforge.voyage.TerraChunks.nativeBiome(level, pos));
    }

    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("primordia").requires(s -> s.hasPermission(2))
                .then(Commands.literal("spawns").then(Commands.literal("here").executes(WildSpawning::here))));
    }

    /** Lists the niches where the player stands, each with its chance right now or why it is blocked. */
    private static int here(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        ServerLevel level = p.serverLevel();
        var pos = p.blockPosition();
        var biome = dev.primordia.neoforge.voyage.TerraChunks.nativeBiome(level, pos);
        String biomeId = SpawnProbe.biomeId(biome);
        var habitat = habitat(level, pos);
        SpawnConditions cond = SpawnProbe.conditions(level, pos.getX(), pos.getZ(), pos.getY() - 16, pos.getY() + 8);
        var checks = SpawnRules.check(habitat.niches(), cond);
        var chances = SpawnRules.chances(checks, odds());
        String time = cond.time() == null ? "no day" : cond.time().id();
        c.getSource().sendSuccess(() -> Component.literal(biomeId + ": " + (habitat.sources().isEmpty() ? "no habitat"
                        : String.join(", ", habitat.sources())) + ", density " + habitat.density() + ". " + time + ", "
                        + cond.weather().id()).withStyle(ChatFormatting.GOLD), false);
        var census = WildSpawner.census(level, p.getX(), p.getZ());
        var cfg = WildSpawner.config();
        c.getSource().sendSuccess(() -> Component.literal("Herds within " + dev.primordia.core.wild.spawn.SpawnerRules.FAR
                + " blocks: land " + census.herds.getOrDefault(Niche.Context.LAND, 0) + "/"
                + dev.primordia.core.wild.spawn.SpawnerRules.cap(Niche.Context.LAND, habitat.density(), cfg)
                + ", water " + census.herds.getOrDefault(Niche.Context.WATER, 0) + "/"
                + dev.primordia.core.wild.spawn.SpawnerRules.cap(Niche.Context.WATER, habitat.density(), cfg)
                + ", air " + census.herds.getOrDefault(Niche.Context.AIR, 0) + "/"
                + dev.primordia.core.wild.spawn.SpawnerRules.cap(Niche.Context.AIR, habitat.density(), cfg)
                + ", caves " + census.herds.getOrDefault(Niche.Context.CAVE, 0) + "/"
                + dev.primordia.core.wild.spawn.SpawnerRules.cap(Niche.Context.CAVE, habitat.density(), cfg)
                + "; " + census.creatures + " spawned creatures").withStyle(ChatFormatting.YELLOW), false);
        if (checks.isEmpty()) {
            c.getSource().sendSuccess(() -> Component.literal("Nothing lives here."), false);
            return 0;
        }
        for (var ch : checks) {
            Niche n = ch.niche();
            String species = " " + (n.slot() >= 0 ? WildSpawns.designFor(level, biomeId, biome, n.slot())
                    : WildSpawns.designForNiche(level, biomeId, biome, n)).name();
            String head = n.id() + species + " (" + n.context().id() + ", " + n.bucket().id() + ", herd "
                    + n.herdMin() + "-" + n.herdMax() + ", " + n.rhythm().id() + "): ";
            Component line = ch.fits()
                    ? Component.literal(head + String.format(Locale.ROOT, "%.1f%%", 100 * chances.getOrDefault(n, 0.0)))
                            .withStyle(ChatFormatting.GREEN)
                    : Component.literal(head + ch.blocked()).withStyle(ChatFormatting.GRAY);
            c.getSource().sendSuccess(() -> line, false);
        }
        return checks.size();
    }
}
