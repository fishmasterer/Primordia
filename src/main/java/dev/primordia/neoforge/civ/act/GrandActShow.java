package dev.primordia.neoforge.civ.act;

import dev.primordia.core.civ.act.GrandAct;
import dev.primordia.core.civ.rival.CityGround;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.moment.ActBeats;
import dev.primordia.core.voice.Voice;
import dev.primordia.neoforge.civ.rival.CityLooks;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.network.ActPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.voice.Voices;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Tells the players near enough what a grand act looks and sounds like ({@link ActBeats}): the call at the caller's side, the moment it
 * strikes, and a sign over the place for as long as it is at work. Looks only; what an act does is in {@link GrandActs}.
 */
public final class GrandActShow {
    private GrandActShow() {}

    /** From how far off it is seen, in blocks. */
    private static final int SEEN = 160;

    /** A player calls an act, any of the twelve: they rear up and roar, and a line of light in the act's colour goes up from them. */
    public static void call(ServerPlayer p, GrandAct act) {
        Voices.say(p, Voice.Utterance.ROAR);
        send(p.serverLevel(), p.position(), new ActPayload(ActPayload.CALL, act.ordinal(), p.getX(), p.getY(), p.getZ(), 0, 0, p.getId(), -1, false, List.of(), List.of()));
    }

    /**
     * The moment an act strikes a city.
     * @param delay seconds until it sets out: {@link ActBeats#SETS_OUT} after its call
     * @param rgb   the calling town's colour, or -1
     * @param fell  the buildings it brought down
     * @param taken a city it takes has a scene of its own next
     */
    static void strike(ServerLevel level, RivalCity c, GrandAct act, double delay, int rgb, List<Integer> fell, boolean taken) {
        city(level, c, act, ActPayload.STRIKE, delay, rgb, fell, taken);
    }

    /** That an act is still at work on a city, told once a second. */
    static void sign(ServerLevel level, RivalCity c, GrandAct act) {
        city(level, c, act, ActPayload.SIGN, 0, -1, act == GrandAct.STONEFALL ? CityLooks.ruins(level.getServer(), c.id()) : List.of(), false);
    }

    private static void city(ServerLevel level, RivalCity c, GrandAct act, int what, double delay, int rgb, List<Integer> fell, boolean taken) {
        Vec3 at = new Vec3(c.x() + 0.5, c.y(), c.z() + 0.5);
        if (level.players().stream().noneMatch(p -> near(p, at))) return;
        List<int[]> spots = new ArrayList<>();
        if (act == GrandAct.STONEFALL) for (int i : fell) {
            BlockPos m = CityLooks.middle(c, i);
            spots.add(new int[]{m.getX() - c.x(), m.getZ() - c.z()});
        }
        else if (act != GrandAct.DARK_SKY) for (CityGround.Gate g : c.ground().gates(c.size())) spots.add(new int[]{g.dx(), g.dz(), g.outX(), g.outZ()});
        var people = act == GrandAct.FAT_PURSE ? SpeciesRegistry.get(level.getServer()).find(c.species()).map(s -> s.body()).stream().toList() : List.<dev.primordia.core.genome.Genome>of();
        send(level, at, new ActPayload(what, act.ordinal(), at.x, at.y, at.z, c.reach(), (float) delay, -1, rgb, taken, spots, people));
    }

    /** A Quiet Day falls on a town, or still lies over it. */
    static void quiet(ServerLevel level, BlockPos hall, int far, boolean strikes) {
        Vec3 at = Vec3.atBottomCenterOf(hall).subtract(0, 1, 0);
        send(level, at, new ActPayload(strikes ? ActPayload.STRIKE : ActPayload.SIGN, GrandAct.QUIET_DAY.ordinal(), at.x, at.y, at.z, far, strikes ? (float) ActBeats.SETS_OUT : 0, -1, -1, false, List.of(), List.of()));
    }

    /** A vehicle nothing can harm for so many more seconds. {@code closes} as its plates fly in. */
    static void hull(ServerLevel level, Entity vehicle, double left, boolean closes) {
        send(level, vehicle.position(), new ActPayload(ActPayload.HULL, GrandAct.HARD_HULLS.ordinal(), vehicle.getX(), vehicle.getY(), vehicle.getZ(), (float) left, closes ? (float) ActBeats.SETS_OUT : -1, vehicle.getId(), -1, false, List.of(), List.of()));
    }

    /** A blow at it that did nothing. */
    static void turned(ServerLevel level, Entity vehicle, DamageSource by) {
        Vec3 from = by.getSourcePosition();
        if (from == null) return;
        Vec3 way = from.subtract(vehicle.position());
        send(level, vehicle.position(), new ActPayload(ActPayload.TURNED, GrandAct.HARD_HULLS.ordinal(), way.x, 0, way.z, 0, 0, vehicle.getId(), -1, false, List.of(), List.of()));
    }

    private static boolean near(ServerPlayer p, Vec3 at) { return Math.hypot(p.getX() - at.x, p.getZ() - at.z) <= SEEN; }

    private static void send(ServerLevel level, Vec3 at, ActPayload m) { for (ServerPlayer p : level.players()) if (near(p, at)) Net.send(p, m); }
}
