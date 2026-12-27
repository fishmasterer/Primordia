package dev.primordia.neoforge.client;

import dev.primordia.core.look.FaceInput;
import dev.primordia.core.nest.NestLevels;
import dev.primordia.core.nest.NestNeeds;
import dev.primordia.core.nest.NestRoles;
import dev.primordia.core.nest.NestScouting;
import dev.primordia.core.nest.NestWork;
import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.FocusCard;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.client.ui.WorkPips;
import dev.primordia.neoforge.network.NestActionPayload;
import dev.primordia.neoforge.network.OpenCreaturesPayload.Row;
import dev.primordia.neoforge.network.OpenNestPayload;
import dev.primordia.neoforge.util.Where;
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

import static dev.primordia.neoforge.client.NestFrame.GOOD;
import static dev.primordia.neoforge.client.NestFrame.RUST;
import static dev.primordia.neoforge.client.NestFrame.skin;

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
    /** The scene is a picture of the night, whatever frame it hangs in. */
    private static final Theme NIGHT = Theme.NEST;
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

    /** What a town's shorter frame takes off the sky of the scene, and off the goals a camp doesn't have. */
    private static int cut() {
        return NestFrame.town() ? NestFrame.TOWN_CUT : 0;
    }

    private Tidepool.Rect scene(Tidepool.Rect f) {
        return new Tidepool.Rect(f.x() + 10, f.y() + NestFrame.top(), SCENE_W, SCENE_H - cut());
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
        NestFrame.camp = nest.camp();
        NestFrame.at(nest.pos());
        for (var b : NestFrame.buttons(font, NestFrame.frame(width, height), NestFrame.TAB_NEST, nest.pos())) addRenderableWidget(b);
        Tidepool.Rect f = frame();
        int top = f.y() + NestFrame.top() - cut(), rx = rightX(f);
        evolve = addRenderableWidget(TidepoolButton.of(Component.literal(Tidepool.tr("nest.evolve")), b -> send(NestActionPayload.EVOLVE),
                rx, top + 154, 100, 20).theme(NestFrame.face(Theme.NEST_EMBER)).primary().icon("nest_evolve", 16));
        sleep = addRenderableWidget(TidepoolButton.of(Component.literal(Tidepool.tr("nest.sleep")), b -> {
            send(NestActionPayload.SLEEP);
            onClose();
        }, rx + 103, top + 154, RIGHT_W - 103, 20).theme(NestFrame.face(Theme.NEST_NIGHT)).icon("icon_role_idle", 9));
        grow = addRenderableWidget(TidepoolButton.of(Component.literal(Tidepool.tr("nest.level.grow")), b -> send(NestActionPayload.UPGRADE),
                rx + RIGHT_W - 8 - 58, top + 81, 58, 18).theme(skin()));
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
                mh.x(), mh.y(), mh.w(), mh.h()).theme(NestFrame.face(Theme.NEST_NIGHT)));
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
        NestFrame.at(nest.pos());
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
        NestFrame.at(nest.pos());
        NestFrame.draw(g, font, f, nest.owner(), NestFrame.TAB_NEST, nest.home(), mouseX, mouseY);
        makeHome.visible = nest.mine() && !nest.home();
        sea.active = nest.seaBlocked().isEmpty();
        grow.visible = level() < NestLevels.MAX;
        grow.active = nest.upgradeRefusal().isEmpty();
        grow.primary(grow.active);

        int top = f.y() + NestFrame.top(), rx = rightX(f);
        drawScene(g, scene(f), mouseX, mouseY);
        drawNeeds(g, f.x() + 10, top + SCENE_H - cut() + 4);
        drawGrow(g, rx, top);
        drawMorning(g, rx, top + GROW_H - cut() + 3);
        for (TidepoolButton b : List.of(evolve, sleep, grow)) NestFrame.shadow(g, b);
        drawSea(g, rx, top - cut() + 178, mouseX, mouseY);
        super.render(g, mouseX, mouseY, partialTick);

        if (sea.isMouseOver(mouseX, mouseY)) {
            List<String> tip = nest.seaBlocked().isEmpty()
                    ? List.of(Tidepool.tr("nest.sea"), Tidepool.tr("nest.sea.tip"), Tidepool.tr("nest.sea.tip2"), Tidepool.tr("nest.sea.tip3"))
                    : List.of(Tidepool.tr("nest.sea"), Tidepool.tr(nest.seaBlocked()), Tidepool.tr("nest.sea.tip"));
            skin().tooltip(g, font, tip, mouseX, mouseY, width, height);
        } else if (grow.visible && new Tidepool.Rect(rx + 4, top + 79 - cut(), RIGHT_W - 8, 24).contains(mouseX, mouseY)) {
            skin().tooltip(g, font, growTip(), mouseX, mouseY, width, height);
        } else if (lead().isPresent() && new Tidepool.Rect(rx, top + GROW_H - cut() + 3, RIGHT_W, 42).contains(mouseX, mouseY)) {
            NestScouting.Sight s = lead().get();
            skin().tooltip(g, font, List.of(Tidepool.tr("nest.lead." + s.kind().name().toLowerCase(java.util.Locale.ROOT), s.what()),
                    Where.describe(minecraft.player, minecraft.level.dimension().location().toString(), s.x(), s.y(), s.z())), mouseX, mouseY, width, height);
        } else if (makeHome.visible && makeHome.isMouseOver(mouseX, mouseY)) {
            NestFrame.makeHomeTip(g, font, mouseX, mouseY, width, height);
        }
    }

    // ---- the Nest itself -----------------------------------------------------------------------------------------

    /** Where residents sit in the scene, relative to its top left: two at the sides, two in front, two behind. */
    private static final int[][] SPOTS = {{36, 90}, {SCENE_W - 36, 90}, {58, 103}, {SCENE_W - 58, 103}, {62, 80}, {SCENE_W - 62, 80}};

    private void drawScene(GuiGraphics g, Tidepool.Rect p, int mouseX, int mouseY) {
        int x = p.x(), y = p.y() - cut(), cx = p.cx();
        g.enableScissor(p.x(), p.y(), p.right(), p.bottom());
        g.blitSprite(Tidepool.sprite("nest_scene"), x, y, SCENE_W, SCENE_H);
        List<Row> living = nest.living();
        int shown = Math.min(SPOTS.length, living.size());
        for (int i = 4; i < shown; i++) resident(g, x, y, i, living.get(i));
        for (int i = 0; i < Math.min(2, shown); i++) resident(g, x, y, i, living.get(i));
        NestFrame.ellipse(g, cx - 34, y + 92, cx + 34, y + 102, 0xFF1E120A);
        ClientForms.self().ifPresent(form -> CreaturePortrait.draw(g, form.genome, cx - 42, y + 22 + cut(), cx + 42, y + 102,
                (float) (CreaturePortrait.FRONT + Math.sin(System.currentTimeMillis() / 2400.0) * 25), 12, false,
                new FaceInput(0, 0, form.genome.name().hashCode(), false, true)));
        front(g, () -> g.blitSprite(Tidepool.sprite("nest_scene_front"), x, y, SCENE_W, SCENE_H));
        for (int i = 2; i < Math.min(4, shown); i++) resident(g, x, y, i, living.get(i));
        front(g, () -> {
            for (int i = 0; i < shown; i++) tag(g, x, y, i, living.get(i));
            if (shown < SPOTS.length) nextPlace(g, x, y, shown);
            sceneText(g, p);
        });
        g.disableScissor();
        if (scene.lit(mouseX, mouseY)) NestFrame.dashed(g, p.x(), p.y(), p.w(), p.h(), NIGHT.head());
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
        g.drawString(font, name, tx + mark, ty + 4, r.here() ? NIGHT.text() : NIGHT.muted(), false);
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
        g.drawString(font, Tidepool.title(Tidepool.tr("of", living(), nest.residentCapacity())), x + 6, y + 17, NIGHT.head(), false);
        int right = p.right() - 38; // clear of the moon
        ClientForms.self().ifPresent(form -> {
            Component c = Tidepool.title(Tidepool.fitTitle(font, form.genome.name(), 90));
            g.drawString(font, c, right - font.width(c), y + 6, NIGHT.text(), false);
        });
        Tidepool.right(g, font, Tidepool.tr("nest.you_level", nest.evolutionLevel()), right, y + 18, NestFrame.SOFT, false);
    }

    // ---- needs ---------------------------------------------------------------------------------------------------

    /** Food, Beds and Safety in three wells, and one line under them: what is short and its fix, or that all is well. */
    private void drawNeeds(GuiGraphics g, int x, int y) {
        NestNeeds.Look look = nest.how().look();
        boolean told = nest.mine() && !nest.camp(); // a camp's needs are its tribe's
        String food = told && look.working() > 0 ? Tidepool.tr(look.days() == 1 ? "nest.need.day" : "nest.need.days", look.days())
                : Tidepool.tr("nest.goal.count", nest.food(), nest.foodCapacity());
        need(g, x, y, "icon_food", 9, "nest.need.food", food, told && look.working() > 0 ? part(look, NestNeeds.Need.FOOD) : nest.food() / (double) Math.max(1, nest.foodCapacity()),
                nest.food() <= 0 || told && !look.met(NestNeeds.Need.FOOD));
        need(g, x + 67, y, "nest_bed", 12, "nest.need.beds", told ? Tidepool.tr("of", look.beds(), look.residents()) : "-", told ? part(look, NestNeeds.Need.BEDS) : 0,
                told && !look.met(NestNeeds.Need.BEDS));
        need(g, x + 134, y, "icon_role_guard", 9, "nest.need.safety", !told ? "-" : look.raiders() > 0 ? Tidepool.tr("of", look.guards(), look.raiders()) : Tidepool.tr("nest.need.safe"),
                told ? part(look, NestNeeds.Need.SAFETY) : 0, told && !look.met(NestNeeds.Need.SAFETY));
        var shortOf = told ? look.shortOf().orElse(null) : null;
        String line = !told || look.residents() == 0 ? Tidepool.tr("nest.food.tip")
                : shortOf == null ? Tidepool.tr(nest.how().thriving() ? "nest.need.thriving" : "nest.need.all_met")
                : switch (shortOf) {
                    case FOOD -> Tidepool.tr("nest.need.food.short");
                    case BEDS -> Tidepool.tr("nest.need.beds.short", nest.living().size() > look.beds() ? nest.living().get(look.beds()).name() : "");
                    case SAFETY -> Tidepool.tr("nest.need.safety.short", look.raiders());
                };
        g.drawString(font, Tidepool.fit(font, line, SCENE_W - 4), x + 2, y + 38, shortOf != null && look.residents() > 0 ? NestFrame.alertText()
                : told && nest.how().thriving() ? skin().head() : skin().muted(), false);
    }

    private static double part(NestNeeds.Look look, NestNeeds.Need n) {
        return look.met(n) ? 1 : look.have(n) / (double) look.wants(n);
    }

    private void need(GuiGraphics g, int x, int y, String icon, int size, String key, String value, double frac, boolean bad) {
        NestFrame.well(g, x, y, 64, 30, bad);
        int s = size == 9 ? 18 : size;
        g.blitSprite(Tidepool.sprite(icon), x + 11 - s / 2, y + 15 - s / 2, s, s);
        g.drawString(font, Tidepool.tr(key), x + 22, y + 4, skin().muted(), false);
        g.drawString(font, Tidepool.fit(font, value, 39), x + 22, y + 14, bad ? NestFrame.alertText() : skin().text(), false);
        NestFrame.thinBar(g, x + 22, y + 24, 37, frac, bad ? NestFrame.BERRY : NestFrame.MOSS, NestFrame.trough());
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

    /** What the next level opens, the goals before it ticked or red, its cost, and Grow Nest. */
    private void drawGrow(GuiGraphics g, int x, int y) {
        NestFrame.card(g, x, y, RIGHT_W, GROW_H - cut(), false);
        int level = level(), tx = x + 8, right = x + RIGHT_W - 8;
        boolean max = level >= NestLevels.MAX;
        g.drawString(font, Tidepool.title(max ? Tidepool.tr("nest.level.heading", level) : Tidepool.tr("nest.level.grow_to", level + 1)), tx, y + 7, NestFrame.cardTitle(), false);
        NestFrame.eggs(g, level, right - NestFrame.EGGS_W, y + 5);
        if (max) {
            g.drawString(font, Tidepool.tr("nest.level.now", NestLevels.residents(level), NestLevels.radius(level)), tx, y + 19, skin().cardText(), false);
            NestFrame.rule(g, tx, y + 38, right - tx, true);
            g.drawString(font, Tidepool.tr("nest.level.max"), tx, y + 43, skin().cardMuted(), false);
            return;
        }
        List<String> roles = NestWork.WORKING.stream().filter(r -> NestRoles.opensAt(r) == level + 1).toList();
        int ox = tx;
        for (String r : roles) {
            NestFrame.medal(g, r, ox, y + 20, false);
            ox += 17;
        }
        if (!roles.isEmpty()) ox += 1;
        String opens = !roles.isEmpty() ? String.join(", ", roles.stream().map(r -> Tidepool.tr("journal.pack.job." + r)).toList())
                : Tidepool.tr(NestLevels.storeSlots(level + 1) > NestLevels.storeSlots(level) ? "nest.level.opens_store" : "nest.level.opens_room");
        g.drawString(font, Tidepool.fit(font, roles.isEmpty() ? opens : Tidepool.tr("nest.level.opens", opens), right - ox), ox, y + 19, skin().cardText(), false);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("nest.level.next", NestLevels.residents(level + 1), NestLevels.radius(level + 1)), right - ox), ox, y + 29, skin().cardMuted(), false);
        NestFrame.rule(g, tx, y + 40, right - tx, true);
        int gy = y + 44;
        if (nest.how().goals().isEmpty()) NestFrame.wrapped(g, font, Tidepool.tr(nest.camp() ? "nest.goal.camp" : "nest.goal.none"), tx, gy, right - tx, skin().cardMuted());
        for (String line : nest.how().goals()) {
            String[] p = line.split(" ");
            int have = Integer.parseInt(p[1]), need = Integer.parseInt(p[2]);
            goal(g, tx, gy, right, Tidepool.tr("nest.goal." + p[0], need), have, need);
            gy += 11;
        }
        y -= cut();
        NestFrame.rule(g, tx, y + 77, right - tx, true);
        int cx = tx;
        Tidepool.icon(g, "dna", cx, y + 86);
        cx = cost(g, cx + 11, y + 87, nest.upgradeDna(), nest.dna());
        for (Cost c : costs()) {
            NestFrame.smallItem(g, c.stack(), cx, y + 85, 11);
            cx = cost(g, cx + 13, y + 87, c.count(), c.held());
        }
    }

    /** One part of the level's cost: green when the player holds enough, red when not. Returns where the next one goes. */
    private int cost(GuiGraphics g, int x, int y, int need, int held) {
        String n = String.valueOf(need);
        g.drawString(font, n, x, y, held >= need ? GOOD : RUST, false);
        return x + font.width(n) + 4;
    }

    /** Why the Nest can't grow now, or what growing it takes, over its cost and button. */
    private List<String> growTip() {
        List<String> tip = new ArrayList<>();
        String why = nest.upgradeRefusal();
        tip.add(Tidepool.tr(why.isEmpty() ? "nest.level.ready" : why));
        tip.add(Tidepool.tr("nest.goal.count", nest.dna(), nest.upgradeDna()) + " DNA");
        for (Cost c : costs()) tip.add(Tidepool.tr("nest.goal.count", c.held(), c.count()) + " " + c.stack().getHoverName().getString());
        return tip;
    }

    /** One thing the next level asks for: a tick or an empty ring, its name, and how much of it is met. */
    private void goal(GuiGraphics g, int x, int y, int right, String name, int have, int need) {
        boolean ok = have >= need;
        NestFrame.ellipse(g, x, y, x + 7, y + 7, ok ? GOOD : RUST);
        NestFrame.ellipse(g, x + 1, y + 1, x + 6, y + 6, ok ? 0xFF5E9A4A : 0xFFFBF5E6);
        if (ok) for (int[] d : TICK) g.fill(x + d[0], y + d[1], x + d[0] + 1, y + d[1] + 1, 0xFFFFFFFF);
        String n = Tidepool.tr("nest.goal.count", Math.min(have, need), need);
        g.drawString(font, Tidepool.fit(font, name, right - x - 16 - font.width(n)), x + 12, y, ok ? skin().cardText() : RUST, false);
        Tidepool.right(g, font, n, right, y, ok ? skin().cardMuted() : RUST, false);
    }

    private static final int[][] TICK = {{2, 4}, {3, 5}, {4, 4}, {5, 3}, {5, 2}};

    /** The Scout's lead, if it has told of one. */
    private java.util.Optional<NestScouting.Sight> lead() {
        return NestScouting.Sight.parse(nest.how().lead());
    }

    private String way(NestScouting.Sight s) {
        return Where.compass(s.x() - nest.pos().getX(), s.z() - nest.pos().getZ());
    }

    private void drawMorning(GuiGraphics g, int x, int y) {
        NestFrame.card(g, x, y, RIGHT_W, 42, false);
        g.drawString(font, Tidepool.title(Tidepool.tr("nest.morning")), x + 8, y + 7, NestFrame.cardTitle(), false);
        String raid = nest.how().raid();
        if (nest.mine() && !nest.camp()) Tidepool.right(g, font, Tidepool.fit(font, raid.isEmpty() ? Tidepool.tr("nest.raid.none")
                : raid.equals(dev.primordia.neoforge.nest.NestYard.HELD) ? Tidepool.tr("nest.raid.held") : Tidepool.tr("nest.raid.took", raid), 84),
                x + RIGHT_W - 8, y + 8, raid.isEmpty() ? skin().cardMuted() : raid.equals(dev.primordia.neoforge.nest.NestYard.HELD) ? GOOD : RUST, false);
        int end = x + RIGHT_W - 4;
        var lead = lead();
        if (lead.isPresent()) {
            String way = way(lead.get());
            end -= 24 + font.width(way);
            NestFrame.medal(g, dev.primordia.core.job.JobCatalogue.SCOUT, end + 3, y + 20, false);
            g.drawString(font, way, end + 21, y + 24, skin().cardText(), false);
        }
        if (nest.morning().isEmpty()) {
            if (lead.isEmpty()) NestFrame.wrapped(g, font, Tidepool.tr("nest.morning.none"), x + 8, y + 19, RIGHT_W - 16, skin().cardMuted());
            return;
        }
        int gx = x + 8;
        for (String line : nest.morning()) {
            String[] p = line.split(" ", 2);
            int w = 18 + font.width(p[0]) + 7;
            if (gx + w > end) break;
            if (p[1].equals("food")) Tidepool.icon(g, "food", gx + 4, y + 23);
            else NestFrame.smallItem(g, new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(p[1]))), gx + 1, y + 20, 14);
            g.drawString(font, p[0], gx + 18, y + 24, skin().cardText(), false);
            gx += w;
        }
    }

    private void drawSea(GuiGraphics g, int x, int y, int mouseX, int mouseY) {
        boolean blocked = !nest.seaBlocked().isEmpty(), lit = !blocked && (armed() || sea.lit(mouseX, mouseY));
        String s = Tidepool.fit(font, Tidepool.tr(armed() && !blocked ? "nest.sea.confirm" : "nest.sea.link"), RIGHT_W);
        int w = font.width(s), sx = x + (RIGHT_W - w) / 2;
        g.drawString(font, s, sx, y, blocked ? NestFrame.faint() : armed() ? NestFrame.alertText() : lit ? skin().head() : skin().muted(), false);
        if (lit) g.fill(sx, y + 9, sx + w, y + 10, armed() ? NestFrame.alertText() : skin().head());
    }
}
