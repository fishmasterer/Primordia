package dev.primordia.neoforge.sim;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.SimGroup;
import dev.primordia.core.sim.Simulation;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.species.SpeciesRegistry;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

/**
 * Op commands for testing off-screen groups (level 2, like the rest of /primordia). Players will found and run
 * tribes through items and the Tribe stage; these exist so the layer can be tried before that ships.
 * <ul>
 *   <li>{@code /primordia group rival <name>}: a wild tribe of this biome's species where you stand</li>
 *   <li>{@code /primordia group tribe <name>}: a tribe of your own species where you stand</li>
 *   <li>{@code /primordia group list} and {@code /primordia group info}: all groups, or the nearest one</li>
 *   <li>{@code /primordia group give <resource> <amount>}: add to the nearest group's stores</li>
 *   <li>{@code /primordia group simulate <days>}: run the nearest group forward (capped like a real catch-up)</li>
 * </ul>
 */
public final class GroupCommands {
    private GroupCommands() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(GroupCommands::commands);
    }

    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("primordia").requires(s -> s.hasPermission(2))
                .then(Commands.literal("group")
                        .then(Commands.literal("rival").then(Commands.argument("name", StringArgumentType.greedyString())
                                .executes(c -> found(c, true))))
                        .then(Commands.literal("tribe").then(Commands.argument("name", StringArgumentType.greedyString())
                                .executes(c -> found(c, false))))
                        .then(Commands.literal("list").executes(GroupCommands::list))
                        .then(Commands.literal("info").executes(GroupCommands::info))
                        .then(Commands.literal("give").then(Commands.argument("resource", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(Resource.values()).map(Resource::id), b))
                                .then(Commands.argument("amount", IntegerArgumentType.integer(-100_000, 100_000))
                                        .executes(GroupCommands::give))))
                        .then(Commands.literal("simulate").then(Commands.argument("days", IntegerArgumentType.integer(1, 3650))
                                .executes(GroupCommands::simulate)))));
    }

    private static int found(CommandContext<CommandSourceStack> c, boolean rival) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        String name = StringArgumentType.getString(c, "name");
        UUID species;
        Owner owner;
        if (rival) {
            Genome design = WildSpawns.designFor(p.serverLevel(), p.blockPosition(), p.getRandom().nextLong());
            SpeciesRegistry.get(p.server).ensureWild(design, design.name());
            species = design.id();
            owner = Owner.species(species);
        } else {
            Optional<UUID> mine = Ownership.speciesOf(p);
            if (mine.isEmpty()) {
                c.getSource().sendFailure(Component.literal("Hatch your creature first: a tribe is of your species"));
                return 0;
            }
            species = mine.get();
            owner = Owner.species(species);
        }
        SimGroup g = SimGroup.found(UUID.randomUUID(), name, owner, species, GroupSim.dimension(p.level()),
                p.getBlockX(), p.getBlockY(), p.getBlockZ(), 4, GroupRegistry.today(p.server), rival, new Random());
        GroupRegistry.get(p.server).put(g);
        c.getSource().sendSuccess(() -> Component.literal("Founded " + describe(g)), true);
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> c) {
        var all = GroupRegistry.get(c.getSource().getServer()).all();
        if (all.isEmpty()) {
            c.getSource().sendSuccess(() -> Component.literal("No groups yet"), false);
            return 0;
        }
        for (SimGroup g : all) c.getSource().sendSuccess(() -> Component.literal(describe(g)), false);
        return all.size();
    }

    private static int info(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        Optional<SimGroup> g = nearest(c);
        if (g.isEmpty()) return 0;
        SimGroup s = g.get();
        String text = describe(s) + "\n  stores: " + s.stock() + "\n  daily: " + GroupRegistry.economy.daily(s)
                + "\n  shown: " + GroupSim.shownCount(s) + " of " + s.population()
                + (GroupSim.isActive(s.id()) ? " (a player is near)" : " (data only)");
        c.getSource().sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    private static int give(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        Optional<Resource> r = Resource.byId(StringArgumentType.getString(c, "resource"));
        if (r.isEmpty()) {
            c.getSource().sendFailure(Component.literal("Resources: food, materials, wealth, fuel"));
            return 0;
        }
        Optional<SimGroup> g = nearest(c);
        if (g.isEmpty()) return 0;
        long now = GroupRegistry.get(c.getSource().getServer()).deposit(g.get().id(), r.get(), IntegerArgumentType.getInteger(c, "amount"));
        c.getSource().sendSuccess(() -> Component.literal(g.get().name() + " now has " + now + " " + r.get().id()), true);
        return 1;
    }

    private static int simulate(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        Optional<SimGroup> g = nearest(c);
        if (g.isEmpty()) return 0;
        int days = IntegerArgumentType.getInteger(c, "days");
        GroupRegistry reg = GroupRegistry.get(c.getSource().getServer());
        long today = GroupRegistry.today(c.getSource().getServer());
        reg.update(g.get().id(), s -> s.withLastDay(today - days));
        Simulation.Report r = reg.catchUp(g.get().id(), today, new Random());
        String after = reg.find(g.get().id()).map(GroupCommands::describe).orElse(g.get().name() + " died out");
        c.getSource().sendSuccess(() -> Component.literal("Simulated " + r.days() + " days (skipped " + r.skipped() + "): +"
                + r.hatched() + " hatched, -" + r.lost() + " lost, " + r.tierUps() + " tier ups. " + after), true);
        return 1;
    }

    private static Optional<SimGroup> nearest(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        List<SimGroup> near = GroupRegistry.get(p.server).near(GroupSim.dimension(p.level()), p.getBlockX(), p.getBlockZ(), 512);
        if (near.isEmpty()) c.getSource().sendFailure(Component.literal("No group within 512 blocks"));
        return near.stream().findFirst();
    }

    static String describe(SimGroup g) {
        return g.name() + " (" + Simulation.TIER_NAMES[g.tier()] + (g.rival() ? ", rival" : "") + "): " + g.population()
                + " members at " + g.x() + " " + g.y() + " " + g.z() + ", food " + g.stock().amount(Resource.FOOD)
                + ", materials " + g.stock().amount(Resource.MATERIALS);
    }
}
