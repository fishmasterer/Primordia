package dev.primordia.neoforge.debug;

import dev.primordia.core.crown.Crown;
import dev.primordia.core.progress.StageGoals.Style;
import dev.primordia.core.tribe.ApexMove;
import dev.primordia.neoforge.apexmove.ApexPowers;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.network.ApexMovesPayload;
import dev.primordia.neoforge.progress.Crowns;
import dev.primordia.neoforge.stage.CreatureProgress.Goals;
import dev.primordia.neoforge.stage.CreatureProgress.Goals.Hunts;
import dev.primordia.neoforge.stage.CreatureProgress.Goals.Move;
import dev.primordia.neoforge.stage.CreatureProgress.Goals.NetherLair;
import dev.primordia.neoforge.voyage.SpaceTests;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The Test menu's crown and apex moves: what the apexes would give, without a fight. They keep the game's own rule that an apex is either
 * befriended or defeated, so its second move takes the place of its first.
 */
final class ApexTests {
    private ApexTests() {}

    static final String FRIEND = "friend", BEATEN = "beaten", NONE = "none", OFF = "off";
    /** The kinds of crown by what they are asked for with: every apex befriended, every one defeated, or half and half. */
    private static final Map<String, Style> KINGS = Map.of(FRIEND, Style.KINDRED, BEATEN, Style.HUNTER, "both", Style.ADAPTIVE);

    static List<String> moveWords() {
        List<String> out = new ArrayList<>(List.of(FRIEND, BEATEN, NONE));
        for (ApexMove m : ApexMove.values()) out.add(m.id());
        return out;
    }

    static List<String> kingWords() { return List.of(FRIEND, BEATEN, "both", OFF); }

    /** Every move of one kind, none, or one by its name: again takes that one away. */
    static String moves(ServerPlayer p, String what) {
        switch (what) {
            case FRIEND, BEATEN -> {
                Set<ApexMove> all = new HashSet<>();
                for (ApexMove m : ApexMove.values()) if (m.helpful == what.equals(FRIEND)) all.add(m);
                deal(p, all, null);
                return "Yours now: every move an apex teaches when " + (what.equals(FRIEND) ? "befriended" : "defeated") + ", rested" + later(p);
            }
            case NONE -> {
                deal(p, Set.of(), null);
                return "You have no apex moves now";
            }
            default -> {}
        }
        for (ApexMove m : ApexMove.values()) if (m.id().equals(what)) {
            Set<ApexMove> all = new HashSet<>(ApexPowers.earned(p));
            String name = ApexPowers.name(m).getString();
            if (all.remove(m)) {
                deal(p, all, null);
                return name + " is taken away";
            }
            ApexMove other = ApexMove.of(m.land, !m.helpful);
            boolean instead = all.remove(other);
            all.add(m);
            deal(p, all, m);
            return name + " is yours and ready" + (instead ? ", instead of " + ApexPowers.name(other).getString() + " from the same apex" : "") + later(p);
        }
        return SpaceTests.NO + "use one of " + String.join(", ", moveWords());
    }

    /** What they still need before the moves work. */
    private static String later(ServerPlayer p) { return ApexPowers.unlocked(p) ? "" : ". To use it, be King of creatures or found a tribe"; }

    /** Writes down that the apexes of these moves, and no others, were dealt with that way. */
    private static void deal(ServerPlayer p, Set<ApexMove> moves, ApexMove ready) {
        ApexPowers.stop(p); // before its move may be gone
        var d = Evolution.get(p);
        Goals g = d.goals();
        Hunts had = g.hunts(), h = new Hunts(Set.of(), had.land());
        NetherLair n = g.nether(), nether = new NetherLair(n.has(), n.x(), n.z(), false, false);
        for (ApexMove m : moves) {
            if (m.land.equals(ApexMovesPayload.NETHER)) nether = new NetherLair(n.has(), n.x(), n.z(), true, m.helpful);
            else h = h.withDealt(m.land, m.helpful);
        }
        Set<String> clawed = new HashSet<>(had.clawed());
        clawed.retainAll(h.defeated());
        String next = ready != null ? ready.land : had.move().ready();
        h = new Hunts(h.dealt(), h.land(), h.befriended(), h.defeated(), had.crown(), had.bare(), clawed, new Move(next, 0, ApexPowers.unlocked(p)));
        boolean any = !h.dealt().isEmpty();
        // With none left the first apex is to be dealt with again, or the land of an old map would be counted as done.
        Evolution.set(p, d.withGoals(new Goals(g.style(), any, g.alphaSpecies(), g.hasLair(), g.lairX(), g.lairZ(), g.apexCalmed(), nether, g.seenParts(), h)));
        Crowns.send(p);
    }

    /** The crown with what it takes: the lands still open are dealt with that way, and those already dealt with stay as they are. */
    static String king(ServerPlayer p, String what) {
        if (what.equals(OFF)) {
            if (!Crowns.isKing(p)) return SpaceTests.NO + "you are not King of creatures";
            Crowns.testCrown(p, Style.NONE);
            return "You are King of creatures no longer. Your apex moves stay";
        }
        Style kind = KINGS.get(what);
        if (kind == null) return SpaceTests.NO + "use one of " + String.join(", ", kingWords());
        Set<ApexMove> all = new HashSet<>(ApexPowers.earned(p));
        boolean friend = !what.equals(BEATEN);
        for (Crown.Land l : Crown.Land.values()) {
            if (all.stream().noneMatch(m -> m.land.equals(l.name()))) all.add(ApexMove.of(l.name(), friend));
            if (what.equals("both")) friend = !friend;
        }
        deal(p, all, null);
        Crowns.testCrown(p, kind);
        return "You are King of creatures, with a move from every land's apex";
    }

    // ---- on the menu ----------------------------------------------------------------------------------------------

    /** Whether the button for this crown is lit. */
    static boolean wears(ServerPlayer p, String what) { return KINGS.get(what).name().equals(Evolution.get(p).goals().hunts().crown()); }

    /** NETHER to Nether. */
    static String land(ApexMove m) { return m.land.charAt(0) + m.land.substring(1).toLowerCase(Locale.ROOT); }
}
