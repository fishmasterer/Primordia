package dev.primordia.neoforge.client;

import dev.primordia.core.civ.vehicle.SiegeHooks;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleRules;
import dev.primordia.core.civ.war.AssaultRules;
import dev.primordia.core.civ.war.CampWork;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.civ.war.SiegeCamp;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The siege camp at a War Banner: its plots, the city's engines, ladders and engines to order, blueprints to assemble, and
 * the button that sounds the assault. In a war between towns it has three places, and only blueprints.
 */
public class SiegeCampScreen extends Screen {
    private static final Theme T = Theme.TRIBE;
    private static final int W = 330, ROW = 28;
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
        top = Math.max(0, Math.min(top, book.size() - rows()));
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
        return Tidepool.frame(width, height, W, msg.storm() ? Tidepool.MAX_H : 212);
    }

    /** Blueprints in view at once. */
    private int rows() {
        return msg.storm() ? 2 : 4;
    }

    private int listY() {
        return frame().y() + (msg.storm() ? 128 : 78);
    }

    private int places() {
        return msg.storm() ? AssaultRules.PLOTS : SiegeHooks.WAR_PARTY_VEHICLES;
    }

    /** The x of the {@code i}th of the camp's own works, and how wide each is. */
    private int workX(int i) {
        return frame().x() + 14 + i * (workW() + 4);
    }

    private int workW() {
        return (frame().w() - 28 - 12) / 4;
    }

    private static final int WORKS_Y = 76;

    private boolean full() {
        // A rack of ladders that are made gives way to anything new.
        long racks = msg.storm() ? msg.left().stream().filter(l -> l <= 0).count() : 0;
        return msg.party().size() + msg.builds().size() - racks >= places();
    }

    private boolean affords(CampWork w) {
        var p = minecraft.player;
        return p.getAbilities().instabuild || msg.stock() >= w.materials() && w.items().entrySet().stream().allMatch(e -> Vehicles.count(p, e.getKey()) >= e.getValue());
    }

    private static List<String> cost(CampWork w) {
        List<String> out = new ArrayList<>();
        out.add(Tidepool.tr("camp.from_stock", w.materials()));
        w.items().forEach((k, n) -> out.add(n + " " + Vehicles.itemWords(k)));
        return out;
    }

    private boolean affords(VehicleDesign d) {
        var p = minecraft.player;
        return p.getAbilities().instabuild || VehicleRules.cost(d).entrySet().stream().allMatch(e -> Vehicles.count(p, e.getKey()) >= e.getValue());
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = frame();
        for (int i = 0; i < Math.min(rows(), book.size()); i++) {
            VehicleDesign d = book.get(top + i);
            var b = TidepoolButton.tide(Component.literal(Tidepool.tr("camp.assemble", minutes(VehicleRules.stats(d).buildTicks()))),
                    q -> PacketDistributor.sendToServer(new SiegeCamp.Assemble(msg.banner(), d.encode())))
                    .bounds(f.right() - 96, listY() + i * ROW + 5, 80, 16).theme(T).build();
            b.active = !full() && affords(d);
            addRenderableWidget(b);
        }
        if (msg.storm()) {
            boolean may = !msg.refusal().equals("rank");
            for (CampWork w : CampWork.values()) {
                var b = TidepoolButton.tide(Component.literal(Tidepool.tr("camp.work." + w.id)), q -> PacketDistributor.sendToServer(new SiegeCamp.Order(msg.banner(), w.id)))
                        .bounds(workX(w.ordinal()), f.y() + WORKS_Y, workW(), 16).theme(T).build();
                b.active = may && !full() && affords(w);
                addRenderableWidget(b);
            }
            var go = TidepoolButton.tide(Component.literal(Tidepool.tr("camp.assault")), q -> {
                PacketDistributor.sendToServer(new SiegeCamp.Sound(msg.banner()));
                onClose();
            }).bounds(f.x() + 14, f.bottom() - 21, 130, 16).theme(T).build();
            go.active = msg.refusal().isEmpty();
            addRenderableWidget(go);
        }
        addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr("camp.close")), b -> onClose()).bounds(msg.storm() ? f.right() - 84 : f.cx() - 35, f.bottom() - 21, 70, 16).theme(T).build());
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        int to = Math.max(0, Math.min(book.size() - rows(), top - (int) Math.signum(dy)));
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
        for (int i = 0; i < Math.min(rows(), book.size()); i++) T.card(g, f.x() + 12, listY() + i * ROW, f.w() - 24, ROW - 2);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        Tidepool.Rect f = frame();
        int x = f.x() + 14, w = f.w() - 28, gone = (int) ((net.minecraft.Util.getMillis() - opened) / 50);
        T.titlePlate(g, font, title.getString(), f.cx(), f.y() + 4);
        // The places, side by side: who is there, who is on the way, what is free.
        int cell = (w - 8) / places();
        for (int i = 0; i < places(); i++) {
            int cx = x + i * (cell + 4), b = i - msg.party().size();
            T.card(g, cx, f.y() + 22, cell, 26);
            String name = b < 0 ? msg.party().get(i) : b < msg.builds().size() ? msg.builds().get(b) : Tidepool.tr("camp.free");
            String how = b < 0 || b < msg.builds().size() && msg.left().get(b) <= gone ? Tidepool.tr("camp.ready") : b < msg.builds().size() ? Tidepool.tr("camp.left", minutes(msg.left().get(b) - gone)) : "";
            g.drawString(font, Tidepool.fit(font, name, cell - 10), cx + 5, f.y() + (how.isEmpty() ? 31 : 26), b < msg.builds().size() ? T.cardText() : T.cardMuted(), false);
            if (!how.isEmpty()) g.drawString(font, how, cx + 5, f.y() + 36, T.cardMuted(), false);
        }
        String engines = msg.allEngines() == 0 ? Tidepool.tr("camp.no_engines") : Tidepool.tr("camp.engines", msg.engines(), msg.allEngines());
        g.drawString(font, Tidepool.fit(font, engines, w), x, f.y() + 53, T.text(), false);
        if (msg.storm()) works(g, mx, my, x, w);
        T.heading(g, font, Tidepool.tr("camp.blueprints"), x, listY() - 13, w);
        if (msg.storm() && !msg.refusal().isEmpty()) {
            int left = Math.max(0, msg.onFoot() - gone);
            String why = msg.refusal().equals("rank") ? Tidepool.tr("camp.rank") : left > 0 ? Tidepool.tr("camp.on_foot", minutes(left)) : Tidepool.tr("camp.may_now");
            g.drawString(font, Tidepool.fit(font, why, w), x, f.bottom() - 34, T.muted(), false);
        }
        if (book.isEmpty()) {
            int y = listY() + 6;
            for (var l : font.split(Component.literal(Tidepool.tr("camp.no_blueprints")), w)) {
                g.drawString(font, l, x, y, T.muted(), false);
                y += 10;
            }
        }
        for (int i = 0; i < Math.min(rows(), book.size()); i++) {
            VehicleDesign d = book.get(top + i);
            int y = listY() + i * ROW;
            g.drawString(font, Tidepool.fit(font, d.name(), w - 100), x + 4, y + 4, T.cardText(), false);
            g.drawString(font, Tidepool.fit(font, cost(d), w - 100), x + 4, y + 14, affords(d) ? T.cardMuted() : 0xFFE5646B, false);
            if (mx >= x && mx < f.right() - 100 && my >= y && my < y + ROW - 2)
                T.tooltip(g, font, List.of(d.name(), cost(d)), mx, my, width, height);
        }
    }

    /** Ladders and engines the camp makes itself: what each takes, under its button. */
    private void works(GuiGraphics g, int mx, int my, int x, int w) {
        Tidepool.Rect f = frame();
        T.heading(g, font, Tidepool.tr("camp.works", msg.stock()), x, f.y() + 65, w);
        for (CampWork work : CampWork.values()) {
            int cx = workX(work.ordinal()), y = f.y() + WORKS_Y;
            List<String> cost = cost(work);
            int colour = affords(work) ? T.muted() : 0xFFE5646B;
            g.drawString(font, Tidepool.fit(font, minutes(work.ticks()) + ", " + cost.get(0), workW()), cx, y + 18, colour, false);
            if (cost.size() > 1) g.drawString(font, Tidepool.fit(font, String.join(", ", cost.subList(1, cost.size())), workW()), cx, y + 27, colour, false);
            if (mx >= cx && mx < cx + workW() && my >= y && my < y + 36) {
                List<String> tip = new ArrayList<>(List.of(Tidepool.tr("camp.work." + work.id), Tidepool.tr("camp.work." + work.id + ".tip")));
                tip.addAll(cost);
                T.tooltip(g, font, tip, mx, my, width, height);
            }
        }
    }

    /** Enough of the camp's two minutes has passed since the screen opened: the assault may be sounded. */
    @Override
    public void tick() {
        super.tick();
        if (msg.storm() && msg.refusal().equals("wait") && msg.onFoot() > 0 && (net.minecraft.Util.getMillis() - opened) / 50 > msg.onFoot() + 20) {
            msg = new SiegeCamp.Open(msg.banner(), msg.city(), msg.party(), msg.builds(), msg.left(), msg.engines(), msg.allEngines(), msg.book(), true, msg.stock(), "", 0);
            rebuildWidgets();
        }
    }
}
