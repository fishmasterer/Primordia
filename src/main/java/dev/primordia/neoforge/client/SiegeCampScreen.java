package dev.primordia.neoforge.client;

import dev.primordia.core.civ.vehicle.SiegeHooks;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleRules;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.civ.war.SiegeCamp;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Map;

/** The siege camp at a War Banner, by day: the war party's three places, the city's engines, and blueprints to assemble. */
public class SiegeCampScreen extends Screen {
    private static final Theme T = Theme.TRIBE;
    private static final int W = 330, H = 212, ROW = 28, ROWS = 4;
    private SiegeCamp.Open msg;
    private List<VehicleDesign> book = List.of();
    private long opened;
    private int top;

    public SiegeCampScreen(SiegeCamp.Open msg) {
        super(Component.literal(Tidepool.tr("camp.title", msg.city())));
        take(msg);
    }

    private void take(SiegeCamp.Open m) {
        msg = m;
        book = m.book().stream().flatMap(s -> VehicleDesign.decode(s).stream()).toList();
        opened = net.minecraft.Util.getMillis();
        top = Math.max(0, Math.min(top, book.size() - ROWS));
    }

    net.minecraft.core.BlockPos banner() {
        return msg.banner();
    }

    /** The camp as it stands now, after an order. */
    void refresh(SiegeCamp.Open m) {
        take(m);
        rebuildWidgets();
    }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    private int listY() {
        return frame().y() + 78;
    }

    private boolean full() {
        return msg.party().size() + msg.builds().size() >= SiegeHooks.WAR_PARTY_VEHICLES;
    }

    private boolean affords(VehicleDesign d) {
        var p = minecraft.player;
        return p.getAbilities().instabuild || VehicleRules.cost(d).entrySet().stream().allMatch(e -> Vehicles.count(p, e.getKey()) >= e.getValue());
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = frame();
        for (int i = 0; i < Math.min(ROWS, book.size()); i++) {
            VehicleDesign d = book.get(top + i);
            var b = TidepoolButton.tide(Component.literal(Tidepool.tr("camp.assemble", minutes(VehicleRules.stats(d).buildTicks()))),
                    q -> PacketDistributor.sendToServer(new SiegeCamp.Assemble(msg.banner(), d.encode())))
                    .bounds(f.right() - 96, listY() + i * ROW + 5, 80, 16).theme(T).build();
            b.active = !full() && affords(d);
            addRenderableWidget(b);
        }
        addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr("camp.close")), b -> onClose()).bounds(f.cx() - 35, f.bottom() - 21, 70, 16).theme(T).build());
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        int to = Math.max(0, Math.min(book.size() - ROWS, top - (int) Math.signum(dy)));
        if (to != top) {
            top = to;
            rebuildWidgets();
        }
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static String minutes(int ticks) {
        int s = (ticks + 19) / 20;
        return "%d:%02d".formatted(s / 60, s % 60);
    }

    private static String cost(VehicleDesign d) {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, Integer> e : VehicleRules.cost(d).entrySet())
            b.append(b.isEmpty() ? "" : ", ").append(e.getValue()).append(' ').append(Vehicles.itemWords(e.getKey()));
        return b.toString();
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        Tidepool.scrim(g, width, height);
        T.panel(g, frame());
        Tidepool.Rect f = frame();
        for (int i = 0; i < Math.min(ROWS, book.size()); i++) T.card(g, f.x() + 12, listY() + i * ROW, f.w() - 24, ROW - 2);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        Tidepool.Rect f = frame();
        int x = f.x() + 14, w = f.w() - 28, gone = (int) ((net.minecraft.Util.getMillis() - opened) / 50);
        T.titlePlate(g, font, title.getString(), f.cx(), f.y() + 4);
        // The three places, side by side: who is there, who is on the way, what is free.
        int cell = (w - 8) / SiegeHooks.WAR_PARTY_VEHICLES;
        for (int i = 0; i < SiegeHooks.WAR_PARTY_VEHICLES; i++) {
            int cx = x + i * (cell + 4), b = i - msg.party().size();
            T.card(g, cx, f.y() + 22, cell, 26);
            String name = b < 0 ? msg.party().get(i) : b < msg.builds().size() ? msg.builds().get(b) : Tidepool.tr("camp.free");
            String how = b < 0 || b < msg.builds().size() && msg.left().get(b) <= gone ? Tidepool.tr("camp.ready") : b < msg.builds().size() ? Tidepool.tr("camp.left", minutes(msg.left().get(b) - gone)) : "";
            g.drawString(font, Tidepool.fit(font, name, cell - 10), cx + 5, f.y() + (how.isEmpty() ? 31 : 26), b < msg.builds().size() ? T.cardText() : T.cardMuted(), false);
            if (!how.isEmpty()) g.drawString(font, how, cx + 5, f.y() + 36, T.cardMuted(), false);
        }
        String engines = msg.allEngines() == 0 ? Tidepool.tr("camp.no_engines") : Tidepool.tr("camp.engines", msg.engines(), msg.allEngines());
        g.drawString(font, Tidepool.fit(font, engines, w), x, f.y() + 53, T.text(), false);
        T.heading(g, font, Tidepool.tr("camp.blueprints"), x, f.y() + 65, w);
        if (book.isEmpty()) {
            int y = listY() + 6;
            for (var l : font.split(Component.literal(Tidepool.tr("camp.no_blueprints")), w)) {
                g.drawString(font, l, x, y, T.muted(), false);
                y += 10;
            }
        }
        for (int i = 0; i < Math.min(ROWS, book.size()); i++) {
            VehicleDesign d = book.get(top + i);
            int y = listY() + i * ROW;
            g.drawString(font, Tidepool.fit(font, d.name(), w - 100), x + 4, y + 4, T.cardText(), false);
            g.drawString(font, Tidepool.fit(font, cost(d), w - 100), x + 4, y + 14, affords(d) ? T.cardMuted() : 0xFFE5646B, false);
            if (mx >= x && mx < f.right() - 100 && my >= y && my < y + ROW - 2)
                T.tooltip(g, font, List.of(d.name(), cost(d)), mx, my, width, height);
        }
    }
}
