package dev.primordia.neoforge.client;

import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.network.AfterBattlePayload;
import dev.primordia.neoforge.network.AfterBattlePayload.Line;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/** After a won fight (docs/loot.md): what it cost each stack on the left, and what it brought on the right. It only tells; all of it is settled. */
public final class AfterBattleScreen extends Screen {
    private static final Theme T = Theme.CIV;
    private static final int ROW = 20, HEADS = 13, FOOT = 37, STAT = 27;

    private static AfterBattlePayload view;
    /** Whether it waits for another screen to close. */
    private static boolean waits;

    private record Hover(Tidepool.Rect at, Supplier<List<String>> lines) {}

    private final List<Hover> hovers = new ArrayList<>();
    private int leftScroll, rightScroll;

    private AfterBattleScreen() {
        super(Component.translatable("primordia.ui.after_battle.title"));
    }

    static void got(AfterBattlePayload msg) {
        view = msg;
        waits = true;
        openWaiting();
    }

    /** Opens it once no other screen is in the way. */
    static void openWaiting() {
        Minecraft mc = Minecraft.getInstance();
        if (!waits || mc.screen != null || mc.player == null) return;
        waits = false;
        mc.setScreen(new AfterBattleScreen());
    }

    static void forget() {
        view = null;
        waits = false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, 400, 230);
    }

    private Tidepool.Rect column(boolean won) {
        Tidepool.Rect f = frame();
        int w = (f.w() - 24) / 2, top = f.y() + 22;
        return new Tidepool.Rect(won ? f.right() - 9 - w : f.x() + 9, top, w, f.bottom() - FOOT - top);
    }

    private int top(boolean won) {
        return column(won).y() + HEADS + (won ? STAT : 0);
    }

    private int fits(boolean won) {
        return Math.max(1, (column(won).bottom() - top(won)) / ROW);
    }

    private static List<Line> lines() {
        return view.lines().stream().sorted(Comparator.comparing((Line l) -> l.stack().rank()).reversed()).toList();
    }

    private static List<Squad> captives() {
        return view.captives().all().stacks().stream().sorted(Comparator.comparing(Squad::rank).reversed()).toList();
    }

    private static Optional<Genome> body(UUID species) {
        return view.bodies().stream().filter(b -> b.id().equals(species)).findFirst();
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = frame();
        int right = column(true).right(), w = Math.min(60, f.w() / 6), y = f.bottom() - 28;
        addRenderableWidget(TidepoolButton.of(Component.translatable("primordia.ui.after_battle.done"), b -> onClose(), right - w, y, w, 18).theme(T)).primary();
        addRenderableWidget(TidepoolButton.of(Component.translatable("primordia.ui.after_battle.party"), b -> {
            onClose();
            PartyScreen.ask();
        }, right - 2 * w - 2, y, w, 18).theme(T));
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        renderBackground(g, mx, my, partialTick);
        hovers.clear();
        Tidepool.Rect f = frame();
        T.panel(g, f);
        T.titlePlate(g, font, getTitle().getString(), f.cx(), f.y() + 4);
        cost(g, column(false));
        brought(g, column(true));
        int x = column(false).x(), y = f.bottom() - 31, w = (column(true).right() - 2 * Math.min(60, f.w() / 6) - 6 - x) / 3;
        g.fill(x, y - 4, column(true).right(), y - 3, 0xFF9C8A66);
        int dead = lines().stream().mapToInt(Line::dead).sum(), hurt = lines().stream().mapToInt(Line::hurt).sum();
        stat(g, x, y, w, "lost", String.valueOf(dead), dead > 0 ? PartyKit.BAD : T.text(), () -> List.of(Tidepool.tr("after_battle.lost.what", dead), Tidepool.tr("after_battle.hurt.what", hurt)));
        stat(g, x + w, y, w, "foes", String.valueOf(view.fallen()), T.text(), () -> List.of(Tidepool.tr("after_battle.foes.what", view.fallen())));
        stat(g, x + 2 * w, y, w, "morale", String.valueOf(view.morale()), T.text(), () -> List.of(Tidepool.tr("after_battle.morale.what", view.morale())));
        for (Renderable r : renderables) r.render(g, mx, my, partialTick);
        for (Hover h : hovers) if (h.at().contains(mx, my)) {
            T.tooltip(g, font, h.lines().get().stream().filter(s -> !s.isEmpty()).toList(), mx, my, width, height);
            break;
        }
    }

    private void stat(GuiGraphics g, int x, int y, int w, String key, String value, int colour, Supplier<List<String>> says) {
        hovers.add(new Hover(PartyKit.stat(g, font, x, y, w, Tidepool.tr("after_battle." + key), value, colour), says));
    }

    /** Each stack that fought: how many are left, and what became of the others. */
    private void cost(GuiGraphics g, Tidepool.Rect c) {
        T.heading(g, font, Tidepool.fitTitle(font, Tidepool.tr("party.yours"), c.w()), c.x(), c.y(), c.w());
        List<Line> all = lines();
        int fits = fits(false);
        leftScroll = Math.max(0, Math.min(leftScroll, all.size() - fits));
        for (int i = leftScroll; i < Math.min(all.size(), leftScroll + fits); i++) {
            Line l = all.get(i);
            Tidepool.Rect r = new Tidepool.Rect(c.x(), top(false) + (i - leftScroll) * ROW, c.w() - (all.size() > fits ? 5 : 0), ROW - 2);
            List<String> bad = new ArrayList<>();
            if (l.dead() > 0) bad.add(Tidepool.tr("after_battle.dead", l.dead()));
            if (l.hurt() > 0) bad.add(Tidepool.tr("after_battle.hurt", l.hurt()));
            String says = !bad.isEmpty() ? String.join(", ", bad) : l.ready() > 0 ? Tidepool.tr("after_battle.ready", l.ready()) : "";
            PartyKit.told(g, font, r, l.stack(), body(l.stack().species()).orElse(null), view.colour(), l.left(), says, bad.isEmpty() ? PartyKit.ADDED : PartyKit.BAD);
            hovers.add(new Hover(r, () -> List.of(PartyKit.name(l.stack()) + " " + PartyKit.roman(l.stack().rank().tier()), Tidepool.tr("after_battle.left", l.left(), l.stack().size()),
                    l.dead() > 0 ? "\u00a7c" + Tidepool.tr("after_battle.dead.what", l.dead()) : "", l.hurt() > 0 ? "\u00a7c" + Tidepool.tr("after_battle.hurt.what", l.hurt()) : "",
                    l.xp() > 0 ? Tidepool.tr("after_battle.xp", Tidepool.number(l.xp())) : "", l.ready() > 0 ? "\u00a7a" + Tidepool.tr("after_battle.ready.what", l.ready()) : "")));
        }
        PartyKit.bar(g, c.right() - 3, top(false), fits, ROW, all.size(), leftScroll);
    }

    /** What was found on the foes, and who of them was taken. */
    private void brought(GuiGraphics g, Tidepool.Rect c) {
        T.heading(g, font, Tidepool.fitTitle(font, Tidepool.tr("after_battle.won"), c.w()), c.x(), c.y(), c.w());
        int half = c.w() / 2;
        hovers.add(new Hover(PartyKit.stat(g, font, c.x(), c.y() + HEADS, half, Tidepool.tr("after_battle.money", view.town()), "+" + Tidepool.number(view.money()), PartyKit.ADDED), () -> List.of(Tidepool.tr("after_battle.money.what", view.town()))));
        stat(g, c.x() + half, c.y() + HEADS, half + 2, "food", "+" + view.food(), PartyKit.ADDED, () -> List.of(Tidepool.tr("after_battle.food.what")));
        List<Squad> all = captives();
        int fits = fits(true), top = top(true);
        rightScroll = Math.max(0, Math.min(rightScroll, all.size() - fits));
        if (all.isEmpty()) NestFrame.wrapped(g, font, Tidepool.tr("after_battle.no_captives"), c.x() + 2, top + 4, c.w() - 6, T.muted());
        for (int i = rightScroll; i < Math.min(all.size(), rightScroll + fits); i++) {
            Squad s = all.get(i);
            Tidepool.Rect r = new Tidepool.Rect(c.x(), top + (i - rightScroll) * ROW, c.w() - (all.size() > fits ? 5 : 0), ROW - 2);
            PartyKit.captives(g, font, r, s, body(s.species()).orElse(null), 5, false, false, Tidepool.tr("after_battle.captive"), PartyKit.ADDED);
            hovers.add(new Hover(r, () -> List.of(PartyKit.name(s) + " " + PartyKit.roman(s.rank().tier()), Tidepool.tr("party.captives.count", s.size()), Tidepool.tr("after_battle.captive.what"))));
        }
        PartyKit.bar(g, c.right() - 3, top, fits, ROW, all.size(), rightScroll);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        int by = (int) -Math.signum(dy);
        if (mx >= column(true).x() - 3) rightScroll += by;
        else leftScroll += by;
        return by != 0;
    }

    static void forShots(AfterBattlePayload msg) {
        view = msg;
        Minecraft.getInstance().setScreen(new AfterBattleScreen());
    }
}
