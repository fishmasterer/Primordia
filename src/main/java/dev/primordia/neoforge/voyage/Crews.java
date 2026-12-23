package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.voyage.CrewRules;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.PlanetRules;
import dev.primordia.core.voyage.ShipRules;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.team.Teams;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Who has flown with whom, for a job's pay, and a crippled ship patched up by a friend's ({@link CrewRules}). */
public final class Crews {
    private Crews() {}

    /** How often who is aboard is looked at, in seconds. */
    private static final int LOOK = 5;

    /** Where someone looked when last looked at, what they had last done, and when either changed (seconds). */
    private record Seen(float yaw, float pitch, long acted, long since) {}

    /** For each player, those they have flown with. */
    private static final ServerScoped<Map<UUID, Map<UUID, CrewRules.Flown>>> flown = ServerScoped.perPlayer(HashMap::new); // memory-only: a restart asks for a minute together again
    private static final ServerScoped<Map<UUID, Seen>> seen = ServerScoped.perPlayer(HashMap::new); // memory-only: nobody is away when they log in
    /** When each owner's ship was last patched up by a friend, in seconds. */
    private static final ServerScoped<Map<UUID, Long>> patched = ServerScoped.of(HashMap::new); // memory-only: a restart may allow one more

    static void register() {
        WorldClock.everyPlayer(LOOK * 20, p -> look(p, LOOK));
    }

    private static long seconds(MinecraftServer server) {
        return WorldClock.now(server) / 20;
    }

    /** Everyone in a ship's seats and rooms. */
    static Set<ServerPlayer> aboard(ShipEntity ship) {
        Set<ServerPlayer> all = new LinkedHashSet<>();
        for (Entity e : ship.getPassengers()) if (e instanceof ServerPlayer p) all.add(p);
        all.addAll(Rides.inside(ship));
        return all;
    }

    /** The ship someone is in, in a seat or in its rooms. */
    static Optional<ShipEntity> shipOf(ServerPlayer p) {
        if (p.getVehicle() instanceof ShipEntity s) return s.owner() == null ? Optional.empty() : Optional.of(s);
        int plot = Interiors.plotOf(p);
        return plot > 0 ? Interiors.body(p.server, plot) : Optional.empty();
    }

    /** Where a player's teammates are, for their star map: name, star, and the planet they are on (or none in space). */
    static ListTag chart(ServerPlayer p) {
        ListTag out = new ListTag();
        for (ServerPlayer o : p.server.getPlayerList().getPlayers()) {
            if (o == p || o.isSpectator() || !Teams.allied(p, o)) continue;
            Entity where = Interiors.plotOf(o) > 0 ? shipOf(o).map(Entity.class::cast).orElse(o) : o; // in the rooms of a ship they are where it is
            Level level = where.level();
            Star star = where == o ? Galaxies.at(o) : star(p.server, level, where.position());
            CompoundTag t = new CompoundTag();
            t.putString("Name", o.getGameProfile().getName());
            t.putInt("Star", star.address());
            if (!Deep.is(level)) t.putString("Planet", Planets.entryAt(level).map(Map.Entry::getKey).orElse(PlanetRules.HOME));
            out.add(t);
        }
        return out;
    }

    private static Star star(MinecraftServer server, Level level, Vec3 at) {
        return Deep.systemOf(level, at).or(() -> Landings.star(server, Planets.dim(level)))
                .orElseGet(() -> Galaxies.galaxy(server).role(Planets.at(level).map(Planet::starRole).orElse(Star.Role.HOME)));
    }

    /** Counts the time a player has spent aboard with each of the others there. */
    private static void look(ServerPlayer p, int more) {
        long now = seconds(p.server);
        Seen was = seen.get().get(p.getUUID());
        if (was == null || was.yaw != p.getYRot() || was.pitch != p.getXRot() || was.acted != p.getLastActionTime())
            seen.get().put(p.getUUID(), was = new Seen(p.getYRot(), p.getXRot(), p.getLastActionTime(), now));
        if (now - was.since >= CrewRules.AWAY_SECONDS || p.isSpectator()) return;
        ShipEntity ship = shipOf(p).orElse(null);
        if (ship == null) return;
        Map<UUID, CrewRules.Flown> mine = flown.get().computeIfAbsent(p.getUUID(), k -> new HashMap<>());
        for (ServerPlayer o : aboard(ship)) if (o != p) mine.merge(o.getUUID(), CrewRules.Flown.NONE.and(more, now), (a, b) -> a.and(more, now));
    }

    /** Ships that did a job side by side: all aboard them count as each other's crew. */
    static void flewTogether(java.util.Collection<ServerPlayer> all) {
        for (ServerPlayer p : all) for (ServerPlayer o : all)
            if (o != p) flown.get().computeIfAbsent(p.getUUID(), k -> new HashMap<>()).merge(o.getUUID(), CrewRules.Flown.NONE.and(CrewRules.FLOWN_SECONDS, seconds(p.server)),
                    (a, b) -> a.and(CrewRules.FLOWN_SECONDS, seconds(p.server)));
    }

    /** Those of a town who flew with this player lately, long enough to share what a job pays them. Never the player. */
    static List<ServerPlayer> with(ServerPlayer p, UUID town) {
        long now = seconds(p.server);
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer o : p.server.getPlayerList().getPlayers()) {
            if (o == p || !flown.get().getOrDefault(o.getUUID(), Map.of()).getOrDefault(p.getUUID(), CrewRules.Flown.NONE).crew(now)) continue;
            if (Voyage.town(o).map(Town::id).filter(town::equals).isPresent()) out.add(o);
        }
        return out;
    }

    // ---- patching up a crippled ship ----------------------------------------------------------------------------

    /**
     * Once a second for each ship: a crippled one that a friend's ship stays beside for {@link CrewRules#PATCH_SECONDS}
     * is fit to fight and fly again, with the least hull that is. Either crew may do the flying.
     */
    static void second(ServerLevel level, ShipEntity ship) {
        if (!ship.crippled() || ship.owner() == null) {
            ship.patching = 0;
            return;
        }
        long now = seconds(level.getServer());
        ServerPlayer friend = CrewRules.mayPatch(patched.get().getOrDefault(ship.owner(), -1L), now) ? friend(level, ship) : null;
        if (friend == null) {
            ship.patching = 0;
            return;
        }
        ShipEntity by = (ShipEntity) friend.getVehicle();
        for (int i = 1; i < 8; i++) {
            double k = i / 8.0;
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, by.getX() + (ship.getX() - by.getX()) * k, by.getY() + 0.5 + (ship.getY() - by.getY()) * k,
                    by.getZ() + (ship.getZ() - by.getZ()) * k, 2, 0.1, 0.1, 0.1, 0);
        }
        if (++ship.patching < CrewRules.PATCH_SECONDS) {
            int left = CrewRules.PATCH_SECONDS - ship.patching;
            for (ServerPlayer p : aboard(ship)) Notify.bar(p, Notify.Tone.NEWS, "voyage.patch.getting", friend.getGameProfile().getName(), left);
            for (ServerPlayer p : aboard(by)) Notify.bar(p, Notify.Tone.NEWS, "voyage.patch.giving", ship.design().name(), left);
            return;
        }
        ship.patching = 0;
        ship.tow = 0; // no need of it now
        patched.get().put(ship.owner(), now);
        ship.setHealth((float) (ship.getMaxHealth() * CrewRules.patched(ship.getHealth() / ship.getMaxHealth())));
        ship.fit();
        ShipTools.record(ship).ifPresent(r -> Voyage.Data.get(level.getServer()).putShip(r.withCrippled(false)));
        level.playSound(null, ship.blockPosition(), SoundEvents.ANVIL_USE, SoundSource.PLAYERS, 0.8f, 1.3f);
        Voyage.tellAboard(ship, Notify.Tone.NEWS, "voyage.patch.got", friend.getGameProfile().getName(), Math.round(100 * ShipRules.FIT));
        for (ServerPlayer p : aboard(by)) Notify.chat(p, Notify.Tone.NEWS, "voyage.patch.gave", ship.design().name());
    }

    /** The pilot of the nearest ship that can patch this one: whole enough itself, near, and flown by one of the owner's side. */
    private static ServerPlayer friend(ServerLevel level, ShipEntity ship) {
        ServerPlayer best = null;
        double least = CrewRules.PATCH_REACH * CrewRules.PATCH_REACH;
        for (ServerPlayer p : level.players()) {
            if (!(p.getVehicle() instanceof ShipEntity s) || s == ship || s.owner() == null || s.crippled() || s.getControllingPassenger() != p) continue;
            if (s.distanceToSqr(ship) > least || !p.getUUID().equals(ship.owner()) && !ShipTools.ownSide(level.getServer(), ship.owner(), p.getUUID())) continue;
            best = p;
            least = s.distanceToSqr(ship);
        }
        return best;
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** As if these seconds had gone by with this player where they are. */
    public static void forTestsLook(ServerPlayer p, int seconds) {
        look(p, seconds);
    }

    public static void forTestsSecond(ShipEntity ship) {
        second((ServerLevel) ship.level(), ship);
    }

    public static void forTestsForget(ServerPlayer p) {
        patched.get().remove(p.getUUID());
        flown.get().remove(p.getUUID());
    }
}
