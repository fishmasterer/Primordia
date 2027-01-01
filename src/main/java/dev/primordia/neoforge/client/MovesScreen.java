package dev.primordia.neoforge.client;

import dev.primordia.core.companion.MoveKeys;
import dev.primordia.core.diorama.Setting;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.social.Display;
import dev.primordia.neoforge.client.editor.EditorStage;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.LightLayer;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The Moves page: the player's creature with a line from each move of its body to the part that makes it, what was learnt from others beside
 * it, and along the bottom the six keys of the set that is looked at. A move goes on a key by choosing the two, in either order, or by
 * pressing the key itself while the move is pointed at. Opened by holding the stance key ({@link Moves}). The game doesn't pause.
 */
public final class MovesScreen extends Screen {
    private static final int CREAM = 0xFFF4EAD0, DIM = 0xFFCDB78F, GOLD = 0xFFF0D08C, DARK = 0xFF140D0B, CORD = 0xFFE9DDBF;
    /** The least room the page is laid out for, in its own units; the height of the band with the keys, and from card to card. */
    private static final double LEAST_W = 424, LEAST_H = 240, BAND = 74, CARD = 49, CELL = 24.5;
    /** As on the page of skills: seen from the side, turned a little to whoever looks. */
    private static final float SIDE = 250;
    /** Each display's own key. */
    private static final int[] DISPLAY_KEYS = {3, 4, 5, 2};

    private final JournalScene scene = new JournalScene();
    private double unit = 1, w, h;
    private int set = Moves.set();
    /** What is chosen: a key, or -1, and a move, or "". */
    private int key = -1;
    private String move = "";
    /** What is pointed at now. */
    private String over = "";
    private List<String> body = List.of(), learnt = List.of();
    private final List<Pin> pins = new ArrayList<>();
    private final List<Cell> cells = new ArrayList<>();
    private double panelX, panelWide;
    /** The first row shown of what was learnt, and how many there are that don't fit. */
    private int row, below;
    private boolean asked, refused;

    private record Pin(String move, double x, double y, boolean left, Press press) {}

    private record Cell(String move, double x, double y, Press press) {}

    private final List<Press> cards = new ArrayList<>(), tabs = new ArrayList<>();
    private Press free, trophies;

    MovesScreen() { super(Component.translatable("primordia.ui.moves.title")); }

    private static String tr(String k, Object... args) { return Tidepool.tr("moves." + k, args); }

    private boolean social() { return set == Moves.SOCIAL; }

    /** The server answered: {@code same} if it changed nothing. */
    void told(boolean same) {
        refused = asked && same;
        asked = false;
        rebuildWidgets();
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void removed() { scene.close(); }

    // ---- laying it out -----------------------------------------------------------------------------------------------

    /** Something to press, which the page itself draws. It takes the keyboard's focus and is read out. */
    private final class Press extends Button {
        final double x, y, wide, high;

        Press(String text, double x, double y, double wide, double high, Runnable run) {
            super((int) Math.floor(x * unit), (int) Math.floor(y * unit), (int) Math.ceil(wide * unit), (int) Math.ceil(high * unit), Component.literal(text), b -> run.run(), DEFAULT_NARRATION);
            this.x = x;
            this.y = y;
            this.wide = wide;
            this.high = high;
            addRenderableWidget(this);
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float pt) {
            if (isFocused()) g.renderOutline(getX(), getY(), getWidth(), getHeight(), 0x90FFFAEA);
        }

        @Override
        public void playDownSound(SoundManager sounds) { Tidepool.click(); }
    }

    @Override
    protected void init() {
        font = Tidepool.font();
        var window = minecraft.getWindow();
        int dots = Math.max(1, (int) Math.min(window.getWidth() / LEAST_W, window.getHeight() / LEAST_H));
        if (dots > 1) dots -= dots % 2; // the thin art has two dots to a unit
        unit = dots / window.getGuiScale();
        w = width / unit;
        h = height / unit;
        pins.clear();
        cells.clear();
        cards.clear();
        tabs.clear();
        body = social() ? List.of() : Moves.body();
        learnt = social() ? List.of() : Moves.learnt();

        double low = h - BAND;
        int rows = Math.max(1, (int) ((low - 26 - 20 - 17) / CELL)), cols = Math.clamp((learnt.size() + rows - 1) / rows, 4, 6);
        below = Math.max(0, (learnt.size() + cols - 1) / cols - rows);
        row = Math.min(row, below);
        panelWide = cols * CELL + 15;
        panelX = w - panelWide - 6;
        for (int i = 0; i < rows * cols && row * cols + i < learnt.size(); i++) {
            String m = learnt.get(row * cols + i);
            double x = panelX + 8.5 + i % cols * CELL, y = 45 + i / cols * CELL;
            cells.add(new Cell(m, x, y, new Press(Moves.name(m), x, y, Fine.FRAME, Fine.FRAME, () -> pick(m))));
        }
        pins();
        double all = 3 * 59 - 2, from = Math.max(20 + font.width(Tidepool.title(tr("title"))), (panelX - all) / 2);
        for (int i = 0; i <= Moves.SOCIAL; i++) {
            int to = i;
            tabs.add(new Press(Moves.setName(i), from + i * 59, 5, 57, 16, () -> {
                set = to;
                key = -1;
                move = "";
                refused = false;
                rebuildWidgets();
            }));
        }
        for (int i = 0; i < MoveKeys.KEYS; i++) {
            int k = i;
            cards.add(new Press(PadKeys.named(Moves.KEYS[i]), 12 + i * CARD, low + 13, 47, 54, () -> card(k)));
        }
        free = new Press(tr("free"), w - font.width(tr("free")) - 14, h - 18, font.width(tr("free")) + 8, 14, () -> put(key, ""));
        trophies = new Press(Tidepool.tr("trophies.title"), panelX + 8, low - 21, font.width(Tidepool.tr("trophies.title")) + 8, 13, () -> minecraft.setScreen(new TrophiesScreen(this)));
        trophies.visible = !social() && !ApexMoveClient.mine.won().isEmpty();
    }

    /** The moves of the body stand on the side their part is on, from the top down as the parts are, so that no lines cross. */
    private void pins() {
        List<String> left = new ArrayList<>(), right = new ArrayList<>();
        double cx = panelX / 2;
        for (String m : body) (at(m)[0] < cx ? left : right).add(m);
        while (left.size() > right.size() + 1) right.add(left.remove(farthest(left, true)));
        while (right.size() > left.size() + 1) left.add(right.remove(farthest(right, false)));
        for (List<String> side : List.of(left, right)) {
            side.sort(Comparator.comparingDouble(m -> at(m)[1]));
            double room = h - BAND - 34, step = room / side.size();
            for (int i = 0; i < side.size(); i++) {
                String m = side.get(i);
                boolean l = side == left;
                double x = l ? Math.max(58, panelX * 0.2) : Math.min(panelX - 80, panelX * 0.8), y = Math.round(28 + step * (i + 0.5) - 14);
                pins.add(new Pin(m, x, y, l, new Press(Moves.name(m), x, y, Fine.FRAME, Fine.FRAME, () -> pick(m))));
            }
        }
    }

    private int farthest(List<String> of, boolean right) {
        int best = 0;
        for (int i = 1; i < of.size(); i++) if (right == at(of.get(i))[0] > at(of.get(best))[0]) best = i;
        return best;
    }

    /** Where the part is that makes a move, in the page's units; the middle of the body before it was ever drawn. */
    private double[] at(String m) {
        var self = ClientForms.self().orElse(null);
        if (self != null) for (var p : self.genome.parts()) {
            PartDefinition def = PartDataLoader.INSTANCE.get(p.partId()).orElse(null);
            double[] q = def == null || !Moves.makes(def, m) ? null : scene.worn().get(p.partId());
            if (q != null) return new double[]{q[0] / unit, q[1] / unit};
        }
        JournalScene.Marks marks = scene.marks();
        return marks == null ? new double[]{panelX / 2, h * 0.4} : new double[]{marks.jaws()[0] / unit, marks.jaws()[1] / unit};
    }

    // ---- choosing ----------------------------------------------------------------------------------------------------

    private void pick(String m) {
        refused = false;
        if (key >= 0) put(key, m);
        else move = m.equals(move) ? "" : m;
    }

    private void card(int k) {
        refused = false;
        if (social()) return;
        if (!move.isEmpty()) put(k, move);
        else key = k == key ? -1 : k;
    }

    private void put(int k, String m) {
        key = -1;
        move = "";
        if (k < 0 || social() || Moves.keys.set(set).get(k).equals(m)) return;
        asked = true;
        Moves.put(set, k, m);
    }

    @Override
    public boolean keyPressed(int code, int scan, int mods) {
        if (PlayerFormClient.STANCE.matches(code, scan)) {
            onClose();
            return true;
        }
        for (int i = 0; i < Moves.KEYS.length; i++) if (Moves.KEYS[i].matches(code, scan)) {
            refused = false;
            if (!over.isEmpty() && !social()) put(i, over);
            else card(i);
            return true;
        }
        return super.keyPressed(code, scan, mods);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        int to = Math.clamp(row - (int) Math.signum(dy), 0, below);
        if (social() || to == row) return super.mouseScrolled(mx, my, dx, dy);
        row = to;
        rebuildWidgets();
        return true;
    }

    @Override
    public void tick() {
        if (ClientForms.self().isEmpty()) onClose();
        else if (!social() && (!body.equals(Moves.body()) || !learnt.equals(Moves.learnt()))) rebuildWidgets();
    }

    // ---- drawing -----------------------------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {}

    private JournalScene.Place place() {
        boolean afloat = minecraft.player.isUnderWater(), under = !afloat && minecraft.level.getBrightness(LightLayer.SKY, minecraft.player.blockPosition()) == 0;
        return new JournalScene.Place(under ? Setting.PLAINS : null, afloat, JournalScene.now(), EditorStage.Scene.WIDE, false);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        var self = ClientForms.self().orElse(null);
        if (self == null || minecraft.player == null) return;
        boolean first = scene.marks() == null;
        double middle = social() ? w / 2 : panelX / 2, room = Math.min(panelX * 0.62, h - BAND - 24);
        float yaw = SIDE + (float) Math.sin(net.minecraft.Util.getMillis() / 2600.0) * 2;
        scene.draw(g, width, height, place(), new JournalScene.Who(self.genome, false, ""), middle * unit, (h - BAND - 14) * unit, room * unit, yaw,
                new FaceInput(Math.clamp((mouseX - width / 2.0) / (width / 2.0), -0.6, 0.6), 0, self.genome.name().hashCode(), false, false));
        if (first && scene.marks() != null) rebuildWidgets(); // now it is known where the parts are

        over = "";
        for (Pin p : pins) if (p.press.isHoveredOrFocused()) over = p.move;
        for (Cell c : cells) if (c.press.isHoveredOrFocused()) over = c.move;
        int lit = key;
        for (int i = 0; i < cards.size(); i++) if (cards.get(i).isHoveredOrFocused()) lit = i;
        free.visible = key >= 0 && !social() && !Moves.keys.set(set).get(key).isEmpty();

        try (Fine f = Fine.open(g, unit)) {
            f.box(0, 0, w, h, 0x48140D0B);
            title(f, tr("title"), 12, 8, CREAM);
            for (int i = 0; i < tabs.size(); i++) {
                Press t = tabs.get(i);
                hide(f, i == set ? "tab_on" : t.isHoveredOrFocused() ? "tab_hover" : "tab", t.x, t.y, t.wide, t.high);
                words(f, t.getMessage().getString(), t.x + t.wide / 2, t.y + 4, i == set ? CREAM : DIM, 0.5);
            }
            for (Pin p : pins) string(f, p.x + (p.left ? Fine.FRAME : 0), p.y + Fine.FRAME / 2.0, at(p.move), p.move.equals(move) || p.move.equals(over));
            for (Pin p : pins) {
                slot(f, p.move, p.x, p.y);
                f.say(Component.literal(Tidepool.fit(font, Moves.name(p.move), (int) (p.left ? p.x - 7 : panelX - p.x - Fine.FRAME - 7))), p.left ? p.x - 4 : p.x + Fine.FRAME + 4, p.y + 6, p.move.equals(move) ? GOLD : CREAM, p.left ? 1 : 0);
            }
            if (!social()) learnt(f);
            hide(f, "band", 0, h - BAND, w, BAND);
            for (int i = 0; i < cards.size(); i++) card(f, i, lit);
            about(f, lit);
            if (free.visible) {
                hide(f, free.isHoveredOrFocused() ? "button_hover" : "button", free.x, free.y, free.wide, free.high);
                words(f, tr("free"), free.x + free.wide / 2, free.y + 3, CREAM, 0.5);
            }
        }
        for (var r : renderables) r.render(g, mouseX, mouseY, pt);
    }

    private void learnt(Fine f) {
        double low = h - BAND;
        hide(f, "patch", panelX, 26, panelWide, low - 30);
        words(f, tr("learnt"), panelX + 9, 33, GOLD, 0);
        words(f, String.valueOf(learnt.size()), panelX + panelWide - 9, 33, DIM, 1);
        for (Cell c : cells) slot(f, c.move, c.x, c.y);
        if (below > 0) { // the wheel turns the rest up
            double high = low - 26 - 45, part = high * 4 / (4 + below);
            f.box(panelX + panelWide - 7, 45, 2, high, DARK);
            f.box(panelX + panelWide - 7, 45 + (high - part) * row / below, 2, part, GOLD);
        }
        if (learnt.isEmpty()) lines(f, tr(ApexMoveClient.mine.won().isEmpty() ? "learnt.none" : "learnt.waits"), panelX + 9, 47, (int) panelWide - 18, 9, DIM);
        if (trophies.visible) {
            words(f, trophies.getMessage().getString(), trophies.x + 2, trophies.y + 3, trophies.isHoveredOrFocused() ? GOLD : DIM, 0);
            if (ApexMoveClient.asks()) f.box(trophies.x + trophies.wide - 3, trophies.y + 3, 3, 3, GOLD);
        }
    }

    /** A move in its square, with the key it is on in this set. */
    private void slot(Fine f, String m, double x, double y) {
        f.box(x + 1, y + 1, Fine.FRAME - 2, Fine.FRAME - 2, 0xD0140D0B);
        glyph(f, Moves.glyph(m), x + 2.5, y + 2.5, 1);
        f.frame(m.equals(move) ? "on" : m.equals(over) ? "hot" : "", x, y);
        int k = Moves.keys.keyOf(set, m);
        if (k < 0) return;
        String cap = Hud.key(Moves.KEYS[k]);
        if (!cap.isEmpty()) f.key(cap, x + Fine.FRAME - Fine.keyWide(cap) + 1, y + 13, m.equals(move));
    }

    /** What is on a key: the words of the move, and its picture twice as large as elsewhere. */
    private void card(Fine f, int i, int lit) {
        Press c = cards.get(i);
        String name = "", glyph = "";
        boolean works = true;
        if (social()) {
            for (Display d : Display.values()) if (DISPLAY_KEYS[d.ordinal()] == i) {
                name = d.displayName;
                glyph = "display_" + d.name().toLowerCase(java.util.Locale.ROOT);
            }
        } else {
            String m = Moves.keys.set(set).get(i);
            works = m.isEmpty() || Moves.has(m);
            if (!m.isEmpty()) {
                name = Moves.name(m);
                glyph = Moves.glyph(m);
            }
        }
        boolean on = i == key;
        hide(f, on ? "hollow_on" : i == lit || !move.isEmpty() && !social() ? "hollow_hover" : "hollow", c.x, c.y, c.wide, c.high);
        if (!glyph.isEmpty()) {
            f.alpha(works ? 1 : 0.35);
            glyph(f, glyph, c.x + c.wide / 2 - 13, c.y + 6, 2);
            f.alpha(1);
        }
        words(f, Tidepool.fit(font, name, (int) c.wide - 4), c.x + c.wide / 2, c.y + c.high - 14, on ? GOLD : works ? CREAM : DIM, 0.5);
        String cap = Hud.key(Moves.KEYS[i]);
        if (!cap.isEmpty()) f.key(cap, c.x + 3, c.y + 3, on);
    }

    /** What is pointed at, or chosen, or on the key that is; and with nothing at all, how it is done. */
    private void about(Fine f, int lit) {
        double x = 12 + MoveKeys.KEYS * CARD + 5, y = h - BAND + 13;
        int wide = (int) (w - x - 9);
        String m = !over.isEmpty() ? over : !move.isEmpty() ? move : lit >= 0 && !social() ? Moves.keys.set(set).get(lit) : "";
        if (refused) {
            lines(f, tr("fighting", dev.primordia.core.tribe.ApexMove.CALM / 20), x, y, wide, 5, GOLD);
            return;
        }
        if (m.isEmpty()) {
            lines(f, tr(social() ? "how.social" : key >= 0 ? "how.key" : Moves.keys.set(set).stream().allMatch(String::isEmpty) ? "how.empty" : "how"), x, y, wide, 5, DIM);
            return;
        }
        title(f, Tidepool.fitTitle(font, Moves.name(m), wide), x, y, GOLD);
        if (!Moves.has(m)) {
            lines(f, tr("asleep"), x, y + 15, wide, 4, DIM);
            return;
        }
        Moves.Worth worth = Moves.worth(m);
        double under = lines(f, Moves.does(m), x, y + 14, wide, worth.better().isEmpty() ? 3 : 2, CREAM) + 2;
        String rest = worth.rests() <= 0 ? tr("heats") : tr(Moves.apex(m) != null || Moves.mob(m) != null ? "rests.shared" : "rests", (worth.rests() + 19) / 20);
        words(f, !move.isEmpty() && over.isEmpty() ? tr("how.move") : worth.tier() > 0 ? tr("tier", worth.tier(), (worth.rests() + 19) / 20) : rest, x, under, DIM, 0);
        if (!worth.better().isEmpty()) words(f, worth.better(), x, under + 10, GOLD, 0);
    }

    private double lines(Fine f, String text, double x, double y, int wide, int most, int colour) {
        for (var l : font.getSplitter().splitLines(text, wide, Style.EMPTY)) {
            if (most-- <= 0) break;
            words(f, l.getString().strip(), x, y, colour, 0);
            y += 10;
        }
        return y;
    }

    // ---- brushes -----------------------------------------------------------------------------------------------------

    private void words(Fine f, String s, double x, double y, int colour, double align) { words(f, Component.literal(s), x, y, colour, align, false); }

    private void title(Fine f, String s, double x, double y, int colour) { words(f, Tidepool.title(s), x, y, colour, 0, true); }

    private void words(Fine f, Component s, double x, double y, int colour, double align, boolean shadow) {
        var pose = f.g.pose();
        pose.pushPose();
        pose.translate(Math.round(x - font.width(s) * align), Math.round(y), 0);
        f.g.drawString(font, s, 0, 0, colour, shadow);
        pose.popPose();
    }

    private static void glyph(Fine f, String name, double x, double y, float size) {
        var pose = f.g.pose();
        pose.pushPose();
        pose.translate(x, y, 0);
        pose.scale(size == 1 ? 1 : 1.6f, size == 1 ? 1 : 1.6f, 1);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        Tidepool.glyph(f.g, name, 0, 0);
        pose.popPose();
    }

    private static void hide(Fine f, String name, double x, double y, double wide, double high) {
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        f.g.blitSprite(ResourceLocation.fromNamespaceAndPath("primordia", "tidepool/hide_" + name), (int) Math.round(x), (int) Math.round(y), (int) Math.ceil(wide), (int) Math.ceil(high));
    }

    /** A cord from a move to the part that makes it, with a bead at its end. */
    private static void string(Fine f, double x0, double y0, @Nullable double[] to, boolean lit) {
        if (to == null) return;
        var pose = f.g.pose();
        pose.pushPose();
        pose.translate(x0, y0, 0);
        pose.mulPose(com.mojang.math.Axis.ZP.rotation((float) Math.atan2(to[1] - y0, to[0] - x0)));
        double len = Math.hypot(to[0] - x0, to[1] - y0);
        f.box(0, -1.5, len, 3, DARK);
        f.box(0, -0.5, len, 1, lit ? GOLD : CORD);
        pose.popPose();
        f.disc(to[0], to[1], 3.5, DARK);
        f.disc(to[0], to[1], 2.5, lit ? GOLD : CORD);
    }
}
