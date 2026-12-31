package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.moment.LightRing.Light;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.headquarters.HqKind;
import dev.primordia.core.voyage.headquarters.HqPlace;
import dev.primordia.core.voyage.headquarters.HqPlan;
import dev.primordia.neoforge.client.moment.VoyageMoment;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Harbour;
import dev.primordia.neoforge.voyage.SpaceTests;
import dev.primordia.neoforge.voyage.Voyage;
import dev.primordia.neoforge.voyage.VoyageMoments;
import dev.primordia.neoforge.voyage.headquarters.HqVisits;
import dev.primordia.neoforge.voyage.headquarters.Stations;
import dev.primordia.neoforge.voyage.people.PlanetPeoples;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * {@code -Pshots=home}: an empire's headquarters, a station and a city: from far off, from where ships come in, before the leader, and then
 * the scene of each way to win it (docs/headquarters.md). {@link LastLooks} come after. What doesn't come in time is named in the log ("hung") and passed over. It is also a part of
 * {@code -Pshots=release}, and leaves the player and the window as they were. Development only.
 */
final class HomeShots {
    private HomeShots() {}

    private static final Logger LOG = LogUtils.getLogger();
    /** The longest a headquarters may take to be laid, and a scene to reach its next picture. */
    private static final int LAID = 6_000, BEAT = 600;

    private record Step(String name, int ticks, boolean shot, Runnable act, BooleanSupplier until) {}

    private static final List<Step> STEPS = new ArrayList<>();
    private static int at = -1, t;
    /** Whether the headquarters at hand is there with its people. Written by the server's thread. */
    private static volatile boolean ready;

    /** Where the player was before, and how. Written and read by the server's thread. */
    private record Before(ServerLevel level, Vec3 at, float yaw, float pitch, GameType mode, boolean flying) {}

    private static Before before;

    /** One client tick in the world. True once all is filmed. */
    static boolean run(Minecraft mc) {
        if (STEPS.isEmpty()) script(mc);
        mc.getToasts().clear();
        if (at >= 0) {
            Step s = STEPS.get(at);
            t++;
            if (s.until == null ? t < s.ticks : !s.until.getAsBoolean() && t < s.ticks) return false;
            if (s.until != null && t >= s.ticks) LOG.warn("Home shots: \"{}\" hung", s.name);
            if (s.shot) DevShots.shot(mc, "home-" + s.name);
        }
        if (++at >= STEPS.size()) return true;
        t = 0;
        STEPS.get(at).act.run();
        return false;
    }

    private static void script(Minecraft mc) {
        int wide = mc.getWindow().getWidth(), high = mc.getWindow().getHeight(), scale = mc.options.guiScale().get();
        boolean bare = mc.options.hideGui;
        step("the town", 100, false, () -> {
            mc.options.hideGui = false;
            server(mc, p -> {
                before = new Before(p.serverLevel(), p.position(), p.getYRot(), p.getXRot(), p.gameMode.getGameModeForPlayer(), p.getAbilities().flying);
                p.stopRiding();
                p.setGameMode(GameType.CREATIVE); // nothing hurts them
                if (Voyage.town(p).isEmpty()) SpaceTests.ready(p);
            });
        });
        step("the screen", 5, false, () -> mc.setScreen(null));
        place(mc, HqKind.TRADER, List.of(Light.TRADE, Light.FORCE, Light.INFLUENCE));
        place(mc, HqKind.WARLIKE, List.of(Light.FORCE, Light.TRADE, Light.INFLUENCE));
        LastLooks.script(mc);
        step("back again", 60, false, () -> {
            mc.setScreen(null);
            mc.options.hideGui = bare;
            mc.options.guiScale().set(scale);
            if (mc.getWindow().getWidth() != wide || mc.getWindow().getHeight() != high) mc.getWindow().setWindowed(wide, high);
            mc.resizeDisplay();
            server(mc, p -> {
                SpaceTests.goHome(p);
                p.setGameMode(before.mode);
                p.teleportTo(before.level, before.at.x, before.at.y, before.at.z, before.yaw, before.pitch);
                p.getAbilities().flying = before.flying && p.getAbilities().mayfly;
                p.onUpdateAbilities();
            });
        });
    }

    private static void place(Minecraft mc, HqKind kind, List<Light> ways) {
        String name = kind.trait;
        BlockPos[] middle = new BlockPos[1];
        step(name + " there", 40, false, () -> {
            ready = false;
            server(mc, p -> {
                middle[0] = go(p, kind);
                LOG.info("Home shots: the {} headquarters is looked for at {} in {}", name, middle[0], p.level().dimension().location());
            });
        });
        // It is laid a chunk at a time near whoever is there: from above its middle all of it comes.
        await(name + " laid", LAID, () -> {
            if (t % 20 == 0 && kind.form == HqKind.Form.STATION) server(mc, p -> middle[0] = over(p, middle[0]));
            if (t % 20 == 0) server(mc, p -> ready = middle[0] != null && HqVisits.here(p).isPresent() && laid(p, HqVisits.here(p).get()));
            return ready;
        });
        step(name + " settled", 400, false, () -> {});
        for (int far : new int[]{420, 170}) step(name + "-far-" + far, 160, true, () -> server(mc, p -> {
            Vec3 m = middle[0].getCenter();
            view(p, m.add(far * 0.8, far * 0.3, far * 0.6), m.add(0, 15, 0));
        }));
        // From where ships come in, towards the leader's hall.
        step(name + "-dock", 160, true, () -> server(mc, p -> inside(p, middle[0], h -> {
            HqPlan.Spot in = h.plan().all(kind.form == HqKind.Form.STATION ? HqPlan.Use.BERTH : HqPlan.Use.PAD).findFirst().orElseThrow();
            Vec3 from = h.at().getCenter().add(in.x() - 0.5, in.y() + 1, in.z() - 0.5), to = leader(h);
            view(p, from.add(to.subtract(from).normalize().scale(5)), to.add(0, 3, 0));
        })));
        step(name + "-leader", 160, true, () -> server(mc, p -> before(p, middle[0])));
        if (kind == HqKind.TRADER) {
            step(name + "-talk", 60, true, () -> server(mc, p -> toLeader(p, middle[0], (h, leader) -> HqVisits.leader(p, h, leader))));
            step(name + "-ships-out", 60, true, () -> server(mc, p -> toLeader(p, middle[0], (h, leader) -> Harbour.act(p, leader.getId(), Harbour.SEE))));
            step(name + " talk over", 20, false, () -> mc.setScreen(null));
        }
        for (Light way : ways) {
            step(name + " " + way, 100, false, () -> server(mc, p -> before(p, middle[0])));
            step(name + " " + way + " won", 1, false, () -> server(mc, p -> VoyageMoments.forShotsHome(p, way)));
            for (double beat : new double[]{1.5, 3.5, 5.5, 7.5, 9.5, 11.5}) {
                await(name + " " + way + " at " + beat, BEAT, () -> VoyageMoment.playing() >= beat);
                step(name + "-" + way.name().toLowerCase(java.util.Locale.ROOT) + "-" + (int) beat, 1, true, () -> {});
            }
            await(name + " " + way + " over", BEAT, () -> !VoyageMoment.on());
        }
    }

    static void step(String name, int ticks, boolean shot, Runnable act) { STEPS.add(new Step(name, ticks, shot, act, null)); }

    static void await(String name, int most, BooleanSupplier until) { STEPS.add(new Step(name, most, false, () -> {}, until)); }

    // ---- the server's part ------------------------------------------------------------------------------------------

    /** Takes a player over the headquarters of the first empire of a kind, and says where its middle is; null if this galaxy has none. */
    private static BlockPos go(ServerPlayer p, HqKind kind) {
        MinecraftServer server = p.server;
        Star star = EmpireRealms.realms(server).values().stream().map(r -> Galaxies.galaxy(server).star(r.home()).orElseThrow())
                .filter(s -> Stations.due(server, s.address(), kind.form).filter(d -> d.getValue() == kind).isPresent()).findFirst().orElse(null);
        if (star == null) return null;
        p.getAbilities().flying = true;
        p.onUpdateAbilities();
        if (kind.form == HqKind.Form.STATION) {
            BlockPos at = Stations.forTestsSites(server, star).getFirst();
            // Above the room: a place with somebody in it is never taken.
            p.teleportTo(Deep.level(server), at.getX() + 0.5, at.getY() + 110, at.getZ() + 0.5, 0, 60);
            return at;
        }
        ServerLevel level = dev.primordia.neoforge.voyage.Landings.open(p, star.address(), EmpireLand.raisedPlanet(star)).level();
        if (level == null) return null;
        p.teleportTo(level, 0.5, 250, 0.5, 0, 60);
        PlanetPeoples.forTestsTick(server);
        var city = PlanetPeoples.of(server, level.dimension().location().toString()).flatMap(x -> x.cities()).map(c -> c.cities().getFirst()).orElse(null);
        if (city == null) return null;
        level.getChunk(city.x() >> 4, city.z() >> 4); // or it has no height yet
        int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, city.x(), city.z());
        p.teleportTo(level, city.x() + 0.5, y + 60, city.z() + 0.5, 0, 60);
        return new BlockPos(city.x(), y, city.z());
    }

    /** Takes a player into the room of a star's station once it has its place, and says where its middle is. */
    private static BlockPos over(ServerPlayer p, BlockPos middle) {
        if (middle == null || HqVisits.here(p).isPresent()) return middle;
        BlockPos at = Stations.of(p.server, dev.primordia.core.galaxy.SystemLayout.starAt(p.getBlockX(), p.getBlockZ())).map(Stations.Station::at).orElse(null);
        if (at == null) return middle;
        p.teleportTo(Deep.level(p.server), at.getX() + 0.5, at.getY() + 80, at.getZ() + 0.5, 0, 60);
        return at;
    }

    /** Whether its floor is there where the leader stands, and where ships come in. */
    private static boolean laid(ServerPlayer p, HqVisits.Here h) {
        for (HqPlan.Use u : List.of(HqPlan.Use.LEADER, HqPlan.Use.BERTH, HqPlan.Use.PAD)) {
            Optional<HqPlan.Spot> s = h.plan().all(u).findFirst();
            if (s.isEmpty()) continue;
            double a = Math.toRadians(s.get().yaw()), in = u == HqPlan.Use.BERTH ? 1.5 : 0; // the floor is behind a berth's sill
            if (p.level().getBlockState(BlockPos.containing(h.at().getX() + s.get().x() + Math.sin(a) * in, h.at().getY() + s.get().y() - 0.5, h.at().getZ() + s.get().z() - Math.cos(a) * in)).isAir()) return false;
        }
        return true;
    }

    private static Vec3 leader(HqVisits.Here h) {
        HqPlan.Spot s = h.plan().all(HqPlan.Use.LEADER).findFirst().orElseThrow();
        return new Vec3(h.at().getX() + s.x(), h.at().getY() + s.y(), h.at().getZ() + s.z());
    }

    /** On the floor five blocks before the leader, looking at them: a scene takes nobody's view who flies. */
    private static void before(ServerPlayer p, BlockPos middle) {
        inside(p, middle, h -> {
            HqPlan.Spot s = h.plan().all(HqPlan.Use.LEADER).findFirst().orElseThrow();
            double a = Math.toRadians(s.yaw());
            Vec3 at = leader(h);
            view(p, at.add(-Math.sin(a) * 5, 0, Math.cos(a) * 5), at.add(0, 1.4, 0));
            p.getAbilities().flying = false;
            p.onUpdateAbilities();
        });
    }

    /** Before the leader, with one who sees the player: an empire that thinks too little of the town is made to think better of it. */
    private static void toLeader(ServerPlayer p, BlockPos middle, BiConsumer<HqVisits.Here, Entity> act) {
        before(p, middle);
        HqVisits.here(p).ifPresent(h -> {
            Voyage.town(p).filter(town -> !HqVisits.open(p, h.empire(), HqPlace.SEAT)).ifPresent(town ->
                    Relations.restore(p.server, Side.town(town.id()), Empire.side(h.empire()), new Relation(40, Stance.NEUTRAL, 0, 0, 0)));
            p.serverLevel().getEntities(p, p.getBoundingBox().inflate(12), e -> HqVisits.leads(p, e).isPresent()).stream().findFirst()
                    .ifPresentOrElse(e -> act.accept(h, e), () -> LOG.warn("Home shots: no leader of {} to talk to", h.empire()));
        });
    }

    /** Does something with the headquarters round a place, from over its middle, where it is the one the player is in. */
    private static void inside(ServerPlayer p, BlockPos middle, Consumer<HqVisits.Here> act) {
        p.teleportTo(middle.getX() + 0.5, middle.getY() + 40, middle.getZ() + 0.5);
        HqVisits.here(p).ifPresentOrElse(act, () -> LOG.warn("Home shots: no headquarters round {}", middle));
    }

    private static void view(ServerPlayer p, Vec3 from, Vec3 to) { CivShotsWorld.view(p, from.x, from.y, from.z, to.x, to.y, to.z); }

    static void server(Minecraft mc, Consumer<ServerPlayer> act) {
        var server = mc.getSingleplayerServer();
        UUID me = mc.player.getUUID();
        if (server != null) server.execute(() -> {
            try {
                act.accept(server.getPlayerList().getPlayer(me));
            } catch (RuntimeException e) {
                LOG.error("Home shots: the server's part failed", e);
            }
        });
    }
}
