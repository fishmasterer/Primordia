package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.neoforge.client.moment.VoyageMoment;
import dev.primordia.neoforge.network.HudStatePayload;
import dev.primordia.neoforge.test.FirstSpaceScene;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Outposts;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * {@code -Pshots=space}: a town's first steps in space, in real country: the ship on its pad, the climb, space, the first landing, a colony
 * by a vent, an empire's market and the first spice sale. Every step is filmed at a computer's size and a phone's with the goal showing.
 * <p>
 * A step is played with the player's own keys and clicks. One that isn't done in time is named in the log ("step … hung") and done for
 * the player, so that the ones after it are still filmed; the set always ends. It is also a part of {@code -Pshots=release}. Development only.
 */
final class FirstSpaceShots {
    private FirstSpaceShots() {}

    private static final Logger LOG = LogUtils.getLogger();
    /** How long a step done for the player may take to show, and how long a picture waits after a change of size. */
    private static final int AFTER_FORCE = 400, SETTLE = 30, RESIZE = 12;
    /** Ticks between two pictures of a scene that plays, and the longest one is waited for. */
    private static final int SCENE = 30, LONGEST = 600;

    /**
     * One step. {@code begin} starts it, {@code keys} runs each tick until it is over, {@code done} is asked of the server, and {@code force}
     * does it for the player after {@code limit} ticks.
     */
    private record Step(String name, int limit, Runnable begin, Runnable keys, Predicate<ServerPlayer> done, Runnable force) {}

    private static final List<Step> STEPS = new ArrayList<>();
    private static int step = -1, t, hung;
    /** The window as it was before, and how long the way home has taken. */
    private static int wide, high, leaving;
    private static boolean forced;
    /** How long this step's scene has played. */
    private static int scene, played;
    /** Ticks since the step was over, or -1 while it runs. */
    private static int over = -1;
    /** The last step the server has called done. Written by its thread. */
    private static volatile int met = -1;
    @Nullable private static volatile BlockPos site;
    @Nullable private static volatile FirstSpaceScene.Buyer buyer;

    /** One client tick in the world. True once all is filmed. */
    static boolean run(Minecraft mc) {
        if (STEPS.isEmpty()) script(mc);
        if (step < 0) {
            mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
            wide = mc.getWindow().getWidth();
            high = mc.getWindow().getHeight();
            size(mc, false);
            next(mc);
            return false;
        }
        if (leaving > 0) return leaving++ > 100;
        Step s = STEPS.get(step);
        mc.getToasts().clear();
        t++;
        if (over < 0) {
            tried(s, s.keys);
            if (VoyageMoment.due()) played++; // a scene before the step is seen to be done is not the step's fault
            int n = step;
            if (t % 10 == 0) server(mc, p -> { if (s.done.test(p)) met = n; });
            if (met == step) over = 0;
            else if (!forced && t >= s.limit + played) {
                hung++;
                LOG.warn("Space shots: step {} \"{}\" hung after {} ticks, so it is done for the player", step + 1, s.name, t);
                forced = true;
                t = 0;
                release(mc);
                tried(s, s.force);
            } else if (forced && t >= AFTER_FORCE) {
                LOG.error("Space shots: step {} \"{}\" could not be done at all; what comes next is filmed as it is", step + 1, s.name);
                over = 0;
            }
            return false;
        }
        String name = String.format("space-%02d-%s", step + 1, s.name.replace(' ', '-'));
        // A scene is played to its end, or the next step would cut it off.
        if (VoyageMoment.due() && scene < LONGEST) {
            if (scene == 0) release(mc);
            if (++scene % SCENE == 0) DevShots.shot(mc, name + "-scene-" + scene / SCENE);
            return false;
        }
        over++;
        if (over == 1) release(mc);
        if (over == SETTLE) {
            DevShots.shot(mc, name + "-computer");
            HudStatePayload hud = ClientState.hud;
            LOG.info("Space shots: {} filmed, the screen's goal is {}", name, hud == null ? "none" : hud.stage());
            server(mc, p -> LOG.info("Space shots: {} on the server: goal \"{}\", at {} {}", name, FirstSpaceScene.goal(p), p.level().dimension().location(), p.blockPosition()));
            size(mc, true);
        }
        if (over == SETTLE + RESIZE) {
            DevShots.shot(mc, name + "-phone");
            size(mc, false);
        }
        if (over < SETTLE + 2 * RESIZE) return false;
        if (step + 1 < STEPS.size()) {
            next(mc);
            return false;
        }
        LOG.info("Space shots: over, {} of {} steps hung", hung, STEPS.size());
        // Home again and as before, for whatever the release tour films next.
        command(mc, "primordia test god");
        command(mc, "gamemode creative");
        server(mc, dev.primordia.neoforge.voyage.SpaceTests::goHome);
        mc.getWindow().setWindowed(wide, high);
        leaving = 1;
        return false;
    }

    private static void script(Minecraft mc) {
        Runnable none = () -> {};
        add("on the pad", 1200, () -> {
            command(mc, "primordia test god");
            command(mc, "time set 6000");
            server(mc, p -> LOG.info("Space shots: the town: {}", FirstSpaceScene.town(p)));
        }, none, p -> FirstSpaceScene.ship(p).isPresent(), () -> server(mc, FirstSpaceScene::town));
        add("at the helm", 100, () -> {
            command(mc, "gamemode survival");
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            server(mc, FirstSpaceScene::board);
        }, none, FirstSpaceScene::aboard, () -> server(mc, FirstSpaceScene::board));
        add("first launch", 600, none, () -> mc.options.keyJump.setDown(true), p -> p.getY() > 150 || Deep.is(p.level()), () -> lift(mc, 180));
        add("in space", 1200, none, () -> mc.options.keyJump.setDown(true), p -> Deep.is(p.level()) && FirstSpaceScene.aboard(p), () -> lift(mc, dev.primordia.core.galaxy.DeepRules.LEAVE + 2));
        add("over the first world", 1200, () -> server(mc, p -> LOG.info("Space shots: the way down: {}", FirstSpaceScene.arrive(p))), none, p -> FirstSpaceScene.there(p) && FirstSpaceScene.aboard(p),
                () -> server(mc, p -> {
                    LOG.info("Space shots: on foot instead: {}", dev.primordia.neoforge.voyage.SpaceTests.setUp(p, "planet"));
                }));
        add("first landing", 900, none, () -> mc.options.keySprint.setDown(true), p -> FirstSpaceScene.there(p) && FirstSpaceScene.ship(p).filter(s -> s.level() == p.level() && s.onGround()).isPresent(),
                () -> server(mc, FirstSpaceScene::setDown));
        add("by the vent", 600, () -> {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            server(mc, p -> {
                site = FirstSpaceScene.vent(p).orElse(null);
                LOG.info("Space shots: the colony's ground: {}", site);
            });
        }, none, p -> site != null && !p.isPassenger(), () -> server(mc, p -> site = FirstSpaceScene.vent(p).orElse(null)));
        add("first colony", 200, none, () -> {
            BlockPos at = site;
            if (at != null && t % 40 == 5) mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
        }, p -> !FirstSpaceScene.colonies(p).isEmpty(), () -> server(mc, p -> {
            BlockPos at = site;
            LOG.info("Space shots: the colony was refused as {}", Outposts.found(p, p.serverLevel(), at == null ? p.blockPosition().north(2) : at));
        }));
        add("at the buyer's star", 1200, () -> {
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            server(mc, FirstSpaceShots::toBuyer);
        }, none, p -> buyer != null && FirstSpaceScene.at(p, buyer), () -> server(mc, FirstSpaceShots::toBuyer));
        add("the market", 200, () -> server(mc, FirstSpaceShots::hail), none, p -> mc.screen instanceof HailScreen, () -> server(mc, FirstSpaceShots::hail));
        add("first sale", 200, () -> {
            if (mc.screen instanceof HailScreen s) s.devTab(0);
        }, () -> {
            FirstSpaceScene.Buyer b = buyer;
            if (b != null && t % 60 == 20) PacketDistributor.sendToServer(new VoyagePayloads.EnvoyAct(b.place(), "sell", b.spice().id));
        }, FirstSpaceScene::sold, () -> server(mc, p -> {
            FirstSpaceScene.Buyer b = buyer;
            LOG.info("Space shots: sold by hand: {}", b != null && Empires.act(p, b.place(), "sell", b.spice().id, false));
        }));
        // The tracker looks again every few seconds: long enough for the next goal to be told.
        add("the next goal", 300, () -> mc.setScreen(null), none, p -> t > 120, none);
        // The colony again, with a few buildings up.
        add("a colony that stands", 400, () -> server(mc, FirstSpaceScene::toColony), () -> {
            if (t % 80 == 60) server(mc, FirstSpaceScene::build);
        }, FirstSpaceScene::stands, () -> server(mc, FirstSpaceScene::build));
        for (String page : new String[]{"spice", "world", "build", "quiet"})
            add("the colony " + page, 200, () -> server(mc, FirstSpaceScene::useColony), () -> {
                if (t > 20 && mc.screen instanceof ColonySceneScreen s && !s.chosen().equals(page)) s.show(page);
            }, p -> t > 30 && mc.screen instanceof ColonySceneScreen s && s.chosen().equals(page), () -> server(mc, FirstSpaceScene::useColony));
        for (String kind : new String[]{"workshop", "house", "watchtower"})
            add("what to build " + kind, 200, () -> { if (mc.screen instanceof ColonySceneScreen s) s.send("plan", ""); }, () -> {
                if (mc.screen instanceof ColonyBuildScreen s && !s.chosen().equals(kind)) s.show(kind);
            }, p -> t > 30 && mc.screen instanceof ColonyBuildScreen s && s.chosen().equals(kind), none);
        add("a living world", 200, () -> {
            mc.setScreen(null);
            server(mc, FirstSpaceScene::live);
        }, none, p -> t > 40 || VoyageMoment.due(), none);
    }

    private static void toBuyer(ServerPlayer p) {
        if (buyer == null) buyer = FirstSpaceScene.buyer(p).orElse(null);
        FirstSpaceScene.Buyer b = buyer;
        LOG.info("Space shots: the buyer is {}: {}", b, b == null ? "nobody buys spice" : FirstSpaceScene.carry(p, b));
    }

    private static void hail(ServerPlayer p) {
        FirstSpaceScene.Buyer b = buyer;
        if (b != null) Empires.open(p, b.place());
    }

    /** Puts the ship at a height with the pilot aboard. */
    private static void lift(Minecraft mc, double y) {
        server(mc, p -> {
            if (!FirstSpaceScene.aboard(p)) FirstSpaceScene.board(p);
            if (p.getVehicle() != null) p.getVehicle().teleportTo(p.getX(), y, p.getZ());
        });
    }

    private static void add(String name, int limit, Runnable begin, Runnable keys, Predicate<ServerPlayer> done, Runnable force) {
        STEPS.add(new Step(name, limit, begin, keys, done, force));
    }

    private static void next(Minecraft mc) {
        step++;
        t = 0;
        over = -1;
        forced = false;
        scene = played = 0;
        LOG.info("Space shots: step {} \"{}\"", step + 1, STEPS.get(step).name);
        tried(STEPS.get(step), STEPS.get(step).begin);
    }

    private static void tried(Step s, Runnable part) {
        try {
            part.run();
        } catch (RuntimeException e) {
            if (t % 100 == 0) LOG.error("Space shots: \"{}\" failed", s.name, e);
        }
    }

    private static void release(Minecraft mc) {
        mc.options.keyJump.setDown(false);
        mc.options.keySprint.setDown(false);
    }

    private static void command(Minecraft mc, String line) {
        mc.player.connection.sendCommand(line);
    }

    private static void server(Minecraft mc, Consumer<ServerPlayer> job) {
        var server = mc.getSingleplayerServer();
        var me = mc.player.getUUID();
        if (server != null) server.execute(() -> {
            ServerPlayer p = server.getPlayerList().getPlayer(me);
            try {
                if (p != null) job.accept(p);
            } catch (RuntimeException e) {
                LOG.error("Space shots: a server job failed", e);
            }
        });
    }

    private static void size(Minecraft mc, boolean phone) {
        mc.getWindow().setWindowed(phone ? 1600 : 1920, phone ? 720 : 1080);
        mc.options.guiScale().set(phone ? 4 : 3);
        mc.resizeDisplay();
    }
}
