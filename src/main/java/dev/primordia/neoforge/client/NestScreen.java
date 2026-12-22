package dev.primordia.neoforge.client;

import dev.primordia.core.look.FaceInput;
import dev.primordia.core.nest.NestLevels;
import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.FocusCard;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.client.ui.WorkPips;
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

import static dev.primordia.neoforge.client.NestFrame.CARD_TITLE;
import static dev.primordia.neoforge.client.NestFrame.GOOD;
import static dev.primordia.neoforge.client.NestFrame.RUST;
import static dev.primordia.neoforge.client.NestFrame.T;

/**
 * The Nest tab (Nest system design, mockups v4). Left: the Nest at dusk with you in the middle and each resident in its
 * place, named and wearing the mark of what it does best; clicking it opens the Creatures tab. Under it, the Nest's
 * needs. Right: growing the Nest, with what is still missing marked; what this morning brought; Evolve and Sleep; and
 * New Generation, which asks twice. Top right is "Home Nest" on your home, or Make Home on another of your Nests.
 */
public class NestScreen extends Screen {
    private OpenNestPayload nest;
    /** When New Generation was first clicked; a second click within {@link #CONFIRM_MS} starts it. */
    private long armedAt;
    private static final int CONFIRM_MS = 4000;
    private static final int SCENE_W = 198, SCENE_H = 126, RIGHT_W = 176, GROW_H = 106;

    private FocusCard sea, scene;
    private TidepoolButton evolve, sleep, grow, makeHome;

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

    private Tidepool.Rect scene(Tidepool.Rect f) {
        return new Tidepool.Rect(f.x() + 10, f.y() + NestFrame.TOP, SCENE_W, SCENE_H);
    }

    private static int rightX(Tidepool.Rect f) {
        return f.x() + 214;
    }

    private void send(int action) {
        PacketDistributor.sendToServer(new NestActionPayload(nest.pos(), action));
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = frame();
        int top = f.y() + NestFrame.TOP, rx = rightX(f);
        evolve = addRenderableWidget(TidepoolButton.of(Component.literal(Tidepool.tr("nest.evolve")), b -> send(NestActionPayload.EVOLVE),
                rx, top + 154, 100, 20).theme(Theme.NEST_EMBER).primary().icon("nest_evolve", 16));
        sleep = addRenderableWidget(TidepoolButton.of(Component.literal(Tidepool.tr("nest.sleep")), b -> {
            send(NestActionPayload.SLEEP);
            onClose();
        }, rx + 103, top + 154, RIGHT_W - 103, 20).theme(Theme.NEST_NIGHT).icon("icon_role_idle", 9));
        grow = addRenderableWidget(TidepoolButton.of(Component.literal(Tidepool.tr("nest.level.grow")), b -> send(NestActionPayload.UPGRADE),
                rx + RIGHT_W - 8 - 58, top + 81, 58, 18).theme(T));
        // A new generation can't be undone until it grows up: the first press only arms it.
        sea = addRenderableWidget(new FocusCard(new Tidepool.Rect(rx, top + 176, RIGHT_W, 11), Component.literal(Tidepool.tr("nest.sea")), () -> {
            if (!armed()) {
                armedAt = System.currentTimeMillis();
                return;
            }
            armedAt = 0;
            send(NestActionPayload.NEW_GENERATION);
            onClose();
        }));
        scene = addRenderableWidget(new FocusCard(scene(f), Component.literal(Tidepool.tr("nest.tab.creatures")), () -> send(NestActionPayload.CREATURES)));
        Tidepool.Rect mh = NestFrame.makeHome(f);
        makeHome = addRenderableWidget(TidepoolButton.of(Component.literal(Tidepool.tr("nest.make_home")), b -> send(NestActionPayload.MAKE_HOME),
                mh.x(), mh.y(), mh.w(), mh.h()).theme(Theme.NEST_NIGHT));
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
        return NestFrame.clickTab(font, frame(), mx, my, NestFrame.TAB_NEST, nest.pos()) || super.mouseClicked(mx, my, button);
    }

    private int living() {
        return nest.mine() ? nest.living().size() : nest.residents();
    }

    private int level() {
        return NestLevels.clamp(nest.level());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
        Tidepool.Rect f = frame();
        NestFrame.camp = nest.camp();
        NestFrame.draw(g, font, f, nest.owner(), NestFrame.TAB_NEST, nest.home(), mouseX, mouseY);
        makeHome.visible = nest.mine() && !nest.home();
        sea.active = nest.seaBlocked().isEmpty();
        grow.visible = level() < NestLevels.MAX;
        grow.active = nest.upgradeRefusal().isEmpty();
        grow.primary(grow.active);

        int top = f.y() + NestFrame.TOP, rx = rightX(f);
        drawScene(g, scene(f), mouseX, mouseY);
        drawNeeds(g, f.x() + 10, top + SCENE_H + 4);
        drawGrow(g, rx, top);
        drawMorning(g, rx, top + GROW_H + 3);
        for (TidepoolButton b : List.of(evolve, sleep, grow)) NestFrame.shadow(g, b);
        drawSea(g, rx, top + 178, mouseX, mouseY);
        super.render(g, mouseX, mouseY, partialTick);

        if (sea.isMouseOver(mouseX, mouseY)) {
            List<String> tip = nest.seaBlocked().isEmpty()
                    ? List.of(Tidepool.tr("nest.sea"), Tidepool.tr("nest.sea.tip"), Tidepool.tr("nest.sea.tip2"), Tidepool.tr("nest.sea.tip3"))
                    : List.of(Tidepool.tr("nest.sea"), Tidepool.tr(nest.seaBlocked()), Tidepool.tr("nest.sea.tip"));
            T.tooltip(g, font, tip, mouseX, mouseY, width, height);
        } else if (makeHome.visible && makeHome.isMouseOver(mouseX, mouseY)) {
            T.tooltip(g, font, List.of(Tidepool.tr("nest.make_home"), Tidepool.tr("nest.make_home.tip"), Tidepool.tr("nest.make_home.tip2")), mouseX, mouseY, width, height);
        }
    }

    // ---- the Nest itself -----------------------------------------------------------------------------------------

    /** Where residents sit in the scene, relative to its top left: two at the sides, two in front, two behind. */
    private static final int[][] SPOTS = {{36, 90}, {SCENE_W - 36, 90}, {58, 103}, {SCENE_W - 58, 103}, {62, 80}, {SCENE_W - 62, 80}};

    private void drawScene(GuiGraphics g, Tidepool.Rect p, int mouseX, int mouseY) {
        int x = p.x(), y = p.y(), cx = p.cx();
        g.blitSprite(Tidepool.sprite("nest_scene"), x, y, SCENE_W, SCENE_H);
        List<Row> living = nest.living();
        int shown = Math.min(SPOTS.length, living.size());
        for (int i = 4; i < shown; i++) resident(g, x, y, i, living.get(i));
        for (int i = 0; i < Math.min(2, shown); i++) resident(g, x, y, i, living.get(i));
        NestFrame.ellipse(g, cx - 34, y + 92, cx + 34, y + 102, 0xFF1E120A);
        ClientForms.self().ifPresent(form -> CreaturePortrait.draw(g, form.genome, cx - 42, y + 22, cx + 42, y + 102,
                (float) (CreaturePortrait.FRONT + Math.sin(System.currentTimeMillis() / 2400.0) * 25), 12, false,
                new FaceInput(0, 0, form.genome.name().hashCode(), false, true)));
        front(g, () -> g.blitSprite(Tidepool.sprite("nest_scene_front"), x, y, SCENE_W, SCENE_H));
        for (int i = 2; i < Math.min(4, shown); i++) resident(g, x, y, i, living.get(i));
        front(g, () -> {
            for (int i = 0; i < shown; i++) tag(g, x, y, i, living.get(i));
            if (shown < SPOTS.length) nextPlace(g, x, y, shown);
            sceneText(g, p);
        });
        if (scene.lit(mouseX, mouseY)) NestFrame.dashed(g, x, y, SCENE_W, SCENE_H, T.head());
    }

    /** Portraits stand forward of the screen, so what overlaps them is drawn forward too. */
    private static void front(GuiGraphics g, Runnable draw) {
        g.pose().pushPose();
        g.pose().translate(0, 0, 250);
        draw.run();
        g.pose().popPose();
    }

    private void resident(GuiGraphics g, int x, int y, int i, Row r) {
        int sx = x + SPOTS[i][0], sy = y + SPOTS[i][1];
        NestFrame.ellipse(g, sx - 16, sy - 4, sx + 16, sy + 4, 0xFF1E120A);
        r.genome().ifPresent(genome -> CreaturePortrait.draw(g, genome, sx - 18, sy - 27, sx + 18, sy + 5,
                CreaturePortrait.FRONT, 10, false, new FaceInput(0, 0, genome.name().hashCode(), false, true)));
    }

    /** A resident's name on a dark tag with the mark of its role. The two at the back show the mark alone. */
    private void tag(GuiGraphics g, int x, int y, int i, Row r) {
        int sx = x + SPOTS[i][0], sy = y + SPOTS[i][1];
        String role = r.role();
        if (i >= 4) {
            if (!role.isEmpty()) NestFrame.medal(g, role, sx - 7, sy - 38, !r.here());
            return;
        }
        int mark = role.isEmpty() ? 4 : 18;
        String name = Tidepool.fit(font, r.name(), 48);
        int w = mark + font.width(name) + 4;
        int tx = Math.max(x + 3, Math.min(sx - w / 2, x + SCENE_W - 3 - w)), ty = i < 2 ? sy - 40 : sy + 4;
        plate(g, tx + (role.isEmpty() ? 0 : 6), ty + 1, w - (role.isEmpty() ? 0 : 6), 13);
        if (!role.isEmpty()) NestFrame.medal(g, role, tx, ty, !r.here());
        g.drawString(font, name, tx + mark, ty + 4, r.here() ? T.text() : T.muted(), false);
    }

    private static void plate(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x + 1, y, x + w - 1, y + h, 0xD7070D10);
        g.fill(x, y + 1, x + 1, y + h - 1, 0xD7070D10);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, 0xD7070D10);
    }

    /** The next place: free, or locked with the level that opens it. */
    private void nextPlace(GuiGraphics g, int x, int y, int i) {
        if (!nest.mine() || i >= 4) return;
        boolean free = i < nest.residentCapacity();
        if (!free && (nest.camp() || level() >= NestLevels.MAX)) return;
        int sx = x + SPOTS[i][0], sy = y + SPOTS[i][1];
        NestFrame.ellipse(g, sx - 16, sy - 4, sx + 16, sy + 4, 0xFF1E120A);
        String s = free ? Tidepool.tr("nest.room") : Tidepool.tr("creatures.locked", CreaturesScreen.levelOpening(i));
        int w = font.width(s) + (free ? 8 : 18), tx = sx - w / 2, ty = i < 2 ? sy - 14 : sy + 5;
        plate(g, tx, ty, w, 13);
        if (!free) Tidepool.icon(g, "lock", tx + 3, ty + 2);
        g.drawString(font, s, tx + (free ? 4 : 14), ty + 3, NestFrame.SOFT, false);
    }

    private void sceneText(GuiGraphics g, Tidepool.Rect p) {
        int x = p.x(), y = p.y();
        g.drawString(font, Tidepool.tr("nest.living"), x + 6, y + 6, NestFrame.SOFT, false);
        g.drawString(font, Tidepool.title(Tidepool.tr("of", living(), nest.residentCapacity())), x + 6, y + 17, T.head(), false);
        int right = p.right() - 38; // clear of the moon
        ClientForms.self().ifPresent(form -> {
            Component c = Tidepool.title(Tidepool.fitTitle(font, form.genome.name(), 90));
            g.drawString(font, c, right - font.width(c), y + 6, T.text(), false);
        });
        Tidepool.right(g, font, Tidepool.tr("nest.you_level", nest.evolutionLevel()), right, y + 18, NestFrame.SOFT, false);
    }

    // ---- needs ---------------------------------------------------------------------------------------------------

    /** Food, Beds and Safety in three wells, and one line under them. */
    private void drawNeeds(GuiGraphics g, int x, int y) {
        need(g, x, y, "icon_food", 9, "nest.need.food", Tidepool.tr("nest.goal.count", nest.food(), nest.foodCapacity()),
                nest.food() / (double) Math.max(1, nest.foodCapacity()), nest.food() <= 0);
        need(g, x + 67, y, "nest_bed", 12, "nest.need.beds", Tidepool.tr("nest.soon"), 0, false);
        need(g, x + 134, y, "icon_role_guard", 9, "nest.need.safety", Tidepool.tr("nest.need.guards", guards()), guards() > 0 ? 1 : 0, false);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("nest.food.tip"), SCENE_W - 4), x + 2, y + 38, T.muted(), false);
    }

    private long guards() {
        return nest.living().stream().filter(r -> r.role().equals(dev.primordia.core.sim.Roles.GUARD)).count();
    }

    private void need(GuiGraphics g, int x, int y, String icon, int size, String key, String value, double frac, boolean bad) {
        NestFrame.well(g, x, y, 64, 30, bad);
        int s = size == 9 ? 18 : size;
        g.blitSprite(Tidepool.sprite(icon), x + 11 - s / 2, y + 15 - s / 2, s, s);
        g.drawString(font, Tidepool.tr(key), x + 22, y + 4, T.muted(), false);
        g.drawString(font, Tidepool.fit(font, value, 39), x + 22, y + 14, bad ? NestFrame.ALERT_TEXT : T.text(), false);
        NestFrame.thinBar(g, x + 22, y + 24, 37, frac, bad ? NestFrame.BERRY : NestFrame.MOSS, 0xFF24404B);
    }

    // ---- growing, this morning, New Generation -----------------------------------------------------------------------

    /** One cost line from the payload: count, item, and how many the player holds. */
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

    /** What the next level gives, what it takes with each line ticked or red, and Grow Nest. */
    private void drawGrow(GuiGraphics g, int x, int y) {
        NestFrame.card(g, x, y, RIGHT_W, GROW_H, false);
        int level = level(), tx = x + 8, right = x + RIGHT_W - 8;
        boolean max = level >= NestLevels.MAX;
        g.drawString(font, Tidepool.title(max ? Tidepool.tr("nest.level.heading", level) : Tidepool.tr("nest.level.grow_to", level + 1)), tx, y + 7, CARD_TITLE, false);
        NestFrame.eggs(g, level, right - NestFrame.EGGS_W, y + 5);
        g.drawString(font, Tidepool.tr("nest.level.now", NestLevels.residents(level), NestLevels.radius(level)), tx, y + 19, max ? T.cardText() : T.cardMuted(), false);
        if (max) {
            NestFrame.rule(g, tx, y + 38, right - tx, true);
            g.drawString(font, Tidepool.tr("nest.level.max"), tx, y + 43, T.cardMuted(), false);
            return;
        }
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("nest.level.next", NestLevels.residents(level + 1), NestLevels.radius(level + 1)), right - tx), tx, y + 29, T.cardText(), false);
        NestFrame.rule(g, tx, y + 40, right - tx, true);
        int gy = y + 44;
        goal(g, tx, gy, right, "DNA", nest.dna(), nest.upgradeDna());
        for (Cost c : costs()) goal(g, tx, gy += 11, right, c.stack().getHoverName().getString(), c.held(), c.count());
        NestFrame.rule(g, tx, y + 77, right - tx, true);
        String why = nest.upgradeRefusal();
        // What the ticks above don't show gets its own words; missing goods are already red there.
        boolean shown = why.equals("nest.level.items") || why.equals("nest.level.dna");
        NestFrame.wrapped(g, font, Tidepool.tr(why.isEmpty() ? "nest.level.ready" : shown ? "nest.level.missing" : why), tx, y + 82, right - tx - 62, why.isEmpty() ? GOOD : RUST);
    }

    /** One thing the next level asks for: a tick or an empty ring, its name, and how much of it is met. */
    private void goal(GuiGraphics g, int x, int y, int right, String name, int have, int need) {
        boolean ok = have >= need;
        NestFrame.ellipse(g, x, y, x + 7, y + 7, ok ? GOOD : RUST);
        NestFrame.ellipse(g, x + 1, y + 1, x + 6, y + 6, ok ? 0xFF5E9A4A : 0xFFFBF5E6);
        if (ok) for (int[] d : TICK) g.fill(x + d[0], y + d[1], x + d[0] + 1, y + d[1] + 1, 0xFFFFFFFF);
        String n = Tidepool.tr("nest.goal.count", Math.min(have, need), need);
        g.drawString(font, Tidepool.fit(font, name, right - x - 16 - font.width(n)), x + 12, y, ok ? T.cardText() : RUST, false);
        Tidepool.right(g, font, n, right, y, ok ? T.cardMuted() : RUST, false);
    }

    private static final int[][] TICK = {{2, 4}, {3, 5}, {4, 4}, {5, 3}, {5, 2}};

    private void drawMorning(GuiGraphics g, int x, int y) {
        NestFrame.card(g, x, y, RIGHT_W, 42, false);
        g.drawString(font, Tidepool.title(Tidepool.tr("nest.morning")), x + 8, y + 7, CARD_TITLE, false);
        if (nest.morning().isEmpty()) {
            NestFrame.wrapped(g, font, Tidepool.tr("nest.morning.none"), x + 8, y + 19, RIGHT_W - 16, T.cardMuted());
            return;
        }
        int gx = x + 8;
        for (String line : nest.morning()) {
            String[] p = line.split(" ", 2);
            int w = 18 + font.width(p[0]) + 7;
            if (gx + w > x + RIGHT_W - 4) break;
            if (p[1].equals("food")) Tidepool.icon(g, "food", gx + 4, y + 23);
            else NestFrame.smallItem(g, new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(p[1]))), gx + 1, y + 20, 14);
            g.drawString(font, p[0], gx + 18, y + 24, T.cardText(), false);
            gx += w;
        }
    }

    private void drawSea(GuiGraphics g, int x, int y, int mouseX, int mouseY) {
        boolean blocked = !nest.seaBlocked().isEmpty(), lit = !blocked && (armed() || sea.lit(mouseX, mouseY));
        String s = Tidepool.fit(font, Tidepool.tr(armed() && !blocked ? "nest.sea.confirm" : "nest.sea.link"), RIGHT_W);
        int w = font.width(s), sx = x + (RIGHT_W - w) / 2;
        g.drawString(font, s, sx, y, blocked ? NestFrame.FAINT : armed() ? NestFrame.ALERT_TEXT : lit ? T.head() : T.muted(), false);
        if (lit) g.fill(sx, y + 9, sx + w, y + 10, armed() ? NestFrame.ALERT_TEXT : T.head());
    }
}
