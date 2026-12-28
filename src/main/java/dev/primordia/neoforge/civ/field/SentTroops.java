package dev.primordia.neoforge.civ.field;

import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.civ.war.UnseenFight;
import dev.primordia.core.civ.war.WoundTuning;
import dev.primordia.neoforge.civ.hero.Captains;
import dev.primordia.neoforge.civ.war.Armies.Outcome;
import dev.primordia.neoforge.civ.war.Captured;
import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * A player's troops fight without them (docs/battlefields.md, "Sending your troops"): settled at once as any fight nobody sees ({@link UnseenFight}),
 * with the player's side beginning it, and written down on both sides as a fought one is.
 */
public final class SentTroops {
    private SentTroops() {}

    /** What the button says of how it would go. */
    public static Component hint(ServerPlayer p, FieldForce own, FieldForce foes) {
        double wins = UnseenFight.chance(strength(p.server, own), strength(p.server, foes));
        return Notify.text("civ.meeting.act.send.hint." + (wins >= 1 ? "sure" : wins >= 0.5 ? "likely" : wins > 0 ? "unlikely" : "hopeless"));
    }

    /** They go and fight. Returns whether they won. */
    public static boolean fight(ServerPlayer p, FieldForce own, FieldForce foes) {
        return fight(p, own, foes, p.serverLevel().getRandom().nextDouble());
    }

    private static boolean fight(ServerPlayer p, FieldForce own, FieldForce foes, double luck) {
        MinecraftServer server = p.server;
        UnseenFight f = UnseenFight.of(strength(server, own), strength(server, foes), own.count(), foes.count(), luck);
        // What they learn goes by who set out, so before anybody falls.
        if (own.ledger() instanceof FieldLedger.Own) {
            double all = parties(own).stream().mapToDouble(a -> Captains.unseen(server, a)).sum();
            for (Party a : parties(own)) Captains.lesson(server, a, foes.count(), all <= 0 ? 0 : Captains.unseen(server, a) / all);
        }
        Random r = new Random(server.overworld().getRandom().nextLong());
        fall(server, own, f.own(), r);
        Fallen theirs = fall(server, foes, f.foes(), r);
        Notify.event(p, "town", f.won() ? "civ.meeting.sent_won" : "civ.meeting.sent_lost", f.own(), f.foes());
        if (f.won()) AfterBattle.won(server, own, theirs.knocked, theirs.all);
        own.fought(server, f.won() ? Outcome.WON : Outcome.LOST, foes);
        foes.fought(server, f.won() ? Outcome.LOST : Outcome.WON, own);
        return f.won();
    }

    /** The other side gives itself up without a blow: all of them are down and unhurt, and the winners take what a won fight gives. */
    public static void yielded(ServerPlayer p, FieldForce own, FieldForce foes) {
        MinecraftServer server = p.server;
        Map<FieldForce.Unit, Integer> all = new LinkedHashMap<>();
        for (FieldForce.Unit u : foes.units()) {
            for (int i = 0; i < u.count(); i++) foes.fell(server, u, false);
            all.merge(u, u.count(), Integer::sum);
        }
        List<Captured.Down> down = down(foes, all);
        AfterBattle.won(server, own, down, down);
        own.fought(server, Outcome.WON, foes);
        foes.fought(server, Outcome.LOST, own);
    }

    /** The parties a player's side is made of: their own, and those of the captains who go along. */
    public static List<Party> parties(FieldForce own) {
        if (!(own.ledger() instanceof FieldLedger.Own o)) return List.of();
        List<Party> out = new ArrayList<>(List.of(o.party()));
        out.addAll(o.more());
        return out;
    }

    /** What a side is worth where nobody sees it: a player's by all that counts for a captain's party, anybody else's by their troops and bodies. */
    public static double strength(MinecraftServer server, FieldForce f) {
        if (f.ledger() instanceof FieldLedger.Own) return parties(f).stream().mapToDouble(a -> Captains.unseen(server, a) * part(f, a, Garrisons.day(server, a.town()))).sum();
        return f.strength() * Meetings.worth(f.body());
    }

    /** How much of a party's strength goes to this fight, 0 to 1: only a few of it may (a hideout). */
    private static double part(FieldForce f, Party a, long day) {
        double all = 0, there = 0;
        for (Squad s : a.roster().stacks()) {
            double worth = SquadRules.strength(s, day);
            int go = f.units().stream().filter(u -> s.id().equals(u.squad())).mapToInt(FieldForce.Unit::count).sum();
            all += worth;
            if (go > 0) there += worth * Math.min(1, go / (double) Math.max(1, s.fit(day)));
        }
        return all <= 0 ? 0 : there / all;
    }

    /** Those of a side who fell, and of them the knocked out. */
    public record Fallen(Collection<Captured.Down> all, Collection<Captured.Down> knocked) {}

    /** So many of a side fall, chosen by chance: some of them dead, the others hurt. Written down at once. */
    public static Fallen fall(MinecraftServer server, FieldForce side, int n, Random r) {
        List<FieldForce.Unit> each = new ArrayList<>();
        for (FieldForce.Unit u : side.units()) each.addAll(Collections.nCopies(u.count(), u));
        Collections.shuffle(each, r);
        WoundTuning wounds = WoundTuning.now();
        boolean healer = side.healer(server);
        Map<FieldForce.Unit, Integer> all = new LinkedHashMap<>(), knocked = new LinkedHashMap<>();
        for (FieldForce.Unit u : each.subList(0, Math.min(n, each.size()))) {
            boolean dead = r.nextDouble() < wounds.diesUnseen(u.troop().tier(), healer);
            side.fell(server, u, dead);
            all.merge(u, 1, Integer::sum);
            if (!dead) knocked.merge(u, 1, Integer::sum);
        }
        return new Fallen(down(side, all), down(side, knocked));
    }

    private static List<Captured.Down> down(FieldForce side, Map<FieldForce.Unit, Integer> n) {
        return n.entrySet().stream().map(e -> new Captured.Down(side, e.getKey(), e.getValue())).toList();
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static boolean forTestsFight(ServerPlayer p, FieldForce own, FieldForce foes, double luck) {
        return fight(p, own, foes, luck);
    }

    public static double forTestsStrength(MinecraftServer server, FieldForce f) {
        return strength(server, f);
    }
}
