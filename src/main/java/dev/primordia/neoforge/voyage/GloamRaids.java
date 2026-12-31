package dev.primordia.neoforge.voyage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.progress.CreatureGoals;
import dev.primordia.core.voyage.Beats;
import dev.primordia.core.voyage.GloamRules;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.Threats;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * When the Gloam raid a town's colonies ({@link GloamRules}), and how often it has beaten them. From the goal of four stars on, while the town is
 * at war with them and hasn't lit the Kiln. A raid is called at one dawn and comes at the next; {@link ColonyThreats} is the fight.
 */
public final class GloamRaids {
    private GloamRaids() {}

    public static final String PAGE = "gloam_raids";
    private static final String MARK = "page:" + PAGE;

    /** A town's raids and patrols beaten, the day of the last, and the raid that is called: for which colony and day, or "" for none. */
    public record Log(int wins, long won, String colony, long day) {
        static final Log NONE = new Log(0, 0, "", 0);
        static final Codec<Log> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(Codec.INT, "Wins", 0).forGetter(Log::wins),
                WorldCodecs.field(Codec.LONG, "Won", 0L).forGetter(Log::won),
                WorldCodecs.field(Codec.STRING, "Colony", "").forGetter(Log::colony),
                WorldCodecs.field(Codec.LONG, "Day", 0L).forGetter(Log::day)
        ).apply(i, Log::new));

        boolean called() { return !colony.isEmpty(); }

        Log call(String colony, long day) { return new Log(wins, won, colony, day); }
    }

    /** World data {@code primordia_gloam_raids}, by town. */
    public static final class Data extends WorldStore<Map<UUID, Log>> {
        public static final String NAME = "primordia_gloam_raids";
        static final Codec<Map<UUID, Log>> CODEC = WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Log.CODEC), "Towns", Map.of()).codec();
        public static final Kind<Map<UUID, Log>, Data> KIND = WorldStore.kind(NAME, SaveFormats.GLOAM_RAIDS, CODEC, Map::of, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Map<UUID, Log> b) {
            super(KIND, b);
        }
    }

    private static Log log(MinecraftServer server, UUID town) {
        return Data.KIND.get(server).get().getOrDefault(town, Log.NONE);
    }

    private static void put(MinecraftServer server, UUID town, Log log) {
        if (!log.equals(log(server, town))) Data.KIND.get(server).update(m -> WorldCodecs.with(m, town, log));
    }

    // ---- when -------------------------------------------------------------------------------------------------------

    /** Whether they raid a town's colonies at all. */
    private static boolean raid(MinecraftServer server, UUID town) {
        var gloam = Empires.core().orElse(null);
        return gloam != null && SpaceGoals.beat(server, town).compareTo(Beats.Beat.EMPIRE) >= 0 && !PlanetLife.kilnLit(server, town)
                && Empires.relation(server, town, gloam.getKey()).stance() == Stance.WAR;
    }

    /** How many hops a colony is from their space, or 0 if they never come for it. */
    static int near(MinecraftServer server, Outpost o) {
        return raid(server, o.town()) ? hops(server, o) : 0;
    }

    private static int hops(MinecraftServer server, Outpost o) {
        var g = Galaxies.galaxy(server);
        return g.star(ColonyThreats.star(server, o.planet())).map(s -> GloamRules.hops(g, s)).orElse(0);
    }

    /**
     * A dawn at a colony, for the Gloam: a raid that was called comes, or the next one is called. Whether that is all that happens to the town
     * today, as a raid takes the place of an ordinary one.
     *
     * @param open the town's colonies that aren't left alone as new, by {@link Climates#landKey}
     */
    static boolean dawn(MinecraftServer server, Outpost o, long today, Map<String, Outpost> open) {
        UUID town = o.town();
        Log log = log(server, town);
        if (!log.called() && open.isEmpty() || !raid(server, town)) {
            if (log.called()) put(server, town, log.call("", 0)); // peace was made, or the Kiln lit
            return false;
        }
        String here = Climates.landKey(o);
        if (log.called() && !open.containsKey(log.colony())) put(server, town, log = log.call("", 0));
        if (log.called()) {
            if (!log.colony().equals(here) || today < log.day() || Threats.calm(today, ColonyThreats.lastTrouble(server, town))) return true;
            put(server, town, log.call("", 0));
            ColonyThreats.strike(server, o, Threats.Kind.GLOAM);
            return true;
        }
        if (ColonyThreats.lastThreat(server, town) == today) return false;
        Map<String, Integer> hops = new HashMap<>();
        open.forEach((key, x) -> hops.put(key, hops(server, x)));
        Optional<String> next = GloamRules.comes(server.overworld().getSeed(), town.toString(), today + 1, hops);
        if (next.filter(here::equals).isPresent()) call(server, o, today + 1);
        return next.isPresent();
    }

    private static void call(MinecraftServer server, Outpost o, long day) {
        put(server, o.town(), log(server, o.town()).call(Climates.landKey(o), day));
        List<UUID> members = Outposts.town(server, o).map(t -> RivalCities.members(server, t)).orElse(List.of());
        Notify.alertAll(server, members, "voyage.gloam_raid.called", ColonyGovernors.name(o), GloamRules.HOLDS, GloamRules.MANNED);
        for (UUID id : members) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null || Journals.get(p).hasLearned(MARK)) continue;
            Journals.update(p, j -> j.learn(MARK).withExtras(j.extras().markUnread(MARK)));
            Notify.Toast.of(PAGE).title("voyage.gloam_raid.guide").detail(Notify.text("voyage.gloam_raid.guide.1", ColonyGovernors.name(o))).icon(Outposts.OUTPOST.get()).send(p);
        }
    }

    /** The tracker's line while a raid is called and its page is still new. */
    static Optional<CreatureGoals.Goal> goal(ServerPlayer p) {
        if (!Journals.get(p).extras().isUnread(MARK) || Voyage.town(p).filter(t -> log(p.server, t.id()).called()).isEmpty()) return Optional.empty();
        return Optional.of(new CreatureGoals.Goal("The Gloam raid a colony tomorrow: have Defence " + GloamRules.HOLDS + " there, " + GloamRules.MANNED + " of it soldiers, or be there", 0, 1));
    }

    // ---- beating them -----------------------------------------------------------------------------------------------

    /** How many ships rise at a stop in their space for a town, which has fewer to meet once it has beaten them often enough. */
    static int rising(MinecraftServer server, UUID town, int ships) {
        return GloamRules.thinned(ships, log(server, town).wins());
    }

    /** A raid was beaten by somebody who came, or a patrol at a border star. One counts a day. */
    static void won(MinecraftServer server, UUID town) {
        Log log = log(server, town);
        long today = WorldClock.day(server);
        if (log.wins() >= GloamRules.WINS || log.wins() > 0 && log.won() == today) return;
        int n = log.wins() + 1;
        put(server, town, new Log(n, today, log.colony(), log.day()));
        dev.primordia.neoforge.civ.TownSavedData.get(server).get(town).ifPresent(t -> Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, n < GloamRules.WINS ? "voyage.gloam_raid.won" : "voyage.gloam_raid.thinned", n, GloamRules.WINS));
    }

    /** One of the ships of a patrol is beaten: with the last of those that came for a pilot, the patrol is. */
    static void patrol(ServerPlayer by, Voids.CorsairEntity down) {
        if (by.serverLevel().getEntitiesOfClass(Voids.CorsairEntity.class, down.getBoundingBox().inflate(160),
                c -> c != down && c.isAlive() && c.ofPatrol() && !c.adrift()).isEmpty()) Voyage.town(by).map(Town::id).ifPresent(t -> won(by.server, t));
    }

    /** The town is gone. */
    public static void forget(MinecraftServer server, UUID town) {
        if (Data.KIND.get(server).get().containsKey(town)) Data.KIND.get(server).update(m -> WorldCodecs.without(m, town));
    }

    // ---- for tests --------------------------------------------------------------------------------------------------

    public static void forTestsCall(MinecraftServer server, Outpost o, long day) { call(server, o, day); }

    public static Log forTestsLog(MinecraftServer server, UUID town) { return log(server, town); }

    public static int forTestsRising(MinecraftServer server, UUID town, int ships) { return rising(server, town, ships); }
}
