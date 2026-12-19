package dev.primordia.neoforge.civ;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownForms;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Your town's look (city-design spec decision 4): it starts in timber, in its biome's wood, and its leader may swap in
 * a trait's stone, plaster and roofs once the town holds a city of that trait. New buildings take the look; the
 * citizens rebuild the wall in it, a few columns at a time. Buildings already standing keep theirs.
 */
public final class TownLooks {
    private TownLooks() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(TownLooks::commands);
    }

    /** The traits of the cities a town holds. */
    public static Set<RivalTrait> held(MinecraftServer server, Town t) {
        Set<RivalTrait> out = new HashSet<>();
        for (RivalCity c : RivalCityData.get(server).all())
            if (RivalActs.holder(server, c.id()).filter(h -> h.id().equals(t.id())).isPresent()) out.add(c.founded()); // the look it stands in, whatever its ways now
        return out;
    }

    /** The leader picks a look the town has open; returns whether it changed. */
    public static boolean choose(ServerPlayer p, CityKit.Look look) {
        Optional<Town> t = Roles.townFor(p, TownRoles.Act.LEAD);
        if (t.isEmpty()) return false;
        List<CityKit.Look> open = TownForms.looksOpen(held(p.server, t.get()));
        if (!open.contains(look)) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.looks.locked", look.displayName, look.displayName);
            return false;
        }
        TownSavedData.get(p.server).setLook(t.get().id(), look);
        Notify.chatAll(p.server, dev.primordia.neoforge.civ.rival.RivalCities.members(p.server, t.get()), Notify.Tone.NEWS,
                "civ.looks.chosen", t.get().name(), look.displayName);
        return true;
    }

    static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("town").then(Commands.literal("look")
                .executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    Optional<Town> t = dev.primordia.neoforge.civ.rival.RivalCities.townOf(p.server, p.getUUID());
                    if (t.isEmpty()) { Notify.bar(p, Notify.Tone.NOTE, "civ.looks.no_town"); return 0; }
                    String open = TownForms.looksOpen(held(p.server, t.get())).stream().map(l -> l.name().toLowerCase(Locale.ROOT)).collect(Collectors.joining(", "));
                    Notify.chat(p, Notify.Tone.NOTE, "civ.looks.status", TownSavedData.get(p.server).look(t.get().id()).displayName, open);
                    return 1;
                })
                .then(Commands.argument("look", StringArgumentType.word())
                        .suggests((c, b) -> {
                            for (CityKit.Look l : CityKit.Look.values()) b.suggest(l.name().toLowerCase(Locale.ROOT));
                            return b.buildFuture();
                        })
                        .executes(c -> {
                            ServerPlayer p = c.getSource().getPlayerOrException();
                            String name = StringArgumentType.getString(c, "look").toUpperCase(Locale.ROOT);
                            for (CityKit.Look l : CityKit.Look.values()) if (l.name().equals(name)) return choose(p, l) ? 1 : 0;
                            Notify.bar(p, Notify.Tone.NOTE, "civ.looks.unknown");
                            return 0;
                        }))));
    }
}
