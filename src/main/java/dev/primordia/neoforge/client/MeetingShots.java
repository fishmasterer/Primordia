package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.voyage.errand.Errand;
import dev.primordia.neoforge.test.MeetingScene;
import dev.primordia.neoforge.voyage.Hulks.HulkEntity;
import dev.primordia.neoforge.voyage.ShipHails;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * {@code -Pshots=meetings}: who is met in space: the talk with a freighter, a settler ship and a patrol after stolen spice, a war fleet, an
 * empire's ships at its headquarters with one leaving, a pact's freighter landing, and a boarding from the collar to the hulk
 * (docs/empires-and-spice.md, docs/shipyard.md). Each at a computer's size and a phone's.
 * <p>
 * A step that isn't done in time is named in the log ("hung") and done for the player, so the set always ends; it leaves the player, the
 * window and the world's empires as they were. It is also a part of {@code -Pshots=release}. Development only.
 */
final class MeetingShots {
    private MeetingShots() {}

    private static final Logger LOG = LogUtils.getLogger();
    /** How long a step done for the player may take, and ticks the window needs after a change of size. */
    private static final int AFTER_FORCE = 200, RESIZE = 12;

    /**
     * One step. {@code act} starts it, {@code keys} runs each tick until the server says it is {@code done}, and {@code force} does it for the
     * player after {@code limit} ticks. Then {@code keep}, where the camera stays, for {@code settle} ticks and while pictures are taken, if any are.
     */
    private record Step(String name, int limit, Consumer<ServerPlayer> act, Runnable keys, Predicate<ServerPlayer> done, Consumer<ServerPlayer> force, int settle, boolean film,
                        @Nullable Function<ServerPlayer, Optional<MeetingScene.View>> keep) {}

    private static final List<Step> STEPS = new ArrayList<>();
    private static final Consumer<ServerPlayer> NOTHING = p -> {};
    private static int at = -1, t, over = -1, hung, pictures;
    private static boolean forced;
    /** The last step that was done. Written by the server's thread, as is the next. */
    private static volatile int met = -1;
    private static volatile boolean fine;

    /** The window and the view as they were. */
    private static int wide, high, scale;
    private static boolean bare;
    private static CameraType camera;

    /** One client tick in the world. True once all is filmed. */
    static boolean run(Minecraft mc) {
        mc.getToasts().clear();
        if (at < 0) {
            script(mc);
            wide = mc.getWindow().getWidth();
            high = mc.getWindow().getHeight();
            scale = mc.options.guiScale().get();
            bare = mc.options.hideGui;
            camera = mc.options.getCameraType();
            mc.options.hideGui = false;
            mc.setScreen(null);
            size(mc, false);
            next(mc);
            return false;
        }
        if (at >= STEPS.size()) return true;
        Step s = STEPS.get(at);
        t++;
        if (over < 0) {
            tried(s, s.keys);
            int n = at;
            if (t % 5 == 0) server(mc, p -> { if (s.done.test(p)) met = n; });
            if (met == n) {
                over = 0;
                release(mc);
            } else if (!forced && t >= s.limit) {
                hung++;
                LOG.warn("Meeting shots: step {} \"{}\" hung after {} ticks, so it is done for the player", at + 1, s.name, t);
                forced = true;
                t = 0;
                release(mc);
                server(mc, s.force);
            } else if (forced && t >= AFTER_FORCE) {
                LOG.error("Meeting shots: step {} \"{}\" could not be done at all; what comes next is filmed as it is", at + 1, s.name);
                over = 0;
            }
            return false;
        }
        if (s.keep != null && over % 2 == 0) server(mc, p -> s.keep.apply(p).ifPresent(v -> MeetingScene.fly(p, v.from(), v.to())));
        over++;
        String name = "meetings-" + s.name.replace(' ', '-');
        if (s.film && over == s.settle + 1) {
            DevShots.shot(mc, name + "-computer");
            size(mc, true);
        }
        if (s.film && over == s.settle + 1 + RESIZE) {
            DevShots.shot(mc, name + "-phone");
            pictures += 2;
            size(mc, false);
        }
        if (over <= s.settle + (s.film ? 1 + 2 * RESIZE : 0)) return false;
        return !next(mc);
    }

    private static void script(Minecraft mc) {
        step("somebody to meet", 200, p -> LOG.info("Meeting shots: {}", MeetingScene.begin(p)), () -> {}, p -> true, NOTHING, 20, false);
        // Beside the way of a ship that is out, and then into one's own.
        step("in the deep", 200, p -> MeetingScene.meet(p, Errand.Kind.FREIGHT), () -> {}, p -> Deep.is(p.level()), NOTHING, 80, false);
        step("at the helm", 200, MeetingScene::seat, () -> {}, MeetingScene::seated, MeetingScene::seat, 40, false);
        hail(mc, "a freighter", Errand.Kind.FREIGHT);
        hail(mc, "a settler ship", Errand.Kind.SETTLERS);
        hail(mc, "a patrol after stolen spice", Errand.Kind.PATROL);

        step("on foot", 100, p -> {
            MeetingScene.leaveShip(p);
            MeetingScene.meet(p, Errand.Kind.FLEET);
        }, () -> mc.setScreen(null), p -> true, NOTHING, 20, false);
        STEPS.add(new Step("a war fleet", 400, p -> MeetingScene.meet(p, Errand.Kind.FLEET), () -> {}, p -> MeetingScene.formation(p.server).isPresent(), p -> MeetingScene.meet(p, Errand.Kind.FLEET), 60, true,
                p -> MeetingScene.formation(p.server)));

        step("to a headquarters", 6000, MeetingScene::toStation, () -> {}, MeetingScene::lying, NOTHING, 100, false);
        STEPS.add(new Step("ships at a headquarters", 100, NOTHING, () -> {}, p -> MeetingScene.berths(p.server).isPresent(), NOTHING, 100, true, p -> MeetingScene.berths(p.server)));
        step("one leaves", 400, p -> MeetingScene.depart(p.server), () -> {}, p -> MeetingScene.departed(p.server), p -> MeetingScene.depart(p.server), 60, true);

        step("a load goes aboard", 100, p -> LOG.info("Meeting shots: the load is {}", MeetingScene.load(p) ? "aboard" : "paid for at once"), () -> {}, p -> true, NOTHING, 20, true);
        step("a pact freighter lands", 200, p -> MeetingScene.land(p.server), () -> {}, p -> MeetingScene.paid(p.server), p -> MeetingScene.land(p.server), 15, true);

        step("clear of everything", 200, p -> {
            var open = MeetingScene.open(p.server);
            MeetingScene.fly(p, open, open.add(9, 0, 0));
        }, () -> {}, p -> Deep.is(p.level()), NOTHING, 80, false);
        step("in our ship again", 200, MeetingScene::seat, () -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK), MeetingScene::seated, MeetingScene::seat, 40, false);
        step("an adrift ship", 100, p -> {
            LOG.info("Meeting shots: the ship is {}", MeetingScene.adrift(p) ? "adrift" : "still flying");
            MeetingScene.mark(p.server);
        }, () -> {}, p -> true, NOTHING, 10, true);
        step("the collar joins", 300, NOTHING, () -> {}, p -> MeetingScene.joined(p.server), MeetingScene::join, 5, true);
        STEPS.add(new Step("the collar from the side", 100, NOTHING, () -> mc.options.setCameraType(CameraType.FIRST_PERSON), p -> MeetingScene.collar(p.server).isPresent(), NOTHING, 80, true, p -> MeetingScene.collar(p.server)));
        // The way opens once the ship is drawn in.
        step("before the hatch", 400, p -> fine = false, () -> { if (t % 40 == 10) server(mc, p -> fine = MeetingScene.hatch(p)); }, p -> fine, NOTHING, 60, true);
        step("through the hatch", 100, NOTHING, () -> mc.options.keyUp.setDown(true), MeetingScene::across, MeetingScene::cross, 8, true);
        step("a crew room", 100, p -> fine = false, () -> { if (t % 20 == 10) server(mc, p -> fine = MeetingScene.crew(p)); }, p -> fine, NOTHING, 10, true);
        step("the captain yields", 200, MeetingScene::win, () -> {}, p -> MeetingScene.hulk(p).isPresent(), MeetingScene::win, 10, false);
        step("beside the hulk", 100, MeetingScene::beside, () -> {}, p -> Deep.is(p.level()), MeetingScene::beside, 60, true);
        step("the hulk", 200, MeetingScene::beside, () -> { if (t % 20 == 10) use(mc); }, p -> mc.screen instanceof HulkScreen, MeetingScene::ask, 20, true);

        step("back again", 200, p -> {
            MeetingScene.end(p);
            fine = true;
        }, () -> {
            mc.setScreen(null);
            mc.options.hideGui = bare;
            mc.options.setCameraType(camera);
        }, p -> fine, MeetingScene::end, 40, false);
    }

    /** A ship of this kind passes, is hailed with the pilot's own key and answers. */
    private static void hail(Minecraft mc, String name, Errand.Kind kind) {
        step(name, 300, p -> MeetingScene.meet(p, kind), () -> {
            if (t == 1) mc.setScreen(null);
            if (t % 20 == 15 && !(mc.screen instanceof ShipHailScreen)) PacketDistributor.sendToServer(new ShipHails.Ask());
        }, p -> t > 15 && mc.screen instanceof ShipHailScreen, p -> MeetingScene.meet(p, kind), 20, true);
    }

    /** Uses the hulk that is near. */
    private static void use(Minecraft mc) {
        for (Entity e : mc.level.entitiesForRendering()) if (e instanceof HulkEntity && e.distanceTo(mc.player) < 24) {
            mc.gameMode.interact(mc.player, e, InteractionHand.MAIN_HAND);
            return;
        }
    }

    private static void step(String name, int limit, Consumer<ServerPlayer> act, Runnable keys, Predicate<ServerPlayer> done, Consumer<ServerPlayer> force, int settle, boolean film) {
        STEPS.add(new Step(name, limit, act, keys, done, force, settle, film, null));
    }

    /** On to the next step. False after the last, with the window as it was. */
    private static boolean next(Minecraft mc) {
        t = 0;
        over = -1;
        forced = false;
        if (++at < STEPS.size()) {
            LOG.info("Meeting shots: step {} \"{}\"", at + 1, STEPS.get(at).name);
            server(mc, STEPS.get(at).act);
            return true;
        }
        LOG.info("Meeting shots: over, {} of {} steps hung, {} pictures", hung, STEPS.size(), pictures);
        mc.options.guiScale().set(scale);
        mc.getWindow().setWindowed(wide, high);
        mc.resizeDisplay();
        return false;
    }

    private static void tried(Step s, Runnable part) {
        try {
            part.run();
        } catch (RuntimeException e) {
            if (t % 100 == 1) LOG.error("Meeting shots: \"{}\" failed", s.name, e);
        }
    }

    private static void release(Minecraft mc) { mc.options.keyUp.setDown(false); }

    private static void server(Minecraft mc, Consumer<ServerPlayer> job) {
        var server = mc.getSingleplayerServer();
        UUID me = mc.player.getUUID();
        if (server != null) server.execute(() -> {
            ServerPlayer p = server.getPlayerList().getPlayer(me);
            try {
                if (p != null) job.accept(p);
            } catch (RuntimeException e) {
                LOG.error("Meeting shots: the server's part failed", e);
            }
        });
    }

    private static void size(Minecraft mc, boolean phone) {
        mc.getWindow().setWindowed(phone ? 1600 : 1920, phone ? 720 : 1080);
        mc.options.guiScale().set(phone ? 4 : 3);
        mc.resizeDisplay();
    }
}
