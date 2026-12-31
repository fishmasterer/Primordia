package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.act.GrandAct;
import dev.primordia.core.civ.act.GrandActTuning;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.war.EngineRules;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.vehicle.GiantSongs;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * What the grand acts do to a siege ({@link GrandAct#siege}, docs/grand-acts.md). Each strikes only a city the town
 * itself besieges, and only while that siege is being fought. A city another town holds is besieged only in a war for it
 * ({@link TownWars#cityWar}), and that is asked again when the act falls. Nothing here touches a player, or a block other
 * than the gates' own bars.
 */
public final class SiegeActs {
    private SiegeActs() {}

    /** Whether a called act has fallen, still waits for its moment, or has nothing left to fall on. */
    public enum Fall { DONE, WAITS, GONE }

    /** The cities this town besieges that an act could be used on. */
    public static List<RivalCity> targets(MinecraftServer server, UUID town, GrandAct act) {
        List<RivalCity> out = new ArrayList<>();
        for (Sieges.Siege s : Sieges.Data.get(server).all())
            if (s.town.equals(town)) RivalCityData.get(server).get(s.city).filter(c -> suits(server, s, c, act)).ifPresent(out::add);
        return out;
    }

    /** Whether the town is in camp before a city none of whose gates has a scratch yet. */
    public static boolean beforeWholeGates(MinecraftServer server, UUID town) {
        return targets(server, town, GrandAct.STONEFALL).stream().map(c -> Sieges.on(server, c.id()).orElse(null)).anyMatch(s -> s != null && s.phase == SiegeRules.Phase.DECLARED
                && !s.wayIn() && java.util.Arrays.stream(s.gates).allMatch(g -> g == 0));
    }

    private static boolean mayStrike(MinecraftServer server, Sieges.Siege s) {
        return !RivalCities.heldByAnother(server, s.city, s.town) || Sieges.war(server, s).isPresent();
    }

    /** Whether there is, or tonight will be, anything there for the act to do. */
    private static boolean suits(MinecraftServer server, Sieges.Siege s, RivalCity c, GrandAct act) {
        if (!mayStrike(server, s) || s.phase == SiegeRules.Phase.CAPTAIN || s.phase == SiegeRules.Phase.BELL) return false;
        Sieges.Geo g = Sieges.Geo.of(server, c);
        return switch (act) {
            case STONEFALL, BROKEN_GATES, DEAD_CALM -> g.walled();
            case DARK_SKY -> true;
            case FAT_PURSE -> g.walled() || !Storm.on(server, s) && !Relief.senders(server, c, s.town).isEmpty();
            default -> false;
        };
    }

    /** Lets a called act fall if its moment has come: the siege is being fought, the garrison is out and besiegers are there. */
    public static Fall fall(MinecraftServer server, UUID town, UUID city, GrandAct act) {
        Sieges.Siege s = Sieges.Data.get(server).on(city).filter(x -> x.town.equals(town)).orElse(null);
        RivalCity c = RivalCityData.get(server).get(city).orElse(null);
        if (s == null || c == null) return Fall.GONE;
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(s.dim)));
        Sieges.Night n = Sieges.nights().get(city);
        if (level == null || n == null || !n.spawned || n.attackers.isEmpty() || s.phase != SiegeRules.Phase.OPEN || !mayStrike(server, s)) return Fall.WAITS;
        Sieges.Geo g = Sieges.Geo.of(server, c);
        long now = WorldClock.now(server);
        switch (act) {
            case STONEFALL -> {
                engines(level, s, c, g, now);
                double least = Math.min(1, GrandActTuning.now().get("stonefall_gate"));
                for (SiegeRules.Gate gate : g.gates()) s.gates[gate.ordinal()] = Math.max(s.gates[gate.ordinal()], least);
                GiantSongs.blow(level, g.area(), town, GrandActTuning.now().get("stonefall_giant"));
            }
            case BROKEN_GATES -> {
                engines(level, s, c, g, now);
                for (SiegeRules.Gate gate : g.gates()) {
                    if (s.open[gate.ordinal()]) continue;
                    s.open[gate.ordinal()] = true;
                    Sieges.setGate(level, c, g, gate, false);
                    level.playSound(null, BlockPos.containing(g.face(gate, 0)), PrimordiaSounds.SIEGE_GATE.get(), SoundSource.BLOCKS, 3, 0.6f);
                }
                // Down as any beaten guard is: each gets up once, and nobody dies.
                for (CreatureEntity e : CityGuards.standing(level, n)) e.die(level.damageSources().generic());
                GiantSongs.blow(level, g.area(), town, 1);
            }
            case DARK_SKY -> {
                if (!reachable(s, c, g, n)) return Fall.WAITS;
                s.darkUntil = now + Math.round(GrandActTuning.now().get("dark_sky_seconds") * SiegeRules.SECOND);
                halt(level, n);
                level.playSound(null, g.bell(), PrimordiaSounds.SIEGE_ALARM.get(), SoundSource.HOSTILE, 3, 0.4f);
            }
            case DEAD_CALM -> {
                s.calmUntil = now + Math.round(GrandActTuning.now().get("dead_calm_seconds") * SiegeRules.SECOND);
                halt(level, n);
            }
            case FAT_PURSE -> {
                n.sortieDone = n.patrolDone = n.reliefDone = true;
                Sortie.end(level, n);
                Harbours.standAside(level, n);
            }
            default -> { return Fall.GONE; }
        }
        Sieges.Data.get(server).setDirty();
        Sieges.war(server, s).flatMap(w -> TownSavedData.get(server).get(w.defender())).ifPresent(h -> Notify.alertAll(server, RivalCities.members(server, h),
                "civ.acts.struck", TownSavedData.get(server).get(town).map(t -> t.name()).orElse("?"), Notify.text("civ.acts.name." + act.id), c.name()));
        return Fall.DONE;
    }

    /** Whether the besiegers have a way into the square: before that a dark sky would be spent on a shut gate. */
    private static boolean reachable(Sieges.Siege s, RivalCity c, Sieges.Geo g, Sieges.Night n) {
        return !g.walled() || g.oneGate() && s.breach != null || any(s.open) && (!g.innerWall(c) || any(n.innerOpen));
    }

    private static boolean any(boolean[] open) {
        for (boolean o : open) if (o) return true;
        return false;
    }

    /** Knocks out every engine that stands. */
    private static void engines(ServerLevel level, Sieges.Siege s, RivalCity c, Sieges.Geo g, long now) {
        for (EngineRules.Place p : CityEngines.places(s, c, g)) {
            EngineRules.State st = s.engine(p.key());
            while (!st.out()) st = st.hit(now);
            s.setEngine(p.key(), st);
            Vec3 at = new Vec3(g.x() + p.dx() + 0.5, g.y() + 8, g.z() + p.dz() + 0.5);
            level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y, at.z, 4, 1, 1, 1, 0);
        }
        level.playSound(null, g.bell(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 4, 0.6f);
    }

    /** The wagon and the skiffs stop where they are. */
    private static void halt(ServerLevel level, Sieges.Night n) {
        if (n.sortie != null && level.getEntity(n.sortie) instanceof VehicleEntity v) v.driveAt(null);
        for (UUID id : n.patrol.keySet()) if (level.getEntity(id) instanceof VehicleEntity v) v.driveAt(null);
    }

    /** Whether a dark sky lies over this city now. */
    static boolean dark(MinecraftServer server, UUID city) {
        return Sieges.Data.get(server).on(city).filter(s -> WorldClock.now(server) < s.darkUntil).isPresent();
    }

    /** The acts whose sign lies over a city while its siege is fought. */
    public static void signs(MinecraftServer server, java.util.function.BiConsumer<UUID, GrandAct> to) {
        long now = WorldClock.now(server);
        for (Sieges.Siege s : Sieges.Data.get(server).all()) {
            if (now < s.darkUntil) to.accept(s.city, GrandAct.DARK_SKY);
            if (now < s.calmUntil) to.accept(s.city, GrandAct.DEAD_CALM);
        }
    }

    /** Whether another town besieges this city. */
    public static boolean besiegedByAnother(MinecraftServer server, UUID city, UUID town) {
        return Sieges.Data.get(server).on(city).filter(s -> !s.town.equals(town)).isPresent();
    }

    /** Ends the town's own siege of a city and takes its banner down, if there is one. */
    public static void lift(MinecraftServer server, UUID city, UUID town) {
        Optional<Sieges.Siege> s = Sieges.Data.get(server).on(city).filter(x -> x.town.equals(town));
        if (s.isEmpty()) return;
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(s.get().dim)));
        if (level == null) Sieges.end(server, s.get());
        else Sieges.endAndClear(server, level, s.get());
    }

    // ---- for tests ---------------------------------------------------------------------------------------------

    public static boolean forTestsDark(MinecraftServer server, UUID city) {
        return dark(server, city);
    }

    /** Tonight's wagon, skiffs and relief are all paid off. */
    public static boolean forTestsPaidOff(UUID city) {
        Sieges.Night n = Sieges.nights().get(city);
        return n != null && n.sortieDone && n.patrolDone && n.reliefDone;
    }
}
