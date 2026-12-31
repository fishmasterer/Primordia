package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.voyage.ShipDoor;
import dev.primordia.core.voyage.ship.Lamps;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.client.ground.ShaderPack;
import dev.primordia.neoforge.voyage.Doorways;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Interiors;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.ShipTools;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * {@code -Pshots=packs}: what a shader pack makes of the mod: a ship by day and night, its open door from both sides, its rooms, their
 * windows in space, space itself and planets' skies. With Iris, Sodium and a pack in {@code run} ({@code docs/shader-packs.md}) each is
 * taken with the pack ({@code pack-}) and then without ({@code plain-}). {@code SHOT_ONLY=door}: only the pictures whose name begins so.
 */
final class PackShots {
    private PackShots() {}

    private static final org.slf4j.Logger LOG = LogUtils.getLogger();
    /** One picture: what is set up on the server, and what is told to this client on each tick. */
    private record Scene(String name, int ticks, Step setup, Runnable each) {
        Scene(String name, int ticks, Step setup) {
            this(name, ticks, setup, () -> {});
        }
    }

    private interface Step {
        void run(MinecraftServer server, ServerPlayer p);
    }

    private static final ShipLayout SHIP = ShipLayout.decode("m1|Long Table|-,-|ward_shield|landing_gear=201,205;far_drive=210;gale_engine=111,311,221;twin_reactor=211;truss=112,312,113,213;tank=212;"
            + "wing=0134,413;hold=313;cabin=114,214,215;bay_door=314;hardpoint=115,315;cockpit=216;ward_shield=223;engine_station=224;fin=231;docking_collar=0144").orElseThrow();
    /** How many pictures the game must have drawn since a scene was set up: a machine without a graphics card is slow at it. */
    private static final int FRAMES = 6;
    private static final int Y = -60;
    private static ShipEntity ship;
    private static volatile Vec3 space = Vec3.ZERO;

    private static final List<Scene> SCENES = scenes();
    private static int at = -1, waited;
    private static long frame;
    private static boolean plain;

    private static void look(ServerPlayer p, double x, double y, double z, double tx, double ty, double tz) {
        CivShotsWorld.view(p, x, y, z, tx, ty, tz);
    }

    /** Stands someone so far out of a doorway, looking into it. */
    private static void before(ServerPlayer p, ShipDoor.Frame f, double out, double across) {
        double[] a = f.at(out, across, 0), b = f.at(0, 0, 1.4);
        look(p, a[0], a[1], a[2], b[0], b[1], b[2]);
    }

    private static List<Scene> scenes() {
        List<Scene> all = new ArrayList<>();
        all.add(new Scene("hull-day", 120, (server, p) -> {
            var level = server.overworld();
            p.setGameMode(GameType.CREATIVE);
            level.setDayTime(4000);
            if (ship == null) {
                level.setChunkForced(6, 6, true);
                ship = ShipTools.forTestsShip(p, level, new BlockPos(100, Y, 100), SHIP);
                ship.forTestsLanded();
            }
            p.teleportTo(level, 112, Y, 84, 0, 0);
            look(p, 114, Y + 3, 84, 100, Y + 5, 100);
        }));
        all.add(new Scene("hull-night", 40, (server, p) -> {
            server.overworld().setDayTime(18000);
            for (int i = 0; i < 3; i++) server.overworld().setBlockAndUpdate(new BlockPos(108, Y + i, 90), net.minecraft.world.level.block.Blocks.GLOWSTONE.defaultBlockState());
        }));
        all.add(new Scene("door-outside", 120, (server, p) -> {
            server.overworld().setDayTime(4000);
            before(p, Doorways.forTestsHull(ship), 3.2, 0.7);
        }));
        all.add(new Scene("door-near", 30, (server, p) -> before(p, Doorways.forTestsHull(ship), 1.2, 0)));
        all.add(new Scene("door-inside", 140, (server, p) -> {
            Interiors.enter(p, ship);
            Rooms.Entry in = Rooms.of(SHIP).entry();
            Rooms.Corner c = Rooms.corner(Rooms.plotAt(p.getBlockX(), p.getBlockZ()));
            before(p, ShipDoor.inWall(c.x() + in.x(), c.y() + in.y(), c.z() + in.z(), in.yaw()), -2.8, 0.5);
        }));
        all.add(new Scene("lamp", 40, (server, p) -> {
            Rooms.Corner c = Rooms.corner(Rooms.plotAt(p.getBlockX(), p.getBlockZ()));
            double x = c.x() + 2 * 5, y = c.y() + 4, z = c.z() + 5 * 5; // the cabin at 1, 1, 4
            look(p, x + 1.3, y + 1, z + 1.3, x + Lamps.X + 1, y + Rooms.UP, z + Lamps.Z + 1);
        }));
        all.add(window("window-space", 0));
        all.add(window("window-planet", 60));
        all.add(new Scene("space", 120, (server, p) -> {
            before(server);
            ServerPlayer q = p;
            q.setGameMode(GameType.SPECTATOR);
            var deep = server.getLevel(Deep.KEY);
            q.teleportTo(deep, space.x, space.y, space.z, 0, 0);
            BlockPos by = BlockPos.containing(space.x + 7, space.y - 1, space.z + 22);
            if (deep.getBlockState(by.offset(-12, 0, -4)).isAir()) {
                ShipTools.forTestsShip(q, deep, by, SHIP).setNoGravity(true);
                for (int i = 0; i < 27; i++) deep.setBlockAndUpdate(by.offset(-12 + i % 3, i / 9, -4 + i / 3 % 3), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            }
            Deep.show(q, Galaxies.galaxy(server).home());
        }));
        all.add(new Scene("space-sun", 30, (server, p) -> p.teleportTo(p.serverLevel(), p.getX(), p.getY(), p.getZ(), sunward(p), 0)));
        all.add(planet("sky-hush", "hush", 3000));
        all.add(planet("sky-scald-dusk", "scald", 12600));
        all.add(planet("sky-brumal", "brumal", 11000));
        String only = System.getenv("SHOT_ONLY");
        if (only != null) all.removeIf(s -> !s.name.startsWith(only));
        return all;
    }

    private static float sunward(ServerPlayer p) {
        var sun = Deep.bodies(p.server, Galaxies.galaxy(p.server).home()).stream().filter(b -> !b.planet()).findFirst().orElseThrow();
        return (float) Math.toDegrees(Math.atan2(-(sun.x() - p.getX()), sun.z() - p.getZ()));
    }

    /** Works out a place before the first planet of the home star. */
    private static void before(MinecraftServer server) {
        var b = Deep.bodies(server, Galaxies.galaxy(server).home()).stream().filter(x -> x.planet()).findFirst().orElseThrow();
        space = new Vec3(b.x() - b.radius(), b.y() - b.radius() * 0.3, b.z() - b.radius() * 4);
    }

    private static Scene planet(String name, String dim, int time) {
        return new Scene(name, 100, (server, p) -> {
            p.setGameMode(GameType.SPECTATOR);
            server.overworld().setDayTime(time);
            p.teleportTo(server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("primordia", dim))),
                    0, 120, 0, time < 6000 ? -90 : 90, -20);
        });
    }

    /** Out of the cockpit of a ship in space. */
    private static Scene window(String name, float yaw) {
        return new Scene(name, 90, (server, p) -> {
            before(server);
            Interiors.forTestsRoom(p, 900, SHIP);
            Rooms.Corner c = Rooms.corner(900);
            p.teleportTo(p.serverLevel(), c.x() + 3 * 5 + 4.3, c.y() + 4 + 1, c.z() + 7 * 5 + 1.3, 16, 6);
            Deep.show(p, Galaxies.galaxy(server).home());
        }, () -> RideClient.ride(new VoyagePayloads.Ride(Level.OVERWORLD.location(), space.x, space.y, space.z, yaw, 1, VoyagePayloads.Ride.SPACE | VoyagePayloads.Ride.PILOT, 0, 0, 0, 0.72f, 0.45f, "Tau Mirel", 0, 0, 0,
                net.minecraft.world.level.dimension.BuiltinDimensionTypes.OVERWORLD_EFFECTS, 0x78A7FF, 0xC0D8FF)));
    }

    static void tick(Minecraft mc, int tick) {
        var server = mc.getSingleplayerServer();
        if (server == null || tick < 60 || at >= SCENES.size()) return;
        mc.options.hideGui = true;
        if (at >= 0) {
            Scene s = SCENES.get(at);
            s.each.run();
            if (++waited < s.ticks || frames - frame < FRAMES) return;
            DevShots.shot(mc, (plain ? "plain-" : "pack-") + s.name);
            LOG.info("Shots: {} with a pack {}, {} frames a second", s.name, ShaderPack.on(), mc.getFps());
        }
        if (++at >= SCENES.size()) {
            if (plain || !ShaderPack.on() || System.getenv("SHOT_PACK_ONLY") != null) {
                mc.stop();
                return;
            }
            plain = true;
            at = 0;
            packOff();
        }
        waited = 0;
        frame = frames;
        Scene s = SCENES.get(at);
        server.execute(() -> {
            try {
                s.setup.run(server, server.getPlayerList().getPlayer(mc.player.getUUID()));
            } catch (RuntimeException x) {
                LOG.error("Shots: {} could not be set up", s.name, x);
            }
        });
    }

    private static long frames;

    @net.neoforged.fml.common.EventBusSubscriber(modid = dev.primordia.neoforge.Primordia.MODID, value = net.neoforged.api.distmarker.Dist.CLIENT)
    static final class Frames {
        @net.neoforged.bus.api.SubscribeEvent
        static void drawn(net.neoforged.neoforge.client.event.RenderFrameEvent.Post e) {
            frames++;
        }
    }

    private static void packOff() {
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Object config = api.getMethod("getConfig").invoke(api.getMethod("getInstance").invoke(null));
            Class.forName("net.irisshaders.iris.api.v0.IrisApiConfig").getMethod("setShadersEnabledAndApply", boolean.class).invoke(config, false);
        } catch (ReflectiveOperationException x) {
            LOG.error("Shots: the pack could not be turned off", x);
        }
    }
}
