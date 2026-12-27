package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.war.CaptiveRules;
import dev.primordia.core.civ.war.Captives;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.neoforge.civ.field.FieldForce;
import dev.primordia.neoforge.civ.field.FieldLedger;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

/**
 * Foes who are taken alive (docs/captives.md): after a won fight by the party that won it, after a raid by the town that beat it off.
 * Those of a rival city are missing there as the dead are. The rules are {@link CaptiveRules}.
 */
public final class Captured {
    private Captured() {}

    /** So many of a unit who lie knocked out as a fight ends, and whose they are. */
    public record Down(FieldForce force, FieldForce.Unit unit, int n) {}

    /** A fight is won: half of the other side's knocked out go along with the party that won it, as far as it can guard them. Returns those who were taken. */
    public static Captives won(MinecraftServer server, FieldForce won, Collection<Down> foes) {
        if (!(won.ledger() instanceof FieldLedger.Own own)) return Captives.NONE;
        Party p = Armies.get(server, own.party().id()).orElse(null);
        List<Down> down = foes.stream().filter(d -> d.n() > 0 && d.unit().squad() != null && d.force().ledger() != null).toList();
        if (p == null || down.isEmpty()) return Captives.NONE;
        int room = Math.max(0, CaptiveRules.party(p.roster().size()) - p.captives().size());
        List<Integer> take = CaptiveRules.taken(down.stream().map(Down::n).toList(), down.stream().map(d -> d.unit().troop().tier()).toList(), room, luck(server));
        Captives got = Captives.NONE;
        for (int i = 0; i < take.size(); i++) {
            if (take.get(i) == 0) continue;
            Optional<Squad> s = down.get(i).force().ledger().captured(server, down.get(i).unit().squad(), take.get(i));
            if (s.isPresent()) got = got.with(s.get());
        }
        ServerPlayer leader = server.getPlayerList().getPlayer(p.leader().id());
        if (!got.isEmpty()) Armies.hold(server, p.id(), got);
        if (leader == null) return got;
        if (!got.isEmpty()) Notify.event(leader, "town", "civ.captives.taken", got.size());
        else if (room == 0) Notify.event(leader, "town", "civ.captives.no_guards");
        return got;
    }

    /** A raid is beaten off: half of those who fell go to the town's Jail, as far as it has room. */
    static void raid(MinecraftServer server, Town t, UUID city, List<Squad> fell) {
        int got = jailed(server, t, city, fell);
        if (got > 0) Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.captives.raid", t.name(), got);
    }

    /** Half of these who fell go to a town's Jail, as far as it has room. Returns how many. */
    static int jailed(MinecraftServer server, Town t, UUID city, List<Squad> fell) {
        int room = Math.max(0, Garrisons.jail(server, t.id()) - Garrisons.of(server, t.id()).jail().size());
        List<Integer> take = CaptiveRules.taken(fell.stream().map(Squad::size).toList(), fell.stream().map(s -> s.rank().tier()).toList(), room, luck(server));
        Captives got = Captives.NONE;
        for (int i = 0; i < take.size(); i++) if (take.get(i) > 0) got = RivalArmies.captured(server, city, fell.get(i).id(), take.get(i)).map(got::with).orElse(got);
        if (got.isEmpty()) return 0;
        Captives more = got;
        Garrisons.jail(server, t.id(), j -> j.with(more));
        return got.size();
    }

    /** A dawn for some captives: those there are too few to guard get away, and some of the others offer to serve. */
    static Captives dawn(MinecraftServer server, Captives was, int most, Collection<UUID> tell) {
        if (was.isEmpty()) return was;
        Captives left = was.atMost(most), now = left.dawn(luck(server));
        List<UUID> who = new ArrayList<>(tell);
        if (left.size() < was.size()) Notify.eventAll(server, who, "town", "civ.captives.fled", was.size() - left.size());
        int more = now.willing().size() - left.willing().size();
        if (more > 0) Notify.eventAll(server, who, "town", "civ.captives.willing", more);
        return now;
    }

    private static Random luck(MinecraftServer server) {
        return new Random(server.overworld().getRandom().nextLong());
    }
}
