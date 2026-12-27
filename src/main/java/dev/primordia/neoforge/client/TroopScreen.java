package dev.primordia.neoforge.client;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.war.Offers;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadTuning;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.civ.war.TroopTree;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.client.ui.FocusCard;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.form.Forms;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * A troop's page (docs/squads.md): every troop of its land as a tree that grows from left to right, and beside it what the picked
 * one is like, what it costs, and whom it is good against. The Party screen, the Recruits screen and the Journal lead here, and it
 * leads back to whichever it was opened from.
 */
public final class TroopScreen extends Screen {
    private static final Theme T = Theme.CIV;
    private static final int TOP = 24, LINE = 0xFF9C8A66;

    private final Screen back;
    private final Genome body;
    private final int colour;
    private Troop picked;
    private TroopTree tree;
    private final List<FocusCard> cards = new ArrayList<>();

    /** @param body whose body the troops are shown with; the player's own if there is none */
    private TroopScreen(Screen back, Troop picked, Genome body, int colour) {
        super(Component.translatable("primordia.ui.troops.title"));
        this.back = back;
        this.body = body;
        this.colour = colour;
        show(picked);
    }

    static void open(Troop t, Genome body, int colour) {
        Minecraft mc = Minecraft.getInstance();
        Genome of = body != null ? body : mc.player == null ? null : Forms.get(mc.player).genome().orElse(null);
        if (of != null) mc.setScreen(new TroopScreen(mc.screen, t, of, colour));
    }

    /** From the Journal: the troops of the first land, from where the arrows lead to the others. */
    static void openAll() {
        open(TroopTree.of(TroopTree.lands().getFirst()).rows().keySet().stream().filter(Troop::first).findFirst().orElseThrow(), null, PartyKit.NAVY);
    }

    private void show(Troop t) {
        picked = t;
        tree = TroopTree.with(t);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(back);
    }

    // ---- where things are --------------------------------------------------------------------------------------------

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, 400, 230);
    }

    private Tidepool.Rect page() {
        Tidepool.Rect f = frame();
        int w = Math.max(112, f.w() * 36 / 100);
        return new Tidepool.Rect(f.right() - 9 - w, f.y() + TOP, w, f.h() - TOP - 9);
    }

    private Tidepool.Rect tile(Troop t) {
        Tidepool.Rect f = frame();
        int w = (page().x() - f.x() - 14) / 6, all = f.h() - TOP - 22, h = Math.min(40, all / Math.max(1, tree.depth()));
        return new Tidepool.Rect(f.x() + 8 + (t.tier() - 1) * w, f.y() + TOP + 12 + (int) (tree.rows().get(t) * h), w - 6, h - 5);
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        cards.clear();
        for (Troop t : tree.rows().keySet()) {
            FocusCard c = new FocusCard(tile(t), Component.translatable("primordia.ui.troop." + t.id()), () -> {
                picked = t;
                rebuildWidgets();
            });
            cards.add(addRenderableWidget(c));
        }
        Tidepool.Rect f = frame();
        if (!tree.land().isEmpty()) for (int by : new int[] {-1, 1})
            addRenderableWidget(TidepoolButton.of(Component.literal(by < 0 ? "\u2190" : "\u2192"), b -> {
                List<String> lands = TroopTree.lands();
                show(TroopTree.of(lands.get(Math.floorMod(lands.indexOf(tree.land()) + by, lands.size()))).rows().keySet().stream().filter(Troop::first).findFirst().orElseThrow());
                rebuildWidgets();
            }, f.cx() + by * 88 - 8, f.y() + 3, 16, 16).theme(T));
        addRenderableWidget(TidepoolButton.of(Component.translatable("primordia.ui.troops.back"), b -> onClose(), f.right() - 49, f.y() + 3, 42, 16).theme(T));
    }

    // ---- drawing -----------------------------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        renderBackground(g, mx, my, partialTick);
        Tidepool.Rect f = frame();
        T.panel(g, f);
        T.titlePlate(g, font, Tidepool.tr(tree.land().isEmpty() ? "troops.common" : "recruits.land." + tree.land()), f.cx(), f.y() + 4);
        for (int i = 1; i <= 6; i++) {
            Tidepool.Rect r = tile(tree.rows().keySet().iterator().next());
            int w = r.w() + 6;
            Tidepool.centred(g, font, PartyKit.roman(i), f.x() + 8 + (i - 1) * w + r.w() / 2, f.y() + TOP, T.muted(), false);
        }
        for (Troop t : tree.rows().keySet()) for (Troop n : t.next()) line(g, tile(t), tile(n), t == picked || n == picked);
        int i = 0;
        Troop over = null;
        for (Map.Entry<Troop, Double> e : tree.rows().entrySet()) {
            boolean lit = cards.get(i++).lit(mx, my);
            if (lit) over = e.getKey();
            tile(g, e.getKey(), tile(e.getKey()), lit);
        }
        page(g, page());
        for (Renderable r : renderables) r.render(g, mx, my, partialTick);
        if (over != null && over != picked) T.tooltip(g, font, List.of(name(over) + " " + PartyKit.roman(over.tier()), group(over.role().group())), mx, my, width, height);
    }

    private static void line(GuiGraphics g, Tidepool.Rect a, Tidepool.Rect b, boolean lit) {
        int c = lit ? PartyKit.NAVY : LINE, ay = a.y() + a.h() / 2, by = b.y() + b.h() / 2, mid = a.right() + 2;
        g.fill(a.right(), ay, mid + 1, ay + 1, c);
        g.fill(mid, Math.min(ay, by), mid + 1, Math.max(ay, by) + 1, c);
        g.fill(mid, by, b.x(), by + 1, c);
    }

    private void tile(GuiGraphics g, Troop t, Tidepool.Rect r, boolean lit) {
        g.fill(r.x(), r.y(), r.right(), r.bottom(), t == picked ? 0xFFDDEBD8 : 0xFFFFF8E6);
        g.renderOutline(r.x(), r.y(), r.w(), r.h(), t == picked ? PartyKit.ADDED : lit ? PartyKit.NAVY : t.elite() ? PartyKit.BRASS : LINE);
        TroopLooks.portrait(g, body, t, colour, r.x() + 1, r.y() + 1, r.w() - 2, r.h() - 2);
    }

    private void page(GuiGraphics g, Tidepool.Rect c) {
        Troop t = picked;
        T.card(g, c.x(), c.y(), c.w(), c.h());
        int x = c.x() + 5, w = c.w() - 10, y = c.y() + 4;
        int side = c.h() > 180 ? 40 : 30;
        g.fill(x, y, x + side, y + side, PartyKit.BRASS);
        g.fill(x + 1, y + 1, x + side - 1, y + side - 1, PartyKit.CREAM);
        TroopLooks.portrait(g, body, t, colour, x + 1, y + 1, side - 2, side - 2);
        int tx = x + side + 4, tw = w - side - 4, ty = NestFrame.wrapped(g, font, name(t), tx, y + 1, tw, T.cardHead());
        PartyKit.pips(g, tx + 2, ty + 2, t.tier());
        g.drawString(font, Tidepool.fit(font, group(t.role().group()), tw), tx, ty + 7, T.muted(), false);
        y += side + 4;
        SquadTuning n = SquadTuning.now();
        String[][] stats = {{"health", Tidepool.tr("troops.share", Math.round(t.health() * 100))}, {"damage", Tidepool.tr("troops.share", Math.round(t.damage() * 100))},
                {"pace", Tidepool.tr("troops.share", Math.round(t.role().speed() * 100))}, {"reach", t.role().range() == 0 ? Tidepool.tr("troops.close") : String.valueOf(t.role().range())},
                {"price", Tidepool.number(CivTuning.money(Offers.price(t, false)))}, {"wage", Tidepool.number(CivTuning.money(Squad.Rank.at(t.tier()).wage() * n.wage() * n.hire()))}};
        int across = w >= 128 ? 2 : 1, half = across == 2 ? w / 2 - 3 : w;
        for (int i = 0; i < stats.length; i++) {
            int sx = x + i % across * (half + 6), sy = y + i / across * 10;
            g.drawString(font, Tidepool.tr("troops." + stats[i][0]), sx, sy, T.muted(), false);
            Tidepool.right(g, font, stats[i][1], sx + half, sy, T.text(), false);
        }
        y += stats.length / across * 10 + 3;
        for (Troop.Trait trait : Troop.Trait.values()) if (t.role().has(trait) && y < c.bottom() - 28)
            y = NestFrame.wrapped(g, font, "\u2022 " + Tidepool.tr("troops.trait." + trait.name().toLowerCase(Locale.ROOT)), x, y, w, T.text());
        y = kinds(g, x, y + 2, w, c.bottom(), "beats", TroopTree.beats(t), PartyKit.ADDED);
        kinds(g, x, y, w, c.bottom(), "loses", TroopTree.losesTo(t), PartyKit.BAD);
    }

    private int kinds(GuiGraphics g, int x, int y, int w, int bottom, String key, Set<Troop.Group> of, int colour) {
        if (of.isEmpty() || y > bottom - 12) return y;
        Set<Troop.Group> rest = EnumSet.allOf(Troop.Group.class);
        rest.removeAll(of);
        boolean most = of.size() > rest.size() + 1;
        String who = String.join(", ", (most ? rest : of).stream().map(TroopScreen::group).toList());
        return NestFrame.wrapped(g, font, Tidepool.tr("troops." + key, most ? rest.isEmpty() ? Tidepool.tr("troops.everyone") : Tidepool.tr("troops.all_but", who) : who), x, y, w, colour);
    }

    private static String name(Troop t) {
        return Tidepool.tr("troop." + t.id());
    }

    private static String group(Troop.Group g) {
        return Tidepool.tr("army.group." + g.name().toLowerCase(Locale.ROOT));
    }
}
