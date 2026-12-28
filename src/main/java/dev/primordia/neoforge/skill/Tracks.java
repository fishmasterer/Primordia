package dev.primordia.neoforge.skill;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.PartyRules;
import dev.primordia.core.skill.Boon;
import dev.primordia.core.skill.ScoutRules.Fact;
import dev.primordia.core.skill.ScoutRules;
import dev.primordia.core.skill.Skill;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.LordArmies;
import dev.primordia.neoforge.civ.war.LordSieges;
import dev.primordia.neoforge.civ.war.Roamers;
import dev.primordia.neoforge.civ.war.WorldSight;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.TracksPayload;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * What a party on the road sees and what its scout reads from the ground (docs/scouting.md, {@link ScoutRules}). Lords, robbers and caravans leave
 * tracks; players' parties never do. A track is found by a player, and only they see it, on the ground and on the Atlas.
 */
public final class Tracks {
    private Tracks() {}

    /** One hour's stretch of a party's way. {@code yaw} is where it went, as an entity turns. */
    private record Track(UUID id, Roamer who, int size, String dim, double x, double z, float yaw, double pace, long made, long until) {}

    /** What a player read from one: the track's own marks, and what they made of it. */
    private record Read(Track track, int colour, String name, String line) {}

    private static final class Road {
        final Map<UUID, Track> tracks = new LinkedHashMap<>();
        /** Where each party was an hour ago. */
        final Map<UUID, double[]> were = new HashMap<>();
        final Map<UUID, Map<UUID, Read>> read = new HashMap<>();
        /** The robbers whose hideout a player has spotted. */
        final Map<UUID, Set<UUID>> hideouts = new HashMap<>();
        /** Where each player was an hour ago. */
        final Map<UUID, double[]> walked = new HashMap<>();
    }

    private static final ServerScoped<Road> ROAD = ServerScoped.of(Road::new); // memory-only: tracks last half an hour, and a restart is a rain

    static void register() {
        WorldClock.every(ScoutRules.HOUR, Tracks::hour);
        WorldClock.every(ScoutRules.LOOK, server -> {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) look(p);
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) send(p); });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) send(p); });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> ROAD.get().walked.remove(e.getEntity().getUUID()));
    }

    // ---- sight ------------------------------------------------------------------------------------------------------

    /** How far a player's party looks now. */
    public static double sight(ServerPlayer p) {
        return ScoutRules.sight(PartySkills.best(p, Skill.SCOUTING), WorldClock.isNight(p.server), PartySkills.gift(p, Boon.SIGHT));
    }

    /** How far a party looks now, whoever leads it. */
    public static double sight(MinecraftServer server, Party party) {
        return ScoutRules.sight(PartySkills.best(server, party, Skill.SCOUTING), WorldClock.isNight(server), PartySkills.gift(server, party, Boon.SIGHT));
    }

    /** Whether so many at a place are seen from {@code far} off with this sight. */
    public static boolean shows(ServerLevel level, double x, double z, int size, double sight, double far) {
        return far <= ScoutRules.shows(sight, size, false) && (far <= ScoutRules.shows(sight, size, true) || !woods(level, x, z));
    }

    /** What grows there: only asked where the land is loaded, for making it would take longer than anybody looks. */
    private static Optional<Holder<Biome>> land(ServerLevel level, double x, double z) {
        BlockPos at = BlockPos.containing(x, level.getSeaLevel(), z);
        return level.isLoaded(at) ? Optional.of(level.getBiome(at)) : Optional.empty();
    }

    private static boolean woods(ServerLevel level, double x, double z) {
        return land(level, x, z).filter(b -> b.is(Tags.Biomes.IS_FOREST) || b.is(Tags.Biomes.IS_JUNGLE) || b.is(Tags.Biomes.IS_TAIGA)).isPresent();
    }

    // ---- each hour --------------------------------------------------------------------------------------------------

    private static void hour(MinecraftServer server) {
        Road road = ROAD.get();
        long now = WorldClock.now(server);
        RandomSource luck = server.overworld().getRandom();
        Map<UUID, double[]> are = new HashMap<>();
        for (Roamer r : Roamers.all(server)) {
            if (r.inside(now)) continue;
            double[] was = road.were.get(r.id());
            are.put(r.id(), new double[]{r.x(), r.z()});
            double go = was == null ? 0 : Math.hypot(r.x() - was[0], r.z() - was[1]);
            if (go >= 8 && !together(server, r) && luck.nextDouble() >= ScoutRules.leavesNone(Roamers.number(server, r))) leave(server, road, r, was, go, now, luck.nextDouble());
        }
        road.were.clear();
        road.were.putAll(are);
        road.tracks.values().removeIf(t -> t.until <= now);
        for (var e : road.read.entrySet()) if (e.getValue().values().removeIf(x -> x.track.until <= now)) {
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p != null) send(p);
        }
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            travelled(road, p);
            hideouts(road, p, luck);
        }
    }

    /** Lords in an army or before a city leave none of their own. */
    private static boolean together(MinecraftServer server, Roamer r) {
        return r.lord() && (LordArmies.all(server).stream().anyMatch(a -> a.has(r.city())) || LordSieges.all(server).stream().anyMatch(c -> c.by().equals(r.city())));
    }

    private static void leave(MinecraftServer server, Road road, Roamer r, double[] was, double go, long now, double luck) {
        double x = (was[0] + r.x()) / 2, z = (was[1] + r.z()) / 2;
        int size = Roamers.number(server, r);
        boolean snow = RivalCities.level(server, r.dim()).flatMap(l -> land(l, x, z)).filter(b -> b.is(Tags.Biomes.IS_SNOWY)).isPresent();
        Track t = new Track(UUID.randomUUID(), r, size, r.dim(), x, z, (float) Math.toDegrees(Math.atan2(was[0] - r.x(), r.z() - was[1])), go * 20 / ScoutRules.HOUR, now, now + ScoutRules.lasts(size, luck, snow));
        road.tracks.put(t.id, t);
    }

    /** An hour on foot at the head of a party teaches. */
    private static void travelled(Road road, ServerPlayer p) {
        double[] was = road.walked.put(p.getUUID(), new double[]{p.getX(), p.getZ()});
        Party party = was == null ? null : Armies.with(p).orElse(null);
        double pace = party == null ? 0 : Math.hypot(p.getX() - was[0], p.getZ() - was[1]) * 20 / ScoutRules.HOUR;
        if (pace <= 0 || pace > 4 * PartyRules.WALK) return; // nobody marches as fast as a portal
        boolean rough = land(p.serverLevel(), p.getX(), p.getZ()).filter(b -> b.is(Tags.Biomes.IS_FOREST) || b.is(Tags.Biomes.IS_DESERT) || b.is(Tags.Biomes.IS_SNOWY)).isPresent();
        Learning.teach(p, Skill.SCOUTING, ScoutRules.travelled(pace, party.roster().size(), rough), false);
    }

    private static void hideouts(Road road, ServerPlayer p, RandomSource luck) {
        if (!scouts(p)) return;
        double sight = sight(p);
        String dim = dim(p);
        for (Roamer r : Roamers.all(p.server)) {
            if (r.lord() || r.caravan() || !r.dim().equals(dim)) continue;
            Set<UUID> known = road.hideouts.computeIfAbsent(p.getUUID(), k -> new HashSet<>());
            if (known.contains(r.id()) || luck.nextDouble() >= ScoutRules.hideout(sight, Math.hypot(r.hx() - p.getX(), r.hz() - p.getZ()))) continue;
            known.add(r.id());
            Learning.teach(p, Skill.SCOUTING, ScoutRules.HIDEOUT, false);
            Notify.event(p, "town", "skill.hideout", Roamers.who(p.server, r));
        }
    }

    // ---- finding tracks ---------------------------------------------------------------------------------------------

    /** Whether a player reads the ground at all: on their feet, with the skill open. */
    private static boolean scouts(ServerPlayer p) {
        return p.isAlive() && !p.isSpectator() && !Stages.isSpawnling(p) && Learning.open(p, Skill.SCOUTING);
    }

    private static void look(ServerPlayer p) {
        Road road = ROAD.get();
        if (road.tracks.isEmpty() || !scouts(p)) return;
        double scouting = PartySkills.best(p, Skill.SCOUTING), further = PartySkills.gift(p, Boon.TRACKS);
        if (scouting <= 0) return;
        long now = WorldClock.now(p.server);
        boolean night = WorldClock.isNight(p.server);
        String dim = dim(p);
        Map<UUID, Read> read = road.read.computeIfAbsent(p.getUUID(), k -> new LinkedHashMap<>());
        Read last = null;
        for (Track t : road.tracks.values()) {
            if (!t.dim.equals(dim) || t.until <= now || read.containsKey(t.id)) continue;
            double far = Math.hypot(t.x - p.getX(), t.z - p.getZ());
            if (!ScoutRules.finds(scouting, further, now - t.made, far, t.size, night)) continue;
            last = read(p, t, scouting, now);
            read.put(t.id, last);
            Learning.teach(p, Skill.SCOUTING, ScoutRules.found(now - t.made, t.size, whose(p, t.who)), false);
        }
        if (last == null) return;
        Notify.bar(p, Notify.Tone.NOTE, "skill.track.found", last.line.isEmpty() ? last.name : last.line);
        send(p);
    }

    private static boolean enemy(ServerPlayer p, Roamer r) {
        if (!r.lord() && !r.caravan()) return true;
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        return t != null && RivalCityData.get(p.server).get(r.city()).filter(c -> RivalCities.relation(p.server, c, t) <= RivalCityRules.HOSTILE).isPresent();
    }

    private static double whose(ServerPlayer p, Roamer r) {
        if (!enemy(p, r)) return 1;
        return r.lord() ? ScoutRules.LORD : r.caravan() ? ScoutRules.CARAVAN : ScoutRules.ROBBERS;
    }

    /** What somebody makes of a track: as much as their skill tells. */
    private static Read read(ServerPlayer p, Track t, double scouting, long now) {
        MinecraftServer server = p.server;
        Roamer r = t.who;
        Optional<RivalCity> home = RivalCityData.get(server).get(r.city());
        List<String> says = new ArrayList<>();
        for (Fact f : Fact.values()) {
            if (!ScoutRules.tells(scouting, f)) break;
            says.add(switch (f) {
                case SIZE -> number("size", scouting, t.size, t.id);
                case AGE -> number("age", scouting, (int) ((now - t.made) / ScoutRules.HOUR), t.id);
                case SPEED -> word(t.pace < 0.8 * PartyRules.WALK ? "slow" : t.pace > 1.1 * PartyRules.WALK ? "fast" : "steady");
                case SKILL -> word("tier", r.roster().stacks().stream().mapToInt(s -> s.rank().tier()).max().orElse(1));
                case KIND -> word(r.lord() ? "lord" : r.caravan() ? "caravan" : "robbers");
                case FOOD -> r.lord() ? word("food", r.food()) : "";
                case LADEN -> word(r.caravan() || r.loot().isPresent() ? "laden" : "light");
                case ENEMY -> word(enemy(p, r) ? "enemy" : "no_enemy");
                case PEOPLE -> home.map(c -> word("people", Civilizations.label(server, c))).orElse("");
                case NAME -> Roamers.who(server, r).getString() + ".";
            });
        }
        says.removeIf(String::isEmpty);
        boolean told = ScoutRules.tells(scouting, Fact.ENEMY);
        return new Read(t, !told ? 0x5A4632 : enemy(p, r) ? 0x7A2A1E : 0x3E5A32, word("name"), String.join(" ", says));
    }

    private static String word(String key, Object... with) {
        return Notify.text("skill.track." + key, with).getString();
    }

    private static String number(String key, double scouting, int n, UUID seed) {
        int[] a = ScoutRules.about(scouting, n, seed.getLeastSignificantBits());
        return word(key, a[0] == a[1] ? String.valueOf(n) : a[0] + "\u2013" + a[1]);
    }

    // ---- showing them -----------------------------------------------------------------------------------------------

    private static String dim(ServerPlayer p) {
        return p.level().dimension().location().toString();
    }

    private static void send(ServerPlayer p) {
        String dim = dim(p);
        Net.send(p, new TracksPayload(ROAD.get().read.getOrDefault(p.getUUID(), Map.of()).values().stream().filter(x -> x.track.dim.equals(dim))
                .map(x -> new TracksPayload.Print(x.track.x, x.track.z, x.track.yaw, x.track.size, x.colour, x.line)).toList()));
    }

    /** What a player found, for their Atlas: tracks, and the hideouts of robbers who still use them. */
    public static List<WorldSight.Seen> found(ServerPlayer p, String dim) {
        Road road = ROAD.get();
        List<WorldSight.Seen> out = new ArrayList<>();
        for (Read x : road.read.getOrDefault(p.getUUID(), Map.of()).values()) if (x.track.dim.equals(dim)) {
            double yaw = Math.toRadians(x.track.yaw);
            out.add(new WorldSight.Seen(WorldSight.Kind.TRACKS, x.name, x.colour, (int) x.track.x, (int) x.track.z, (int) (x.track.x - 100 * Math.sin(yaw)), (int) (x.track.z + 100 * Math.cos(yaw)), 0, x.line));
        }
        Set<UUID> known = road.hideouts.getOrDefault(p.getUUID(), Set.of());
        for (Roamer r : Roamers.all(p.server)) if (known.contains(r.id()) && r.dim().equals(dim))
            out.add(new WorldSight.Seen(WorldSight.Kind.HIDEOUT, word("hideout"), 0x4A4038, (int) r.hx(), (int) r.hz(), (int) r.hx(), (int) r.hz(), 0, Roamers.who(p.server, r).getString()));
        return out;
    }

    // ---- for tests --------------------------------------------------------------------------------------------------

    public static void forTestsHour(MinecraftServer server) { hour(server); }

    public static void forTestsLook(ServerPlayer p) { look(p); }

    /** A track made here so long ago by somebody. */
    public static void forTestsTrack(MinecraftServer server, Roamer r, double x, double z, long ago) {
        long now = WorldClock.now(server);
        Track t = new Track(UUID.randomUUID(), r, Roamers.number(server, r), r.dim(), x, z, 0, PartyRules.WALK, now - ago, now - ago + ScoutRules.LONGEST);
        ROAD.get().tracks.put(t.id, t);
    }

    public static void forTestsForget() {
        Road road = ROAD.get();
        road.tracks.clear();
        road.were.clear();
        road.read.clear();
        road.hideouts.clear();
    }
}
