package dev.primordia.neoforge.client;

import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleRules;
import dev.primordia.core.civ.war.AssaultRules;
import dev.primordia.core.civ.war.CampWork;
import dev.primordia.core.civ.vehicle.SiegeHooks;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.civ.war.SiegeCamp;
import dev.primordia.neoforge.client.ui.FocusCard;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The siege at a War Banner (docs/sieges.md): the city on the left with its walls, gate, food and garrison; the camp's plots and the
 * three ways to take the city on the right. A free plot turns the right side into a list of what the camp can build. In a war between
 * towns the camp has three plots, and the night opens the assault.
 */
public class SiegeCampScreen extends Screen {
    /** The widest a line of a hint gets, so that it fits a window of 320. */
    private static final int TIP = 200;
    private static final Theme T = Theme.CIV;
    private static final int HEADS = 13, FOOT = 37, PICTURE = 74, ROW = 20, PLOT = 46, WAY = 31, WORK = 24;
    private static final int SCENE_W = 552, SCENE_H = 210;
    private static final ResourceLocation SCENE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "textures/gui/siege_city.png");

    private record Hover(Tidepool.Rect at, Supplier<List<String>> lines) {}

    /** Something the camp can build: one of its own works, or a blueprint. */
    private record Choice(CampWork work, VehicleDesign design) {
        VehicleDesign looks() {
            return design != null ? design : work.design(dev.primordia.core.civ.vehicle.VehicleLooks.DEFAULT).orElse(null);
        }

        String name() {
            return design != null ? design.name() : Tidepool.tr("camp.work." + work.id);
        }

        int ticks() {
            return design != null ? VehicleRules.campTicks(design) : work.ticks();
        }

        Map<String, Integer> items() {
            return design != null ? VehicleRules.cost(design) : work.items();
        }

        CustomPacketPayload order(BlockPos banner) {
            return design != null ? new SiegeCamp.Assemble(banner, design.encode()) : new SiegeCamp.Order(banner, work.id);
        }
    }

    private SiegeCamp.Open msg;
    /** The vehicles on the plots, by plot; null for ladders. */
    private List<VehicleDesign> standing = List.of();
    private List<Choice> choices = List.of();
    private final List<FocusCard> cards = new ArrayList<>();
    private final List<Hover> hovers = new ArrayList<>();
    private long opened;
    private int top;
    /** Whether the right side lists what to build, and whether Lift siege was clicked once. */
    private boolean building, sure;

    public SiegeCampScreen(SiegeCamp.Open msg) {
        super(Component.translatable("primordia.ui.siege.title", msg.city()));
        take(msg);
    }

    private void take(SiegeCamp.Open m) {
        msg = m;
        standing = new ArrayList<>();
        for (SiegeCamp.Plot p : m.plots()) standing.add(p.design().isEmpty() ? null : VehicleDesign.decode(p.design()).orElse(null));
        choices = new ArrayList<>();
        if (m.storm()) for (CampWork w : CampWork.values()) choices.add(new Choice(w, null));
        for (String s : m.book()) VehicleDesign.decode(s).ifPresent(d -> choices.add(new Choice(null, d)));
        opened = net.minecraft.Util.getMillis();
        building &= !full();
        sure = false;
    }

    BlockPos banner() {
        return msg.banner();
    }

    /** The siege as it stands now, after an order. */
    void refresh(SiegeCamp.Open m) {
        building = false;
        take(m);
        rebuildWidgets();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---- where things are --------------------------------------------------------------------------------------------

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, 400, 230);
    }

    private Tidepool.Rect column(boolean camp) {
        Tidepool.Rect f = frame();
        int w = (f.w() - 24) / 2, y = f.y() + 22;
        return new Tidepool.Rect(camp ? f.right() - 9 - w : f.x() + 9, y, w, f.bottom() - FOOT - y);
    }

    private int plots() {
        return msg.storm() ? AssaultRules.PLOTS : SiegeHooks.WAR_PARTY_VEHICLES;
    }

    private Tidepool.Rect plot(int i) {
        Tidepool.Rect c = column(true);
        int w = (c.w() - 2 * (plots() - 1)) / plots();
        return new Tidepool.Rect(c.x() + i * (c.w() - w) / (plots() - 1), c.y() + HEADS, w, PLOT);
    }

    /** What the camp can build at once in the list. */
    private int fits() {
        return Math.max(1, (column(true).h() - HEADS) / WORK);
    }

    // ---- what may be done --------------------------------------------------------------------------------------------

    private int gone() {
        return (int) ((net.minecraft.Util.getMillis() - opened) / 50);
    }

    private boolean full() {
        // A rack of ladders that are made gives way to anything new.
        long racks = msg.storm() ? msg.plots().stream().filter(p -> p.design().isEmpty() && p.left() <= 0).count() : 0;
        return msg.plots().size() - racks >= plots();
    }

    private boolean affords(Choice c) {
        var p = minecraft.player;
        return p.getAbilities().instabuild || (c.work() == null || msg.stock() >= c.work().materials())
                && c.items().entrySet().stream().allMatch(e -> Vehicles.count(p, e.getKey()) >= e.getValue());
    }

    /** What keeps the camp from building it: a key under {@code siege.stop}, or "". */
    private String stop(Choice c) {
        return c.work() != null && msg.refusal().equals("rank") ? "rank" : full() ? "full" : affords(c) ? "" : "cost";
    }

    private static List<String> cost(Choice c) {
        List<String> out = new ArrayList<>();
        if (c.work() != null) out.add(Tidepool.tr("camp.from_stock", c.work().materials()));
        c.items().forEach((k, n) -> out.add(n + " " + Vehicles.itemWords(k)));
        return out;
    }

    // ---- widgets -----------------------------------------------------------------------------------------------------

    @Override
    protected void init() {
        this.font = Tidepool.font();
        cards.clear();
        Tidepool.Rect f = frame(), right = column(true);
        int by = f.bottom() - 28;
        if (building) {
            top = Math.max(0, Math.min(top, choices.size() - fits()));
            for (int i = top; i < Math.min(choices.size(), top + fits()); i++) {
                Choice c = choices.get(i);
                FocusCard card = new FocusCard(choice(i - top), Component.literal(c.name()), () -> {
                    if (stop(c).isEmpty()) PacketDistributor.sendToServer(c.order(msg.banner()));
                });
                cards.add(addRenderableWidget(card));
            }
            int w = Math.min(60, f.w() / 6);
            button("back", right.right() - w, by, w, () -> build(false));
            return;
        }
        if (!full()) for (int i = msg.plots().size(); i < plots(); i++)
            cards.add(addRenderableWidget(new FocusCard(plot(i), Component.translatable("primordia.ui.siege.build"), () -> build(true))));
        int x = right.right();
        if (msg.storm()) {
            int w = wide("assault");
            button("assault", x -= w, by, w, () -> {
                PacketDistributor.sendToServer(new SiegeCamp.Sound(msg.banner()));
                onClose();
            }).primary().active = msg.refusal().isEmpty();
            x -= 2;
        }
        int w = wide("party");
        button("party", x -= w, by, w, PartyScreen::ask);
        w = Math.max(wide("lift"), wide("lift.sure"));
        button(sure ? "lift.sure" : "lift", x - 2 - w, by, w, this::lift).active = !msg.refusal().equals("rank");
    }

    private int wide(String key) {
        return font.width(Component.translatable("primordia.ui.siege." + key)) + (frame().w() < 380 ? 9 : 14);
    }

    private TidepoolButton button(String key, int x, int y, int w, Runnable press) {
        return addRenderableWidget(TidepoolButton.of(Component.translatable("primordia.ui.siege." + key), b -> press.run(), x, y, w, 18).theme(T));
    }

    private void build(boolean on) {
        building = on;
        top = 0;
        rebuildWidgets();
    }

    /** The second click calls the siege off. */
    private void lift() {
        if (sure) {
            PacketDistributor.sendToServer(new SiegeCamp.Lift(msg.banner()));
            onClose();
            return;
        }
        sure = true;
        rebuildWidgets();
    }

    private Tidepool.Rect choice(int shown) {
        Tidepool.Rect c = column(true);
        return new Tidepool.Rect(c.x(), c.y() + HEADS + shown * WORK, c.w() - (choices.size() > fits() ? 5 : 0), WORK - 1);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (!building || dy == 0) return false;
        top -= (int) Math.signum(dy);
        rebuildWidgets();
        return true;
    }

    /** Enough of the camp's two minutes has passed since the screen opened: the assault may be sounded. */
    @Override
    public void tick() {
        super.tick();
        if (msg.storm() && msg.refusal().equals("wait") && msg.onFoot() > 0 && gone() > msg.onFoot() + 20) {
            msg = new SiegeCamp.Open(msg.banner(), msg.city(), msg.holder(), msg.plots(), msg.engines(), msg.allEngines(), msg.book(), true, msg.stock(), "", 0, msg.pace(), msg.state());
            rebuildWidgets();
        }
    }

    // ---- drawing -----------------------------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        Tidepool.scrim(g, width, height);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        hovers.clear();
        Tidepool.Rect f = frame();
        T.panel(g, f);
        T.titlePlate(g, font, getTitle().getString(), f.cx(), f.y() + 4);
        city(g, column(false));
        if (building) choices(g, column(true), mx, my);
        else {
            camp(g, column(true), mx, my);
            ways(g, column(true));
        }
        foot(g, f);
        for (Renderable r : renderables) r.render(g, mx, my, pt);
        for (Hover h : hovers) if (h.at().contains(mx, my)) {
            T.tooltip(g, font, h.lines().get().stream().flatMap(s -> s.isEmpty() ? java.util.stream.Stream.of(s)
                    : font.getSplitter().splitLines(s, TIP, net.minecraft.network.chat.Style.EMPTY).stream().map(net.minecraft.network.chat.FormattedText::getString)).toList(), mx, my, width, height);
            break;
        }
    }

    private void heading(GuiGraphics g, Tidepool.Rect c, int y, String name, String aside) {
        T.heading(g, font, Tidepool.tr(name), c.x(), y, c.w() - (aside.isEmpty() ? 0 : font.width(aside) + 6));
        Tidepool.right(g, font, aside, c.right(), y + 1, T.muted(), false);
    }

    private void tip(Tidepool.Rect at, String key, Object... with) {
        hovers.add(new Hover(at, () -> List.of(Tidepool.tr(key, with).split("\n"))));
    }

    /** The city: who holds it, what is left of its walls and gate, its food, and who is inside. */
    private void city(GuiGraphics g, Tidepool.Rect c) {
        SiegeCamp.State s = msg.state();
        heading(g, c, c.y(), "siege.city", Tidepool.tr("siege.day", s.day()));
        Tidepool.Rect p = new Tidepool.Rect(c.x(), c.y() + HEADS, c.w(), PICTURE);
        g.fill(p.x(), p.y(), p.right(), p.bottom(), 0xFF2A2216);
        g.fill(p.x() + 1, p.y() + 1, p.right() - 1, p.bottom() - 1, PartyKit.BRASS);
        // The picture's middle, as much of it as the frame is wide.
        int w = p.w() - 4, h = p.h() - 4, seen = Math.min(SCENE_W, SCENE_H * w / h);
        g.blit(SCENE, p.x() + 2, p.y() + 2, w, h, (SCENE_W - seen) / 2f, 0, seen, SCENE_H, SCENE_W, SCENE_H);
        g.fill(p.x() + 2, p.y() + 2, p.right() - 2, p.y() + 13, PartyKit.NAVY);
        String held = msg.holder().isEmpty() ? Tidepool.tr("siege.free") : Tidepool.tr("siege.held", msg.holder());
        g.drawString(font, Tidepool.fit(font, held, w - 8), p.x() + 6, p.y() + 4, 0xFFFFE7A3, false);
        int y = p.bottom() + 3;
        row(g, c, y, Items.STONE_BRICKS, "walls", s.walled() ? s.walls() + "%" : Tidepool.tr("siege.no_walls"), s.walled() ? s.walls() / 100.0 : -1);
        row(g, c, y + ROW, Items.OAK_PLANKS, "gate", s.walled() ? s.gate() + "%" : Tidepool.tr("siege.no_walls"), s.walled() ? s.gate() / 100.0 : -1);
        row(g, c, y + 2 * ROW, null, "food", Tidepool.tr("siege.days", s.food()), (double) s.food() / Math.max(1, s.holds()));
        row(g, c, y + 3 * ROW, Items.SHIELD, "inside", Tidepool.tr(c.w() < 160 ? "siege.inside.short" : "siege.inside.of", s.inside(), s.militia()), -1);
    }

    /** @param share how full its bar is, or below 0 for none */
    private void row(GuiGraphics g, Tidepool.Rect c, int y, net.minecraft.world.item.Item icon, String key, String value, double share) {
        Tidepool.Rect r = new Tidepool.Rect(c.x(), y, c.w(), ROW - 1);
        T.card(g, r.x(), r.y(), r.w(), r.h());
        NestFrame.portraitWell(g, r.x() + 2, r.y() + 2, 17, 15);
        if (icon == null) Tidepool.icon(g, "food", r.x() + 6, r.y() + 5);
        else small(g, icon, r.x() + 4, r.y() + 3, 13);
        g.drawString(font, Tidepool.tr("siege." + key), r.x() + 24, r.y() + 6, T.cardHead(), false);
        Tidepool.right(g, font, value, r.right() - 6, r.y() + 6, T.cardText(), false);
        int from = r.x() + 60, to = r.right() - 48;
        if (share >= 0 && to - from > 12) T.bar(g, from, r.y() + 7, to - from, share, PartyKit.NAVY);
        tip(r, "siege." + key + ".tip", msg.engines(), msg.allEngines());
    }

    private static void small(GuiGraphics g, net.minecraft.world.item.Item item, int x, int y, int size) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(size / 16f, size / 16f, 1);
        g.renderItem(new ItemStack(item), 0, 0);
        g.pose().popPose();
    }

    /** Your camp: a plot each for what stands there, what is being made, and what is free. */
    private void camp(GuiGraphics g, Tidepool.Rect c, int mx, int my) {
        SiegeCamp.State s = msg.state();
        heading(g, c, c.y(), "siege.camp", s.troops() == 0 ? "" : Tidepool.tr("siege.pack", s.pack()));
        for (int i = 0; i < plots(); i++) {
            Tidepool.Rect r = plot(i);
            if (i >= msg.plots().size()) {
                int at = i - msg.plots().size();
                boolean open = at < cards.size(), lit = open && cards.get(at).lit(mx, my);
                if (lit) T.cardSelected(g, r.x(), r.y(), r.w(), r.h());
                else T.card(g, r.x(), r.y(), r.w(), r.h());
                int colour = lit ? T.cardHead() : T.cardMuted();
                g.fill(r.cx() - 5, r.y() + 11, r.cx() + 5, r.y() + 13, colour);
                g.fill(r.cx() - 1, r.y() + 7, r.cx() + 1, r.y() + 17, colour);
                Tidepool.centred(g, font, Tidepool.tr("siege.empty"), r.cx(), r.y() + 23, T.cardMuted(), false);
                Tidepool.centred(g, font, Tidepool.tr("siege.build"), r.cx(), r.y() + 34, T.cardText(), false);
                continue;
            }
            SiegeCamp.Plot p = msg.plots().get(i);
            VehicleDesign d = standing.get(i);
            int left = Math.max(0, p.left() - gone());
            T.card(g, r.x(), r.y(), r.w(), r.h());
            thing(g, d, r.x() + 2, r.y() + 2, r.w() - 4, 20);
            Tidepool.centred(g, font, Tidepool.fit(font, p.name(), r.w() - 4), r.cx(), r.y() + 23, T.cardHead(), false);
            if (left > 0) T.bar(g, r.x() + 5, r.y() + 36, r.w() - 10, 1 - (double) left / Math.max(1, p.whole()), PartyKit.BRASS);
            else Tidepool.centred(g, font, Tidepool.tr(p.firing() ? "siege.firing" : "camp.ready"), r.cx(), r.y() + 34, 0xFF2F7A45, false);
            hovers.add(new Hover(r, () -> List.of(p.name(), left > 0 ? Tidepool.tr("camp.left", minutes(left)) : Tidepool.tr(p.firing() ? "siege.firing.tip" : "siege.ready.tip"))));
        }
    }

    private void thing(GuiGraphics g, VehicleDesign d, int x, int y, int w, int h) {
        if (d == null) small(g, Items.LADDER, x + (w - h) / 2, y, h);
        else VehiclePreview.draw(g, d, x, y, x + w, y + h, 35, 20);
    }

    /** The three ways to take the city, or, in a war between towns, what happens at dusk. */
    private void ways(GuiGraphics g, Tidepool.Rect c) {
        SiegeCamp.State s = msg.state();
        int y = c.y() + HEADS + PLOT + 5;
        if (!msg.storm()) {
            heading(g, c, y, "siege.dusk", "");
            NestFrame.wrapped(g, font, Tidepool.tr("siege.dusk.what"), c.x() + 2, y + HEADS + 2, c.w() - 4, T.text());
            return;
        }
        heading(g, c, y, "siege.how", "");
        y += HEADS;
        int foot = Math.max(0, msg.onFoot() - gone());
        String storm = msg.refusal().equals("rank") ? Tidepool.tr("siege.storm.rank") : msg.refusal().equals("wait") && foot > 0 ? Tidepool.tr("siege.storm.wait", minutes(foot))
                : Tidepool.tr("siege.storm." + (!s.walled() ? "open" : s.walls() <= 0 ? "breach" : s.gate() <= 0 ? "gate_down" : s.gate() <= 40 ? "gate_nearly" : "ready"));
        way(g, c, y, dev.primordia.neoforge.tribe.TribeHuts.tool("tribe_war_spear"), "storm", storm, Tidepool.tr("siege.outlook." + s.outlook()), s.outlook() < 2 ? PartyKit.BAD : s.outlook() > 2 ? 0xFF2F7A45 : T.cardText(), true);
        way(g, c, y + WAY + 1, null, "starve", Tidepool.tr("siege.starve.how"), s.food() > 0 ? Tidepool.tr("siege.days", s.food()) : Tidepool.tr("siege.starve.now"), T.cardText(), false);
        way(g, c, y + 2 * WAY + 1, Items.SHIELD, "sally", Tidepool.tr("siege.sally.how"),
                Tidepool.tr(s.sally() ? "siege.sally.sure" : "siege.sally.none"), T.cardText(), false);
    }

    private void way(GuiGraphics g, Tidepool.Rect c, int y, net.minecraft.world.item.Item icon, String key, String how, String says, int colour, boolean first) {
        Tidepool.Rect r = new Tidepool.Rect(c.x(), y, c.w(), WAY - 1);
        if (first) T.cardSelected(g, r.x(), r.y(), r.w(), r.h());
        else T.card(g, r.x(), r.y(), r.w(), r.h());
        NestFrame.portraitWell(g, r.x() + 4, r.y() + 6, 18, 18);
        if (icon == null) Tidepool.icon(g, "food", r.x() + 8, r.y() + 10);
        else small(g, icon, r.x() + 5, r.y() + 7, 16);
        int x = r.x() + 26, w = r.right() - 5 - x;
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("siege." + key), w - font.width(says) - 4), x, r.y() + 6, T.cardHead(), false);
        Tidepool.right(g, font, says, r.right() - 5, r.y() + 6, colour, false);
        g.drawString(font, Tidepool.fit(font, how, w), x, r.y() + 16, T.cardMuted(), false);
        tip(r, "siege." + key + ".tip");
    }

    /** What the camp can build on a free plot. */
    private void choices(GuiGraphics g, Tidepool.Rect c, int mx, int my) {
        heading(g, c, c.y(), "siege.build.head", msg.storm() ? Tidepool.tr("siege.stock", Tidepool.number(msg.stock())) : "");
        if (choices.isEmpty()) NestFrame.wrapped(g, font, Tidepool.tr("camp.no_blueprints"), c.x() + 2, c.y() + HEADS + 4, c.w() - 6, T.muted());
        for (int i = 0; i < cards.size(); i++) {
            Choice what = choices.get(top + i);
            Tidepool.Rect r = choice(i);
            String stop = stop(what), time = minutes(what.ticks() * 100 / Math.max(1, msg.storm() ? msg.pace() : 100));
            boolean lit = cards.get(i).lit(mx, my);
            if (lit && stop.isEmpty()) T.cardSelected(g, r.x(), r.y(), r.w(), r.h());
            else T.card(g, r.x(), r.y(), r.w(), r.h());
            thing(g, what.looks(), r.x() + 3, r.y() + 2, 24, r.h() - 4);
            int x = r.x() + 30, w = r.right() - 5 - x;
            List<String> cost = cost(what);
            g.drawString(font, Tidepool.fit(font, what.name(), w - font.width(time) - 4), x, r.y() + 3, stop.isEmpty() ? T.cardHead() : T.cardMuted(), false);
            Tidepool.right(g, font, time, r.right() - 5, r.y() + 3, T.cardText(), false);
            g.drawString(font, Tidepool.fit(font, String.join(", ", cost), w), x, r.y() + 13, stop.equals("cost") ? PartyKit.BAD : T.cardMuted(), false);
            if (lit) hovers.add(new Hover(r, () -> {
                List<String> tip = new ArrayList<>(List.of(what.name()));
                if (what.work() != null) tip.add(Tidepool.tr("camp.work." + what.work().id + ".tip"));
                tip.addAll(cost);
                if (!stop.isEmpty()) tip.add("\u00a7c" + Tidepool.tr("siege.stop." + stop));
                return tip;
            }));
        }
        PartyKit.bar(g, c.right() - 3, c.y() + HEADS, fits(), WORK, choices.size(), top);
    }

    /** Your own party, in the foot. */
    private void foot(GuiGraphics g, Tidepool.Rect f) {
        SiegeCamp.State s = msg.state();
        int x = column(false).x(), y = f.bottom() - 31;
        g.fill(x, y - 4, column(true).right(), y - 3, 0xFF9C8A66);
        int left = renderables.stream().filter(TidepoolButton.class::isInstance).mapToInt(b -> ((TidepoolButton) b).getX()).min().orElse(column(true).right());
        boolean three = left - x > 150;
        int all = left - 4 - x, wide = three ? all * 44 / 100 : all * 60 / 100, small = three ? (all - wide) / 2 : all - wide;
        hovers.add(new Hover(PartyKit.stat(g, font, x, y, wide, Tidepool.tr("siege.stat.party"), s.most() == 0 ? "-" : s.troops() + " / " + s.most(), T.text()),
                () -> List.of(Tidepool.tr(s.most() == 0 ? "siege.stat.party.none" : "siege.stat.party.tip"))));
        hovers.add(new Hover(PartyKit.stat(g, font, x + wide, y, small, Tidepool.tr("siege.stat.hurt"), String.valueOf(s.hurt()), s.hurt() > 0 ? PartyKit.BAD : T.text()),
                () -> List.of(Tidepool.tr("siege.stat.hurt.tip"))));
        if (three) hovers.add(new Hover(PartyKit.stat(g, font, x + wide + small, y, small, Tidepool.tr("siege.stat.morale"), s.troops() == 0 ? "-" : String.valueOf(s.morale()), T.text()),
                () -> List.of(Tidepool.tr("party.morale", s.morale()))));
    }

    private static String minutes(int ticks) {
        int s = (ticks + 19) / 20;
        return "%d:%02d".formatted(s / 60, s % 60);
    }

    // ---- for pictures ------------------------------------------------------------------------------------------------

    /** Opens it, with the list of what to build or without. */
    static void forShots(SiegeCamp.Open msg, boolean building) {
        SiegeCampScreen s = new SiegeCampScreen(msg);
        s.building = building;
        net.minecraft.client.Minecraft.getInstance().setScreen(s);
    }
}
