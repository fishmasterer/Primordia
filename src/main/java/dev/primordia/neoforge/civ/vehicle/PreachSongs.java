package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.Anthem;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.vehicle.PreachRules;
import dev.primordia.core.civ.vehicle.PreachSets;
import dev.primordia.neoforge.civ.Anthems;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.act.GrandActs;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.RhythmCallPayload;
import dev.primordia.neoforge.rhythm.Songs;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.tribe.RivalMusic;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Playing for a city's crowd ({@link PreachSets}): a player aboard a vehicle of their town's that preaches at a city plays a
 * set, four calls of the rhythm game made of the city's own anthem. {@link Songs} runs the calls, {@link Preaching} pays the
 * set out and says who can be preached at. One set at a time for each vehicle, and for each town at a city.
 */
public final class PreachSongs {
    private PreachSongs() {}

    /** How far from the vehicle a city's performer stands, in blocks. */
    private static final int STANDS_OFF = 5;

    /** One set under way. */
    static final class Set extends Songs.Song {
        final UUID town, city;
        final VehicleEntity vehicle;
        final boolean duel;
        /** The sets played there before it today, or -1 until its first call is over: one broken off before that is none. */
        private int before = -1;
        @Nullable private CreatureEntity performer;

        Set(ServerPlayer p, UUID town, UUID city, VehicleEntity vehicle, boolean duel, List<Songs.Call> calls) {
            super(p.getUUID(), p.serverLevel(), calls, p.server.overworld().getGameTime() + 20);
            this.town = town;
            this.city = city;
            this.vehicle = vehicle;
            this.duel = duel;
        }

        @Override
        protected BlockPos at() {
            return performer != null && !performer.isRemoved() ? performer.blockPosition() : vehicle.blockPosition();
        }

        @Override
        protected boolean goesOn(MinecraftServer server, ServerPlayer p) {
            if (p.getVehicle() != vehicle || vehicle.isRemoved() || !Preaching.works(vehicle)) return broken(p, "civ.preaching.set.got_off");
            if (performer != null && !performer.isRemoved()) {
                performer.getNavigation().stop();
                performer.getLookControl().setLookAt(vehicle, 30, 30);
            }
            if (server.overworld().getGameTime() % 20 != 0) return true;
            RivalCity c = RivalCityData.get(server).get(city).orElse(null);
            Town t = TownSavedData.get(server).get(town).orElse(null);
            // Won by other means meanwhile, or the server's setting turned off.
            if (c == null || t == null || !Preaching.enabled() || standing(server, city, town).holds()) return broken(p, null);
            if (!Preaching.hears(c, vehicle)) return broken(p, "civ.preaching.set.out_of_reach");
            String deaf = Preaching.refusal(server, c, t);
            if (deaf != null) return broken(p, deaf);
            return true;
        }

        /** Ends it with no stars, saying why. */
        private boolean broken(ServerPlayer p, @Nullable String why) {
            Songs.stop(p, this);
            if (why != null) Notify.news(p, Notify.Tone.NOTE, why, RivalCityData.get(p.server).get(city).map(RivalCity::name).orElse(""));
            return false;
        }

        @Override
        protected RhythmCallPayload message(ServerPlayer p) {
            Songs.Call c = call();
            String name = RivalCityData.get(p.server).get(city).map(RivalCity::name).orElse("");
            int temper = PreachSets.temper(standing(p.server, city, town), TownSavedData.get(p.server).onlineDays(town)) / 100;
            return new RhythmCallPayload(duel ? RhythmCallPayload.DUEL : RhythmCallPayload.SET, name, c.pattern(), c.step(), startAt(), c.lesson(),
                    c.counts() ? countedSoFar() : 0, counted(), PreachSets.stars(passes()), PreachSets.stars(PreachSets.CALLS), slips(), 0, 0, 0, temper);
        }

        @Override
        protected void judged(MinecraftServer server, boolean pass) {
            RivalCity c = RivalCityData.get(server).get(city).orElse(null);
            if (c == null) return;
            RivalCityData data = RivalCityData.get(server);
            long online = TownSavedData.get(server).onlineDays(town);
            CityStanding s = data.standing(city, town, online);
            if (before < 0) {
                before = PreachSets.played(s, online);
                s = PreachSets.withPlayed(s, online, before + 1);
            }
            int was = PreachSets.temper(s, online);
            boolean angry = PreachRules.crowd(GrandActs.mood(server, c)) == PreachRules.Crowd.ANGRY;
            // Under a Dark Sky nobody loses patience.
            if (pass || !GrandActs.dark(server, city)) s = PreachSets.withTemper(s, online, PreachSets.afterCall(was, angry, pass));
            data.put(s);
            if (duel && !pass) RivalCities.preached(server, city, town, PreachSets.lost(s.progress(PreachRules.ROUTE, PreachRules.SWAYED)));
            react(level, city, vehicle, performer, pass);
        }

        @Override
        protected void lessonsOver(ServerPlayer p) {
            RivalMusic.setLessonsDone(p, true);
            Notify.news(p, Notify.Tone.NEWS, "tribe.rival_music.lessons_done");
        }

        @Override
        protected void next(MinecraftServer server) {
            ServerPlayer p = server.getPlayerList().getPlayer(player);
            RivalCity c = RivalCityData.get(server).get(city).orElse(null);
            Town t = TownSavedData.get(server).get(town).orElse(null);
            if (p == null || c == null || t == null) {
                Songs.end(p, this, 0);
                return;
            }
            if (PreachSets.temper(standing(server, city, town), TownSavedData.get(server).onlineDays(town)) >= PreachSets.FULL) {
                Songs.end(p, this, 2);
                Preaching.driveOff(level, t, c, vehicle);
                return;
            }
            if (!played()) return;
            int stars = PreachSets.stars(passes());
            Songs.end(p, this, stars > 0 ? 1 : 2);
            if (stars == 0) {
                Notify.event(p, "town", "civ.preaching.set.no_stars", c.name());
                return;
            }
            int won = Preaching.burst(level, t, c, vehicle, stars, before);
            Vec3 at = vehicle.position();
            level.sendParticles(ParticleTypes.HEART, at.x, at.y + 2.5, at.z, 3 * stars, 1.5, 0.5, 1.5, 0);
            Notify.event(p, "town", won <= 0 ? "civ.preaching.set.full" : before > 0 ? "civ.preaching.set.won_again" : "civ.preaching.set.won",
                    stars, PreachSets.stars(PreachSets.CALLS), String.format(Locale.ROOT, "%.1f", won / 100.0), c.name());
        }

        @Override
        protected void over() {
            if (performer != null) RivalCityWorld.leave(performer);
            performer = null;
        }
    }

    private static CityStanding standing(MinecraftServer server, UUID city, UUID town) {
        return RivalCityData.get(server).standing(city, town, TownSavedData.get(server).onlineDays(town));
    }

    /** Whether someone of a town is playing for a city's crowd now. */
    public static boolean playing(UUID town, UUID city) {
        return Songs.all(Set.class).stream().anyMatch(s -> s.town.equals(town) && s.city.equals(city));
    }

    /** A player asks to play, with the key a ship's power is on. Whatever is in the way is said. */
    public static boolean start(ServerPlayer p) {
        MinecraftServer server = p.server;
        if (!(p.getVehicle() instanceof VehicleEntity v) || v.stats().voice() <= 0) return no(p, "civ.preaching.set.no_vehicle");
        Town t = v.town() == null || !Vehicles.mayUse(p, v) ? null : TownSavedData.get(server).get(v.town()).orElse(null);
        if (t == null) return no(p, "civ.preaching.set.not_yours");
        if (!Preaching.enabled()) return no(p, "civ.errands.no_preaching");
        if (Songs.of(p.getUUID()).isPresent() || dev.primordia.neoforge.tribe.SongMatches.playing(p.getUUID())) return no(p, "tribe.rival_music.already_playing");
        if (!Preaching.ready(v)) return no(p, "civ.preaching.set.park");
        RivalCity c = Preaching.inEarshot(p.serverLevel(), v);
        if (c == null) return no(p, "civ.preaching.set.no_city");
        String deaf = Preaching.refusal(server, c, t);
        if (deaf != null) return no(p, deaf, c.name());
        if (playing(t.id(), c.id()) || Songs.all(Set.class).stream().anyMatch(s -> s.vehicle == v)) return no(p, "civ.preaching.set.someone_plays", c.name());

        boolean duel = PreachSets.duel(standing(server, c.id(), t.id()).bar(Bar.SWAY));
        Anthem tune = Anthems.ofCity(server, c);
        List<Songs.Call> calls = new ArrayList<>(RivalMusic.lessons(p));
        for (var x : PreachSets.calls(tune, duel)) calls.add(new Songs.Call(x, PreachSets.step(tune, x), 0));
        Set set = new Set(p, t.id(), c.id(), v, duel, calls);
        if (duel) set.performer = comeOut(p.serverLevel(), c, v);
        Songs.start(set);
        if (calls.get(0).lesson() > 0) Notify.news(p, Notify.Tone.HINT, "civ.preaching.set.lessons");
        Notify.event(p, "town", duel ? "civ.preaching.set.duel" : "civ.preaching.set.starts", c.name());
        return true;
    }

    private static boolean no(ServerPlayer p, String key, Object... args) {
        Notify.bar(p, Notify.Tone.NOTE, key, args);
        return false;
    }

    /** The city's performer, between the vehicle and the city, or as near to that as there is room; null if there is none. */
    @Nullable
    private static CreatureEntity comeOut(ServerLevel level, RivalCity c, VehicleEntity v) {
        double to = Math.atan2(c.z() + 0.5 - v.getZ(), c.x() + 0.5 - v.getX());
        for (double turn : new double[]{0, 0.6, -0.6, 1.2, -1.2, Math.PI}) {
            int x = (int) Math.floor(v.getX() + STANDS_OFF * Math.cos(to + turn)), z = (int) Math.floor(v.getZ() + STANDS_OFF * Math.sin(to + turn));
            if (!level.hasChunk(x >> 4, z >> 4)) continue;
            BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            if (Math.abs(at.getY() - v.getY()) > 4 || !level.getFluidState(at.below()).isEmpty()) continue;
            CreatureEntity e = RivalCityWorld.performer(level, c, at, v.getEyePosition());
            if (e != null) level.sendParticles(ParticleTypes.POOF, e.getX(), e.getY() + 0.5, e.getZ(), 8, 0.3, 0.3, 0.3, 0.02);
            return e;
        }
        return null;
    }

    /** The crowd answers a call: a hop for a good one, a grumble for a failed one. The performer is glad of the failed ones. */
    private static void react(ServerLevel level, UUID city, VehicleEntity v, @Nullable CreatureEntity performer, boolean pass) {
        level.playSound(null, v.blockPosition(), (pass ? PrimordiaSounds.TRIBE_AGREE : PrimordiaSounds.TRIBE_GATHER).get(), SoundSource.NEUTRAL, 0.8f, pass ? 1.3f : 0.6f);
        for (CreatureEntity e : Preaching.listeners(level.getServer(), city, v)) {
            if (pass) Preaching.hop(level, e);
            else level.sendParticles(ParticleTypes.SMOKE, e.getX(), e.getEyeY() + 0.4, e.getZ(), 3, 0.2, 0.1, 0.2, 0);
        }
        if (performer != null && !performer.isRemoved() && !pass) Preaching.hop(level, performer);
    }

    // ---- for tests ---------------------------------------------------------------------------------------------

    /** The city's performer out for a player's set, or null. */
    @Nullable
    public static CreatureEntity forTestsPerformer(UUID player) {
        return Songs.of(player).filter(Set.class::isInstance).map(s -> ((Set) s).performer).orElse(null);
    }

    /** Whether a player's set is a duel. */
    public static boolean forTestsDuel(UUID player) {
        return Songs.of(player).filter(s -> s instanceof Set x && x.duel).isPresent();
    }
}
