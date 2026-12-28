package dev.primordia.neoforge.hud;

import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.RosterRules;
import dev.primordia.core.skill.Boon;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.civ.war.PartyGoods;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.PartyHudPayload;
import dev.primordia.neoforge.skill.PartySkills;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Server side of the party in the corner of the screen: once a second, its numbers by the Party screen's own rules, sent when they change. */
public final class PartyHud {
    private PartyHud() {}

    private static final ServerScoped<Map<UUID, PartyHudPayload>> last = ServerScoped.perPlayer(() -> new ConcurrentHashMap<>()); // memory-only: the last one sent

    public static void register() {
        WorldClock.everyPlayer(20, PartyHud::sync);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> last.get().remove(e.getEntity().getUUID()));
    }

    private static void sync(ServerPlayer p) {
        PartyHudPayload now = build(p);
        if (!now.equals(last.get().getOrDefault(p.getUUID(), PartyHudPayload.NONE)) && Net.send(p, now)) last.get().put(p.getUUID(), now);
    }

    public static PartyHudPayload build(ServerPlayer p) {
        Optional<Party> led = Armies.of(p);
        if (led.isEmpty() || led.get().roster().isEmpty()) return PartyHudPayload.NONE;
        Party x = led.get();
        int most = Armies.most(p, x.town());
        int morale = RosterRules.morale(RosterRules.reasons(x.roster(), most, x.hungry(), x.spirit(), (int) PartySkills.gift(p.server, x, Boon.MORALE)));
        return new PartyHudPayload(x.roster().size(), x.roster().fit(Garrisons.day(p.server, x.town())), most, RosterRules.days(PartyGoods.food(p.server, x), x.mouths()), morale, Armies.with(p).isPresent());
    }
}
