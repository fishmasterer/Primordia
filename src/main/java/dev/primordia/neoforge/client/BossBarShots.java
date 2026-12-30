package dev.primordia.neoforge.client;

import dev.primordia.core.look.BossBarLook;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBossEventPacket;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.world.BossEvent;

import java.util.List;

/**
 * {@code -Pshots=bossbars}: apexes' own health bars, with no apex there: two at once beside a plain one, one that is staggered, and every
 * other by twos, at GUI scales 4, 5 and 3. Development only.
 */
final class BossBarShots {
    private BossBarShots() {}

    private static final List<String> BODIES = List.of("mire", "mantis", "colossus", "ravager", "rime", "bellow", "wreck", "dune", "hart", "scree", "warden", "stalker",
            "keeper", "highwing", "elder", "sun", "cinder", "undertow", "ribwalker", "gloam");
    private static final int EACH = 12;

    /** One client tick in the world. True once all of them are taken. */
    static boolean run(Minecraft mc, int tick) {
        int at = tick - 60;
        if (tick == 20) mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
        if (tick == 25) size(mc, 1920, 1080, 4);
        if (at < 0) return false;
        int page = at / EACH, pages = BODIES.size() / 2;
        if (at % EACH == 0) {
            mc.gui.getBossOverlay().reset();
            if (page == pages) size(mc, 2442, 1290, 5);
            if (page == pages + 1) size(mc, 1280, 960, 3);
            int first = page < pages ? page * 2 : 0;
            show(mc, BODIES.get(first), 0.78f, 0.4f, false);
            show(mc, BODIES.get(first + 1), 0.5f, 1, true);
            if (page == 0 || page >= pages) mc.gui.getBossOverlay().update(ClientboundBossEventPacket.createAddPacket(
                    new ServerBossEvent(Component.literal("A plain one"), BossEvent.BossBarColor.YELLOW, BossEvent.BossBarOverlay.NOTCHED_6)));
        }
        if (at % EACH == EACH - 2) DevShots.shot(mc, "bossbars-" + (page < pages ? page + 1 : page == pages ? "scale-5" : "scale-3"));
        return page > pages + 1;
    }

    /** The first two at once, one of them staggered. */
    static void two(Minecraft mc) {
        show(mc, BODIES.get(0), 0.78f, 0.4f, false);
        show(mc, BODIES.get(1), 0.5f, 1, true);
    }

    private static void show(Minecraft mc, String body, float health, float stagger, boolean down) {
        ServerBossEvent bar = new ServerBossEvent(Component.literal(body).withStyle(s -> s.withInsertion(BossBarLook.health(body))), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.NOTCHED_10);
        bar.setProgress(health);
        ServerBossEvent under = new ServerBossEvent(Component.literal(down ? "Staggered!" : "Stagger").withStyle(s -> s.withInsertion(BossBarLook.stagger(bar.getId(), down))),
                BossEvent.BossBarColor.YELLOW, BossEvent.BossBarOverlay.NOTCHED_6);
        under.setProgress(stagger);
        mc.gui.getBossOverlay().update(ClientboundBossEventPacket.createAddPacket(bar));
        mc.gui.getBossOverlay().update(ClientboundBossEventPacket.createAddPacket(under));
    }

    private static void size(Minecraft mc, int w, int h, int scale) {
        mc.getWindow().setWindowed(w, h);
        mc.options.guiScale().set(scale);
        mc.resizeDisplay();
    }
}
