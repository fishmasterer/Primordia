package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.battle.Plan;
import dev.primordia.core.field.FieldLand;
import dev.primordia.neoforge.civ.field.FieldForce;
import dev.primordia.neoforge.civ.field.FieldLevel;
import dev.primordia.neoforge.civ.field.Fields;
import dev.primordia.neoforge.client.moment.MomentPlayer;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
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
 * whose player leads a town with squads on the march, an enemy army is met there first ({@link MeetShots}). In between, the battle screen
 * itself: on a whole screen, half of one as in splitscreen, and the smallest there is; then with a full field, 200 at once, and more of each side waiting;
 * and last the player's own part: a brace, a fall and the view after it.
 */
final class BattleShots {
    private BattleShots() {}

    private static final Logger LOG = LogUtils.getLogger();
    /** {@code -Pshots=orders}: only what the orders key shows, and the map, before the horn and in the battle, at each size of the window; {@code -Pshots=wheel}: the order wheel. */
    static final boolean WHEEL = "wheel".equals(System.getProperty("primordia.shots")), ORDERS = WHEEL || "orders".equals(System.getProperty("primordia.shots"));
    private static final int HORN = 200, FIRST = HORN + 300, EACH = 120, LAST = HORN + 4000;
    /** Ticks the look across the field has, with the wait before it. */
    private static final int ARRIVES = 140;
    /** Ticks after a film's place is looked for that it starts. */
    private static final int STARTS = 30;
    /** Ticks a second while a film is taken. */
    private static final float SLOW = 5;
    /** Which of the films are of the battle screen instead, at one size of the window after another. */
    private static final java.util.Set<Integer> HUDS = java.util.Set.of(6, 11, 14);
    /** In the second battle: how many a side, more than the field holds at once; when the horn sounds, and when its pictures begin: on the way, as the lines meet, and later on. */
    private static final int CROWD = 130, CROWD_HORN = 160;
    private static final int[] CROWD_AT = {CROWD_HORN + 300, CROWD_HORN + 1260, CROWD_HORN + 1500, CROWD_HORN + 1800};
    private static boolean asked, met, crowd;
    private static int tick = -1, there, over, ended, arriving;

    /** A size of the window, and the picture's name. The first is the size of the design's own picture, the second of its splitscreen. */
    private record Size(int wide, int high, String name) {}

    private static final Size[] SIZES = {new Size(1920, 1080, "whole"), new Size(1280, 1440, "split"), new Size(640, 480, "least")};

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
        if (tick == 40) server.execute(() -> fight(server.getPlayerList().getPlayer(who), 32));
        if (!FieldLevel.is(mc.level.dimension())) {
            if (there > 0 && over == 0) key(mc, PlayerFormClient.ORDERS.getKey().getValue(), false);
            if (there > 0 && ++over == 60) DevShots.shot(mc, "battle-99-back-again");
            if (over > 80 && !crowd) {
                crowd = true;
                there = over = arriving = 0;
                tick = 41; // past the first battle's beginning
                server.execute(() -> fight(server.getPlayerList().getPlayer(who), CROWD));
            } else if (over > 80 || tick > 3000) mc.stop();
            return;
        }
        // The look across the field comes first, and holds the controls.
        if (arriving < ARRIVES || MomentPlayer.playing()) {
            if (++arriving % 16 == 0 && MomentPlayer.playing()) shot(mc, (crowd ? "battle-crowd" : "battle") + "-00-arrival-" + arriving);
            ended = 0;
            return;
        }
        there++;
        // A battle is seen from behind the player's own body as they arrive. The films are from their eyes.
        if (there == 5) shot(mc, (crowd ? "battle-crowd" : "battle") + "-00-from-behind");
        if (there == 8) mc.options.setCameraType(CameraType.FIRST_PERSON);
        if (crowd) {
            crowd(mc, who);
            return;
        }
        int orders = PlayerFormClient.ORDERS.getKey().getValue();
        if (ORDERS) {
            orders(mc, who, orders);
            return;
        }
        if (there == 60) key(mc, orders, true);
        if (there == 138) key(mc, orders, false);
        // The order wheel by its keys, its plans, and then the map before the horn and in the middle of the battle.
        if (there == 142) key(mc, orders, true);
        if (there == 145) key(mc, GLFW.GLFW_KEY_TAB, true);
        if (there == 146) key(mc, GLFW.GLFW_KEY_TAB, false);
        if (there == 148 && mc.screen instanceof BattleWheelScreen w) w.padAim(0, -1);
        if (there == 164 && mc.screen instanceof BattleWheelScreen w) w.padStep(-1);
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
            if (HUDS.contains(n)) {
                screen(mc, who, since, "battle-" + (10 + n));
                return;
            }
            Film film = Film.values()[n % Film.values().length];
            // Where they fight moves, so it is looked for again just before the first picture.
            if (since == 0 || since == STARTS - 5) server.execute(() -> film(server.getPlayerList().getPlayer(who), film));
            if (since == STARTS) server.execute(() -> server.tickRateManager().setTickRate(SLOW));
            int into = since - STARTS;
            if (into >= 0 && into < film.pictures * film.every && into % film.every == 0)
                shot(mc, String.format(java.util.Locale.ROOT, "battle-%02d-%s-%02d", 10 + n, film.name().toLowerCase(java.util.Locale.ROOT), into / film.every));
            if (into == film.pictures * film.every) server.execute(() -> server.tickRateManager().setTickRate(20));
        }
        if (BattleHud.decided()) {
            if (++ended == 60 || ended == 400) shot(mc, "battle-98-tally-" + ended);
            if (ended == 420) key(mc, PlayerFormClient.ORDERS.getKey().getValue(), true); // held, it takes them home
        }
        if (there > LAST) server.execute(() -> Fields.leave(server.getPlayerList().getPlayer(who)));
    }

    private static void fight(ServerPlayer p, int each) {
        p.setGameMode(GameType.CREATIVE);
        p.getInventory().clearContent();
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(DevShots.wearing("mouth_beak", "quill_back", "leg_fast")));
        // The hexapods win easily: the first battle is theirs, and the second is lost to them.
        String us = each == CROWD ? "starter" : "hexapod", them = each == CROWD ? "hexapod" : "starter";
        LOG.info("Shots: {}", Fields.fight(p, FieldLand.MEADOW, FieldForce.sample(Presets.ALL.get(us).apply(UUID.randomUUID()), 0x3F6FD8, Plan.Nature.city(3), each, 3),
                FieldForce.sample(Presets.ALL.get(them).apply(UUID.randomUUID()), 0xC83A32, Plan.Nature.city(3), each, 3)));
    }

    /** The battle screen at each size, from the side and above, in the {@link #EACH} ticks of a film. */
    private static void screen(Minecraft mc, UUID who, int since, String name) {
        var server = mc.getSingleplayerServer();
        if (since == 0 || since == 25) server.execute(() -> follow(server.getPlayerList().getPlayer(who), 18, 7));
        int at = since / 25, into = since % 25;
        if (since == 30) server.execute(() -> server.tickRateManager().setTickRate(SLOW));
        if (at >= 1 && at <= SIZES.length) {
            Size s = SIZES[at - 1];
            if (into == 0) mc.getWindow().setWindowed(s.wide, s.high);
            if (into == 20) shot(mc, name + "-screen-" + s.name);
        }
        if (since == EACH - 5) {
            mc.getWindow().setWindowed(1280, 720);
            server.execute(() -> server.tickRateManager().setTickRate(20));
            LOG.info("Shots: the battle screen took {} ms a frame", BattleHud.cost());
        }
    }

    private static void orders(Minecraft mc, UUID who, int key) {
        var server = mc.getSingleplayerServer();
        if (there == 5) mc.options.guiScale().set(0);
        if (WHEEL) {
            if (there >= 190) seven();
            if (there == 30 || there == 110 || there == 192) mc.setScreen(new BattleWheelScreen(there != 110));
            if (mc.screen instanceof BattleWheelScreen w) {
                if (there == 32) w.padStep(1);
                if (there == 36) w.padAim(1, 0.1f);
                if (there == 112) w.padStep(-1);
                if (there == 194) w.padMore();
                if (there == 196) w.padAim(0.9f, -0.4f);
            }
            sizes(mc, there - 32, "wheel-1-pad");
            sizes(mc, there - 114, "wheel-2-plans");
            sizes(mc, there - 196, "wheel-3-more-seven");
            if (there == 274) mc.stop();
            return;
        }
        if (there == 10) server.execute(() -> look(server.getPlayerList().getPlayer(who), VIEWS[1]));
        if (there == 30 || there == 420) key(mc, key, true);
        if (there == 50) BattleOrdersClient.press(GLFW.GLFW_KEY_1);
        sizes(mc, there - 55, "orders-1");
        if (there >= 128 && there <= 135) seven();
        if (there == 135) shot(mc, "orders-1-seven");
        if (there == 140) key(mc, key, false);
        if (there == 145) mc.setScreen(new BattleMapScreen());
        sizes(mc, there - 150, "orders-2-map");
        if (there == 226) mc.setScreen(null);
        if (there == 150) server.execute(() -> Fields.soundHorn(server.getPlayerList().getPlayer(who)));
        if (there == 430 || there == 455) server.execute(() -> follow(server.getPlayerList().getPlayer(who), 18, 7));
        if (there == 458) server.execute(() -> server.tickRateManager().setTickRate(SLOW));
        sizes(mc, there - 460, "orders-3-fighting");
        if (there == 537) mc.stop();
    }

    /** As many sorts of troop as there can be, which no made-up army has: told as the server would. */
    private static void seven() {
        var rows = new ArrayList<dev.primordia.neoforge.network.FieldGroupsPayload.Row>();
        var one = BattleOrdersClient.groups().get(0);
        for (var sort : dev.primordia.core.civ.war.Troop.Group.values()) rows.add(new dev.primordia.neoforge.network.FieldGroupsPayload.Row(sort, 3 + sort.ordinal(), 9, 80, one.body(), one.deep(), one.shape(), false, false, one.told(),
                one.x() + sort.ordinal() * 6 - 18, one.y(), one.z(), sort.ordinal() == 4 ? dev.primordia.core.field.GroupMood.WAVERING : one.mood()));
        BattleOrdersClient.accept(new dev.primordia.neoforge.network.FieldGroupsPayload(rows, BattleOrdersClient.foes(), -1, 32, 32, 0, 9, List.of(), true));
    }

    /** The window at each size for 25 ticks from {@code since} 0 on, with a picture of it. */
    private static void sizes(Minecraft mc, int since, String name) {
        if (since < 0 || since >= SIZES.length * 25) return;
        Size s = SIZES[since / 25];
        if (since % 25 == 0) mc.getWindow().setWindowed(s.wide, s.high);
        if (since % 25 == 20) shot(mc, name + "-" + s.name);
    }

    /** The second battle, for how the screen holds up with a full field, and how many wait beside it. */
    private static void crowd(Minecraft mc, UUID who) {
        var server = mc.getSingleplayerServer();
        if (there == CROWD_HORN) server.execute(() -> Fields.soundHorn(server.getPlayerList().getPlayer(who)));
        for (int n = 0; n < CROWD_AT.length; n++) {
            int since = there - CROWD_AT[n];
            if (since >= 0 && since < EACH) screen(mc, who, since, "battle-crowd-" + n);
        }
        own(mc, who, there - CROWD_AT[CROWD_AT.length - 1] - EACH);
    }

    /** The player's own part, last: they brace with the use button in front of an enemy, fall, watch one group and the next, and have their own eyes back. */
    private static void own(Minecraft mc, UUID who, int at) {
        var server = mc.getSingleplayerServer();
        if (at == 1) {
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            server.execute(() -> server.getPlayerList().getPlayer(who).setGameMode(GameType.SURVIVAL));
        }
        if (at == 2 || at == 15) server.execute(() -> face(server.getPlayerList().getPlayer(who)));
        if (at == 10) mc.options.keyUse.setDown(true);
        if (at == 20) server.execute(() -> server.tickRateManager().setTickRate(SLOW));
        if (at >= 25 && at < 73 && at % 2 == 1) shot(mc, String.format(java.util.Locale.ROOT, "battle-own-brace-%02d", (at - 25) / 2));
        if (at == 30) LOG.info("Shots: the use button braces: {}", EvadeClient.state.bracing());
        if (at == 75) {
            mc.options.keyUse.setDown(false);
            server.execute(() -> {
                server.tickRateManager().setTickRate(20);
                ServerPlayer p = server.getPlayerList().getPlayer(who);
                p.hurt(p.damageSources().genericKill(), 1000);
            });
        }
        if (at == 120) shot(mc, "battle-own-fallen-1");
        if (at == 170) shot(mc, "battle-own-fallen-2-told");
        if (at == 175) KeyMapping.click(mc.options.keyAttack.getKey());
        if (at == 215) shot(mc, "battle-own-fallen-3-next");
        if (at == 220) LOG.info("Shots: the view follows a group: {}", BattleView.watches());
        if (at == 221) mc.options.keyShift.setDown(true);
        if (at == 224) mc.options.keyShift.setDown(false);
        if (at == 240) shot(mc, "battle-own-fallen-4-back");
        if (at == 245) mc.stop();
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
