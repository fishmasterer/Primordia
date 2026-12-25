package dev.primordia.neoforge.client;

import dev.primordia.core.galaxy.PlanetCharacter;
import dev.primordia.core.galaxy.PlanetCharacter.Moon;
import dev.primordia.core.galaxy.PlanetCharacter.Ring;
import dev.primordia.core.galaxy.PlanetCharacter.RingKind;
import dev.primordia.core.galaxy.PlanetCharacter.Sky;
import dev.primordia.core.galaxy.PlanetClock;
import dev.primordia.core.galaxy.PlanetHeavens;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarPairs;
import dev.primordia.neoforge.worldgen.PlanetSkyMsg;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;

/**
 * {@code -Pshots=sky}: planets' skies in the real client: two story planets under their own stars, then skies of
 * generated planets, told to this client only, as seen from one of them. Then it quits. {@code SHOT_ONLY=ring}: only the pictures whose name starts so.
 */
final class HeavenShots {
    private HeavenShots() {}

    /**
     * One picture.
     *
     * @param dim  the story planet to stand on
     * @param sky  a generated planet's sky to show there instead of its own, or null
     * @param time the time of day
     * @param z    where to stand, north to south
     * @param look toward the first sun, the giant, or a yaw and pitch
     */
    private record View(String name, String dim, Star.Kind star, Optional<StarPairs.Pair> pair, Sky sky, int time, int y, int z, Look look) {}

    private interface Look {
        double[] at(double sunTurn);
    }

    private static final int EACH = 70, FIRST = 100;
    private static final long SEED = 404;

    private static final Look SUN = t -> PlanetHeavens.onPath(t, 0), GIANT = t -> PlanetHeavens.giantAt(SEED);

    private static final Moon A = new Moon(1.1, 0xD8D4CC, 9), B = new Moon(0.6, 0xC9A27A, 17), C = new Moon(1.6, 0x9FB4C8, 26);
    private static final Sky PLAIN = new Sky(List.of(), Ring.NONE, false, Optional.empty());
    private static final Sky RINGED = new Sky(List.of(A), new Ring(RingKind.BROAD, 0xD8CCB0, 8), false, Optional.empty());
    private static final Sky HUGE = new Sky(List.of(A, B), Ring.NONE, false, Optional.of(new PlanetCharacter.Giant(0xD8A870, 0xA86838, 1)));

    private static View own(String name, String dim, int time, Look look) {
        return new View(name, dim, null, Optional.empty(), null, time, 0, 0, look);
    }

    private static View told(String name, Star.Kind star, Sky sky, int time, int y, int z, Look look) {
        return new View(name, "fallow", star, Optional.empty(), sky, time, y, z, look);
    }

    private static final List<View> VIEWS = java.util.stream.Stream.of(
            own("brumal-red-star", "brumal", 11_000, SUN),
            own("scald-dusk", "scald", 13_000, SUN),
            own("fallow-blue-star", "fallow", 10_500, SUN),
            own("fallow-night", "fallow", 18_000, t -> PlanetHeavens.onPath(t + 0.47, 0)),
            told("giant-evening", Star.Kind.YELLOW, HUGE, 11_000, 0, 0, GIANT),
            told("giant-night", Star.Kind.YELLOW, HUGE, 18_000, 0, 0, GIANT),
            told("yellow-sun", Star.Kind.YELLOW, PLAIN, 10_500, 0, 0, SUN),
            told("eclipse", Star.Kind.YELLOW, crossing(), 9_500, 0, 0, SUN),
            told("three-moons", Star.Kind.YELLOW, new Sky(List.of(A, B, C), Ring.NONE, false, Optional.empty()), 18_000, 0, 0, t -> new double[]{0.1, 1, 0.3}),
            told("ring", Star.Kind.YELLOW, RINGED, 12_900, 0, -600, t -> new double[]{0, 0.35, 1}),
            told("ring-from-the-south", Star.Kind.YELLOW, RINGED, 12_900, 0, 600, t -> new double[]{0, 0.35, -1}),
            told("ring-high-up", Star.Kind.YELLOW, RINGED, 6_000, 700, -600, t -> new double[]{1, 0.02, 0.35}),
            told("ring-end-on-the-equator", Star.Kind.YELLOW, RINGED, 6_000, 700, 0, t -> new double[]{1, 0.02, 0.1}),
            new View("double-star", "fallow", Star.Kind.BINARY, Optional.of(new StarPairs.Pair(Star.Kind.BLUE, Star.Kind.RED)), PLAIN, 10_500, 0, 0, t -> PlanetHeavens.onPath(t - 0.035, 0)))
            .filter(v -> System.getenv("SHOT_ONLY") == null || v.name().startsWith(System.getenv("SHOT_ONLY"))).toList();

    /** A moon that is before the sun on the first day's afternoon: looked for among colours, since that is what its path goes by. */
    private static Sky crossing() {
        for (int c = 0; c < 0xFFFF; c++) {
            Moon none = new Moon(1.4, 0xC0C0C0, 9), m = new Moon(1.4, 0xC00000 + c, 9);
            double off = Math.abs(PlanetHeavens.orbit(1, m, 9_500 / 24_000.0) - 0.5);
            if (PlanetHeavens.tilt(1, m) < 7 && off < 0.004) return new Sky(List.of(none, m), Ring.NONE, false, Optional.empty());
        }
        throw new IllegalStateException("No moon crosses the sun");
    }

    /** Whether it is done. */
    static boolean run(Minecraft mc, ClientPacketListener c, int tick) {
        int at = (tick - FIRST) / EACH, t = (tick - FIRST) % EACH;
        if (tick < FIRST) return false;
        if (at >= VIEWS.size()) return true;
        View v = VIEWS.get(at);
        mc.options.hideGui = true;
        if (t == 0) {
            c.sendCommand("gamemode spectator");
            c.sendCommand("time set " + v.time());
            String where = v.y() > 0 ? "0 " + v.y() + " " + v.z() : "0 110 " + v.z();
            c.sendCommand("execute in primordia:" + v.dim() + " run tp @s " + where);
        }
        if (mc.level == null || mc.player == null || t < 20) return false;
        ResourceLocation dim = mc.level.dimension().location();
        if (v.sky() != null) {
            PlanetCharacter.Day day = new PlanetCharacter.Day(24_000, PlanetCharacter.Spin.TURNING);
            long now = PlanetClock.dayTime(day, SEED, mc.level.getGameTime(), 0);
            PlanetSkyClient.arrive(new PlanetSkyMsg(dim, SEED, day.length(), day.spin().ordinal(), v.time() - now, PlanetHeavens.packStar(v.star(), v.pair()), PlanetHeavens.pack(v.sky())));
        }
        double[] d = v.look().at(mc.level.getTimeOfDay(1));
        double yaw = Math.toDegrees(Math.atan2(-d[0], d[2])), pitch = -Math.toDegrees(Math.atan2(d[1], Math.hypot(d[0], d[2])));
        mc.player.setYRot((float) yaw);
        mc.player.setXRot((float) pitch);
        if (t == EACH - 4) DevShots.shot(mc, "sky-" + (at + 1) + "-" + v.name());
        return false;
    }
}
