package dev.primordia.neoforge.civ;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownDress;
import dev.primordia.core.civ.TownForms;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Your town's palette: one of six looks and a colour, picked when its Hall founds it and changed there later for some of
 * the town's money. A change puts the wall and its banners in the new palette at once; the citizens then rebuild the
 * standing buildings in it, two at a time ({@link TownRefits}), and the Hall and streets a few blocks at a time.
 */
public final class TownLooks {
    private TownLooks() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(TownLooks::commands);
    }

    /** The palette a town has now. */
    public static TownDress.Choice now(MinecraftServer server, Town t) {
        TownSavedData data = TownSavedData.get(server);
        CityKit.Look look = data.look(t.id());
        String colour = data.colour(t.id());
        return new TownDress.Choice(look, colour == null ? look.defaultColour : colour);
    }

    /** The palette a new town starts in: nothing stands yet, so there is nothing to pay or rebuild. */
    static void start(MinecraftServer server, Town t, TownDress.Choice c) {
        TownSavedData data = TownSavedData.get(server);
        data.setLook(t.id(), c.look());
        data.setDress(t.id(), own(c), false);
    }

    /** A choice's colour as saved: "" when it is the look's own. */
    private static String own(TownDress.Choice c) {
        return c.colour().equals(c.look().defaultColour) ? "" : c.colour();
    }

    /** The leader changes the town's palette for its price in money; returns whether it changed. */
    public static boolean choose(ServerPlayer p, TownDress.Choice to) {
        Optional<Town> led = Roles.townFor(p, TownRoles.Act.LEAD);
        if (led.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.looks.leader");
            return false;
        }
        Town t = led.get();
        TownSavedData data = TownSavedData.get(p.server);
        TownDress.Choice was = now(p.server, t);
        if (was.equals(to)) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.looks.same");
            return false;
        }
        int cost = was.cost(to);
        if (!TownStores.spend(p, t.id(), 0, cost, dev.primordia.core.money.MoneyRules.TOWN_LOOK)) {
            Notify.bar(p, Notify.Tone.DANGER, "civ.looks.short", dev.primordia.neoforge.money.Money.text(cost),
                    dev.primordia.neoforge.money.Money.text(dev.primordia.neoforge.money.Money.reach(p, t.id())));
            return false;
        }
        data.setLook(t.id(), to.look());
        data.setDress(t.id(), own(to), true);
        TownWallLayer.redress(p.server, t, was.look());
        Notify.chatAll(p.server, RivalCities.members(p.server, t), Notify.Tone.NEWS, "civ.looks.chosen", t.name(), to.look().displayName,
                colourName(to.colour()));
        return true;
    }

    /** A colour as players read it: "light blue". */
    public static String colourName(String colour) {
        return colour.replace('_', ' ');
    }

    static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("town").then(Commands.literal("look")
                .executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
                    if (t.isEmpty()) { Notify.bar(p, Notify.Tone.NOTE, "civ.looks.no_town"); return 0; }
                    TownDress.Choice now = now(p.server, t.get());
                    Notify.chat(p, Notify.Tone.NOTE, "civ.looks.status", now.look().displayName, colourName(now.colour()));
                    return 1;
                })
                .then(Commands.argument("look", StringArgumentType.word())
                        .suggests((c, b) -> {
                            for (CityKit.Look l : CityKit.Look.values()) b.suggest(l.name().toLowerCase(Locale.ROOT));
                            return b.buildFuture();
                        })
                        .executes(c -> command(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "look"), null))
                        .then(Commands.argument("colour", StringArgumentType.word())
                                .suggests((c, b) -> {
                                    TownForms.COLOURS.forEach(b::suggest);
                                    return b.buildFuture();
                                })
                                .executes(c -> command(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "look"),
                                        StringArgumentType.getString(c, "colour")))))));
    }

    private static int command(ServerPlayer p, String look, String colour) {
        Optional<TownDress.Choice> to = TownForms.lookNamed(look).flatMap(l -> TownDress.Choice.read(l.name() + ":" + (colour == null ? l.defaultColour : colour)));
        if (to.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.looks.unknown");
            return 0;
        }
        return choose(p, to.get()) ? 1 : 0;
    }
}
