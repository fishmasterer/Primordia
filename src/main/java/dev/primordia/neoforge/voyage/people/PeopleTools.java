package dev.primordia.neoforge.voyage.people;

import dev.primordia.core.civ.Town;
import dev.primordia.core.galaxy.people.Camp;
import dev.primordia.core.galaxy.people.City;
import dev.primordia.core.galaxy.people.CityRules;
import dev.primordia.core.galaxy.people.PeopleMemory;
import dev.primordia.core.galaxy.people.PlanetPeople;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.FriendlyTools;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.Standing;
import dev.primordia.neoforge.voyage.Voyage;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import dev.primordia.neoforge.clock.WorldClock;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The ship tools for people ({@link FriendlyTools}): cheer rays, fireworks, the Crop circler and the Mind wipes, at an
 * empire's Trade Post, one of its cities, or a planet's own cities and camps. What they change is the town's own.
 */
public final class PeopleTools {
    private PeopleTools() {}

    private static final int[] RAINBOW = {0xFF4040, 0xFF9A30, 0xFFE84A, 0x58E060, 0x40B0FF, 0x7060FF, 0xD060F0};
    private static final float[] TUNE = {0.75f, 0.94f, 1.12f, 1.5f};

    /** Rings of light on the ground, until a tick: the city that came to look has not run yet while {@code city} is 0 or more. */
    private static final class Rings {
        final String planet;
        final Vec3 at;
        final long until, runs;
        int city;

        Rings(String planet, Vec3 at, long now, int city) {
            this.planet = planet;
            this.at = at;
            this.until = now + FriendlyTools.RINGS;
            this.runs = now + FriendlyTools.WORSHIPS;
            this.city = city;
        }
    }

    private static final ServerScoped<List<Rings>> rings = ServerScoped.of(ArrayList::new); // memory-only: a minute of light

    static void clear() {
        rings.get().clear();
    }

    // ---- who is near ------------------------------------------------------------------------------------------

    /** Whom a tool reaches from here: an empire, one of a planet's own cities, or a camp. At most one of them. */
    private record Folk(@Nullable String empire, @Nullable City city, @Nullable Camp camp, @Nullable PlanetPeople people) {
        String name() {
            return city != null ? city.name() : empire != null ? Empires.get(empire).map(Empire::name).orElse("?") : "";
        }
    }

    /** The nearest city or camp of this planet within reach, else the empire whose Trade Post is. */
    private static Optional<Folk> near(ServerLevel in, double x, double z) {
        double best = FriendlyTools.REACH;
        Folk out = null;
        PlanetPeople p = in instanceof PlanetLevel ? PlanetPeoples.of(in.getServer(), in.dimension().location().toString()).orElse(null) : null;
        if (p != null) {
            if (p.cities().isPresent()) for (City c : p.cities().get().cities()) {
                double far = PlanetCities.out(p, c, x, z);
                if (!c.built() || c.book().ruin() || far > best) continue;
                best = far;
                out = new Folk(EmpireCities.holder(in.getServer(), p, c).orElse(null), c, null, p);
            }
            for (Camp c : p.camps()) {
                double far = Math.hypot(c.x() - x, c.z() - z);
                if (c.population() <= 0 || far > best) continue;
                best = far;
                out = new Folk(null, null, c, p);
            }
        }
        if (out != null) return Optional.of(out);
        return Standing.postNear(in, net.minecraft.core.BlockPos.containing(x, in.getSeaLevel(), z), FriendlyTools.REACH, true).map(e -> new Folk(e, null, null, null));
    }

    /** The empire whose Trade Post or city is within reach of a place, if one is nearest. */
    public static Optional<String> empireNear(ServerLevel in, double x, double z) {
        return near(in, x, z).map(Folk::empire);
    }

    // ---- cheer rays and fireworks -----------------------------------------------------------------------------

    /** A cheer ray or fireworks: the people close by like the town more, as far as the one cap goes. Whether anybody was there. */
    public static boolean cheer(ServerPlayer p, ShipEntity ship, ShipPart part) {
        ServerLevel level = (ServerLevel) ship.level();
        MinecraftServer server = level.getServer();
        Folk f = near(level, ship.getX(), ship.getZ()).orElse(null);
        UUID town = Voyage.town(p).map(Town::id).orElse(null);
        if (f == null || f.empire() != null && town == null) {
            Notify.bar(p, Notify.Tone.NOTE, f == null ? "voyage.friendly.nobody" : "voyage.friendly.no_town", FriendlyTools.REACH);
            return false;
        }
        String team = PlanetPeoples.team(server, p.getUUID());
        String who = f.empire() != null ? f.empire() : f.people().planet() + (f.camp() != null ? "#camp" + f.camp().index() : "#" + f.city().index());
        if (!Voyage.Data.get(server).cheer(team + "|" + who + "|" + part.id, WorldClock.day(server), FriendlyTools.A_DAY)) {
            Notify.bar(p, Notify.Tone.NOTE, f.camp() != null ? "voyage.friendly.camp_today" : "voyage.friendly.today", f.name());
            return false;
        }
        int by = FriendlyTools.cheer(part);
        double felt;
        if (f.empire() != null) felt = Standing.feel(server, town, f.empire(), EmpireDeeds.CHEERED, by, p).added().added();
        else if (f.camp() != null) felt = PeopleDeals.remember(server, f.people().planet(), f.camp().index(), team, PeopleMemory.CHEERED, by);
        else {
            int was = f.city().mood(team);
            CityVisits.remember(server, f.people().planet(), f.city().index(), team, PeopleMemory.CHEERED, by);
            felt = PlanetCities.now(server, f.people(), f.city().index()).mood(team) - was;
        }
        // A cheer calms a panic: everyone comes out to watch.
        if (f.city() != null) PlanetCities.gather(level, f.people(), f.city(), ship.getUUID(), null, FriendlyTools.CHEERS);
        if (part == ShipPart.FIREWORKS) show(level, ship);
        else rainbow(level, ship);
        if (f.camp() != null) Notify.bar(p, felt <= 0 ? Notify.Tone.NOTE : Notify.Tone.NEWS, felt <= 0 ? "voyage.friendly.camp_full" : "voyage.friendly.camp_cheered", (int) Math.round(felt));
        else if (felt <= 0) Notify.bar(p, Notify.Tone.NOTE, "voyage.friendly.full", f.name());
        else Notify.bar(p, Notify.Tone.NEWS, "voyage.friendly.cheered", f.name(), (int) Math.round(felt));
        return true;
    }

    /** A rainbow from the ship to the ground, and four rising notes. */
    private static void rainbow(ServerLevel level, ShipEntity ship) {
        Vec3 from = ship.position().add(0, 1, 0), to = ground(level, ship.getX(), ship.getZ());
        for (int c = 0; c < RAINBOW.length; c++) {
            var dust = new DustParticleOptions(Vec3.fromRGB24(RAINBOW[c]).toVector3f(), 2);
            double side = (c - RAINBOW.length / 2.0) * 0.4;
            for (int i = 0; i <= 16; i++) {
                double t = i / 16.0;
                Vec3 at = from.lerp(to, t);
                for (ServerPlayer p : level.players())
                    level.sendParticles(p, dust, true, at.x + side * (1 + 3 * t), at.y, at.z, 1, 0.1, 0.1, 0.1, 0);
            }
        }
        for (float pitch : TUNE) level.playSound(null, ship.blockPosition(), SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.PLAYERS, 2, pitch);
        level.sendParticles(ParticleTypes.NOTE, to.x, to.y + 1, to.z, 12, 4, 1, 4, 1);
    }

    /** Six rockets from under the ship, each its own colour. They hurt nobody. */
    private static void show(ServerLevel level, ShipEntity ship) {
        for (int i = 0; i < 6; i++) {
            ItemStack rocket = new ItemStack(Items.FIREWORK_ROCKET);
            var shape = FireworkExplosion.Shape.values()[i % FireworkExplosion.Shape.values().length];
            rocket.set(DataComponents.FIREWORKS, new Fireworks(1, List.of(new FireworkExplosion(shape, IntList.of(RAINBOW[i], RAINBOW[(i + 3) % RAINBOW.length]), IntList.of(0xFFFFFF), true, true))));
            double turn = i * Math.PI / 3;
            level.addFreshEntity(new Show(level, ship.getX() + Math.cos(turn) * 8, ship.getY() + 3, ship.getZ() + Math.sin(turn) * 8, rocket));
        }
    }

    /** A rocket of a show: its burst is only light. */
    private static final class Show extends FireworkRocketEntity {
        Show(ServerLevel level, double x, double y, double z, ItemStack stack) {
            super(level, x, y, z, stack);
        }

        @Override
        public boolean shouldBeSaved() {
            return false;
        }
    }

    /** Whether a hurt comes from a show's rocket. */
    static boolean show(net.minecraft.world.damagesource.DamageSource by) {
        return by.getDirectEntity() instanceof Show;
    }

    private static Vec3 ground(ServerLevel level, double x, double z) {
        return new Vec3(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z)) + 0.1, z);
    }

    // ---- the Crop circler -------------------------------------------------------------------------------------

    /** Rings of light under the ship. A city close by comes to look, and runs half a minute later. It cuts nothing. */
    public static boolean circle(ServerPlayer p, ShipEntity ship) {
        ServerLevel level = (ServerLevel) ship.level();
        String planet = level.dimension().location().toString();
        Vec3 at = ground(level, ship.getX(), ship.getZ());
        rings.get().removeIf(r -> r.planet.equals(planet) && r.at.distanceTo(at) < 2 * FriendlyTools.RADIUS);
        Folk f = near(level, at.x, at.z).filter(x -> x.city() != null).orElse(null);
        rings.get().add(new Rings(planet, at, level.getGameTime(), f == null ? -1 : f.city().index()));
        if (f != null) PlanetCities.gather(level, f.people(), f.city(), ship.getUUID(), at, FriendlyTools.WORSHIPS);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 2, 0.6f);
        if (f == null) Notify.bar(p, Notify.Tone.NEWS, "voyage.friendly.rings");
        else Notify.bar(p, Notify.Tone.NEWS, "voyage.friendly.rings_seen", f.name());
        return true;
    }

    /** Twice a second: the rings glow, and those who came to look run. */
    static void light(MinecraftServer server) {
        for (Iterator<Rings> it = rings.get().iterator(); it.hasNext(); ) {
            Rings r = it.next();
            ServerLevel level = null;
            for (ServerLevel l : server.getAllLevels()) if (l.dimension().location().toString().equals(r.planet)) level = l;
            if (level == null || level.getGameTime() > r.until) {
                it.remove();
                continue;
            }
            if (r.city >= 0 && level.getGameTime() >= r.runs) {
                int city = r.city;
                r.city = -1;
                ServerLevel in = level;
                PlanetPeoples.of(server, r.planet).filter(p -> p.cities().isPresent() && city < p.cities().get().cities().size())
                        .ifPresent(p -> PlanetCities.alarm(in, p, p.cities().get().cities().get(city)));
            }
            if (!level.isLoaded(net.minecraft.core.BlockPos.containing(r.at))) continue;
            for (double[] o : FriendlyTools.rings()) {
                if (level.getRandom().nextInt(3) != 0) continue;
                Vec3 g = ground(level, r.at.x + o[0], r.at.z + o[1]);
                if (Math.abs(g.y - r.at.y) < FriendlyTools.RADIUS) level.sendParticles(ParticleTypes.END_ROD, g.x, g.y + 0.1, g.z, 1, 0, 0, 0, 0);
            }
        }
    }

    // ---- the Mind wipes ---------------------------------------------------------------------------------------

    /**
     * The people close by, or with {@code world} everyone on the planet, forget what the user's town stole, whom it took
     * and how it frightened them. Nothing another town did is touched. Whether there was anything to forget.
     */
    public static boolean wipe(ServerPlayer p, ShipEntity ship, boolean world) {
        ServerLevel level = (ServerLevel) ship.level();
        MinecraftServer server = level.getServer();
        String team = PlanetPeoples.team(server, p.getUUID());
        UUID town = Voyage.town(p).map(Town::id).orElse(null);
        List<Folk> all = new ArrayList<>();
        near(level, ship.getX(), ship.getZ()).ifPresent(all::add);
        if (world && level instanceof PlanetLevel) PlanetPeoples.of(server, level.dimension().location().toString()).ifPresent(q -> {
            q.camps().forEach(c -> all.add(new Folk(null, null, c, q)));
            q.cities().ifPresent(cs -> cs.cities().forEach(c -> all.add(new Folk(EmpireCities.holder(server, q, c).orElse(null), c, null, q))));
        });
        if (all.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.friendly.nobody", FriendlyTools.REACH);
            return false;
        }
        boolean forgot = false;
        for (Folk f : all) {
            if (f.empire() != null && town != null) forgot |= Standing.forget(server, town, f.empire(), FriendlyTools.EMPIRE_FORGETS);
            if (f.city() != null) {
                String planet = f.people().planet();
                City now = PlanetCities.now(server, f.people(), f.city().index());
                if (FriendlyTools.CITY_FORGETS.stream().anyMatch(k -> now.remembers(team, k))) {
                    PlanetCities.edit(server, planet, now.index(), c -> c.forget(team, FriendlyTools.CITY_FORGETS));
                    forgot = true;
                }
                if (forgot) PlanetCities.calm(f.people(), now);
            }
            if (f.camp() != null && FriendlyTools.CAMP_FORGETS.stream().anyMatch(k -> f.camp().of(team).containsKey(k))) {
                PlanetPeoples.edit(server, f.people().planet(), f.camp().index(), c -> c.with(e -> e.memories.put(team, FriendlyTools.wiped(c.of(team), FriendlyTools.CAMP_FORGETS))));
                forgot = true;
            }
        }
        if (!forgot) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.friendly.nothing");
            return false;
        }
        Vec3 g = ground(level, ship.getX(), ship.getZ());
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, g.x, g.y + 2, g.z, 200, world ? 16 : 6, 2, world ? 16 : 6, 0.05);
        level.playSound(null, ship.blockPosition(), SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 2, 0.8f);
        Notify.bar(p, Notify.Tone.NEWS, world ? "voyage.friendly.world_wiped" : "voyage.friendly.wiped");
        return true;
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** Another day: every people enjoys every tool again. */
    public static void forTestsNewDay(MinecraftServer server) {
        Voyage.Data.get(server).forTestsNewDay();
    }

    public static int forTestsRings() {
        return rings.get().size();
    }
}
