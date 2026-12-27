package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.Zone;
import dev.primordia.neoforge.voyage.Interiors;
import dev.primordia.neoforge.voyage.ShipTools;
import dev.primordia.neoforge.voyage.Voyage;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/** {@code -Pshots=dress}: every kind of room of a plain ship, with what dresses them, and an item frame on a wall. */
final class DressShots {
    private DressShots() {}

    private static final int EACH = 26, FROM = 170;
    private static final String PLAIN = "m1|Haven|-,-|ward_shield|heavy_gear=101,301,206;tool_mount=204;nova_engine=110,310,120,320;far_drive=210;truss=111,311,012,412,121,321,222;"
            + "great_reactor=211;wing=9124,512;great_hold=112,312;quarters=212;galley=213;sick_bay=214;bunk_room=215,216;pen=114;bay_door=314;hardpoint=116,316;bridge=217;long_tank=221;plating=223;engine_station=224;fin=232;ward_shield=234;docking_collar=0144";

    private record View(String name, double x, double y, double z, float yaw, float pitch) {}

    private static volatile List<View> views;

    static void tick(Minecraft mc, int tick) {
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
        mc.getToasts().clear();
        var me = mc.player.getUUID();
        if (tick == 30) {
            mc.getWindow().setWindowed(1280, 720);
            mc.resizeDisplay();
            mc.options.fov().set(80);
        }
        if (tick == 40) server.execute(() -> {
            try {
                build(server.getPlayerList().getPlayer(me));
            } catch (RuntimeException | AssertionError e) {
                LogUtils.getLogger().error("Shots: no rooms to dress", e);
            }
        });
        if (tick < FROM || views == null) {
            if (tick > 600) mc.stop();
            return;
        }
        int n = (tick - FROM) / EACH, t = (tick - FROM) % EACH;
        if (n >= views.size()) {
            mc.stop();
            return;
        }
        View v = views.get(n);
        mc.options.hideGui = true;
        if (t == 0) server.execute(() -> {
            ServerPlayer p = server.getPlayerList().getPlayer(me);
            p.getAbilities().flying = true;
            p.onUpdateAbilities();
            p.teleportTo(server.getLevel(Interiors.KEY), v.x, v.y - p.getEyeHeight(), v.z, v.yaw, v.pitch);
        });
        if (t == EACH - 3) DevShots.shot(mc, "dress-" + v.name);
    }

    private static void build(ServerPlayer p) {
        p.server.overworld().setDayTime(6000);
        p.setGameMode(GameType.CREATIVE);
        List<View> all = new ArrayList<>();
        ShipLayout l = ShipLayout.decode(PLAIN).orElseThrow();
        var ship = ShipTools.forTestsShip(p, p.server.overworld(), p.blockPosition().offset(6, 0, 6), l.withName("Curlew"));
        if (!Interiors.enter(p, ship)) throw new IllegalStateException("Not let in");
        int plot = Voyage.Data.get(p.server).ship(p.getUUID()).orElseThrow().plot();
        Rooms.Corner c = Rooms.corner(plot);
        for (String world : List.of("hush", "selke", "scald", "brumal", "verdance", "loft")) dev.primordia.neoforge.voyage.Shelves.forTestsLanded(p.server, p.getUUID(), "primordia:" + world);
        all.add(new View("shelf", c.x() + 18.6, c.y() + 6.62, c.z() + 18.6, -161, 15));
        all.add(new View("quarters", c.x() + 19.35, c.y() + 6.62, c.z() + 19.45, 144, 11));
        all.add(new View("bridge", c.x() + 18.75, c.y() + 6.62, c.z() + 41, 18, 9));
        Rooms.Shell shell = Rooms.of(l);
        var level = p.server.getLevel(Interiors.KEY);
        EnumSet<Zone> seen = EnumSet.of(Zone.NONE);
        // One of each other room, from a corner of it to the middle.
        var floors = shell.looks().entrySet().stream().sorted(java.util.Comparator.comparingInt(e -> e.getKey().y() * 10000 + e.getKey().z() * 100 + e.getKey().x())).toList();
        for (var e : floors) {
            Rooms.Spot s = e.getKey();
            int x = Math.floorMod(s.x(), Rooms.ACROSS), z = Math.floorMod(s.z(), Rooms.ACROSS);
            if (x != 1 || z != 1 || s.y() % Rooms.UP != 0 || shell.at(s.x(), s.y() + 2, s.z()) != Rooms.Piece.FREE || !seen.add(e.getValue().zone())) continue;
            all.add(new View(e.getValue().zone().id, c.x() + s.x() + 0.35, c.y() + s.y() + 2.62, c.z() + s.z() + 0.35, -45, 10));
        }
        // What somebody hung up before: it is still seen.
        for (var e : shell.pieces().entrySet()) {
            Rooms.Spot s = e.getKey();
            if (e.getValue() != Rooms.Piece.WALL || shell.looks().get(new Rooms.Spot(s.x(), s.y() - 2, s.z() - 1)) == null || shell.looks().get(new Rooms.Spot(s.x(), s.y() - 2, s.z() - 1)).zone() != Zone.GALLEY
                    || shell.at(s.x(), s.y(), s.z() - 1) != Rooms.Piece.FREE || shell.at(s.x(), s.y(), s.z() - 2) != Rooms.Piece.FREE) continue;
            ItemFrame f = new ItemFrame(level, new BlockPos(c.x() + s.x(), c.y() + s.y(), c.z() + s.z() - 1), Direction.NORTH);
            f.setItem(new ItemStack(Items.CLOCK));
            level.addFreshEntity(f);
            all.add(new View("frame", c.x() + s.x() + 0.5, c.y() + s.y() + 0.6, c.z() + s.z() - 1.6, 0, 0));
            break;
        }
        views = all;
    }
}
