package dev.primordia.neoforge.ownership;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.primordia.core.content.LoadReport;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.ownership.Roster;
import dev.primordia.neoforge.content.ContentPipeline;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.Comparator;
import java.util.Optional;

/**
 * Op commands for shared ownership and the content pipeline (level 2, like the rest of /primordia):
 * <ul>
 *   <li>{@code /primordia owner species|me|settlement <name>}: give your nearest creature to your species, back
 *       to you, or to a settlement</li>
 *   <li>{@code /primordia settlement found <name>} and {@code /primordia settlement list}</li>
 *   <li>{@code /primordia roster}: every creature you lead, in loaded chunks or not</li>
 *   <li>{@code /primordia content}: what each content kind loaded, and any problems</li>
 * </ul>
 */
public final class OwnershipCommands {
    private OwnershipCommands() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(OwnershipCommands::commands);
    }

    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("primordia").requires(s -> s.hasPermission(2))
                .then(Commands.literal("content").executes(OwnershipCommands::content))
                .then(Commands.literal("roster").executes(OwnershipCommands::roster))
                .then(Commands.literal("owner")
                        .then(Commands.literal("species").executes(c -> giveNearest(c, Owner.Kind.SPECIES, null)))
                        .then(Commands.literal("me").executes(c -> giveNearest(c, Owner.Kind.PLAYER, null)))
                        .then(Commands.literal("settlement").then(Commands.argument("name", StringArgumentType.greedyString())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(OwnershipData.get(c.getSource().getServer())
                                        .settlements().stream().map(s -> s.name()), b))
                                .executes(c -> giveNearest(c, Owner.Kind.SETTLEMENT, StringArgumentType.getString(c, "name"))))))
                .then(Commands.literal("settlement")
                        .then(Commands.literal("found").then(Commands.argument("name", StringArgumentType.greedyString())
                                .executes(OwnershipCommands::found)))
                        .then(Commands.literal("list").executes(OwnershipCommands::listSettlements))));
    }

    private static int content(CommandContext<CommandSourceStack> c) {
        var reports = ContentPipeline.INSTANCE.reports();
        if (reports.isEmpty()) {
            c.getSource().sendFailure(Component.literal("No content loaded yet"));
            return 0;
        }
        for (LoadReport r : reports.values()) {
            c.getSource().sendSuccess(() -> Component.literal(r.summary()), false);
            r.problems().stream().limit(10).forEach(p -> c.getSource().sendSuccess(() -> Component.literal("  " + p)
                    .withStyle(net.minecraft.ChatFormatting.RED), false));
        }
        return reports.size();
    }

    private static int roster(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        var list = Ownership.controlledBy(p);
        c.getSource().sendSuccess(() -> Component.literal("You lead " + list.size() + " creature" + (list.size() == 1 ? "" : "s")), false);
        for (Roster.Entry<?> e : list) {
            String where = String.format("%s %.0f %.0f %.0f", e.dimension(), e.x(), e.y(), e.z());
            c.getSource().sendSuccess(() -> Component.literal("  " + e.name() + " (" + e.owner().kind().key() + ", "
                    + (e.state() == Roster.State.LOADED ? "here" : "asleep") + ") at " + where), false);
        }
        return list.size();
    }

    private static int giveNearest(CommandContext<CommandSourceStack> c, Owner.Kind kind, String settlement)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        Optional<CreatureEntity> nearest = p.serverLevel().getEntitiesOfClass(CreatureEntity.class,
                        new AABB(p.blockPosition()).inflate(16), x -> x.isTame() && x.isOwnedBy(p))
                .stream().min(Comparator.comparingDouble(x -> x.distanceToSqr(p)));
        if (nearest.isEmpty()) {
            c.getSource().sendFailure(Component.literal("No creature you lead within 16 blocks"));
            return 0;
        }
        Owner owner;
        switch (kind) {
            case PLAYER -> owner = Owner.player(p.getUUID());
            case SPECIES -> {
                var species = Ownership.speciesOf(p);
                if (species.isEmpty()) {
                    c.getSource().sendFailure(Component.literal("You have no species yet: hatch first"));
                    return 0;
                }
                owner = Owner.species(species.get());
            }
            default -> {
                var s = OwnershipData.get(p.server).settlementNamed(settlement);
                if (s.isEmpty()) {
                    c.getSource().sendFailure(Component.literal("No settlement called " + settlement));
                    return 0;
                }
                owner = Owner.settlement(s.get().id());
            }
        }
        Ownership.assign(nearest.get(), owner);
        c.getSource().sendSuccess(() -> Component.literal(nearest.get().getName().getString() + " now belongs to "
                + owner.kind().key() + (settlement != null ? " " + settlement : "")), false);
        return 1;
    }

    private static int found(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        String name = StringArgumentType.getString(c, "name");
        var s = Ownership.found(p, name);
        if (s.isEmpty()) {
            c.getSource().sendFailure(Component.literal("Can't found " + name + ": hatch first, or pick a name not in use"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal("Founded " + name + " for your species"), false);
        return 1;
    }

    private static int listSettlements(CommandContext<CommandSourceStack> c) {
        var d = OwnershipData.get(c.getSource().getServer());
        var w = Ownership.world(c.getSource().getServer());
        for (var s : d.settlements()) {
            int members = d.roster().count(Owner.settlement(s.id()));
            c.getSource().sendSuccess(() -> Component.literal(s.name() + " at " + s.x() + " " + s.y() + " " + s.z()
                    + ", " + members + " member" + (members == 1 ? "" : "s")
                    + ", led by " + w.speciesPlayers(s.species()).size() + " player(s)"), false);
        }
        return d.settlements().size();
    }
}
