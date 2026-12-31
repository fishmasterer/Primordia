package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.RelationRules;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.voyage.StarBars;
import dev.primordia.core.voyage.talk.Calls;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Winning a star by Influence ({@link StarBars}): a bar with each ally that fills by the days they are allies and the help
 * given, and wins one border star from each. And the price of it: an ally calls for help in its wars. Kept in
 * {@code EmpireRealms.Data.marks}: the bar in hundredths, the days since it last called, and how often it was told no.
 */
final class StarInfluence {
    private StarInfluence() {}

    private static String bar(UUID town, String empire) { return Talks.mark("influence", town, empire); }

    private static String since(UUID town, String empire) { return Talks.mark("aid_since", town, empire); }

    private static String snubs(UUID town, String empire) { return Talks.mark("aid_no", town, empire); }

    /**
     * Each alliance starts afresh: what is kept is of the one that began when {@code aid_era} says. Once an alliance has
     * ended and another was made, the bar, the calls and the refusals of the old one are forgotten.
     */
    private static void sameAlliance(MinecraftServer server, UUID town, String empire) {
        Relation r = Empires.relation(server, town, empire);
        if (r.stance() != Stance.ALLIED) return;
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        Long was = d.marks.put(Talks.mark("aid_era", town, empire), r.stanceSince());
        if (was != null && was == r.stanceSince()) return;
        if (was != null) for (String key : List.of(bar(town, empire), since(town, empire), snubs(town, empire))) d.marks.remove(key);
        d.setDirty();
    }

    /** When this world first counted Influence: an alliance's days before it count as they did, those after it dawn by dawn. */
    private static long began(MinecraftServer server) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        Long at = d.marks.get(BEGAN);
        if (at != null) return at;
        d.marks.put(BEGAN, WorldClock.now(server));
        d.setDirty();
        return WorldClock.now(server);
    }

    private static final String BEGAN = "influence_began";

    /** The bar with an empire, 0 to 100. An alliance from before there was a bar has its days so far. */
    static double value(MinecraftServer server, UUID town, String empire) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        if (gave(server, town, empire)) return StarBars.FULL;
        long began = began(server);
        sameAlliance(server, town, empire);
        Relation r = Empires.relation(server, town, empire);
        if (r.stance() != Stance.ALLIED) return 0;
        Long kept = d.marks.get(bar(town, empire));
        if (kept != null) return kept / 100.0;
        return r.stanceSince() > 0 ? StarBars.soFar((began - r.stanceSince()) / RelationRules.STANCE_COOLDOWN_TICKS, gifts(server, empire)) : 0;
    }

    /** Whether it has given its star already: one from each ally. */
    static boolean gave(MinecraftServer server, UUID town, String empire) {
        return EmpireRealms.Data.get(server).starGifts.contains(Empires.key(town, empire));
    }

    static double gifts(MinecraftServer server, String empire) {
        return EmpireMinds.means(server, empire).quirk().allyGifts;
    }

    static void put(MinecraftServer server, UUID town, String empire, double value) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        d.marks.put(bar(town, empire), Math.round(Math.min(StarBars.FULL, value) * 100));
        d.setDirty();
    }

    /** Help given to an ally fills its bar. Nothing for anyone else: Influence is shut until they are allies. */
    private static void help(MinecraftServer server, UUID town, String empire, double by) {
        if (Empires.relation(server, town, empire).stance() == Stance.ALLIED && !gave(server, town, empire)) put(server, town, empire, value(server, town, empire) + by);
    }

    // ---- dawn -------------------------------------------------------------------------------------------------

    /** A dawn for one ally of a town with someone on. */
    static void dawn(MinecraftServer server, UUID town, EmpireGen.Realm ally) {
        String id = ally.id();
        sameAlliance(server, town, id);
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        if (!gave(server, town, id)) {
            // The first dawn writes down the days so far; each after it adds its own.
            boolean counted = d.marks.containsKey(bar(town, id));
            put(server, town, id, value(server, town, id) + (counted ? StarBars.alliedDay(gifts(server, id)) : 0));
            if (value(server, town, id) >= StarBars.FULL) give(server, town, ally);
        }
        if (d.marks.merge(since(town, id), 1L, Long::sum) >= StarBars.CALL_DAYS) call(server, town, id);
        d.setDirty();
    }

    /** Stars an empire never gives away. */
    static final int KEEPS = 2;

    /** The bar is full: the ally gives its star nearest the town's, never its home nor its last two. */
    private static void give(MinecraftServer server, UUID town, EmpireGen.Realm ally) {
        if (EmpireLand.of(EmpireRealms.land(server), ally.id()).size() <= KEEPS) return;
        Galaxy g = Galaxies.galaxy(server);
        List<Integer> near = new ArrayList<>(List.of(g.home().address()));
        EmpireRealms.townStars(server).forEach((star, t) -> { if (t.equals(town)) near.add(star); });
        EmpireLand.border(g, EmpireRealms.land(server), ally, near).ifPresent(s -> {
            EmpireRealms.Data.get(server).starGifts.add(Empires.key(town, ally.id()));
            EmpireHails.gain(server, town, ally.id(), s, "given");
            Talks.callTown(server, town, ally.id(), Calls.Kind.GIFT, g.star(s).map(Star::name).orElse(""), 0);
        });
    }

    // ---- calls for help ---------------------------------------------------------------------------------------

    /** An ally at war asks the town to stand with it. One at peace waits until it is not. */
    private static void call(MinecraftServer server, UUID town, String ally) {
        Optional<String> foe = EmpireRealms.realms(server).keySet().stream().filter(o -> !o.equals(ally) && Empires.between(server, ally, o) == Stance.WAR).findFirst();
        if (foe.isEmpty()) return;
        asked(server, town, ally);
        Talks.callTown(server, town, ally, Calls.Kind.PLEA, foe.get(), 0);
    }

    /** It has just called, for this or for a war that broke out: the days are counted afresh. */
    static void asked(MinecraftServer server, UUID town, String ally) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        d.marks.put(since(town, ally), 0L);
        d.setDirty();
    }

    /** The town answered an ally's call. Said no to twice running, its ship goes home until the town does a mission for it. */
    static void answered(ServerPlayer p, UUID town, String ally, boolean yes) {
        MinecraftServer server = p.server;
        if (Empires.relation(server, town, ally).stance() != Stance.ALLIED) return;
        sameAlliance(server, town, ally);
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        d.setDirty();
        if (yes) {
            if (!snubbed(server, town, ally)) d.marks.remove(snubs(town, ally));
            help(server, town, ally, StarBars.STOOD_WITH);
            Homes.stood(server, town, ally);
            return;
        }
        if (d.marks.merge(snubs(town, ally), 1L, Long::sum) != StarBars.SNUBS) return;
        Town t = TownSavedData.get(server).get(town).orElse(null);
        if (t == null) return;
        for (UUID m : RivalCities.members(server, t)) {
            d.lent.remove(m + "|" + ally);
            ServerPlayer q = server.getPlayerList().getPlayer(m);
            if (q != null) EmpireShips.sendHome(q, ally);
        }
        Empires.tell(server, town, Notify.Tone.DANGER, "voyage.star.snubbed", StarWars.name(ally));
    }

    /** Whether an ally keeps its ships at home, having been told no twice running. */
    static boolean snubbed(MinecraftServer server, UUID town, String ally) {
        sameAlliance(server, town, ally);
        return EmpireRealms.Data.get(server).marks.getOrDefault(snubs(town, ally), 0L) >= StarBars.SNUBS;
    }

    /** A mission done for an empire: its bar, and what it held against the town. */
    static void mission(MinecraftServer server, UUID town, String empire) {
        help(server, town, empire, StarBars.MISSION);
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        boolean back = snubbed(server, town, empire);
        if (d.marks.remove(snubs(town, empire)) != null) d.setDirty();
        if (!back) return;
        // Each pilot is sent its ship afresh, as by a new ally.
        TownSavedData.get(server).get(town).ifPresent(t -> RivalCities.members(server, t).forEach(m -> d.sent.remove(m + "|" + empire)));
        Empires.tell(server, town, Notify.Tone.NEWS, "voyage.star.mended", StarWars.name(empire));
    }
}
