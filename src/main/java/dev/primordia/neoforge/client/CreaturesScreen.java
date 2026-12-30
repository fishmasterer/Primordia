package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.diorama.Daylight;
import dev.primordia.core.editor.BodyReading;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.nest.NestLevels;
import dev.primordia.core.nest.NestRoles;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.neoforge.client.editor.EditorStage;
import dev.primordia.neoforge.client.look.CreatureLooks;
import dev.primordia.neoforge.client.ui.FaceStills;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.WorkPips;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.network.HeroActionPayload;
import dev.primordia.neoforge.network.CreatureMovePayload;
import dev.primordia.neoforge.network.NestActionPayload;
import dev.primordia.neoforge.network.OpenCreaturesPayload;
import dev.primordia.neoforge.network.OpenCreaturesPayload.Row;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static dev.primordia.neoforge.network.OpenCreaturesPayload.NEST;
import static dev.primordia.neoforge.network.OpenCreaturesPayload.PACK;
import static dev.primordia.neoforge.network.OpenCreaturesPayload.STORAGE;

/**
 * The Nest's Creatures tab in the thin style (docs/ui-kit.md): the picked creature stands in the Nest and fills the screen, what it is
 * good at is at the top left, and every other one is a small face along the bottom, in the pack, this Nest or storage. Picking a face puts
 * that creature on the stage, so nothing opens over this screen. The bone button moves it to its likeliest place; the words under it
 * are the other things that can be done, and a face can be dragged onto the name of another list. In storage a mark in the "Best at" row sorts by
 * that work. The server checks every move and sends the tab again.
 */
public class CreaturesScreen extends Screen implements Slides, Busy {
    private OpenCreaturesPayload view;
    @Nullable private UUID selected;
    /** The list shown, which is the one the picked creature is in. */
    private int place;
    /** The first row of faces shown. */
    private int scroll;
    /** A creature being dragged to another list: where it was pressed, and whether it has moved far enough to drag. */
    @Nullable private Row dragging;
    private double pressX, pressY;
    private boolean dragged;
    /** The creature on the stage: how far it is turned, whether the mouse is turning it, and when it was put there. */
    private float yaw = 210;
    private boolean turning;
    private long landed;
    @Nullable private EditorStage stage;
    /** What the stage shows: the Nest for those who live in it, open country for the rest. */
    @Nullable private EditorStage.Scene shown;

    /** Everything is laid out in fine pixels. */
    private double w, h;
    private final FinePress[] lists = new FinePress[3];
    private final FinePress[] moveTo = new FinePress[3];
    private final List<FinePress> pages = new ArrayList<>();
    private FinePress main, release, makeHome, hero;
    /** When Release was first pressed, and for which creature: a second press within {@link #CONFIRM_MS} lets it go. */
    private long releaseArmedAt;
    @Nullable private UUID releaseArmedFor;
    private static final int CONFIRM_MS = 4000;

    private static final int EDGE = 9, STEP = Fine.FRAME + 5, ROW = Fine.FRAME + 6, NEST_PLACES = 6, WHITE = 0xFFFFFAEA, SOFT = 0xFFD9C9A4;
    /** The first mark of the "Best at" row: strongest first. */
    private static final String MIGHT = "might";
    private static final List<String> SORTS = java.util.stream.Stream.concat(java.util.stream.Stream.of(MIGHT), NestRoles.ALL.stream()).toList();
    /** The role storage is sorted by ({@link #MIGHT} for the strongest first), or null for the order they came; kept while the game runs. */
    @Nullable private static String bestRole;
    /** Each place's creatures in the order shown, and each body's ratings and reading, until the view or the sort changes. */
    private final List<List<Row>> sortedRows = new ArrayList<>();
    private final Map<UUID, Map<String, NestRoles.Rating>> rated = new HashMap<>();
    private final Map<UUID, BodyReading> read = new HashMap<>();
    private static final String[] MOVE_KEY = {"creatures.to_pack", "creatures.to_nest", "creatures.to_storage"};
    private static final String[] LIST_KEY = {"creatures.pack", "creatures.nest", "creatures.storage"};

    public CreaturesScreen(OpenCreaturesPayload view) {
        super(Component.literal("Creatures"));
        this.view = view;
        for (Row r : view.rows()) if (r.id().equals(asked)) {
            place = r.place();
            pick(r);
        }
        asked = null;
        if (selected == null) pickFirst();
    }

    /** Whom the screen opens on next. */
    @Nullable private static UUID asked;

    static void meet(UUID id) { asked = id; }

    static void open(OpenCreaturesPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof CreaturesScreen s && s.view.pos().equals(msg.pos())) s.refresh(msg);
        else mc.setScreen(new CreaturesScreen(msg));
    }

    private void refresh(OpenCreaturesPayload msg) {
        view = msg;
        sortedRows.clear();
        rated.clear();
        read.clear();
        // The creature moved: follow it to its new list, so a second move needs no new pick.
        int at = -1;
        for (int p = 0; p < 3; p++) if (rows(p).stream().anyMatch(r -> r.id().equals(selected))) at = p;
        if (at < 0) pickFirst();
        else if (at != place) {
            place = at;
            landed = Util.getMillis();
        }
        follow();
    }

    /** The first creature of the list shown, or else of the first list that has any. */
    private void pickFirst() {
        for (int p : new int[]{place, PACK, NEST, STORAGE}) {
            if (rows(p).isEmpty()) continue;
            place = p;
            pick(rows(p).get(0));
            return;
        }
        selected = null;
    }

    private void pick(Row r) {
        selected = r.id();
        yaw = 210;
        landed = Util.getMillis();
        releaseArmedFor = null;
    }

    private void show(int to) {
        place = to;
        scroll = 0;
        if (!rows(to).isEmpty()) pick(rows(to).get(0));
        else selected = null;
    }

    private List<Row> rows(int of) {
        if (sortedRows.isEmpty()) {
            for (int p = 0; p < 3; p++) {
                List<Row> out = new ArrayList<>();
                for (Row r : view.rows()) if (r.place() == p) out.add(r);
                sortedRows.add(p == STORAGE && bestRole != null ? sorted(out) : out);
            }
        }
        return sortedRows.get(of);
    }

    private List<Row> sorted(List<Row> rows) {
        if (!bestRole.equals(MIGHT)) return NestRoles.bestAt(rows, this::ratings, bestRole);
        List<Row> out = new ArrayList<>(rows);
        out.sort(java.util.Comparator.comparingInt((Row r) -> r.might()).reversed());
        return out;
    }

    private Map<String, NestRoles.Rating> ratings(Row r) {
        return rated.computeIfAbsent(r.id(), id -> r.ratings());
    }

    private int capacity(int of) {
        return switch (of) {
            case PACK -> view.packLimit();
            case NEST -> view.nestCapacity();
            default -> view.storageCapacity();
        };
    }

    @Nullable
    private Row picked() {
        for (Row r : rows(place)) if (r.id().equals(selected)) return r;
        return null;
    }

    private boolean isKin(Row r) {
        return r.place() == NEST && view.shell().kin().contains(r.id());
    }

    // ---- moving --------------------------------------------------------------------------------------------------

    private boolean releaseArmed() {
        return selected != null && selected.equals(releaseArmedFor) && System.currentTimeMillis() - releaseArmedAt < CONFIRM_MS;
    }

    /** Release can't be undone: the first press only arms it, the second lets the creature go. */
    private void pressRelease() {
        if (!canRelease()) return;
        if (!releaseArmed()) {
            releaseArmedAt = System.currentTimeMillis();
            releaseArmedFor = selected;
            return;
        }
        if (!Touch.meant(System.currentTimeMillis() - releaseArmedAt)) return;
        releaseArmedFor = null;
        PacketDistributor.sendToServer(new CreatureMovePayload(view.pos(), selected, place, OpenCreaturesPayload.WILD));
    }

    private boolean canRelease() {
        Row r = picked();
        return r != null && r.here() && !isKin(r) && (place != NEST || view.owner());
    }

    private void move(int to) {
        if (canMove(to)) PacketDistributor.sendToServer(new CreatureMovePayload(view.pos(), selected, place, to));
    }

    private boolean canMove(int to) {
        Row r = picked();
        if (r == null || !r.here() || place == to || isKin(r)) return false; // kin live at the camp for good
        if ((to == NEST || place == NEST) && !view.owner()) return false;
        return rows(to).size() < capacity(to);
    }

    /** Where the picked creature most likely goes: a resident or a stored one to the pack, a pack member home. */
    private int likeliest() {
        if (place == PACK) return view.owner() && canMove(NEST) ? NEST : STORAGE;
        if (place == NEST) return canMove(PACK) ? PACK : STORAGE;
        return canMove(PACK) || !view.owner() ? PACK : NEST;
    }

    // ---- layout --------------------------------------------------------------------------------------------------

    @Override
    protected void init() {
        this.font = Tidepool.font();
        w = Fine.from(width);
        h = Fine.from(height);
        NestFrame.camp = view.shell().camp();
        NestFrame.at(view.pos());
        pages.clear();
        for (FinePress b : NestFrame.words(NestFrame.TAB_CREATURES, view.pos())) pages.add(addRenderableWidget(b));
        main = addRenderableWidget(FinePress.plaque("", () -> move(likeliest())));
        for (int p = 0; p < 3; p++) {
            int to = p;
            moveTo[p] = addRenderableWidget(FinePress.word(Tidepool.tr(MOVE_KEY[p]), () -> move(to)));
        }
        release = addRenderableWidget(FinePress.word("", this::pressRelease));
        makeHome = addRenderableWidget(FinePress.word(Tidepool.tr("nest.make_home"), () -> PacketDistributor.sendToServer(new NestActionPayload(view.pos(), NestActionPayload.MAKE_HOME))));
        hero = addRenderableWidget(FinePress.word("", () -> {
            if (picked() != null) PacketDistributor.sendToServer(new HeroActionPayload(HeroActionPayload.Action.ASK, selected, ""));
        }));
        for (int p = 0; p < 3; p++) {
            int to = p;
            lists[p] = addRenderableWidget(FinePress.word("", () -> show(to)).on(() -> place == to));
        }
        layout();
        follow();
    }

    /** Where what is about the picked creature begins, under the row of the Nest's other pages. */
    private double top() {
        return 24;
    }

    /** Puts the words where they go: what can be done depends on the creature that is picked. */
    private void layout() {
        NestFrame.lay(pages, w);

        Row r = picked();
        int best = likeliest();
        double y = top();
        main.visible = r != null && !isKin(r);
        main.active = canMove(best);
        main.setMessage(Component.literal(Tidepool.tr(MOVE_KEY[best])));
        main.at(w - EDGE - main.wide(), y);
        y += main.visible ? Fine.PLAQUE_H + 6 : 0;
        for (int p = 0; p < 3; p++) {
            FinePress b = moveTo[p];
            b.visible = main.visible && p != place && p != best && (p != NEST || view.owner());
            if (!b.visible) continue;
            b.active = canMove(p);
            b.at(w - EDGE - b.wide(), y);
            y += 13;
        }
        hero.visible = inTown(r);
        if (hero.visible) {
            hero.setMessage(Component.literal(Tidepool.tr(r.hero() ? "creatures.hero" : "hero.name")));
            hero.at(w - EDGE - hero.wide(), y);
            y += 13;
        }
        release.visible = canRelease();
        if (release.visible) {
            release.setMessage(Component.literal(Tidepool.tr(releaseArmed() ? "creatures.release.confirm" : "creatures.release.word")));
            release.at(w - EDGE - release.wide(), y);
            y += 13;
        }
        makeHome.visible = view.owner() && !view.shell().home();
        makeHome.at(w - EDGE - makeHome.wide(), y);

        double x = EDGE;
        for (int p = 0; p < 3; p++) {
            lists[p].setMessage(Component.literal(Tidepool.tr(LIST_KEY[p]) + " " + rows(p).size()));
            lists[p].at(x, listsY());
            x += lists[p].wide() + 11;
        }
    }

    /** Whether this one goes with a player who has a town: only heroes go with them to a battlefield, and any companion could be one. */
    private boolean inTown(@Nullable Row r) {
        return r != null && r.place() == PACK && r.here() && view.shell().town();
    }

    private int columns() {
        return Math.max(1, (int) ((w - 2 * EDGE + 5) / STEP));
    }

    /** Places in the list shown, the ones that are free or not open yet counted. */
    private int places() {
        int n = rows(place).size();
        if (place == STORAGE) return n;
        if (place == NEST && !view.owner()) return 0;
        return Math.max(n, place == PACK ? view.packLimit() : view.shell().camp() ? view.nestCapacity() : Math.max(NEST_PLACES, view.nestCapacity()));
    }

    private int allRows() {
        return Math.max(1, (places() + columns() - 1) / columns());
    }

    /** Two rows of faces for a long list, where the window has the height for them. */
    private int rowsShown() {
        return Math.min(allRows(), h < 220 ? 1 : 2);
    }

    private double facesY() {
        return h - 5 - rowsShown() * ROW;
    }

    private double listsY() {
        return facesY() - 17;
    }

    private int maxScroll() {
        return allRows() - rowsShown();
    }

    /** Scrolls so that the picked creature's face is on the screen. */
    private void follow() {
        List<Row> rows = rows(place);
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).id().equals(selected)) scroll = Math.clamp(scroll, Math.max(0, i / columns() - rowsShown() + 1), i / columns());
        scroll = Math.clamp(scroll, 0, Math.max(0, maxScroll()));
    }

    private double faceX(int i) {
        return EDGE + i % columns() * STEP;
    }

    private double faceY(int i) {
        return facesY() + (i / columns() - scroll) * ROW;
    }

    private boolean shown(int i) {
        return i / columns() >= scroll && i / columns() < scroll + rowsShown();
    }

    /** The place in the list under a point in fine pixels, or -1. */
    private int faceAt(double x, double y) {
        for (int i = 0; i < places(); i++) if (shown(i) && x >= faceX(i) - 2 && x < faceX(i) + Fine.FRAME + 3 && y >= faceY(i) - 3 && y < faceY(i) + ROW - 2) return i;
        return -1;
    }

    private double sortX(int i) {
        return EDGE + font.width(Tidepool.tr("creatures.best_at")) + 6 + i * 13;
    }

    private double sortY() {
        return listsY() - 15;
    }

    private boolean sorts() {
        return place == STORAGE && rows(STORAGE).size() > 1;
    }

    private int sortAt(double x, double y) {
        if (sorts()) for (int i = 0; i < SORTS.size(); i++) if (x >= sortX(i) - 2 && x < sortX(i) + 11 && y >= sortY() - 3 && y < sortY() + 11) return i;
        return -1;
    }

    // ---- input ---------------------------------------------------------------------------------------------------

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void busy(Places to) {
        for (int i = 0; i < places(); i++) if (shown(i)) to.fine(faceX(i) - 2, faceY(i) - 3, Fine.FRAME + 5, ROW + 1);
        if (sorts()) for (int i = 0; i < SORTS.size(); i++) to.fine(sortX(i) - 2, sortY() - 3, 13, 14);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        double x = Fine.from(mx), y = Fine.from(my);
        int sort = sortAt(x, y), at = faceAt(x, y);
        if (sort >= 0) {
            bestRole = SORTS.get(sort).equals(bestRole) ? null : SORTS.get(sort);
            sortedRows.clear();
            scroll = 0;
            if (!rows(place).isEmpty()) pick(rows(place).get(0));
            Tidepool.click();
            return true;
        }
        if (at >= 0) {
            if (at >= rows(place).size()) return false;
            Row r = rows(place).get(at);
            if (!r.id().equals(selected)) pick(r);
            dragging = r; // it may also be the start of a drag to another list
            pressX = mx;
            pressY = my;
            dragged = false;
            Tidepool.click();
            return true;
        }
        turning = picked() != null && y > top() && y < listsY() - 4;
        return turning;
    }

    @Override
    public dev.primordia.core.phone.Finger.Slide slide(double x, double y, double dx, double dy) {
        if (Slides.covered(this, x, y)) return dev.primordia.core.phone.Finger.Slide.WHEEL;
        // Faces are swiped along where there are more than fit; otherwise one can be dragged to another list.
        return Fine.from(y) >= sortY() && maxScroll() > 0 ? dev.primordia.core.phone.Finger.Slide.WHEEL : dev.primordia.core.phone.Finger.Slide.DRAG;
    }


    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging != null) {
            if (Math.abs(mx - pressX) + Math.abs(my - pressY) > 4) dragged = true;
            return true;
        }
        if (turning) {
            yaw += (float) (Fine.from(dx) * 1.4);
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        turning = false;
        boolean dropped = dragging != null && dragged;
        dragging = null;
        dragged = false;
        if (!dropped) return super.mouseReleased(mx, my, button);
        for (int p = 0; p < 3; p++) if (lists[p].isMouseOver(mx, my)) move(p);
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (Fine.from(my) < sortY()) return super.mouseScrolled(mx, my, dx, dy);
        scroll = Math.clamp(scroll - (int) Math.signum(dy), 0, Math.max(0, maxScroll()));
        return true;
    }

    /** Left and right go along the faces, unless a button has them. */
    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        int by = key == org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT ? 1 : key == org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT ? -1 : 0;
        List<Row> rows = rows(place);
        if (by == 0 || getFocused() != null || rows.isEmpty()) return super.keyPressed(key, scan, mods);
        pick(rows.get(Math.floorMod(rows.indexOf(picked()) + by, rows.size())));
        follow();
        Tidepool.click();
        return true;
    }

    // ---- drawing -------------------------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // Drawn first in render: Screen.render would draw it again over everything drawn before it.
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        NestFrame.camp = view.shell().camp();
        NestFrame.at(view.pos());
        layout();
        Row r = picked();
        if (r != null && r.genome().isPresent()) onStage(g, r.genome().get());
        else Tidepool.scrim(g, width, height);
        g.fillGradient(0, 0, width, (int) (height * 0.45), 0x5A120B08, 0x00120B08); // so that the words read over flowers and leaves
        g.fillGradient(0, (int) (height - (h - listsY() + 24) * width / w), width, height, 0x00120B08, 0xC8120B08);
        List<String> tip = List.of();
        double x = Fine.from(mouseX), y = Fine.from(mouseY);
        try (Fine f = Fine.open(g)) {
            if (r != null) about(f, r);
            else f.say(Component.literal(Tidepool.tr(place == NEST && !view.owner() ? "creatures.not_owner" : "creatures.none")), EDGE, top(), SOFT, 0);
            if (sorts()) sortRow(f, x, y);
            tip = faces(f, x, y);
        }
        super.render(g, mouseX, mouseY, partialTick);
        if (dragging != null && dragged) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 300);
            try (Fine f = Fine.open(g)) {
                for (int p = 0; p < 3; p++) if (p != place && lists[p].isMouseOver(mouseX, mouseY)) f.rule(Fine.from(lists[p].getX()) + 3, listsY() + 9, lists[p].wide());
                if (dragging.genome().isPresent()) f.framed(FaceStills.Who.of(dragging.genome().get()), "on", x - 10, y - 10);
            }
            g.pose().popPose();
            return;
        }
        int sort = sortAt(x, y);
        if (sort >= 0) {
            boolean might = SORTS.get(sort).equals(MIGHT);
            tip = List.of(might ? Tidepool.tr("creatures.might_sort") : WorkPips.name(SORTS.get(sort)), Tidepool.tr(SORTS.get(sort).equals(bestRole) ? "creatures.best_off" : might ? "creatures.might_tip" : "creatures.best_tip"));
        } else if (makeHome.visible && makeHome.isMouseOver(mouseX, mouseY)) tip = List.of(Tidepool.tr("nest.make_home"), Tidepool.tr("nest.make_home.tip"), Tidepool.tr("nest.make_home.tip2"));
        if (!tip.isEmpty()) Tidepool.tooltip(g, font, tip, mouseX, mouseY, width, height);
    }

    /** The picked creature, dropped onto the ground as it is picked and breathing after that. */
    private void onStage(GuiGraphics g, Genome genome) {
        EditorStage.Scene scene = place == NEST ? EditorStage.Scene.NEST : EditorStage.Scene.WIDE;
        if (stage == null || shown != scene) {
            if (stage != null) stage.close();
            stage = new EditorStage(minecraft.player, false).scene(scene);
            shown = scene;
        }
        var parts = PartDataLoader.INSTANCE;
        CreatureRig rig = rigs.computeIfAbsent(genome, k -> new CreatureRig(k, parts));
        double time = Util.getNanos() / 1e9, since = (Util.getMillis() - landed) / 1000.0;
        CreatureRig.Motion motion = new CreatureRig.Motion(0, time, 0, 0);
        var look = CreatureLooks.get(genome, rig);
        var boxes = BodyMesher.build(genome, parts, rig, rig.pose(motion, CreatureRig.FLAT, look.lift()), motion, 0, look.look(), new FaceInput(0, 0, genome.name().hashCode(), false, true));
        double size = rig.viewSize();
        float scale = (float) (Math.min(height * 0.47, width * 0.4) / size);
        double drop = since < 0.16 ? Math.pow(1 - since / 0.16, 2) * 0.35 * size : 0, give = since < 0.16 || since > 1 ? 0 : Math.exp(-(since - 0.16) * 9) * Math.cos((since - 0.16) * 26) * 0.08;
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(width * (w < 360 ? 0.55f : 0.5f), height * (rowsShown() > 1 ? 0.62f : 0.7f), 150);
        ps.scale(scale, scale, -scale);
        ps.mulPose(Axis.ZP.rotationDegrees(180));
        ps.mulPose(Axis.XP.rotationDegrees(-9));
        ps.mulPose(Axis.YP.rotationDegrees(yaw));
        ps.scale(-1, 1, 1);
        Matrix4f at = new Matrix4f(ps.last().pose());
        ps.popPose();
        if (drop != 0 || give != 0) boxes = boxes.stream().map(b -> new dev.primordia.core.anim.OrientedBox(
                new dev.primordia.core.anim.Vec3(b.center().x(), b.center().y() * (1 - give) + drop, b.center().z()), b.ax(), b.ay(), b.az(), b.hx(), b.hy(), b.hz(), b.paint(), b.skin())).toList();
        stage.draw(g, width, height, at, scale, yaw, 9, size, false, 0, 0, Daylight.DAY, boxes, look, genome, Util.getMillis() / 1000.0, null);
        com.mojang.blaze3d.systems.RenderSystem.clear(256, Minecraft.ON_OSX);
    }

    private final Map<Genome, CreatureRig> rigs = new HashMap<>();

    /** Its name, its species or what ails it, what it works best at, and how it does against a zombie. */
    private void about(Fine f, Row r) {
        double y = top();
        int room = (int) (w - 2 * EDGE - 95);
        f.say(Tidepool.title(Tidepool.fitTitle(font, r.name(), room)), EDGE, y, WHITE, 0);
        String kind = r.genome().map(Genome::name).orElse("");
        String state = r.recovers() ? Tidepool.tr(r.clock() < 0 ? "creatures.recovers_hungry" : "creatures.recovers", clock(r)) : !r.here() ? Tidepool.tr("creatures.far", kind) : isKin(r) ? Tidepool.tr("creatures.kin_of", kind) : kind;
        f.say(Component.literal(Tidepool.fit(font, state, room)), EDGE, y += 12, r.recovers() ? Fine.THEM_TEXT : SOFT, 0);
        y += 15;
        for (NestRoles.Rating best : NestRoles.best(ratings(r), 2)) {
            String name = WorkPips.name(best.role());
            f.icon("role_" + best.role(), EDGE, y);
            f.say(Component.literal(name), EDGE + 10, y, WHITE, 0);
            f.pips(best.pips(), Math.max(NestRoles.MAX_PIPS, best.pips()), Fine.GOLD, EDGE + 15 + font.width(name), y + 1.5);
            y += 12;
        }
        if (r.genome().isEmpty()) return;
        BodyReading in = read.computeIfAbsent(r.id(), id -> BodyReading.companion(StatCalculator.profile(r.genome().get(), PartDataLoader.INSTANCE).stats()));
        y = fact(f, "attack", in.kills() > 99 ? Tidepool.tr("editor.plays.harmless") : Tidepool.tr(in.kills() == 1 ? "creatures.kills_one" : "creatures.kills", in.kills()), y);
        y = fact(f, "health", Tidepool.tr(in.survives() == 1 ? "creatures.survives_one" : "creatures.survives", in.survives()), y);
        if (inTown(r)) fact(f, "role_guard", Tidepool.tr(r.hero() ? "creatures.fields" : "creatures.stays"), y);
    }

    private double fact(Fine f, String icon, String text, double y) {
        f.icon(icon, EDGE, y);
        f.say(Component.literal(text), EDGE + 10, y, SOFT, 0);
        return y + 12;
    }

    private void sortRow(Fine f, double mx, double my) {
        double y = sortY();
        f.say(Component.literal(Tidepool.tr("creatures.best_at")), EDGE, y, SOFT, 0);
        int hot = sortAt(mx, my);
        for (int i = 0; i < SORTS.size(); i++) {
            boolean on = SORTS.get(i).equals(bestRole);
            f.alpha(on || i == hot || bestRole == null ? 1 : 0.55);
            f.icon(SORTS.get(i).equals(MIGHT) ? "attack" : "role_" + SORTS.get(i), sortX(i), y);
            f.alpha(1);
            if (on) f.rule(sortX(i), y + 9, 8);
        }
    }

    /** The faces of the list shown. Returns the words for the one under the mouse. */
    private List<String> faces(Fine f, double mx, double my) {
        List<Row> rows = rows(place);
        int hot = dragged ? -1 : faceAt(mx, my);
        for (int i = scroll * columns(); i < Math.min(places(), (scroll + rowsShown()) * columns()); i++) {
            double x = faceX(i), y = faceY(i);
            if (i >= rows.size()) {
                f.frame("room", x, y);
                if (place == NEST && i >= view.nestCapacity()) f.icon("lock", x + 7, y + 7);
                continue;
            }
            Row r = rows.get(i);
            boolean on = r.id().equals(selected);
            if (on) y -= 2;
            f.alpha(r.here() ? 1 : 0.55);
            if (r.genome().isPresent()) f.framed(FaceStills.Who.of(r.genome().get()), on ? "on" : i == hot ? "hot" : "", x, y);
            else f.frame(on ? "on" : i == hot ? "hot" : "", x, y);
            f.alpha(1);
            if (r.recovers() && i != hot) f.say(Component.literal(clock(r)), x + Fine.FRAME / 2.0, y + 13, Fine.THEM_TEXT, 0.5);
            else if (r.health() >= 0 && r.health() < 0.99) f.bar(4, x + 0.5, y + Fine.FRAME + 1, Fine.FRAME - 2, r.health() < 0.5 ? Fine.THEM : Fine.YOU, r.health());
            if (!r.role().isEmpty()) f.icon("role_" + r.role(), x + Fine.FRAME - 6, y - 2);
        }
        if (maxScroll() > 0) f.say(Component.literal(Tidepool.tr("creatures.rows", scroll + 1, maxScroll() + 1)), w - EDGE, listsY(), SOFT, 1);
        if (hot < 0) return List.of();
        if (hot < rows.size()) { // only its name: the rest shows when it is picked
            Component name = Component.literal(rows.get(hot).name());
            double half = Tidepool.font().width(name) / 2.0;
            f.say(name, Math.clamp(faceX(hot) + Fine.FRAME / 2.0, EDGE + half, Math.max(EDGE + half, w - EDGE - half)), faceY(hot) + 13, 0xFFFFFAEA, 0.5);
            return List.of();
        }
        return List.of(place == NEST && hot >= view.nestCapacity() ? Tidepool.tr("creatures.locked", levelOpening(hot)) : Tidepool.tr("creatures.free_place"));
    }

    /** How long a recovering creature still needs: whole minutes, seconds at the end. */
    private static String clock(Row r) {
        int s = Math.abs(r.clock());
        return s >= 60 ? Tidepool.tr("creatures.minutes", (s + 59) / 60) : Tidepool.tr("seconds", s);
    }

    /** The Nest level that opens resident place {@code k} (0-based). */
    static int levelOpening(int k) {
        for (int level = 1; level <= NestLevels.MAX; level++) if (NestLevels.residents(level) > k) return level;
        return NestLevels.MAX;
    }

    @Override
    public void removed() {
        if (stage != null) stage.close();
        stage = null;
        super.removed();
    }
}
