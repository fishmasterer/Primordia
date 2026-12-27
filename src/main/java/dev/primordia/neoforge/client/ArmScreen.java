package dev.primordia.neoforge.client;

import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.weapon.Weapon;
import dev.primordia.neoforge.client.editor.WeaponDrawing;
import dev.primordia.neoforge.client.ui.FocusCard;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Over the Party screen: which of the player's weapons a stack is given to learn from, with what each teaches and how many of the
 * stack that makes ready. Like everything there it is only settled by its Done.
 */
public final class ArmScreen extends Screen implements CampView.Shown {
    private static final Theme T = Theme.CIV;
    private static final int ROW = 20, WELL = 0xFFE4D3AE, WELL_EDGE = 0xFFC9B48A, GOOD = 0xFF2F7A45, NAVY = 0xFF2D4A7A, TEAL = 0xFF1F8A7C;

    private final Screen parent;
    private final Squad stack;
    private final List<Weapon> weapons;
    private final Consumer<List<Weapon>> give;
    private final Set<UUID> picked = new LinkedHashSet<>();
    private final WeaponDrawing art = new WeaponDrawing();
    private int scroll;

    /** @param weapons the ones they can have; {@code give} gets those that were picked */
    ArmScreen(Screen parent, Squad stack, List<Weapon> weapons, Consumer<List<Weapon>> give) {
        super(Component.translatable("primordia.ui.party.arm.title"));
        this.parent = parent;
        this.stack = stack;
        this.weapons = weapons.stream().sorted(Comparator.<Weapon>comparingInt(Weapon::worth).thenComparing(Weapon::id)).toList();
        this.give = give;
    }

    private Tidepool.Rect frame() { return Tidepool.frame(width, height, 230, 196); }

    private int top() { return frame().y() + 48; }

    private int fits() { return Math.max(1, (frame().bottom() - 48 - top()) / ROW); }

    /** The stack once it has learnt from what is picked. */
    private Squad after() {
        Squad s = stack;
        for (Weapon w : weapons) if (picked.contains(w.id())) s = SquadRules.learnt(s, SquadRules.teaches(w));
        return s;
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        PlaceScreen.behind(parent);
        Tidepool.Rect f = frame();
        scroll = Math.max(0, Math.min(scroll, weapons.size() - fits()));
        for (int i = 0; i < Math.min(fits(), weapons.size()); i++) {
            Weapon w = weapons.get(i + scroll);
            FocusCard card = new FocusCard(new Tidepool.Rect(f.x() + 9, top() + i * ROW, f.w() - 18 - (weapons.size() > fits() ? 5 : 0), ROW - 2), Component.literal(WeaponDrawing.title(w)), () -> {
                if (!picked.remove(w.id())) picked.add(w.id());
                rebuildWidgets();
            });
            // One more would teach them nothing.
            card.active = picked.contains(w.id()) || SquadRules.learns(after());
            addRenderableWidget(card);
        }
        int by = f.bottom() - 26;
        addRenderableWidget(TidepoolButton.of(Component.translatable("primordia.ui.party.arm.give"), b -> {
            List<Weapon> out = weapons.stream().filter(w -> picked.contains(w.id())).toList();
            onClose();
            give.accept(out);
        }, f.right() - 9 - 50, by, 50, 18).theme(T)).primary().active = !picked.isEmpty();
        addRenderableWidget(TidepoolButton.of(Component.translatable("primordia.ui.party.arm.back"), b -> onClose(), f.right() - 9 - 102, by, 50, 18).theme(T));
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        scroll -= (int) Math.signum(dy);
        rebuildWidgets();
        return true;
    }

    @Override
    public void onClose() { minecraft.setScreen(parent); }

    @Override
    public void removed() { art.close(); }

    @Override
    public void tick() { PlaceScreen.behind(parent); }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) { Tidepool.scrim(g, width, height); }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        Tidepool.Rect f = frame();
        T.panel(g, f);
        T.titlePlate(g, font, getTitle().getString(), f.cx(), f.y() + 4);
        int x = f.x() + 9, w = f.w() - 18;
        NestFrame.wrapped(g, font, Tidepool.tr("party.arm.about", stack.size(), PartyKit.name(stack)), x, f.y() + 24, w, T.muted());
        var body = WeaponDrawing.holder(ClientForms.self().map(s -> s.genome).stream());
        art.frame(g, body);
        int i = 0;
        for (Renderable r : renderables) {
            if (!(r instanceof FocusCard card)) continue;
            Weapon weapon = weapons.get(scroll + i++);
            int cx = card.getX(), cy = card.getY(), cw = card.getWidth();
            boolean on = picked.contains(weapon.id());
            if (on || card.active && card.lit(mx, my)) T.cardSelected(g, cx, cy, cw, 18);
            else T.card(g, cx, cy, cw, 18);
            if (on) g.renderOutline(cx, cy, cw, 18, TEAL);
            g.fill(cx + 2, cy + 1, cx + 20, cy + 17, WELL);
            g.renderOutline(cx + 2, cy + 1, 18, 16, WELL_EDGE);
            g.flush(); // the picture is drawn at once, and the well under it has to be there
            art.whole(g, body, weapon.design(), cx + 11, cy + 9, 15);
            String xp = Tidepool.tr("party.arm.teaches", Tidepool.number(SquadRules.teaches(weapon)));
            Tidepool.right(g, font, xp, cx + cw - 5, cy + 6, on ? GOOD : card.active ? T.text() : T.muted(), false);
            g.drawString(font, Tidepool.fit(font, WeaponDrawing.title(weapon), cw - 34 - font.width(xp)), cx + 24, cy + 6, card.active ? NAVY : T.muted(), false);
        }
        PartyKit.bar(g, f.right() - 12, top(), fits(), ROW, weapons.size(), scroll);
        Squad then = after();
        int y = f.bottom() - 42;
        g.fill(x, y - 3, x + w, y - 2, 0xFF9C8A66);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("party.arm.xp", Tidepool.number(then.xp()), Tidepool.number(SquadRules.needs(stack))), w), x, y + 1, T.text(), false);
        int ready = SquadRules.raises(then);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("party.arm.ready", ready), w - 106), x, y + 21, ready > SquadRules.raises(stack) ? GOOD : T.muted(), false);
        for (Renderable r : renderables) r.render(g, mx, my, pt);
    }
}
