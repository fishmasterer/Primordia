package dev.primordia.neoforge.client;

import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.war.HeldRules.Spoils;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.client.ui.FocusCard;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.network.CityTakenActionPayload;
import dev.primordia.neoforge.network.CityTakenPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** A city was just taken (docs/sieges.md, "When you win"): mercy, pillage or devastate, with what each brings and costs. The Party screen comes next. */
public final class CityTakenScreen extends Screen {
    private static final Theme T = Theme.CIV;
    private static final int CARD = 42;

    private final CityTakenPayload msg;
    private final List<FocusCard> cards = new ArrayList<>();
    private Spoils picked = Spoils.MERCY;

    private CityTakenScreen(CityTakenPayload msg) {
        super(Component.translatable("primordia.ui.taken.title", msg.name()));
        this.msg = msg;
    }

    static void open(CityTakenPayload msg) {
        Minecraft.getInstance().setScreen(new CityTakenScreen(msg));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, 300, 204);
    }

    private Tidepool.Rect card(int i) {
        Tidepool.Rect f = frame();
        return new Tidepool.Rect(f.x() + 9, f.y() + 34 + i * (CARD + 2), f.w() - 18, CARD);
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        cards.clear();
        for (Spoils s : Spoils.values()) cards.add(addRenderableWidget(new FocusCard(card(s.ordinal()), Component.translatable("primordia.ui.taken." + s.key()), () -> picked = s)));
        Tidepool.Rect f = frame();
        addRenderableWidget(TidepoolButton.of(Component.translatable("primordia.ui.taken.done"), b -> {
            PacketDistributor.sendToServer(new CityTakenActionPayload(msg.city(), picked));
            onClose();
        }, f.right() - 79, f.bottom() - 26, 70, 18).theme(T)).primary();
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        Tidepool.scrim(g, width, height);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        Tidepool.Rect f = frame();
        T.panel(g, f);
        T.titlePlate(g, font, getTitle().getString(), f.cx(), f.y() + 4);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("taken.what"), f.w() - 18), f.x() + 10, f.y() + 21, T.text(), false);
        for (Spoils s : Spoils.values()) {
            Tidepool.Rect r = card(s.ordinal());
            if (picked == s || cards.get(s.ordinal()).lit(mx, my)) T.cardSelected(g, r.x(), r.y(), r.w(), r.h());
            else T.card(g, r.x(), r.y(), r.w(), r.h());
            int x = r.x() + 8, w = r.w() - 14;
            g.drawString(font, Tidepool.tr("taken." + s.key()), x, r.y() + 5, T.cardHead(), false);
            if (picked == s) Tidepool.right(g, font, "\u2714", r.right() - 7, r.y() + 5, 0xFF2F7A45, false);
            g.drawString(font, Tidepool.fit(font, loot(s), w), x, r.y() + 17, T.cardText(), false);
            g.drawString(font, Tidepool.fit(font, cost(s), w), x, r.y() + 28, s == Spoils.MERCY ? 0xFF2F7A45 : PartyKit.BAD, false);
        }
        NestFrame.wrapped(g, font, Tidepool.tr("taken.next"), f.x() + 10, f.bottom() - 26, f.w() - 98, T.muted());
        for (Renderable r : renderables) r.render(g, mx, my, pt);
    }

    /** What the town gets. */
    private String loot(Spoils s) {
        List<String> out = new ArrayList<>();
        for (Resource r : Resource.values()) {
            long n = s.of(msg.stock().get(r.ordinal()));
            if (n > 0 && r != Resource.WEALTH) out.add(n + " " + r.name().toLowerCase(java.util.Locale.ROOT));
        }
        int money = RivalCityRules.worth(s.of(msg.stock().get(Resource.WEALTH.ordinal()))) + (s.purse ? msg.purse() : 0);
        if (money > 0) out.addFirst(Tidepool.money(money));
        return out.isEmpty() ? Tidepool.tr("taken.nothing") : String.join(", ", out);
    }

    /** What it costs. */
    private String cost(Spoils s) {
        if (s == Spoils.MERCY) return Tidepool.tr("taken.free");
        return Tidepool.tr("taken.cost", s.loyalty, s.relation) + (s.levels > 0 && msg.level() > 1 ? ", " + Tidepool.tr("taken.level", msg.level() - s.levels) : "");
    }
}
