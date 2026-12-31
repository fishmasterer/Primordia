package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.influence.InfluenceRules;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.CityRace;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.vehicle.CrewOrders;
import dev.primordia.core.civ.vehicle.FleetTuning;
import dev.primordia.core.civ.vehicle.FrameStats;
import dev.primordia.core.civ.vehicle.PreachRules;
import dev.primordia.core.civ.vehicle.PreachSets;
import dev.primordia.core.lineage.LineageRules;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.act.GrandActs;
import dev.primordia.neoforge.civ.TownLooks;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.influence.Influence;
import dev.primordia.neoforge.civ.rival.Races;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Vehicles preaching at rival cities ({@link PreachRules}): a missionary vehicle, parked near a city with someone aboard to
 * work it, wins its citizens over to the town, and they come out to listen. Only rival cities hear it, never a player's town,
 * and only while a member of the preaching town is on. What a town has won is kept in its standing with the city. By itself a
 * vehicle does a third of what it could; a player aboard who plays for the crowd does the rest ({@link PreachSongs}).
 */
public final class Preaching {
    private Preaching() {}

    /** A town's vehicles preaching at a city, by when each was last heard, and how many of the citizens shown listen. */
    private static final class Sermon {
        final UUID town, city;
        final Map<VehicleEntity, Long> heard = new LinkedHashMap<>();
        double share = LEAST_CROWD;

        Sermon(UUID town, UUID city) {
            this.town = town;
            this.city = city;
        }
    }

    private static final ServerScoped<Map<String, Sermon>> sermons = ServerScoped.of(LinkedHashMap::new); // memory-only: who preaches where this second
    /** A vehicle not heard for this many ticks has stopped. */
    private static final int SILENT_AFTER = 45;
    /** The share of the citizens shown that comes out at once; the rest come as they are won over. */
    private static final double LEAST_CROWD = 0.4;
    /** Members of the town this near a preaching vehicle are told how it goes. */
    private static final double TOLD = 48;

    static boolean enabled() {
        return PrimordiaConfig.get(PrimordiaConfig.PREACHING);
    }

    // ---- a vehicle, each second -------------------------------------------------------------------------------

    /** Whether a vehicle could preach where it stands: made for it, parked, and with a member or a crew at work aboard. */
    static boolean ready(VehicleEntity v) {
        return v.getDeltaMovement().horizontalDistanceSqr() <= 0.0025 && works(v);
    }

    /** The same on the move. */
    static boolean works(VehicleEntity v) {
        if (v.town() == null || v.stats().voice() <= 0 || v.aloft() || v.knockedOut() || v.refitting()) return false;
        return v.crew().anyMatch(e -> e instanceof ServerPlayer p && !p.isSpectator() && Vehicles.mayUse(p, v))
                || (v.crewMode() == CrewOrders.Mode.WORK || v.trip() != null && v.trip().there) && v.crew().findAny().isPresent();
    }

    /** The nearest city whose people can hear a vehicle: one the town doesn't hold. A crew sent to one preaches at that one. */
    @Nullable
    static RivalCity inEarshot(ServerLevel level, VehicleEntity v) {
        int reach = FleetTuning.now().reach();
        RivalCity best = null;
        double least = Double.MAX_VALUE;
        for (RivalCity c : Vehicles.citiesNear(level, v.getX(), v.getZ(), reach, v.town())) {
            double edge = edge(v, c);
            if (edge <= reach && v.trip() != null && c.id().equals(v.trip().city)) return c;
            if (edge <= reach && edge < least) {
                best = c;
                least = edge;
            }
        }
        return best;
    }

    /** How far a vehicle is from a city's edge, in blocks. */
    private static double edge(VehicleEntity v, RivalCity c) {
        return c.beyond(v.getX(), v.getZ());
    }

    /** Whether a city can hear a vehicle that has been preaching at it. */
    static boolean hears(RivalCity c, VehicleEntity v) {
        return edge(v, c) <= FleetTuning.now().reach();
    }

    static void hear(ServerLevel level, VehicleEntity v) {
        if (!ready(v) || !enabled()) return;
        MinecraftServer server = level.getServer();
        RivalCity c = inEarshot(level, v);
        Town t = TownSavedData.get(server).get(v.town()).orElse(null);
        if (t == null || !anyoneOn(server, t)) return;
        if (c == null) {
            WellspringSermons.hear(level, v, t);
            return;
        }
        long now = level.getGameTime();
        String deaf = refusal(server, c, t);
        if (deaf != null) {
            if ((now / 20 + v.getId()) % 5 == 0) tell(level, t, List.of(v), Notify.Tone.HINT, deaf, c.name());
            return;
        }
        Sermon s = sermons.get().computeIfAbsent(key(t.id(), c.id()), k -> new Sermon(t.id(), c.id()));
        if (s.heard.put(v, now) == null && !PreachSongs.playing(t.id(), c.id()))
            aboard(v, Notify.Tone.HINT, "civ.preaching.set.how", Component.keybind("key.primordia.ship_power"), c.name());
        show(level, v, t, c, s, now);
    }

    /** Why a city won't listen to a town now, as a message key; null if it will. */
    @Nullable
    static String refusal(MinecraftServer server, RivalCity c, Town t) {
        if (!RivalCityData.get(server).atlas(t.id()).contains(c.id())) return "civ.preaching.off_atlas";
        if (Sieges.on(server, c.id()).isPresent()) return "civ.preaching.besieged";
        if (RivalCities.relation(server, c, t) <= RivalCityRules.HOSTILE) return "civ.preaching.hostile";
        long online = TownSavedData.get(server).onlineDays(t.id());
        return RivalCityData.get(server).existing(c.id(), t.id()).filter(s -> drivenOff(s, online)).isPresent() ? "civ.preaching.driven_off_today" : null;
    }

    private static boolean drivenOff(CityStanding s, long online) {
        return s.progress(PreachRules.ROUTE, PreachRules.DRIVEN) == (int) online + 1; // 0 is never
    }

    private static String key(UUID town, UUID city) {
        return town + "|" + city;
    }

    static boolean anyoneOn(MinecraftServer server, Town t) {
        for (UUID m : RivalCities.members(server, t)) if (server.getPlayerList().getPlayer(m) != null) return true;
        return false;
    }

    /** The music, and the crowd showing how it takes it: how many lean to the town, in its colour, and how many have had enough. */
    private static void show(ServerLevel level, VehicleEntity v, Town t, RivalCity c, Sermon s, long now) {
        MinecraftServer server = level.getServer();
        level.sendParticles(ParticleTypes.NOTE, v.getX(), v.getY() + 2, v.getZ(), 2, 0.6, 0.3, 0.6, 1);
        if ((now / 20 + v.getId()) % 4 == 0 && !PreachSongs.playing(t.id(), c.id())) {
            var sound = v.design().layout().modules().stream().anyMatch(p -> p.id().endsWith("horn")) ? PrimordiaSounds.TRIBE_HORN : v.stats().voice() > 1 ? PrimordiaSounds.FESTIVAL_BASS : PrimordiaSounds.TRIBE_DRUM;
            level.playSound(null, v.blockPosition(), sound.get(), SoundSource.NEUTRAL, 0.7f, 0.9f + level.random.nextFloat() * 0.2f);
        }
        List<CreatureEntity> near = listeners(server, c.id(), v);
        if (near.isEmpty()) return;
        CreatureEntity one = near.get(level.random.nextInt(near.size()));
        one.getLookControl().setLookAt(v);
        if (PreachRules.crowd(GrandActs.mood(server, c)) == PreachRules.Crowd.DANCING) hop(level, one);
        if (s.heard.keySet().iterator().next() != v) return; // the crowd shows its mind once a second, however many preach
        long online = TownSavedData.get(server).onlineDays(t.id());
        CityStanding at = RivalCityData.get(server).standing(c.id(), t.id(), online);
        // The same ones each time: those with the lowest numbers lean first, and those with the highest lose patience first.
        for (CreatureEntity e : near.subList(0, PreachSets.leaning(at.bar(Bar.SWAY), near.size())))
            level.sendParticles(colour(server, t), e.getX(), e.getY() + e.getBbHeight() + 0.35, e.getZ(), 3, 0.15, 0.05, 0.15, 0);
        for (CreatureEntity e : near.subList(near.size() - PreachSets.grumbling(PreachSets.temper(at, online), near.size()), near.size()))
            level.sendParticles(ParticleTypes.ANGRY_VILLAGER, e.getX(), e.getEyeY() + 0.4, e.getZ(), 1, 0.2, 0.1, 0.2, 0);
    }

    /** The citizens come to listen to a vehicle, by their number. */
    static List<CreatureEntity> listeners(MinecraftServer server, UUID city, VehicleEntity v) {
        List<CreatureEntity> out = new ArrayList<>();
        for (Entity e : RivalCityWorld.folk(server, city)) if (e instanceof CreatureEntity c && e.level() == v.level() && e.distanceToSqr(v) <= 12 * 12) out.add(c);
        out.sort(Comparator.comparingInt(RivalCityWorld::number));
        return out;
    }

    static void hop(ServerLevel level, CreatureEntity e) {
        if (e.onGround()) e.getJumpControl().jump();
        level.sendParticles(ParticleTypes.NOTE, e.getX(), e.getEyeY() + 0.5, e.getZ(), 1, 0.2, 0.1, 0.2, 1);
    }

    private static DustParticleOptions colour(MinecraftServer server, Town t) {
        return new DustParticleOptions(Vec3.fromRGB24(DyeColor.byName(TownLooks.now(server, t).colour(), DyeColor.WHITE).getTextureDiffuseColor()).toVector3f(), 1.2f);
    }

    /** Where a shown citizen of a city stands to listen; null if it doesn't. */
    @Nullable
    public static BlockPos called(ServerLevel level, UUID city, int index, int shown) {
        for (Sermon s : sermons.get().values()) {
            if (!s.city.equals(city) || index >= Math.ceil(shown * s.share)) continue;
            List<VehicleEntity> all = heard(level, s);
            if (!all.isEmpty()) return all.get(index % all.size()).blockPosition();
        }
        return null;
    }

    private static List<VehicleEntity> heard(ServerLevel level, Sermon s) {
        long now = level.getGameTime();
        s.heard.entrySet().removeIf(e -> now - e.getValue() > SILENT_AFTER || e.getKey().isRemoved() || e.getKey().level() != level || !ready(e.getKey()));
        return new ArrayList<>(s.heard.keySet());
    }

    // ---- the city, each tick of preaching ---------------------------------------------------------------------

    static void tick(MinecraftServer server) {
        if (server.overworld().getGameTime() % (FleetTuning.now().tickSeconds() * 20L) == 0) count(server);
    }

    /** One tick of preaching everywhere: citizens won over where a town preaches, and drifting back where it doesn't. */
    public static void count(MinecraftServer server) {
        if (!enabled()) return;
        WellspringSermons.count(server);
        RivalCityData data = RivalCityData.get(server);
        for (Town t : TownSavedData.get(server).all()) {
            if (!anyoneOn(server, t)) continue;
            for (UUID id : data.atlas(t.id())) {
                RivalCity c = data.get(id).orElse(null);
                if (c == null) continue;
                Sermon s = sermons.get().get(key(t.id(), c.id()));
                CityStanding at = data.existing(c.id(), t.id()).orElse(null);
                if (s == null && (at == null || at.holds() || at.progress(PreachRules.ROUTE, PreachRules.SWAYED) == 0 || dev.primordia.neoforge.civ.hero.Heroes.performs(server, t.id(), id))) continue; // a day of a hero's has the drift in it
                ServerLevel level = server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                        net.minecraft.resources.ResourceLocation.parse(c.dim())));
                List<VehicleEntity> preachers = s == null || level == null || at != null && at.holds() ? List.of() : heard(level, s);
                if (preachers.isEmpty()) sermons.get().remove(key(t.id(), c.id()));
                step(server, level, t, c, s, preachers);
            }
        }
    }

    private static void step(MinecraftServer server, @Nullable ServerLevel level, Town t, RivalCity c, @Nullable Sermon sermon, List<VehicleEntity> preachers) {
        RivalCityData data = RivalCityData.get(server);
        long online = TownSavedData.get(server).onlineDays(t.id());
        CityStanding s = data.standing(c.id(), t.id(), online);
        double mood = GrandActs.mood(server, c);
        var crowd = PreachRules.crowd(mood);
        if (!preachers.isEmpty() && !PreachSongs.playing(t.id(), c.id())) {
            // Left to itself an angry crowd loses patience, whoever is aboard.
            int was = PreachSets.temper(s, online), now = PreachSets.unattended(was, crowd == PreachRules.Crowd.ANGRY && !GrandActs.dark(server, c.id()), FleetTuning.now().tickSeconds());
            if (now != was) {
                s = PreachSets.withTemper(s, online, now);
                data.put(s);
            }
            if (now >= PreachSets.FULL) {
                driveOff(level, t, c, preachers);
                return;
            }
            int mark = PreachSets.passed(was, now);
            if (mark > 0) for (VehicleEntity v : preachers) aboard(v, Notify.Tone.DANGER, mark >= FleetTuning.now().sets().warns() ? "civ.preaching.temper_high" : "civ.preaching.temper_rises", c.name(), mark);
        }
        int swayed = swayed(server, t.id(), c, s);
        double strength = preachers.isEmpty() ? 0 : strength(server, t, preachers) * PreachRules.unattended(mood), ease = preachers.isEmpty() ? 1 : ease(server, t, c);
        int next = PreachRules.after(swayed, strength, ease, mood, room(server, t, c, s));
        boolean won = RivalCities.preached(server, c.id(), t.id(), next);
        if (preachers.isEmpty()) return;
        // Those who are happy as they are throw things. A vehicle that has had enough is out like any other.
        double hurts = PreachRules.damage(mood, FleetTuning.now().tickSeconds());
        if (hurts > 0) for (VehicleEntity v : preachers) v.hurt(v.damageSources().generic(), (float) (hurts * v.getMaxHealth()));
        if (won) {
            sermons.get().remove(key(t.id(), c.id()));
            return;
        }
        int bar = data.standing(c.id(), t.id(), online).bar(Bar.SWAY);
        sermon.share = LEAST_CROWD + (1 - LEAST_CROWD) * bar / 100;
        String how = next <= swayed && crowd != PreachRules.Crowd.PROUD ? "civ.preaching.no_further" : switch (crowd) {
            case ANGRY -> "civ.preaching.angry";
            case DANCING -> "civ.preaching.dancing";
            case INDIFFERENT -> "civ.preaching.listening";
            case PROUD -> "civ.preaching.proud";
        };
        tell(level, t, preachers, Notify.Tone.NEWS, how, c.name(), PreachRules.citizens(bar, c.people()), c.people());
    }

    /** What a town's vehicles at a city are good for together in a minute, with someone playing. */
    private static double strength(MinecraftServer server, Town t, List<VehicleEntity> preachers) {
        return PreachRules.strength(preachers.stream().map(v -> v.stats().voice()).toList(), Vehicles.fleet(server, t.id()).purposes().contains(FrameStats.Purpose.MISSIONARY));
    }

    private static double ease(MinecraftServer server, Town t, RivalCity c) {
        int renown = Influence.renown(server, t).total();
        double ease = PreachRules.ease(GrandActs.mood(server, c)) * InfluenceRules.outshine(100, Influence.outshone(server, t, c, renown)) / 100;
        return LineageRules.townMark(t.style()) == LineageRules.Mark.FRIENDLY ? ease * LineageRules.TOWN_MARK : ease;
    }

    /** Hundredths of a citizen the town's preachers have won there and nobody has won back since. */
    static int swayed(MinecraftServer server, UUID town, RivalCity c, CityStanding s) {
        return PreachRules.left(s.progress(PreachRules.ROUTE, PreachRules.SWAYED), RivalCityData.get(server).race(c.id()).at(Bar.SWAY, town), c.citizens());
    }

    private static int room(MinecraftServer server, Town t, RivalCity c, CityStanding s) {
        CityRace race = RivalCityData.get(server).race(c.id());
        int mine = race.at(Bar.SWAY, t.id()), rival = race.lead(Bar.SWAY).filter(l -> !l.who().equals(t.id())).map(CityRace.Lead::at).orElse(0);
        return PreachRules.room(mine, swayed(server, t.id(), c, s), RivalCities.influenceCap(server, c, t), c.citizens(), rival);
    }

    // ---- a hero who performs ({@link dev.primordia.neoforge.civ.hero.Envoys}) -------------------------------------------

    /** Why a hero of a town's wouldn't be heard at a city now, as a message key; null if they would. */
    @Nullable
    public static String deaf(MinecraftServer server, RivalCity c, Town t) { return enabled() ? refusal(server, c, t) : "civ.preaching.off_atlas"; }

    /**
     * By how many hundredths of a point a day of a hero who does {@code share} of what somebody playing on a stage vehicle would moves a city's
     * Influence bar, before what holds it back there.
     */
    public static int heroMoves(MinecraftServer server, RivalCity c, Town t, double share) {
        int won = (int) Math.round(100 * heroCitizens(server, c, t, share));
        return won < 0 ? -PreachRules.exact(-won, c.citizens()) : PreachRules.exact(won, c.citizens());
    }

    /** The same in citizens, less those who drift back in the day: below 0 where more do than one hero wins, so that nobody wins a content city from afar. */
    private static double heroCitizens(MinecraftServer server, RivalCity c, Town t, double share) {
        boolean raised = Vehicles.fleet(server, t.id()).purposes().contains(FrameStats.Purpose.MISSIONARY);
        // At home its people come back to the town rather than away from it.
        double back = RivalCityData.get(server).existing(c.id(), t.id()).filter(CityStanding::holds).isPresent() ? 0 : PreachRules.turnedBack(GrandActs.mood(server, c));
        return (PreachRules.strength(List.of(1), raised) * ease(server, t, c) * share - back) * DAY_MINUTES;
    }

    /** A day of time played, which is what passes between a town's dawns. */
    private static final int DAY_MINUTES = 20;

    /** A day of a hero who performs: citizens won over, or won back at a city the town holds. Returns by how many hundredths of a point the bar moved. */
    public static int hero(MinecraftServer server, RivalCity c, Town t, double share) {
        RivalCityData data = RivalCityData.get(server);
        int was = Races.stands(server, c.id(), t.id(), Bar.SWAY);
        CityStanding s = data.standing(c.id(), t.id(), TownSavedData.get(server).onlineDays(t.id()));
        if (s.holds()) Races.push(server, c.id(), Bar.SWAY, t.id(), heroMoves(server, c, t, share));
        else RivalCities.preached(server, c.id(), t.id(), PreachRules.after(swayed(server, t.id(), c, s), heroCitizens(server, c, t, share), room(server, t, c, s)));
        return Races.stands(server, c.id(), t.id(), Bar.SWAY) - was;
    }

    // ---- a set played for the crowd ({@link PreachSongs}) --------------------------------------------------------

    /** The town's vehicles that preach at a city now, {@code with} one of them whether or not it was heard yet. */
    private static List<VehicleEntity> preachers(ServerLevel level, UUID town, UUID city, VehicleEntity with) {
        Sermon s = sermons.get().get(key(town, city));
        List<VehicleEntity> out = s == null ? new ArrayList<>() : heard(level, s);
        if (!out.contains(with)) out.add(with);
        return out;
    }

    /** Pays out a set: its citizens come over at once. Returns the hundredths of a citizen won. */
    static int burst(ServerLevel level, Town t, RivalCity c, VehicleEntity v, int stars, int before) {
        MinecraftServer server = level.getServer();
        CityStanding s = RivalCityData.get(server).standing(c.id(), t.id(), TownSavedData.get(server).onlineDays(t.id()));
        int was = swayed(server, t.id(), c, s);
        double citizens = PreachSets.burst(stars, strength(server, t, preachers(level, t.id(), c.id(), v)), ease(server, t, c), before);
        int next = PreachRules.after(was, citizens, room(server, t, c, s));
        if (RivalCities.preached(server, c.id(), t.id(), next)) sermons.get().remove(key(t.id(), c.id()));
        return next - was;
    }

    /** A crowd that has had enough drives the town's preachers off for the day. */
    static void driveOff(ServerLevel level, Town t, RivalCity c, VehicleEntity v) {
        driveOff(level, t, c, preachers(level, t.id(), c.id(), v));
    }

    private static void driveOff(ServerLevel level, Town t, RivalCity c, List<VehicleEntity> preachers) {
        MinecraftServer server = level.getServer();
        RivalCityData data = RivalCityData.get(server);
        long online = TownSavedData.get(server).onlineDays(t.id());
        data.put(data.standing(c.id(), t.id(), online).withProgress(PreachRules.ROUTE, PreachRules.DRIVEN, (int) online + 1));
        sermons.get().remove(key(t.id(), c.id()));
        Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.preaching.driven_off", c.name());
        // A crew takes its vehicle home. One with a player aboard is theirs to drive.
        for (VehicleEntity v : preachers) {
            if (v.getPassengers().stream().anyMatch(e -> e instanceof ServerPlayer)) continue;
            v.setCrew(CrewOrders.Mode.NONE, null);
            KnockOuts.tow(level, v, "civ.preaching.went_home");
            v.ejectPassengers();
        }
    }

    /** Tells the players aboard a vehicle. */
    private static void aboard(VehicleEntity v, Notify.Tone tone, String key, Object... args) {
        for (Entity e : v.getPassengers()) if (e instanceof ServerPlayer p) Notify.news(p, tone, key, args);
    }

    /** Tells the town's members aboard and near by, on the action bar. */
    private static void tell(ServerLevel level, Town t, List<VehicleEntity> by, Notify.Tone tone, String key, Object... args) {
        for (UUID m : RivalCities.members(level.getServer(), t)) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(m);
            if (p != null && p.level() == level && by.stream().anyMatch(v -> v.distanceToSqr(p) <= TOLD * TOLD)) Notify.bar(p, tone, key, args);
        }
    }

    // ---- for tests ---------------------------------------------------------------------------------------------

    /** Has a vehicle heard now, as its own second would. */
    public static void forTestsHear(ServerLevel level, VehicleEntity v) {
        hear(level, v);
    }
}
