package dev.primordia.neoforge.client;

import dev.primordia.core.look.FaceInput;
import dev.primordia.core.nest.NestLevels;
import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.FocusCard;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.network.NestActionPayload;
import dev.primordia.neoforge.network.OpenCreaturesPayload.Row;
import dev.primordia.neoforge.network.OpenNestPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static dev.primordia.neoforge.client.NestFrame.CARD_TITLE;
import static dev.primordia.neoforge.client.NestFrame.FAINT;
import static dev.primordia.neoforge.client.NestFrame.GOOD;
import static dev.primordia.neoforge.client.NestFrame.RUST;
import static dev.primordia.neoforge.client.NestFrame.T;

/**
 * The Nest tab (Nest and Creatures design v2). The left half is the Nest itself: a twig rim and a down hollow, you in
 * the middle and each resident in its own cup, with an empty cup for each free place; clicking it opens the Creatures
 * tab. Under it, the food store as a gauge. The right half holds only real actions: Evolve and Sleep, the Nest level
 * (what it gives now, what the next gives, the cost with what is missing, and Grow Nest), and New Generation, which
 * asks twice. Top right is "Home Nest" on your home, or a Make Home button on another of your Nests.
 */
public class NestScreen extends Screen {
    private OpenNestPayload nest;
    /** When New Generation was first clicked; a second click within {@link #CONFIRM_MS} starts it. */
    private long armedAt;
    private static final int CONFIRM_MS = 4000;
    private static final int PIC_W = 196, PIC_H = 146, ROW_W = 174;

    private FocusCard evolve, sleep, sea, picture;
    private TidepoolButton grow, makeHome;

    public NestScreen(OpenNestPayload nest) {
        super(Component.literal("Nest"));
        this.nest = nest;
    }

    static void open(OpenNestPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof NestScreen s && s.nest.pos().equals(msg.pos())) s.nest = msg;
        else mc.setScreen(new NestScreen(msg));
    }

    private Tidepool.Rect frame() {
        return NestFrame.frame(width, height);
    }

    private Tidepool.Rect picture(Tidepool.Rect f) {
        return new Tidepool.Rect(f.x() + 11, f.y() + 28, PIC_W, PIC_H);
    }

    /** The right-hand rows: 0 Evolve, 1 Sleep, 2 Nest level, 3 New Generation. */
    private Tidepool.Rect row(Tidepool.Rect f, int i) {
        int top = f.y() + 28, x = f.x() + 215;
        return switch (i) {
            case 0 -> new Tidepool.Rect(x, top, ROW_W, 36);
            case 1 -> new Tidepool.Rect(x, top + 40, ROW_W, 36);
            case 2 -> new Tidepool.Rect(x, top + 80, ROW_W, 78);
            default -> new Tidepool.Rect(x, top + 162, ROW_W, 28);
        };
    }

    private void send(int action) {
        PacketDistributor.sendToServer(new NestActionPayload(nest.pos(), action));
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = frame();
        evolve = addRenderableWidget(new FocusCard(row(f, 0), Component.literal(Tidepool.tr("nest.evolve")), () -> send(NestActionPayload.EVOLVE)));
        sleep = addRenderableWidget(new FocusCard(row(f, 1), Component.literal(Tidepool.tr("nest.sleep")), () -> {
            send(NestActionPayload.SLEEP);
            onClose();
        }));
        Tidepool.Rect lv = row(f, 2);
        grow = addRenderableWidget(TidepoolButton.of(Component.literal(Tidepool.tr("nest.level.grow")), b -> send(NestActionPayload.UPGRADE),
                lv.right() - 8 - 60, lv.bottom() - 24, 60, 18).theme(T));
        // A new generation can't be undone until it grows up: the first press only arms it.
        sea = addRenderableWidget(new FocusCard(row(f, 3), Component.literal(Tidepool.tr("nest.sea")), () -> {
            if (!armed()) {
                armedAt = System.currentTimeMillis();
                return;
            }
            armedAt = 0;
            send(NestActionPayload.NEW_GENERATION);
            onClose();
        }));
        picture = addRenderableWidget(new FocusCard(picture(f), Component.literal(Tidepool.tr("nest.tab.creatures")), () -> send(NestActionPayload.CREATURES)));
        Tidepool.Rect mh = NestFrame.makeHome(f);
        makeHome = addRenderableWidget(TidepoolButton.of(Component.literal(Tidepool.tr("nest.make_home")), b -> send(NestActionPayload.MAKE_HOME),
                mh.x(), mh.y(), mh.w(), mh.h()).theme(T));
    }

    private boolean armed() {
        return armedAt != 0 && System.currentTimeMillis() - armedAt < CONFIRM_MS;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // Drawn first in render, under the panel: Screen.render would draw it again over everything drawn before it.
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        NestFrame.camp = nest.camp();
        int t = NestFrame.tabAt(font, frame(), mx, my);
        if (t == NestFrame.TAB_CREATURES || t == NestFrame.TAB_TRIBE) {
            Tidepool.click();
            send(t == NestFrame.TAB_TRIBE ? NestActionPayload.TRIBE : NestActionPayload.CREATURES);
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    private int living() {
        return nest.mine() ? nest.living().size() : nest.residents();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
        Tidepool.Rect f = frame();
        NestFrame.camp = nest.camp();
        NestFrame.draw(g, font, f, nest.owner(), NestFrame.TAB_NEST, nest.home(), mouseX, mouseY);
        makeHome.visible = nest.mine() && !nest.home();
        sea.active = nest.seaBlocked().isEmpty();
        boolean canGrow = nest.upgradeRefusal().isEmpty() && nest.level() < NestLevels.MAX;
        grow.visible = nest.level() < NestLevels.MAX;
        grow.active = canGrow;
        grow.primary(canGrow);

        drawPicture(g, picture(f), mouseX, mouseY);
        drawFood(g, f);
        drawRow(g, row(f, 0), "nest_evolve", Tidepool.tr("nest.evolve"), Tidepool.tr("nest.evolve.line"), evolve.lit(mouseX, mouseY), false, "");
        drawRow(g, row(f, 1), "nest_home", Tidepool.tr("nest.sleep"), Tidepool.tr("nest.sleep.line"), sleep.lit(mouseX, mouseY), false, "");
        drawLevel(g, row(f, 2));
        boolean blocked = !nest.seaBlocked().isEmpty();
        drawRow(g, row(f, 3), "nest_sea", Tidepool.tr("nest.sea"),
                blocked ? Tidepool.tr(nest.seaBlocked()) : armed() ? Tidepool.tr("nest.sea.confirm") : Tidepool.tr("nest.sea.line"),
                !blocked && (armed() || sea.lit(mouseX, mouseY)), blocked, armed() ? Tidepool.tr("nest.sea.again") : "");
        super.render(g, mouseX, mouseY, partialTick);

        if (sea.isMouseOver(mouseX, mouseY)) {
            List<String> tip = blocked ? List.of(Tidepool.tr("nest.sea"), Tidepool.tr(nest.seaBlocked()), Tidepool.tr("nest.sea.tip"))
                    : List.of(Tidepool.tr("nest.sea"), Tidepool.tr("nest.sea.tip"), Tidepool.tr("nest.sea.tip2"), Tidepool.tr("nest.sea.tip3"));
            T.tooltip(g, font, tip, mouseX, mouseY, width, height);
        } else if (makeHome.visible && makeHome.isMouseOver(mouseX, mouseY)) {
            T.tooltip(g, font, List.of(Tidepool.tr("nest.make_home"), Tidepool.tr("nest.make_home.tip"), Tidepool.tr("nest.make_home.tip2")), mouseX, mouseY, width, height);
        }
    }

    // ---- the Nest itself -----------------------------------------------------------------------------------------

    /** Cup centres in the picture, relative to its top left: two at the back, two at the sides, two at the front. */
    private static final int[][] CUPS = {{36, 98}, {PIC_W - 36, 98}, {60, 121}, {PIC_W - 60, 121}, {48, 70}, {PIC_W - 48, 70}};
    /** Back cups are drawn before you, front ones after. */
    private static final int[] BACK = {4, 5, 0, 1}, FRONT = {2, 3};

    private record Twig(int x, int y, int len, int slope, int colour) {}
    private static final List<Twig> TWIGS = new ArrayList<>();
    private static final List<int[]> DOWN = new ArrayList<>();

    static {
        // The rim's twigs and the lining's down, laid once from a fixed seed so the Nest looks the same every time.
        Random rnd = new Random(7);
        int ex0 = 2, ey0 = 44, ex1 = PIC_W - 3, ey1 = PIC_H - 4;
        double cx = PIC_W / 2.0, cy = (ey0 + ey1) / 2.0, rx = (ex1 - ex0) / 2.0, ry = (ey1 - ey0) / 2.0;
        int[] colours = {0xFF7C5A36, 0xFF967042, 0xFF46301C, 0xFFB08A52, 0xFF684C2C};
        for (int pass = 0; pass < 2; pass++) {
            boolean front = pass == 1;
            for (int n = 0; n < (front ? 330 : 140); n++) {
                double a = rnd.nextDouble() * Math.PI * (front ? 1 : -1);
                double depth = 0.5 + rnd.nextDouble() * (front ? 8 : 3.5);
                int px = (int) (cx + Math.cos(a) * (rx - Math.min(depth, 5.5))), py = (int) (cy + Math.sin(a) * (ry - depth));
                TWIGS.add(new Twig(px, py, 2 + rnd.nextInt(5), rnd.nextInt(4) - 1 < 0 ? -1 : rnd.nextInt(3) == 0 ? 1 : 0, colours[rnd.nextInt(colours.length)]));
            }
        }
        int[] specks = {0xFF604A32, 0xFF463422, 0xFFD6C4A0};
        for (int n = 0; n < 46; n++) {
            double a = rnd.nextDouble() * 2 * Math.PI, r = rnd.nextDouble() * 0.8;
            DOWN.add(new int[]{(int) (cx + Math.cos(a) * r * rx), (int) (cy + Math.sin(a) * r * ry), specks[rnd.nextInt(specks.length)]});
        }
    }

    private void drawPicture(GuiGraphics g, Tidepool.Rect p, int mouseX, int mouseY) {
        NestFrame.hollow(g, p.x(), p.y(), p.w(), p.h(), 0xFF2A1C11);
        int x = p.x(), y = p.y(), w = p.w(), h = p.h(), cx = x + w / 2;
        int ex0 = x + 2, ey0 = y + 44, ex1 = x + w - 3, ey1 = y + h - 4;
        NestFrame.ellipse(g, ex0, ey0, ex1, ey1, 0xFF5C4226);
        NestFrame.ellipse(g, ex0 + 6, ey0 + 4, ex1 - 6, ey1 - 9, 0xFF1E140C);
        NestFrame.ellipse(g, ex0 + 16, ey0 + 12, ex1 - 16, ey1 - 15, 0xFF291C11);
        for (Twig t : TWIGS) twig(g, x, y, t);
        for (int[] d : DOWN) g.fill(x + d[0], y + d[1], x + d[0] + 1, y + d[1] + 1, d[2]);

        int cap = Math.min(CUPS.length, nest.residentCapacity());
        List<Row> living = nest.living();
        for (int i : BACK) if (i < cap) cup(g, x, y, i, living);
        NestFrame.ellipse(g, cx - 40, y + 108, cx + 40, y + 122, 0xFF160E08);
        ClientForms.self().ifPresent(form -> CreaturePortrait.draw(g, form.genome, cx - 46, y + 22, cx + 46, y + 120,
                (float) (CreaturePortrait.FRONT + Math.sin(System.currentTimeMillis() / 2400.0) * 25), 12, false,
                new FaceInput(0, 0, form.genome.name().hashCode(), false, true)));
        for (int i : FRONT) if (i < cap) cup(g, x, y, i, living);

        g.drawString(font, Tidepool.tr("nest.living"), x + 6, y + 6, T.muted(), false);
        g.drawString(font, Tidepool.title(Tidepool.tr("of", living(), nest.residentCapacity())), x + 6, y + 17, T.head(), false);
        ClientForms.self().ifPresent(form -> {
            String name = Tidepool.fitTitle(font, form.genome.name(), 110);
            Component c = Tidepool.title(name);
            g.drawString(font, c, x + w - 6 - font.width(c), y + 6, T.text(), false);
        });
        String lvl = Tidepool.tr("nest.creature_level", nest.evolutionLevel());
        g.drawString(font, lvl, x + w - 6 - font.width(lvl), y + 18, T.muted(), false);
        if (picture.lit(mouseX, mouseY)) NestFrame.dashed(g, x, y, w, h, T.head());
    }

    private static void twig(GuiGraphics g, int x, int y, Twig t) {
        int px = x + t.x(), py = y + t.y();
        g.fill(px - t.len(), py - t.slope(), px, py - t.slope() + 1, t.colour());
        g.fill(px, py, px + t.len(), py + 1, t.colour());
    }

    private void cup(GuiGraphics g, int x, int y, int i, List<Row> living) {
        int sx = x + CUPS[i][0], sy = y + CUPS[i][1];
        NestFrame.ellipse(g, sx - 17, sy - 5, sx + 17, sy + 5, 0xFF160E08, 0xFF967042);
        if (i < living.size()) {
            Row r = living.get(i);
            r.genome().ifPresent(genome -> CreaturePortrait.draw(g, genome, sx - 22, sy - 32, sx + 22, sy + 3,
                    CreaturePortrait.FRONT, 10, false, new FaceInput(0, 0, genome.name().hashCode(), false, true)));
            String name = Tidepool.fit(font, r.name(), 56);
            Tidepool.centred(g, font, name, sx, sy + 8, r.here() ? T.text() : T.muted(), true);
        } else {
            Tidepool.centred(g, font, Tidepool.tr("nest.room"), sx, sy - 3, T.muted(), false);
        }
    }

    private void drawFood(GuiGraphics g, Tidepool.Rect f) {
        int lx = f.x() + 11, lw = PIC_W, y = f.y() + 28 + PIC_H + 4;
        Tidepool.glyph(g, "nest_food", lx + 2, y + 2);
        g.drawString(font, Tidepool.tr("nest.food.store"), lx + 22, y + 3, T.text(), false);
        String amount = Tidepool.tr("of", nest.food(), nest.foodCapacity());
        g.drawString(font, amount, lx + lw - 2 - font.width(amount), y + 3, T.text(), false);
        g.fill(lx + 22, y + 13, lx + lw - 2, y + 19, 0xFF170E08);
        int fw = (int) Math.round((lw - 26) * nest.food() / (double) Math.max(1, nest.foodCapacity()));
        if (fw > 0) g.fill(lx + 23, y + 14, lx + 23 + fw, y + 18, NestFrame.HEALTH);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("nest.food.tip"), lw - 4), lx + 2, y + 28, FAINT, false);
    }

    // ---- the actions ---------------------------------------------------------------------------------------------

    private void drawRow(GuiGraphics g, Tidepool.Rect r, String icon, String title, String line, boolean lit, boolean dim, String hint) {
        if (lit) T.cardSelected(g, r.x(), r.y(), r.w(), r.h());
        else T.card(g, r.x(), r.y(), r.w(), r.h());
        int tx;
        if (dim) g.setColor(0.55f, 0.6f, 0.6f, 0.7f);
        if (r.h() >= 36) {
            Tidepool.glyphLarge(g, icon, r.x() + 4, r.y() + (r.h() - 32) / 2);
            tx = r.x() + 42;
        } else {
            Tidepool.glyph(g, icon, r.x() + 6, r.y() + (r.h() - 16) / 2);
            tx = r.x() + 28;
        }
        g.setColor(1, 1, 1, 1);
        int ty = r.y() + (r.h() - 19) / 2 + 1;
        int room = r.right() - 7 - tx - (hint.isEmpty() ? 0 : font.width(hint) + 4);
        g.drawString(font, Tidepool.title(Tidepool.fitTitle(font, title, room)), tx, ty, dim ? T.cardMuted() : CARD_TITLE, false);
        g.drawString(font, Tidepool.fit(font, line, r.right() - 7 - tx), tx, ty + 11, dim ? T.cardMuted() : T.cardText(), false);
        if (!hint.isEmpty()) g.drawString(font, hint, r.right() - 7 - font.width(hint), ty, RUST, false);
    }

    /** One cost line from the payload: count, item id, and how many the player holds. */
    private record Cost(int count, ItemStack stack, int held) {}

    private List<Cost> costs() {
        List<Cost> out = new ArrayList<>();
        for (String line : nest.upgradeItems()) {
            String[] p = line.split(" ");
            if (p.length < 2) continue;
            var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(p[1]));
            out.add(new Cost(Integer.parseInt(p[0]), new ItemStack(item), p.length > 2 ? Integer.parseInt(p[2]) : 0));
        }
        return out;
    }

    /** What the level gives now, what the next gives, what it costs with what's missing, and Grow Nest. */
    private void drawLevel(GuiGraphics g, Tidepool.Rect r) {
        T.card(g, r.x(), r.y(), r.w(), r.h());
        int x = r.x() + 8, y = r.y();
        int level = Math.max(1, nest.level());
        g.drawString(font, Tidepool.title(Tidepool.tr("nest.level.heading", level)), x, y + 7, CARD_TITLE, false);
        for (int k = 0; k < NestLevels.MAX; k++) NestFrame.egg(g, r.right() - 8 - (NestLevels.MAX - k) * 10, y + 5, k < level);
        g.drawString(font, Tidepool.tr("nest.level.holds", NestLevels.residents(level), NestLevels.radius(level)), x, y + 19, T.cardText(), false);
        g.fill(x, y + 30, r.right() - 8, y + 31, 0xFFD0BC96);
        if (level >= NestLevels.MAX) {
            g.drawString(font, Tidepool.tr("nest.level.max"), x, y + 35, T.cardMuted(), false);
            return;
        }
        int next = level + 1;
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("nest.level.next", next, NestLevels.residents(next), NestLevels.radius(next)), r.w() - 16),
                x, y + 35, T.cardMuted(), false);
        // The cost: green when the player has enough, red with what they hold when not.
        int cx = x;
        Tidepool.icon(g, "dna", cx, y + 47);
        String dna = String.valueOf(nest.upgradeDna());
        g.drawString(font, dna, cx + 12, y + 49, nest.dna() >= nest.upgradeDna() ? GOOD : RUST, false);
        cx += 12 + font.width(dna) + 7;
        Cost missing = null;
        for (Cost c : costs()) {
            NestFrame.smallItem(g, c.stack(), cx, y + 47);
            boolean ok = c.held() >= c.count();
            if (!ok && missing == null) missing = c;
            String s = ok ? String.valueOf(c.count()) : Math.min(c.held(), c.count()) + "/" + c.count();
            g.drawString(font, s, cx + 12, y + 49, ok ? GOOD : RUST, false);
            cx += 12 + font.width(s) + 7;
        }
        String status;
        int colour = RUST;
        if (nest.upgradeRefusal().isEmpty()) {
            status = Tidepool.tr("nest.level.ready");
            colour = GOOD;
        } else if (nest.upgradeRefusal().equals("nest.level.items") && missing != null) {
            status = Tidepool.tr("nest.level.need", missing.count() - missing.held(), missing.stack().getHoverName().getString());
        } else {
            status = Tidepool.tr(nest.upgradeRefusal());
        }
        g.drawString(font, Tidepool.fit(font, status, r.w() - 16 - 64), x, y + 63, colour, false);
    }
}
