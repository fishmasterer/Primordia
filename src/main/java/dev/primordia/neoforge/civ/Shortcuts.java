package dev.primordia.neoforge.civ;

import dev.primordia.neoforge.civ.hero.HeroDesk;
import dev.primordia.neoforge.civ.rival.Atlas;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.network.HeroActionPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.ShortcutPayload;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.level.ServerPlayer;

import java.util.Optional;

/** What the buttons under the inventory open, wherever the player is. Away from the Hall the town's sheet is only to read. */
public final class Shortcuts {
    private Shortcuts() {}

    public static void open(ServerPlayer p, ShortcutPayload.To to) {
        switch (to) {
            case ATLAS -> Atlas.open(p);
            case TOWN -> RivalCities.townOf(p.server, p.getUUID()).ifPresentOrElse(t -> Net.send(p, new TownSheets.Show(Optional.empty(), TownSheets.view(p, t))),
                    () -> Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.found_first"));
            case HEROES -> HeroDesk.cards(p).stream().findFirst().ifPresentOrElse(h -> HeroDesk.act(p, new HeroActionPayload(HeroActionPayload.Action.ASK, h.id(), "")),
                    () -> Notify.bar(p, Notify.Tone.NOTE, "civ.heroes.none"));
        }
    }
}
