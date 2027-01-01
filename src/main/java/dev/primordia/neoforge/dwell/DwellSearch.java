package dev.primordia.neoforge.dwell;

import dev.primordia.core.civ.HomeShape;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.primordia.core.civ.rival.DryLand;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.dwell.DwellSites;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.text.Coords;
import dev.primordia.neoforge.civ.rival.RivalCities;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.RandomState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Looks for places a water or an underground people could build, by the world's noise ({@link DwellSites}); no ground is
 * loaded. A world's first two such tribes are placed by it ({@link dev.primordia.neoforge.tribe.LowTribes}); {@code /primordia sites} shows what is found.
 */
public final class DwellSearch {
    private DwellSearch() {}

    /** Underground places keep this far above the world's floor: over the lava of the deepest caves. */
    static final int OVER_FLOOR = 20;

    public static void register() {
        NeoForge.EVENT_BUS.addListener(DwellSearch::commands);
    }

    /** The rock of a world as its noise makes it. */
    public static DwellSites.Rock rock(RandomState random) {
        var density = random.router().finalDensity();
        return (x, y, z) -> density.compute(new DensityFunction.SinglePointContext(x, y, z)) > 0;
    }

    /** The floor a place of a dwelling would have round {@code x, z}; empty if it doesn't fit, or for land and air, which aren't judged here. */
    public static OptionalInt floor(ServerLevel level, Dwelling dwelling, DwellSites.Need need, int x, int z) {
        return switch (dwelling) {
            case WATER -> DwellSites.seabed(RivalCities.land(level), x, z, need);
            case UNDERGROUND -> level.dimensionType().hasCeiling() ? OptionalInt.empty()
                    : DwellSites.inRock(RivalCities.land(level), rock(level.getChunkSource().randomState()), x, z, level.getMinBuildHeight() + OVER_FLOOR, need);
            case LAND, AIR -> OptionalInt.empty();
        };
    }

    /** The nearest place found round {@code x, z}, on the seabed or in the rock. It may be claimed or built on: the caller asks. */
    public static Optional<BlockPos> nearest(ServerLevel level, Dwelling dwelling, DwellSites.Need need, int x, int z) {
        return DryLand.search(x, z, List.of(), (sx, sz) -> floor(level, dwelling, need, sx, sz).isPresent())
                .map(at -> new BlockPos(at[0], floor(level, dwelling, need, at[0], at[1]).orElseThrow(), at[1]));
    }

    private static void commands(RegisterCommandsEvent e) {
        var sites = Commands.literal("sites");
        for (Dwelling d : List.of(Dwelling.WATER, Dwelling.UNDERGROUND)) sites.then(Commands.literal(d.id()).executes(c -> show(c, d)).then(Commands.literal("build_city").executes(c -> city(c, d))).then(Commands.literal("grow_gate").executes(c -> gate(c, d))));
        for (HomeShape s : HomeShape.values()) sites.then(Commands.literal(s.name().toLowerCase(java.util.Locale.ROOT)).executes(c -> home(c, s)));
        e.getDispatcher().register(Commands.literal("primordia").requires(s -> s.hasPermission(2)).then(sites));
    }

    private static int show(CommandContext<CommandSourceStack> c, Dwelling d) throws CommandSyntaxException {
        var p = c.getSource().getPlayerOrException();
        int found = say(c, d, "camp", DwellSites.Need.CAMP, p.blockPosition());
        return found + say(c, d, "city", DwellSites.Need.city(RivalCityLayout.maxFootprint()), p.blockPosition());
    }

    /** Builds the world's city of this home whole, and puts whoever asks at its way down. */
    private static int city(CommandContext<CommandSourceStack> c, Dwelling d) {
        ServerLevel level = c.getSource().getLevel();
        var city = dev.primordia.neoforge.civ.rival.LowCities.buildNow(level, d, BlockPos.containing(c.getSource().getPosition()));
        BlockPos at = city.map(x -> dev.primordia.neoforge.civ.rival.LowCities.landing(level, x)).orElse(null);
        if (at != null && c.getSource().getPlayer() != null) c.getSource().getPlayer().teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 180, 0);
        c.getSource().sendSuccess(() -> Component.literal(city.map(x -> x.name() + ": " + Coords.of(x.x(), x.y(), x.z()) + ", its way down at " + Coords.of(at.getX(), at.getY(), at.getZ())).orElse("no place in reach")), false);
        return at == null ? 0 : 1;
    }

    /** Sends as many crates through the gate of this home's city as it needs to grow. */
    private static int gate(CommandContext<CommandSourceStack> c, Dwelling d) {
        var server = c.getSource().getServer();
        var city = dev.primordia.neoforge.civ.rival.LowCities.of(server, d);
        city.ifPresent(x -> dev.primordia.neoforge.civ.rival.Doors.passNow(server, x, dev.primordia.neoforge.civ.rival.Doors.stage(server, x.id()).next().crates - dev.primordia.neoforge.civ.rival.Doors.crates(server, x.id()), 0));
        c.getSource().sendSuccess(() -> Component.literal(city.map(x -> x.name() + ": " + dev.primordia.neoforge.civ.rival.Doors.crates(server, x.id()) + " crates through its gate").orElse("no such city yet")), false);
        return city.isPresent() ? 1 : 0;
    }

    /** Gives the nearest city of the land this kind of home market, and puts whoever asks before it. */
    private static int home(CommandContext<CommandSourceStack> c, HomeShape shape) {
        ServerLevel level = c.getSource().getLevel();
        var city = dev.primordia.neoforge.civ.rival.HomeMarkets.buildNow(level, shape, BlockPos.containing(c.getSource().getPosition()));
        var home = city.flatMap(x -> dev.primordia.neoforge.civ.rival.HomeMarkets.of(level.getServer(), x));
        home.ifPresent(h -> {
            if (c.getSource().getPlayer() != null) c.getSource().getPlayer().teleportTo(level, h.at().getX() + 0.5, h.at().getY() + 1, h.at().getZ() + shape.yard + 1.5, 180, 0);
        });
        c.getSource().sendSuccess(() -> Component.literal(home.map(h -> city.get().name() + "'s " + shape.title + ": " + Coords.of(h.at().getX(), h.at().getY(), h.at().getZ())).orElse("no city here, or no even ground round it")), false);
        return home.isPresent() ? 1 : 0;
    }

    private static int say(CommandContext<CommandSourceStack> c, Dwelling d, String what, DwellSites.Need need, BlockPos from) {
        var at = nearest(c.getSource().getLevel(), d, need, from.getX(), from.getZ());
        c.getSource().sendSuccess(() -> Component.literal(d.id() + " " + what + ": " + at.map(b -> Coords.of(b.getX(), b.getY(), b.getZ())
                + ", " + (int) Math.sqrt(b.distToCenterSqr(from.getX(), b.getY(), from.getZ())) + " blocks away").orElse("no place in reach")), false);
        return at.isPresent() ? 1 : 0;
    }
}
