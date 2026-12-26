package dev.primordia.neoforge.tribe;

import dev.primordia.core.companion.OrderWheel;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.TownPeoplePayload;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What a player near their town is told about its people: the size of each crew for the order wheel, and which
 * befriended creatures close by wear a name tag. Families who moved in by themselves wear none, so the tags stay few.
 */
public final class TownPeople {
    private TownPeople() {}

    /** Friends this close wear their tags, the nearest first and at most so many. */
    static final int TAG_RANGE = 24, MOST_TAGS = 12;

    private static final ServerScoped<Map<UUID, TownPeoplePayload>> LAST = ServerScoped.of(HashMap::new); // memory-only: the last one sent

    public static void register() {
        WorldClock.everyPlayer(20, TownPeople::sync);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> LAST.get().remove(e.getEntity().getUUID())); // a new client knows nothing yet
    }

    private static void sync(ServerPlayer p) {
        TownPeoplePayload now = build(p);
        if (now.equals(LAST.get().get(p.getUUID()))) return;
        LAST.get().put(p.getUUID(), now);
        if (p.connection.hasChannel(now)) PacketDistributor.sendToPlayer(p, now);
    }

    public static TownPeoplePayload build(ServerPlayer p) {
        Optional<Tribe> t = Tribes.ledBy(p).or(() -> TribeHud.nearestLivedIn(p))
                .filter(x -> x.totem().dim().equals(p.level().dimension().location().toString()))
                .filter(x -> TownSavedData.get(p.server).get(x.id()).isPresent());
        if (t.isEmpty()) return TownPeoplePayload.NONE;
        Map<String, Integer> crews = new HashMap<>();
        List<CreatureEntity> near = new ArrayList<>();
        for (TribeMember m : t.get().members()) {
            for (OrderWheel.Crew c : OrderWheel.CREWS) if (c.has(m.role(), !m.kin())) crews.merge(c.id(), 1, Integer::sum);
            if (!m.kin() && p.serverLevel().getEntity(m.id()) instanceof CreatureEntity c && c.isAlive() && c.distanceToSqr(p) <= TAG_RANGE * TAG_RANGE) near.add(c);
        }
        Map<dev.primordia.core.civ.war.Troop.Group, Integer> troops = new java.util.EnumMap<>(dev.primordia.core.civ.war.Troop.Group.class);
        for (var s : dev.primordia.neoforge.civ.war.Garrisons.of(p.server, t.get().id()).squads())
            if (!s.members().isEmpty()) s.squad().troop().ifPresent(x -> troops.merge(x.role().group(), s.members().size(), Integer::sum));
        troops.entrySet().stream().sorted(Map.Entry.<dev.primordia.core.civ.war.Troop.Group, Integer>comparingByValue().reversed()).limit(OrderWheel.MOST_TROOPS)
                .forEach(e -> crews.put(OrderWheel.troops(e.getKey()).id(), e.getValue()));
        near.sort(Comparator.comparingDouble(c -> c.distanceToSqr(p)));
        return new TownPeoplePayload(crews, near.stream().limit(MOST_TAGS).sorted(Comparator.comparingInt(CreatureEntity::getId))
                .map(c -> new TownPeoplePayload.Tag(c.getId(), TribeRoles.roleOf(t.get(), c.getUUID()))).toList());
    }
}
