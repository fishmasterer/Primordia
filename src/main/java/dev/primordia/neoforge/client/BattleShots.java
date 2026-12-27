package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.battle.Plan;
import dev.primordia.core.field.FieldLand;
import dev.primordia.neoforge.civ.field.FieldForce;
import dev.primordia.neoforge.civ.field.FieldLevel;
import dev.primordia.neoforge.civ.field.Fields;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * {@code -Pshots=battle}: two armies of 32 form up, the leader's order screen, wheel and map, and their battle: where the lines
 * meet, in short films of pictures, every few seconds until one side is gone: from beside the two nearest each other, face to face
 * with an enemy, and from further off. The game runs slowly while a film is taken, so that each step of a blow is seen. With a world in {@code run/saves/primordia-old}
 * whose player leads a town with squads on the march, an enemy army is met there first ({@link MeetShots}).
 */
final class BattleShots {
    private BattleShots() {}

    private static final Logger LOG = LogUtils.getLogger();
    private static final int HORN = 200, FIRST = HORN + 300, EACH = 120, LAST = HORN + 4000;
    /** Ticks after a film's place is looked for that it starts. */
    private static final int STARTS = 30;
    /** Ticks a second while a film is taken. */
    private static final float SLOW = 5;
    private static boolean asked, met;
    private static int tick = -1, there, over;

    /** Where to look from and at before the horn, beside the field's middle, when, and the picture's name. */
    private record View(int at, double x, double up, double z, double tx, double tz, String name) {}

    private static final View[] VIEWS = {new View(20, 0, 3, -84, 0, 0, "battle-01-forming"), new View(90, 0, 4, -80, 0, -50, "battle-02-orders")};

    private record Shot(int at, String name) {}

    private static final Shot[] SCREENS = {new Shot(156, "battle-03-wheel"), new Shot(174, "battle-04-plans"), new Shot(190, "battle-05-map"), new Shot(FIRST + EACH * 5 + 95, "battle-06-map-fighting")};

    /** One client tick. False while there is no world yet and none is there to open: then a flat one is made. */
    static boolean tick(Minecraft mc) {
        if (!asked && Files.isDirectory(mc.gameDirectory.toPath().resolve("saves").resolve(CivShots.WORLD))) {
            if (mc.screen instanceof AccessibilityOnboardingScreen) mc.setScreen(new TitleScreen());
            else if (mc.screen instanceof TitleScreen) {
                asked = true;
                mc.createWorldOpenFlows().openWorld(CivShots.WORLD, () -> mc.setScreen(new TitleScreen()));
            }
            return true;
        }
        if (asked && mc.screen instanceof BackupConfirmScreen) MeetShots.press(mc, "I know");
        if (mc.player == null || mc.level == null || tick < 0 && mc.screen != null) return asked;
        tick++;
        if (tick == 0) {
            mc.options.renderDistance().set(12);
            mc.getWindow().setWindowed(1280, 720);
        }
        if (asked && !met) {
            met = MeetShots.tick(mc);
            if (met) tick = 0;
            return true;
        }
        battle(mc);
        return true;
    }

    private static void battle(Minecraft mc) {
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        UUID who = mc.player.getUUID();
        BattleOrdersClient.pictures = true;
        if (tick == 40) server.execute(() -> {
            ServerPlayer p = server.getPlayerList().getPlayer(who);
            p.setGameMode(GameType.CREATIVE);
            LOG.info("Shots: {}", Fields.fight(p, FieldLand.MEADOW, FieldForce.sample(Presets.ALL.get("hexapod").apply(UUID.randomUUID()), 0x3F6FD8, Plan.Nature.city(3, 0.8), 32, 3),
                    FieldForce.sample(Presets.ALL.get("starter").apply(UUID.randomUUID()), 0xC83A32, Plan.Nature.city(3, 0.8), 32, 3)));
        });
        if (!FieldLevel.is(mc.level.dimension())) {
            if (there > 0 && ++over == 60) DevShots.shot(mc, "battle-99-back-again");
            if (over > 80 || tick > 3000) mc.stop();
            return;
        }
        there++;
        int orders = PlayerFormClient.ORDERS.getKey().getValue();
        if (there == 60) key(mc, orders, true);
        if (there == 138) key(mc, orders, false);
        // The order wheel by its keys, its plans, and then the map before the horn and in the middle of the battle.
        if (there == 142) key(mc, orders, true);
        if (there == 145) key(mc, GLFW.GLFW_KEY_TAB, true);
        if (there == 146) key(mc, GLFW.GLFW_KEY_TAB, false);
        if (there == 148 && mc.screen instanceof BattleWheelScreen w) w.padAim(0, -1);
        if (there == 164 && mc.screen instanceof BattleWheelScreen w) w.padPlans();
        if (there == 176) key(mc, orders, false);
        if (there == 177) LOG.info("Shots: the orders key let go: screen {}, still held {}", mc.screen, PlayerFormClient.ORDERS.isDown());
        if (there == 178 || there == FIRST + EACH * 5 + 80) mc.setScreen(new BattleMapScreen());
        if (there == 196 || there == FIRST + EACH * 5 + 100) mc.setScreen(null);
        for (Shot s : SCREENS) if (there == s.at) DevShots.shot(mc, s.name);
        for (View v : VIEWS) {
            if (there == v.at) server.execute(() -> look(server.getPlayerList().getPlayer(who), v));
            if (there == v.at + 40) shot(mc, v.name);
        }
        if (there == HORN) server.execute(() -> Fields.soundHorn(server.getPlayerList().getPlayer(who)));
        if (there >= FIRST) {
            int since = (there - FIRST) % EACH, n = (there - FIRST) / EACH;
            Film film = Film.values()[n % Film.values().length];
            // Where they fight moves, so it is looked for again just before the first picture.
            if (since == 0 || since == STARTS - 5) server.execute(() -> film(server.getPlayerList().getPlayer(who), film));
            if (since == STARTS) server.execute(() -> server.tickRateManager().setTickRate(SLOW));
            int into = since - STARTS;
            if (into >= 0 && into < film.pictures * film.every && into % film.every == 0)
                shot(mc, String.format(java.util.Locale.ROOT, "battle-%02d-%s-%02d", 10 + n, film.name().toLowerCase(java.util.Locale.ROOT), into / film.every));
            if (into == film.pictures * film.every) server.execute(() -> server.tickRateManager().setTickRate(20));
        }
        if (there > LAST) mc.stop();
    }

    /** A key pressed or let go as a hand would. */
    private static void key(Minecraft mc, int key, boolean down) {
        mc.keyboardHandler.keyPress(mc.getWindow().getWindow(), key, 0, down ? GLFW.GLFW_PRESS : GLFW.GLFW_RELEASE, 0);
    }

    private static void shot(Minecraft mc, String name) {
        LOG.info("Shots: {} at {} frames a second", name, mc.getFps());
        DevShots.shot(mc, name);
    }

    /** What a film is of, how many pictures it has and the ticks between them. Close to, every tick, to be played back at the speed of the game. */
    private enum Film {
        CLOSE(60, 1), FACE(12, 3), NEAR(60, 1), FAR(12, 6);

        final int pictures, every;

        Film(int pictures, int every) {
            this.pictures = pictures;
            this.every = every;
        }
    }

    private static void film(ServerPlayer p, Film film) {
        switch (film) {
            case CLOSE -> follow(p, 4, 1);
            case NEAR -> follow(p, 7, 3);
            case FAR -> follow(p, 16, 8);
            case FACE -> face(p);
        }
    }

    /** In front of the nearest enemy, close enough that it strikes at whoever looks. */
    private static void face(ServerPlayer p) {
        if (!(p.level() instanceof FieldLevel field)) return;
        CreatureEntity foe = null;
        for (var e : field.getAllEntities())
            if (e instanceof CreatureEntity c && c.isAlive() && !c.isDowned() && Fields.foes(p, c).orElse(false) && (foe == null || c.distanceToSqr(p) < foe.distanceToSqr(p))) foe = c;
        if (foe == null) return;
        Vec3 at = foe.position(), way = Vec3.directionFromRotation(0, foe.yBodyRot).scale(2.5);
        double x = at.x + way.x, z = at.z + way.z;
        double y = field.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
        CivShotsWorld.view(p, x, y, z, at.x, at.y + 1, at.z);
    }

    /** Beside the two nearest each other of the two sides who still stand, looking at the ground between them. */
    private static void follow(ServerPlayer p, double off, double up) {
        if (!(p.level() instanceof FieldLevel field)) return;
        List<CreatureEntity> standing = new ArrayList<>();
        int down = 0;
        for (var e : field.getAllEntities()) if (e instanceof CreatureEntity c && c.isAlive()) {
            if (c.isDowned()) down++;
            else standing.add(c);
        }
        CreatureEntity a = null, b = null;
        for (CreatureEntity c : standing) for (CreatureEntity d : standing)
            if (Fields.foes(c, d).orElse(false) && (a == null || c.distanceToSqr(d) < a.distanceToSqr(b))) {
                a = c;
                b = d;
            }
        if (a == null) {
            LOG.info("Shots: one side is gone, {} still stand and {} lie", standing.size(), down);
            return;
        }
        Vec3 mid = a.position().add(b.position()).scale(0.5), way = b.position().subtract(a.position());
        double d = Math.max(0.01, Math.hypot(way.x, way.z)), x = mid.x - way.z / d * off, z = mid.z + way.x / d * off;
        LOG.info("Shots: {} stand and {} lie, the nearest foes {} blocks apart", standing.size(), down, String.format(java.util.Locale.ROOT, "%.1f", d));
        double y = Math.max(mid.y, field.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(x), (int) Math.floor(z))) + up;
        CivShotsWorld.view(p, x, y, z, mid.x, mid.y + 1, mid.z);
    }

    private static void look(ServerPlayer p, View v) {
        if (!(p.level() instanceof FieldLevel field)) return;
        double mx = Fields.forTestsMiddle(p);
        double y = field.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) (mx + v.x), (int) v.z) + v.up;
        double ty = field.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) (mx + v.tx), (int) v.tz) + 1;
        CivShotsWorld.view(p, mx + v.x, y, v.z, mx + v.tx, ty, v.tz);
    }
}
