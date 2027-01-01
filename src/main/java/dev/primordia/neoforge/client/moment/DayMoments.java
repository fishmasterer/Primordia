package dev.primordia.neoforge.client.moment;

import dev.primordia.core.moment.View;
import dev.primordia.core.moment.Watch;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

import static dev.primordia.core.moment.Ease.soft;

/** The two staged moments of a player's day as a human: the eyes opening on the ledge, and the eyes going up as the ship comes down at dusk. */
final class DayMoments {
    private DayMoments() {}

    private static View own(float partial) {
        var p = Minecraft.getInstance().player;
        Vec3 eye = p.getEyePosition(partial);
        return new View(eye.x, eye.y, eye.z, p.getViewYRot(partial), p.getViewXRot(partial), 0, 0, 0, true, false, 0, 0, 0, 0);
    }

    /** From black to the valley, with what today is written over it. The mouse turns the view from the start; the feet follow after {@link #FREE}. */
    static final class Waking implements Moment {
        static final double FREE = 5.2, LENGTH = 7;
        /** Where the words stand: under the star and the bones, over the dark land. */
        private static final double DOWN = 0.62;

        @Override
        public double length() { return LENGTH; }

        @Override
        public boolean holds() { return true; }

        @Override
        public View view(double t, float partial) {
            // The eyes open, sink once, and open again.
            double black = Math.max(1 - soft(0.3, 1.1, t), 0.75 * soft(1.2, 1.6, t) * (1 - soft(1.7, 2.6, t)));
            return own(partial).bars(1 - soft(FREE - 0.6, FREE + 0.4, t)).faded(black, 0).own(soft(FREE, FREE + 0.1, t));
        }

        @Override
        public boolean alone(double t) { return t < FREE + 0.4; }

        @Override
        public boolean canSkip(double t) { return t < FREE; }

        @Override
        public void skip() { MomentPlayer.seek(this, FREE); }

        @Override
        public void overlay(GuiGraphics g, double t) {
            words(g, Tidepool.title(Tidepool.tr("watch.wake")), DOWN, 2, soft(2.2, 3.0, t) * (1 - soft(6, LENGTH, t)), 0xFFE9C4);
            words(g, Component.literal(Tidepool.tr("watch.wake.goal")), DOWN + 0.085, 1, soft(3.1, 3.9, t) * (1 - soft(6, LENGTH, t)), 0xF1EBDD);
        }
    }

    private static void words(GuiGraphics g, Component say, double down, float size, double k, int rgb) {
        int a = (int) (255 * k);
        if (a < 5) return;
        var font = Minecraft.getInstance().font;
        float s = Math.min(size, (g.guiWidth() - 24f) / font.width(say));
        g.pose().pushPose();
        g.pose().translate(g.guiWidth() / 2f, g.guiHeight() * (float) down, 0);
        g.pose().scale(s, s, 1);
        g.drawString(font, say, -font.width(say) / 2, 0, a << 24 | rgb, true);
        g.pose().popPose();
    }

    /** A pull on the view toward the ship. The player keeps the controls and can look away. */
    static final class Dusk implements Moment {
        static final double LENGTH = 6;
        /** The most of the view it takes. */
        private static final double PULL = 0.34;

        @Override
        public double length() { return LENGTH; }

        @Override
        public boolean holds() { return false; }

        @Override
        public boolean alive() { return WatchClient.stand(0) != null; }

        @Override
        public View view(double t, float partial) {
            Watch.Stand s = WatchClient.stand(partial);
            if (s == null) return null;
            Vec3 eye = Minecraft.getInstance().player.getEyePosition(partial), to = WatchClient.at(partial);
            return View.at(new double[]{eye.x, eye.y, eye.z}, new double[]{to.x, to.y, to.z}, 0).bars(0).own(1 - PULL * soft(0, 1.6, t) * (1 - soft(4, LENGTH, t)));
        }
    }
}
