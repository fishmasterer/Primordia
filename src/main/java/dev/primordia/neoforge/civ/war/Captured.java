package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.war.CaptiveRules;
import dev.primordia.core.civ.war.Captives;
import dev.primordia.core.civ.war.LootRules;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.civ.field.FieldForce;
import dev.primordia.neoforge.civ.field.FieldLedger;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Foes who are taken alive (docs/captives.md): after a won fight by the party that won it, after a raid by the town that beat it off.
 * Those of a rival city are missing there as the dead are. The rules are {@link CaptiveRules}.
 */
public final class Captured {
    private Captured() {}

    /** So many of a unit who lie knocked out as a fight ends, and whose they are. */
    public record Down(FieldForce force, FieldForce.Unit unit, int n) {}

    /**
     * Those a won fight leaves in the hands of the party that won it.
     *
     * @param who  the stacks they are of, with how many were caught of each, and {@code like} one of each as a captive
     * @param room how many of them the party can guard, and {@code held} how many of each it holds now
     */
    public record Caught(UUID party, List<Down> who, List<Squad> like, int room, List<Integer> held) {
        public static final Caught NONE = new Caught(new UUID(0, 0), List.of(), List.of(), 0, List.of());

        public boolean isEmpty() {
            return who.isEmpty();
        }
    }

    /** A fight is won: all of the other side's knocked out are caught, and the best of them go along as far as the party can guard them. */
    public static Caught won(MinecraftServer server, FieldForce won, Collection<Down> foes) {
        if (!(won.ledger() instanceof FieldLedger.Own own)) return Caught.NONE;
        Party p = Armies.get(server, own.party().id()).orElse(null);
        List<Down> down = foes.stream().filter(d -> d.n() > 0 && d.unit().squad() != null && d.force().ledger() != null).toList();
        if (p == null || down.isEmpty()) return Caught.NONE;
        List<Down> who = new ArrayList<>();
        List<Squad> like = new ArrayList<>();
        for (Down d : down) {
            Squad s = d.force().ledger().squad(d.unit().squad()).orElse(null);
            if (s == null) continue;
            who.add(d);
            like.add(CaptiveRules.captive(s));
        }
        int room = Math.max(0, CaptiveRules.party(p.roster().size()) - p.captives().size());
        Caught none = new Caught(p.id(), List.copyOf(who), List.copyOf(like), room, who.stream().map(d -> 0).toList());
        return choose(server, none, CaptiveRules.best(who.stream().map(Down::n).toList(), who.stream().map(d -> d.unit().troop().tier()).toList(), room));
    }

    /** Has the party hold so many of each stack that was caught, and lets go of the others. What can't be is left as it is. Returns who it holds now. */
    public static Caught choose(MinecraftServer server, Caught c, List<Integer> want) {
        if (want.size() != c.who.size() || want.stream().mapToInt(i -> i).sum() > c.room || Armies.get(server, c.party).isEmpty()) return c;
        List<Integer> held = new ArrayList<>(c.held);
        List<Squad> like = new ArrayList<>(c.like);
        for (int i = 0; i < want.size(); i++) if (want.get(i) < 0 || want.get(i) > c.who.get(i).n()) return c;
        for (int i = 0; i < want.size(); i++) if (want.get(i) < held.get(i)) {
            Armies.release(server, c.party, like.get(i), held.get(i) - want.get(i));
            held.set(i, want.get(i));
        }
        for (int i = 0; i < want.size(); i++) if (want.get(i) > held.get(i)) {
            Down d = c.who.get(i);
            Squad s = d.force().ledger().captured(server, d.unit().squad(), want.get(i) - held.get(i)).orElse(null);
            if (s == null || s.size() == 0) continue; // home again by now
            Armies.hold(server, c.party, Captives.NONE.with(s));
            held.set(i, held.get(i) + s.size());
            like.set(i, s);
        }
        return new Caught(c.party, c.who, List.copyOf(like), c.room, List.copyOf(held));
    }

    /**
     * Those a beaten side held are free, and so many of each stack go along with the party that freed them, as captives who have offered to
     * serve (they join as any such do). Never more than there are or than it has room for. Returns how many.
     */
    public static int serve(MinecraftServer server, UUID party, List<Squad> freed, List<Integer> want) {
        Party p = Armies.get(server, party).orElse(null);
        if (p == null || want.size() != freed.size()) return 0;
        int room = Math.max(0, CaptiveRules.party(p.roster().size()) - p.captives().size());
        List<Squad> come = new ArrayList<>();
        for (int i = 0; i < freed.size(); i++) {
            int n = Math.min(room, Math.max(0, Math.min(want.get(i), freed.get(i).size())));
            if (n > 0) come.add(CaptiveRules.captive(freed.get(i)).withSize(n));
            room -= n;
        }
        if (!come.isEmpty()) Armies.hold(server, party, new Captives(Roster.NONE, new Roster(come)));
        return come.stream().mapToInt(Squad::size).sum();
    }

    /** A raid is beaten off: those who fell and live go to the town's Jail, as far as it has room. */
    static void raid(MinecraftServer server, Town t, UUID city, List<Squad> fell) {
        int got = jailed(server, t, city, fell);
        if (got > 0) Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.captives.raid", t.name(), got);
    }

    /** These who fell and live go to a town's Jail, as far as it has room. Returns how many. */
    static int jailed(MinecraftServer server, Town t, UUID city, List<Squad> fell) {
        int room = Math.max(0, Garrisons.jail(server, t.id()) - Garrisons.of(server, t.id()).jail().size());
        List<Integer> take = CaptiveRules.best(fell.stream().map(Squad::size).toList(), fell.stream().map(s -> s.rank().tier()).toList(), room);
        Captives got = Captives.NONE;
        for (int i = 0; i < take.size(); i++) if (take.get(i) > 0) got = RivalArmies.captured(server, city, fell.get(i).id(), take.get(i)).map(got::with).orElse(got);
        if (got.isEmpty()) return 0;
        Captives more = got;
        Garrisons.jail(server, t.id(), j -> j.with(more));
        return got.size();
    }

    /** One who fell in a fight that nobody saw: whose, of which squad, and whether they are dead. */
    public record Lying(UUID city, Squad squad, boolean dead) {}

    /** The knocked out go along with a captain's party, as far as it can guard them. Returns how many. */
    public static int unseen(MinecraftServer server, UUID party, List<Lying> down) {
        Party p = Armies.get(server, party).orElse(null);
        if (p == null || down.isEmpty()) return 0;
        Map<UUID, List<Lying>> by = down.stream().collect(Collectors.groupingBy(l -> l.squad().id(), LinkedHashMap::new, Collectors.toList()));
        List<List<Lying>> squads = List.copyOf(by.values());
        int room = Math.max(0, CaptiveRules.party(p.roster().size()) - p.captives().size());
        List<Integer> take = CaptiveRules.best(squads.stream().map(List::size).toList(), squads.stream().map(l -> l.getFirst().squad().rank().tier()).toList(), room);
        Captives got = Captives.NONE;
        for (int i = 0; i < take.size(); i++) if (take.get(i) > 0) {
            Lying l = squads.get(i).getFirst();
            got = RivalArmies.captured(server, l.city(), l.squad().id(), take.get(i)).map(got::with).orElse(got);
        }
        if (!got.isEmpty()) Armies.hold(server, party, got);
        return got.size();
    }

    /** What is found on the fallen goes to a town's fund. Returns how much. */
    public static int loot(MinecraftServer server, UUID town, List<Lying> fallen) {
        Map<Integer, Integer> tiers = new HashMap<>();
        for (Lying l : fallen) tiers.merge(l.squad().rank().tier(), 1, Integer::sum);
        int money = CivTuning.money(LootRules.money(tiers));
        if (money > 0) Money.earnFund(server, town, money, MoneyRules.LOOT);
        return money;
    }

    /** A dawn for some captives: those there are too few to guard get away, and some of the others offer to serve. */
    static Captives dawn(MinecraftServer server, Captives was, int most, double more, Collection<UUID> tell) {
        if (was.isEmpty()) return was;
        Captives left = was.atMost(most), now = left.dawn(luck(server), more);
        List<UUID> who = new ArrayList<>(tell);
        if (left.size() < was.size()) Notify.eventAll(server, who, "town", "civ.captives.fled", was.size() - left.size());
        int won = now.willing().size() - left.willing().size();
        if (won > 0) Notify.eventAll(server, who, "town", "civ.captives.willing", won);
        return now;
    }

    private static Random luck(MinecraftServer server) {
        return new Random(server.overworld().getRandom().nextLong());
    }
}
