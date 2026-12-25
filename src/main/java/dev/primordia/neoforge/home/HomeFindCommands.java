package dev.primordia.neoforge.home;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.primordia.core.home.HomeFinds;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.Arrays;

/**
 * {@code /primordia homefind place <kind> [turn]} puts a find down whole where you stand (op, for testing);
 * {@code /primordia homefind near} names the finds within 400 blocks and how far each is.
 */
final class HomeFindCommands {
    private HomeFindCommands() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(HomeFindCommands::commands);
    }

    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("primordia").requires(s -> s.hasPermission(2))
                .then(Commands.literal("homefind")
                        .then(Commands.literal("place").then(Commands.argument("kind", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(HomeFinds.Kind.values()).filter(HomeFinds.Kind::creature).map(HomeFinds.Kind::id), b))
                                .executes(c -> place(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "kind"), 0))
                                .then(Commands.argument("turn", IntegerArgumentType.integer(0, 3))
                                        .executes(c -> place(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "kind"), IntegerArgumentType.getInteger(c, "turn"))))))
                        .then(Commands.literal("near").executes(c -> {
                            ServerPlayer p = c.getSource().getPlayerOrException();
                            var near = HomeFindsWorld.near(p.serverLevel(), p.getBlockX(), p.getBlockZ(), 400);
                            if (near.isEmpty()) c.getSource().sendSuccess(() -> Component.literal("No finds within 400 blocks"), false);
                            for (var f : near)
                                c.getSource().sendSuccess(() -> Component.literal(f.kind().id() + " at " + f.x() + " " + f.y() + " " + f.z()
                                        + " (" + (int) f.distance(p.getX(), p.getZ()) + " blocks)"), false);
                            return near.size();
                        }))));
    }

    private static int place(ServerPlayer p, String kind, int turn) {
        var k = HomeFinds.Kind.of(kind).filter(HomeFinds.Kind::creature);
        if (k.isEmpty()) {
            p.sendSystemMessage(Component.literal("Unknown find: " + kind));
            return 0;
        }
        var f = HomeFindsWorld.placeForTest(p.serverLevel(), k.get(), p.blockPosition(), turn);
        p.sendSystemMessage(Component.literal("Put a " + k.get().id() + " down at " + f.x() + " " + f.y() + " " + f.z()));
        return 1;
    }
}
