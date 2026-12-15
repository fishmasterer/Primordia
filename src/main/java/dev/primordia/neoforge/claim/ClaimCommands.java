package dev.primordia.neoforge.claim;

import com.mojang.brigadier.context.CommandContext;
import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.ClaimMap;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.clock.WorldCalendar;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.team.Teams;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.Optional;

/**
 * Op commands (level 2, like the rest of /primordia) for testing claims and the clock until Tribe adds Claim
 * Posts: {@code /primordia claim [team]}, {@code /primordia unclaim [force]}, {@code /primordia claims [bypass]},
 * {@code /primordia clock}.
 */
final class ClaimCommands {
    private ClaimCommands() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(ClaimCommands::commands);
    }

    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("primordia").requires(s -> s.hasPermission(2))
                .then(Commands.literal("claim").executes(c -> claim(c, false))
                        .then(Commands.literal("team").executes(c -> claim(c, true))))
                .then(Commands.literal("unclaim").executes(c -> unclaim(c, false))
                        .then(Commands.literal("force").executes(c -> unclaim(c, true))))
                .then(Commands.literal("claims").executes(ClaimCommands::info)
                        .then(Commands.literal("bypass").executes(c -> {
                            boolean on = Claims.toggleBypass(c.getSource().getPlayerOrException());
                            c.getSource().sendSuccess(() -> Component.literal("Claim bypass " + (on ? "on" : "off")), false);
                            return 1;
                        })))
                .then(Commands.literal("clock").executes(ClaimCommands::clock)));
    }

    private static ChunkRef here(ServerPlayer p) {
        return Claims.chunk(p.level().dimension(), p.blockPosition());
    }

    private static int claim(CommandContext<CommandSourceStack> c, boolean team) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        Claimant owner;
        if (team) {
            Optional<java.util.UUID> t = Teams.roster(p.server).teamOf(p.getUUID());
            if (t.isEmpty()) {
                c.getSource().sendFailure(Component.literal("You're not in a team"));
                return 0;
            }
            owner = Claimant.team(t.get());
        } else {
            owner = Claimant.player(p.getUUID());
        }
        ClaimMap.Result r = Claims.claim(p.server, here(p), owner, 0, p.getUUID());
        String msg = switch (r) {
            case CLAIMED -> "Claimed this chunk for " + Claims.describe(p.server, owner);
            case ALREADY_YOURS -> "Already claimed by " + Claims.describe(p.server, owner);
            case TAKEN -> "This chunk belongs to " + Claims.ownerAt(p.server, p.level().dimension(), p.blockPosition())
                    .map(o -> Claims.describe(p.server, o)).orElse("someone else (a claim was refused)");
            case LIMIT_REACHED -> "Claim limit reached";
        };
        if (r == ClaimMap.Result.CLAIMED) c.getSource().sendSuccess(() -> Component.literal(msg), false);
        else c.getSource().sendFailure(Component.literal(msg));
        return r == ClaimMap.Result.CLAIMED ? 1 : 0;
    }

    private static int unclaim(CommandContext<CommandSourceStack> c, boolean force) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        ChunkRef where = here(p);
        Optional<Claimant> owner = Claims.map(p.server).ownerAt(where);
        if (owner.isEmpty()) {
            c.getSource().sendFailure(Component.literal("This chunk isn't claimed"));
            return 0;
        }
        boolean mine = force || Claims.relation(p.server, p.getUUID(), owner.get()) == dev.primordia.core.claim.Relation.MEMBER;
        if (!mine || !Claims.unclaim(p.server, where, owner.get())) {
            c.getSource().sendFailure(Component.literal("This chunk belongs to " + Claims.describe(p.server, owner.get())
                    + " (use /primordia unclaim force)"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal("Released this chunk"), false);
        return 1;
    }

    private static int info(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        ClaimMap map = Claims.map(p.server);
        String here = map.ownerAt(here(p)).map(o -> "This chunk belongs to " + Claims.describe(p.server, o)
                + " (you: " + Claims.relation(p.server, p.getUUID(), o).name().toLowerCase(java.util.Locale.ROOT) + ")").orElse("This chunk is wild");
        int mine = map.count(Claimant.player(p.getUUID()));
        c.getSource().sendSuccess(() -> Component.literal(here + ". You hold " + mine + " chunks; " + map.total()
                + " are claimed in the world."), false);
        return 1;
    }

    private static int clock(CommandContext<CommandSourceStack> c) {
        var server = c.getSource().getServer();
        long now = WorldClock.now(server);
        var jobs = WorldClock.pending(server);
        StringBuilder sb = new StringBuilder("Tick " + now + ", day " + WorldClock.day(server) + " ("
                + (WorldClock.isNight(server) ? "night" : "day") + ", " + WorldCalendar.timeOfDay(WorldClock.dayTime(server))
                + "). " + jobs.size() + " saved jobs");
        for (int i = 0; i < Math.min(5, jobs.size()); i++) {
            var j = jobs.get(i);
            sb.append("\n  ").append(j.kind()).append(' ').append(j.key()).append(" in ").append(Math.max(0, j.due() - now) / 20).append(" s");
        }
        c.getSource().sendSuccess(() -> Component.literal(sb.toString()), false);
        return 1;
    }
}
