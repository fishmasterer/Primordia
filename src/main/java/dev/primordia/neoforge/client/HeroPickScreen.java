package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.FocusCard;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.network.HeroActionPayload;
import dev.primordia.neoforge.network.HeroActionPayload.Action;
import dev.primordia.neoforge.network.HeroPickPayload;
import dev.primordia.neoforge.network.HeroPickPayload.Row;
import dev.primordia.neoforge.network.WarMapPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/** A small list over whatever was open: what a hero could do, or who could govern a place. The server says what is in it ({@link HeroPickPayload}). */
public final class HeroPickScreen extends Screen implements CampView.Shown {
    private static final Theme T = Theme.CIV;
    private static final int W = 236, H = 184, ROW = 26;

    private HeroPickPayload view;
    @Nullable private final Screen under;
    private int scroll;

    private HeroPickScreen(HeroPickPayload view, @Nullable Screen under) {
        super(view.title());
        this.view = view;
        this.under = under;
    }

    // ---- opening it --------------------------------------------------------------------------------------------------

    /** Asks the server what a hero of the player's could do. */
    static void ask(UUID hero) {
        PacketDistributor.sendToServer(new HeroActionPayload(Action.DUTIES, hero, ""));
    }

    /** Asks the server who could govern a place: the town by its own id, or a city it holds. */
    public static void askGovernor(UUID place) {
        PacketDistributor.sendToServer(new HeroActionPayload(Action.GOVERNORS, place, ""));
    }

    /** Asks the server which member of the town a place it holds could be given to. */
    static void askFief(UUID place) {
        PacketDistributor.sendToServer(new HeroActionPayload(Action.FIEFS, place, ""));
    }

    static void got(HeroPickPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(new HeroPickScreen(msg, mc.screen instanceof HeroPickScreen s ? s.under : mc.screen));
    }

    @Override
    public void onClose() {
        minecraft.setScreen(under);
    }

    /** The place it was opened from goes on behind it. */
    @Override
    public void tick() { PlaceScreen.behind(under); }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void resize(Minecraft mc, int w, int h) {
        if (under != null) under.resize(mc, w, h);
        super.resize(mc, w, h);
    }

    private void pick(Row r) {
        if (!r.can()) return;
        onClose();
        if (r.duty().equals(HeroPickPayload.PLACE)) {
            if (under instanceof AtlasScreen map) map.placeFor(r.hero());
            else AtlasScreen.openPlacing(r.hero());
            return;
        }
        PacketDistributor.sendToServer(new HeroActionPayload(Action.DUTY, r.hero(), r.duty()));
        // What is under it shows how things are now.
        if (under instanceof AtlasScreen) PacketDistributor.sendToServer(new WarMapPayload(WarMapPayload.AGAIN, 0, 0, ""));
        else if (under instanceof HeroScreen) HeroScreen.ask(r.hero());
        else if (under instanceof TownSheetScreen sheet) sheet.again();
    }

    // ---- where things are --------------------------------------------------------------------------------------------

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    private int fits() {
        return Math.max(1, (frame().h() - 24 - 32) / ROW);
    }

    private Tidepool.Rect row(int i) {
        Tidepool.Rect f = frame();
        return new Tidepool.Rect(f.x() + 9, f.y() + 24 + i * ROW, f.w() - 18 - (view.rows().size() > fits() ? 6 : 0), ROW - 2);
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        scroll = Math.max(0, Math.min(scroll, view.rows().size() - fits()));
        for (int i = 0; i < Math.min(fits(), view.rows().size()); i++) {
            Row r = view.rows().get(i + scroll);
            FocusCard c = new FocusCard(row(i), r.label(), () -> pick(r));
            c.active = r.can();
            addRenderableWidget(c);
        }
        Tidepool.Rect f = frame();
        addRenderableWidget(TidepoolButton.of(Component.translatable("primordia.ui.hero.back"), b -> onClose(), f.cx() - 30, f.bottom() - 27, 60, 18).theme(T));
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        scroll -= (int) Math.signum(sy);
        rebuildWidgets();
        return true;
    }

    // ---- drawing -----------------------------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float partialTick) {
        if (under != null) {
            under.render(g, -1, -1, partialTick);
            HeroScreen.above(g);
        }
        Tidepool.scrim(g, width, height);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        renderBackground(g, mx, my, partialTick);
        Tidepool.Rect f = frame();
        T.panel(g, f);
        T.titlePlate(g, font, Tidepool.fitTitle(font, view.title().getString(), f.w() - 40), f.cx(), f.y() + 4);
        List<String> says = null;
        for (int i = 0; i < Math.min(fits(), view.rows().size()); i++) {
            Row r = view.rows().get(i + scroll);
            Tidepool.Rect at = row(i);
            boolean over = at.contains(mx, my), lit = r.can() && (over || getFocused() instanceof FocusCard c && c.getY() == at.y());
            if (lit) T.cardSelected(g, at.x(), at.y(), at.w(), at.h());
            else T.card(g, at.x(), at.y(), at.w(), at.h());
            if (r.now()) g.fill(at.x() + 2, at.y() + 2, at.x() + 5, at.bottom() - 2, PartyKit.BRASS);
            String label = r.label().getString(), more = r.more().getString();
            g.drawString(font, Tidepool.fit(font, label, at.w() - 16), at.x() + 9, at.y() + 4, r.can() ? T.cardHead() : T.cardMuted(), false);
            g.drawString(font, Tidepool.fit(font, more, at.w() - 16), at.x() + 9, at.y() + 14, r.can() ? T.cardText() : PartyKit.BAD, false);
            if (over && (font.width(label) > at.w() - 16 || font.width(more) > at.w() - 16)) says = List.of(label, more);
        }
        PartyKit.bar(g, f.right() - 12, f.y() + 24, fits(), ROW, view.rows().size(), scroll);
        for (Renderable r : renderables) r.render(g, mx, my, partialTick);
        if (says != null) T.tooltip(g, font, says, mx, my, width, height);
    }

    /** For the pictures: opens it over what is open now. */
    static void forShots(HeroPickPayload msg) {
        got(msg);
    }
}
