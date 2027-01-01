package dev.primordia.neoforge.skill;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.roam.Hideout;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.PartyRules;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.sense.Sense;
import dev.primordia.core.sense.Senses;
import dev.primordia.core.skill.Boon;
import dev.primordia.core.skill.ScoutRules;
import dev.primordia.core.skill.ScoutRules.Fact;
import dev.primordia.core.skill.ScoutRules.Ground;
import dev.primordia.core.skill.ScoutRules.Look;
import dev.primordia.core.skill.ScoutRules.Notice;
import dev.primordia.core.skill.Skill;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.civ.rival.CityPeople;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.Hideouts;
import dev.primordia.neoforge.civ.war.LordArmies;
import dev.primordia.neoforge.civ.war.LordSieges;
import dev.primordia.neoforge.civ.war.Roamers;
import dev.primordia.neoforge.civ.war.WorldSight;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.TracksPayload;
import dev.primordia.neoforge.species.SpeciesRegistry;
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
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What a party on the road sees and what its scout reads from the ground (docs/scouting.md, {@link ScoutRules}). Lords, robbers and caravans leave
 * tracks; players' parties never do. A track is found by a player, and only they see it, on the ground and on the Atlas.
 */
public final class Tracks {
    private Tracks() {}

    /** One hour's stretch of a party's way, or of somebody's who is lost and no party ({@code who} is null). {@code yaw} is where it went, as an entity turns. */
    private record Track(UUID id, @Nullable Roamer who, int size, String dim, double x, double z, float yaw, double pace, long made, long until) {}

    /** What a player read from one: what it is drawn as, prints or a scent, and what they made of it. */
    private record Read(Track track, int scent, int colour, String name, String line) {}

    private static final class Road {
        final Map<UUID, Track> tracks = new LinkedHashMap<>();
        /** Where each party was an hour ago. */
        final Map<UUID, double[]> were = new HashMap<>();
        final Map<UUID, Map<UUID, Read>> read = new HashMap<>();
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

    /** What a player's party notices others by now. */
    public static Look view(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        // Whoever flies, or stands on something that isn't the ground, sees further.
        double above = level.isLoaded(p.blockPosition()) ? p.getY() - level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getBlockX(), p.getBlockZ()) : 0;
        return Look.of(PartySkills.senses(p.server, p, Heroes.with(p)), PartySkills.best(p, Skill.SCOUTING), WorldClock.isNight(p.server), loud(level, p.getX(), p.getZ()),
                PartySkills.gift(p, Boon.SIGHT) + ScoutRules.height(above));
    }

    /** What a party notices others by now, whoever leads it. */
    public static Look view(MinecraftServer server, Party party) {
        return Look.of(PartySkills.senses(server, PartySkills.leader(server, party), Heroes.with(server, party)), PartySkills.best(server, party, Skill.SCOUTING), WorldClock.isNight(server),
                RivalCities.level(server, party.dim()).filter(l -> loud(l, party.x(), party.z())).isPresent(), PartySkills.gift(server, party, Boon.SIGHT));
    }

    /** What is known of so many at a place, {@code far} off. */
    public static Notice notices(ServerLevel level, double x, double z, int size, Look look, double far) {
        Notice open = ScoutRules.notices(look, size, false, far), hidden = ScoutRules.notices(look, size, true, far);
        return open != hidden && woods(level, x, z) ? hidden : open;
    }

    /** How far off a player at the head of a party is noticed, as a share of how far an ordinary body is. */
    public static double shown(ServerPlayer p) {
        return ScoutRules.shown(PartySkills.senses(p));
    }

    /** Whether rain falls there. Where the land isn't loaded, it does if it rains at all. */
    public static boolean rains(ServerLevel level, double x, double z) {
        if (!level.isRaining()) return false;
        BlockPos at = BlockPos.containing(x, level.getSeaLevel(), z);
        if (!level.isLoaded(at)) return true;
        BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, at);
        return level.getBiome(top).value().getPrecipitationAt(top) == Biome.Precipitation.RAIN;
    }

    /** Whether the weather drowns out what there is to hear. */
    private static boolean loud(ServerLevel level, double x, double z) {
        return level.isThundering() || rains(level, x, z);
    }

    /** What grows there: only asked where the land is loaded, for making it would take longer than anybody looks. */
    private static Optional<Holder<Biome>> land(ServerLevel level, double x, double z) {
        BlockPos at = BlockPos.containing(x, level.getSeaLevel(), z);
        return level.isLoaded(at) ? Optional.of(level.getBiome(at)) : Optional.empty();
    }

    private static boolean woods(ServerLevel level, double x, double z) {
        return land(level, x, z).filter(b -> b.is(Tags.Biomes.IS_FOREST) || b.is(Tags.Biomes.IS_JUNGLE) || b.is(Tags.Biomes.IS_TAIGA)).isPresent();
    }

    /** What ground a hideout lies on. Where the land isn't loaded it is taken for open. */
    private static Ground ground(ServerLevel level, double x, double z) {
        if (woods(level, x, z)) return Ground.WOODS;
        BlockPos at = BlockPos.containing(x, level.getSeaLevel(), z);
        boolean cave = level.isLoaded(at) && level.getBiome(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at)).is(Tags.Biomes.IS_CAVE);
        return cave || level.dimensionType().hasCeiling() ? Ground.UNDER : Ground.OPEN;
    }

    // ---- each hour --------------------------------------------------------------------------------------------------

    private static void hour(MinecraftServer server) {
        Road road = ROAD.get();
        long now = WorldClock.now(server);
        RandomSource luck = server.overworld().getRandom();
        Map<UUID, double[]> are = new HashMap<>();
        for (Roamer r : Roamers.all(server)) {
            if (r.inside(now) || r.cart()) continue;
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
            hideouts(p, luck);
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

    private static void hideouts(ServerPlayer p, RandomSource luck) {
        if (!scouts(p)) return;
        Look look = view(p);
        Senses senses = PartySkills.senses(p.server, p, Heroes.with(p));
        boolean night = WorldClock.isNight(p.server);
        String dim = dim(p);
        for (Hideout h : Hideouts.all(p.server)) {
            if (!h.dim().equals(dim) || h.known().contains(p.getUUID())
                    || luck.nextDouble() >= ScoutRules.hideout(ScoutRules.seeks(look, senses, ground(p.serverLevel(), h.x(), h.z()), night), h.from(p.getX(), p.getZ()))) continue;
            if (Hideouts.spot(p, h)) Learning.teach(p, Skill.SCOUTING, ScoutRules.HIDEOUT, false);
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
        Senses senses = PartySkills.senses(p.server, p, Heroes.with(p));
        String dim = dim(p);
        Map<UUID, Read> read = road.read.computeIfAbsent(p.getUUID(), k -> new LinkedHashMap<>());
        Read last = null;
        for (Track t : road.tracks.values()) {
            if (!t.dim.equals(dim) || t.until <= now || read.containsKey(t.id)) continue;
            double far = Math.hypot(t.x - p.getX(), t.z - p.getZ());
            Optional<Sense> by = ScoutRules.finds(senses, scouting, further, now - t.made, far, t.size, night, rains(p.serverLevel(), t.x, t.z));
            if (by.isEmpty()) continue;
            last = read(p, t, by.get(), senses, scouting, now);
            read.put(t.id, last);
            Learning.teach(p, Skill.SCOUTING, ScoutRules.found(now - t.made, t.size, whose(p, t.who)), false);
        }
        if (last == null) return;
        Notify.bar(p, Notify.Tone.NOTE, "skill.track.found", last.line.isEmpty() ? last.name : last.line);
        send(p);
    }

    private static boolean enemy(ServerPlayer p, Roamer r) {
        if (r.band()) return true;
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        return t != null && RivalCityData.get(p.server).get(r.city()).filter(c -> RivalCities.relation(p.server, c, t) <= RivalCityRules.HOSTILE).isPresent();
    }

    private static double whose(ServerPlayer p, Roamer r) {
        if (!enemy(p, r)) return 1;
        return r.lord() || r.guards() ? ScoutRules.LORD : r.caravan() ? ScoutRules.CARAVAN : ScoutRules.ROBBERS;
    }

    /** What somebody makes of a track they found by one of their senses: as much as their skill and all their senses tell. */
    private static Read read(ServerPlayer p, Track t, Sense by, Senses senses, double scouting, long now) {
        MinecraftServer server = p.server;
        Roamer r = t.who;
        Optional<RivalCity> home = RivalCityData.get(server).get(r.city());
        List<String> says = new ArrayList<>();
        for (Fact f : Fact.values()) {
            if (!ScoutRules.tells(senses, scouting, f)) continue;
            says.add(switch (f) {
                case SIZE -> number("size", scouting, t.size, t.id);
                case AGE -> number("age", scouting, (int) ((now - t.made) / ScoutRules.HOUR), t.id);
                case SPEED -> word(t.pace < 0.8 * PartyRules.WALK ? "slow" : t.pace > 1.1 * PartyRules.WALK ? "fast" : "steady");
                case SKILL -> word("tier", r.roster().stacks().stream().mapToInt(s -> s.rank().tier()).max().orElse(1));
                case KIND -> word(r.lord() ? "lord" : r.guards() ? "patrol" : r.caravan() ? "caravan" : "robbers");
                case FOOD -> r.lord() ? word("food", r.food()) : "";
                case LADEN -> word(r.caravan() || r.loot().isPresent() ? "laden" : "light");
                case ENEMY -> word(enemy(p, r) ? "enemy" : "no_enemy");
                case PEOPLE -> home.map(c -> word("people", Civilizations.label(server, c))).orElse("");
                case NAME -> Roamers.who(server, r).getString() + ".";
            });
        }
        says.removeIf(String::isEmpty);
        boolean told = ScoutRules.tells(senses, scouting, Fact.ENEMY), nose = by == Sense.NOSE;
        String line = says.isEmpty() ? "" : word(nose ? "by_scent" : "by_prints", String.join(" ", says));
        return new Read(t, nose ? scent(server, r) : TracksPayload.PRINTS, !told ? 0x5A4632 : enemy(p, r) ? 0x7A2A1E : 0x3E5A32, word(nose ? "scent" : "name"), line);
    }

    /** What a party smells of: what its people eat. */
    private static int scent(MinecraftServer server, Roamer r) {
        return scent(server, CityPeople.species(server, r));
    }

    private static int scent(MinecraftServer server, UUID species) {
        Diet d = SpeciesRegistry.get(server).find(species).map(s -> Diet.of(s.body(), PartDataLoader.INSTANCE)).orElse(Diet.OMNIVORE);
        return d == Diet.CARNIVORE ? TracksPayload.MEAT : d == Diet.OMNIVORE ? TracksPayload.BOTH : TracksPayload.PLANTS;
    }

    // ---- the scent of one who is lost (GapAsks) ---------------------------------------------------------------------

    /**
     * Somebody with a nose comes on a stretch of the scent of one who went this way alone. It is drawn, marked and forgotten as any other scent is.
     * False if they had it already.
     */
    public static boolean smell(ServerPlayer p, UUID id, double x, double z, float yaw, UUID species, String line) {
        Map<UUID, Read> read = ROAD.get().read.computeIfAbsent(p.getUUID(), k -> new LinkedHashMap<>());
        if (read.containsKey(id)) return false;
        long now = WorldClock.now(p.server);
        read.put(id, new Read(new Track(id, null, 1, dim(p), x, z, yaw, PartyRules.WALK, now, now + ScoutRules.LONGEST), scent(p.server, species), 0x3E5A32, word("scent"), line));
        send(p);
        return true;
    }

    /** These stretches lead nowhere any more. */
    public static void fade(MinecraftServer server, Collection<UUID> ids) {
        for (var e : ROAD.get().read.entrySet()) {
            ServerPlayer p = e.getValue().keySet().removeAll(ids) ? server.getPlayerList().getPlayer(e.getKey()) : null;
            if (p != null) send(p);
        }
    }

    private static String word(String key, Object... with) {
        return Notify.text("skill.track." + key, with).getString();
    }

    private static String number(String key, double scouting, int n, UUID seed) {
        return word(key, about(scouting, n, seed));
    }

    /** A number as somebody with so much skill makes it out, from and to. */
    public static String about(double scouting, int n, UUID seed) {
        int[] a = ScoutRules.about(scouting, n, seed.getLeastSignificantBits());
        return a[0] == a[1] ? String.valueOf(n) : a[0] + "\u2013" + a[1];
    }

    // ---- showing them -----------------------------------------------------------------------------------------------

    private static String dim(ServerPlayer p) {
        return p.level().dimension().location().toString();
    }

    private static void send(ServerPlayer p) {
        String dim = dim(p);
        Net.send(p, new TracksPayload(ROAD.get().read.getOrDefault(p.getUUID(), Map.of()).values().stream().filter(x -> x.track.dim.equals(dim))
                .map(x -> new TracksPayload.Print(x.track.x, x.track.z, x.track.yaw, x.track.size, x.colour, x.scent, x.line)).toList()));
    }

    /** What a player found, for their Atlas: tracks, and robbers' hideouts that still stand. */
    public static List<WorldSight.Seen> found(ServerPlayer p, String dim) {
        Road road = ROAD.get();
        List<WorldSight.Seen> out = new ArrayList<>();
        for (Read x : road.read.getOrDefault(p.getUUID(), Map.of()).values()) if (x.track.dim.equals(dim)) {
            double yaw = Math.toRadians(x.track.yaw);
            out.add(new WorldSight.Seen(WorldSight.Kind.TRACKS, x.name, x.colour, (int) x.track.x, (int) x.track.z, (int) (x.track.x - 100 * Math.sin(yaw)), (int) (x.track.z + 100 * Math.cos(yaw)), 0, x.line));
        }
        for (Hideout h : Hideouts.all(p.server)) if (h.known().contains(p.getUUID()) && h.dim().equals(dim))
            out.add(new WorldSight.Seen(WorldSight.Kind.HIDEOUT, word("hideout"), 0x4A4038, (int) h.x(), (int) h.z(), (int) h.x(), (int) h.z(), 0, Notify.text("civ.roam.band", h.name()).getString()));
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
    }
}
