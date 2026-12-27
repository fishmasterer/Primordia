package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.NestActionPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashSet;
import java.util.List;

/**
 * What the Nest's pages share beside {@link PlaceScreen} (docs/nest.md, "The Nest screen"): the row of its pages at the top, in the same place
 * as on the Creatures page, and what can be done with it down the right side.
 */
abstract class NestSceneScreen extends PlaceScreen {
    private final int tab;
    private List<FinePress> pages = List.of();
    /** Where the next word down the right side goes. */
    private double right;

    NestSceneScreen(Component title, int tab) {
        super(title);
        this.tab = tab;
    }

    /** Whether a founded Totem stands on this Nest. */
    abstract boolean camp();

    static String tr(String key, Object... args) { return Tidepool.tr("nest_place." + key, args); }

    void send(int action) { PacketDistributor.sendToServer(new NestActionPayload(place(), action)); }

    void refresh() { if (minecraft != null) rebuildWidgets(); }

    /** Tells {@link NestFrame} whose pages these are. */
    private void frame() {
        NestFrame.camp = camp();
        NestFrame.at(place());
    }

    @Override
    protected void init() {
        frame();
        right = titleY();
        super.init();
        pages = NestFrame.words(tab, place());
        pages.forEach(this::addRenderableWidget);
        NestFrame.lay(pages, w);
    }

    /** Puts a button or a word under the last one down the right side. */
    FinePress down(FinePress b) {
        addRenderableWidget(b).at(w - EDGE - b.wide(), right);
        right += b.bone() ? Fine.PLAQUE_H + 6 : 13;
        return b;
    }

    /** Where the lines under the page's name end. */
    double linesEnd = 50;

    @Override
    boolean words(double x, double y, double wide) {
        return super.words(x, y, wide) || y < linesEnd && x < Math.min(w * 0.42, 210) || y < right && x + wide > w - 100;
    }

    /** Make Home, for a Nest of yours that isn't. */
    void makeHome(boolean mine, boolean home) {
        if (mine && !home) down(tip(FinePress.word(Tidepool.tr("nest.make_home"), () -> send(NestActionPayload.MAKE_HOME)),
                Component.literal(Tidepool.tr("nest.make_home.tip") + "\n" + Tidepool.tr("nest.make_home.tip2"))));
    }

    @Override
    double titleY() { return 24; }

    /** The row of pages is at the top here, so the two lines are lower down. */
    @Override
    double factsY() { return roomy() ? h - 40 : h - 72; }

    @Override
    Theme theme() { return Theme.NEST; }

    @Override
    void step(int by) {}

    @Override
    public void removed() {
        CampView.more(null);
        super.removed();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        frame();
        super.render(g, mouseX, mouseY, pt);
    }

    /** Nobody in the picture but the real ones who are there. */
    void nobody(double[] eye) { cast(List.of(), List.of(), new HashSet<>(), eye); }
}
